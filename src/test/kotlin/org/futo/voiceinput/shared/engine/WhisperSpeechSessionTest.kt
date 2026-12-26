package org.futo.voiceinput.shared.engine

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.futo.voiceinput.shared.ggml.InferenceCancelledException
import org.futo.voiceinput.shared.ggml.InferencePass
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class WhisperSpeechSessionTest {
    private sealed class Event {
        data class Update(val text: String, val covered: Long) : Event()
        data class Final(val text: String) : Event()
        data class Error(val error: Throwable) : Event()
    }

    private class Pass(val samples: Int, val kind: PassKind, private val handle: InferencePass) {
        val live get() = kind != PassKind.Last
        val result = CompletableDeferred<String>()
        val isCancelled get() = handle.isCancelled
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val events = LinkedBlockingQueue<Event>()
    private val passes = LinkedBlockingQueue<Pass>()
    private val running = AtomicInteger()
    private val mostRunning = AtomicInteger()

    private val listener = object : SpeechListener {
        override fun onUpdate(text: String, coveredSamples: Long) { events.add(Event.Update(text, coveredSamples)) }
        override fun onFinal(text: String) { events.add(Event.Final(text)) }
        override fun onError(error: Throwable) { events.add(Event.Error(error)) }
    }

    /** Each pass waits for the test to complete it. Like the native code, it can end late after a cancel. */
    private val runner = WhisperPassRunner { samples, kind, handle ->
        mostRunning.accumulateAndGet(running.incrementAndGet()) { a, b -> maxOf(a, b) }
        try {
            val pass = Pass(samples.size, kind, handle)
            passes.add(pass)
            pass.result.await().also { if (handle.isCancelled) throw InferenceCancelledException() }
        } finally {
            running.decrementAndGet()
        }
    }

    private val time = AtomicLong()

    private fun session(live: Boolean = true, wholePassLimitMs: Long = 60_000L, tooHot: () -> Boolean = { false }) =
        WhisperSpeechSession(scope, runner, listener, live, tooHot, time::get, wholePassLimitMs)

    /** Speaks 4.6 seconds with a pause, of which the first 2.2 are locked after [lockMs]. */
    private fun lockedSession(lockMs: Long, wholePassLimitMs: Long = 60_000L, tooHot: () -> Boolean = { false }): SpeechSession {
        val session = session(wholePassLimitMs = wholePassLimitMs, tooHot = tooHot)
        session.feed(speech(20) + silence(6) + speech(20))
        nextPass().let {
            assertEquals(PassKind.Lock, it.kind)
            time.addAndGet(lockMs)
            it.result.complete("Alpha bravo.")
        }
        nextEvent()
        nextPass().let {
            assertEquals(PassKind.Preview, it.kind)
            it.result.complete("charlie")
        }
        assertEquals(Event.Update("Alpha bravo. charlie", 46 * 1600L), nextEvent())
        return session
    }

    private fun speech(frames: Int) = FloatArray(frames * 1600) { i ->
        listOf(0.1f, 0.02f, 0.12f, 0.06f)[(i / 1600) % 4]
    }

    private fun silence(frames: Int) = FloatArray(frames * 1600)

    private fun nextPass(): Pass = passes.poll(5, TimeUnit.SECONDS).also { assertNotNull("no pass started", it) }!!
    private fun nextEvent(): Event = events.poll(5, TimeUnit.SECONDS).also { assertNotNull("nothing reported", it) }!!
    private fun assertNoPass() = assertNull(passes.poll(200, TimeUnit.MILLISECONDS))
    private fun assertNoEvent() = assertNull(events.poll(200, TimeUnit.MILLISECONDS))

    @After
    fun tearDown() {
        scope.cancel()
        assertTrue("two passes ran at once", mostRunning.get() <= 1)
    }

    @Test
    fun wordsArriveBeforeTheEndAndTheFullPassReplacesThem() {
        val session = session()
        session.feed(speech(20))
        nextPass().let {
            assertTrue(it.live)
            assertEquals(20 * 1600, it.samples)
            it.result.complete(" alpha bravo ")
        }
        assertEquals(Event.Update("alpha bravo", 20 * 1600L), nextEvent())

        session.feed(speech(8))
        nextPass().result.complete("alpha bravo charlie")
        assertEquals(Event.Update("alpha bravo charlie", 28 * 1600L), nextEvent())

        session.finish()
        nextPass().let {
            assertTrue(!it.live)
            assertEquals(28 * 1600, it.samples)
            it.result.complete("Alpha, bravo, charlie.")
        }
        assertEquals(Event.Final("Alpha, bravo, charlie."), nextEvent())
        assertNoEvent()
    }

    @Test
    fun aSlowPassIsFollowedByOneOverTheNewestAudio() {
        val session = session()
        session.feed(speech(20))
        val slow = nextPass()
        repeat(30) { session.feed(speech(4)) }
        assertNoPass()
        slow.result.complete("alpha")
        assertEquals(140 * 1600, nextPass().samples)
    }

    @Test
    fun fullPassWaitsForTheCancelledLivePassAndNothingElseIsShown() {
        val session = session()
        session.feed(speech(20))
        val live = nextPass()
        session.finish()
        assertTrue(live.isCancelled)
        assertNoPass()
        live.result.complete("alpha")

        val full = nextPass()
        assertTrue(!full.live && !full.isCancelled)
        full.result.complete("alpha bravo")
        assertEquals(Event.Final("alpha bravo"), nextEvent())
        assertNoEvent()
    }

    @Test
    fun aPauseLocksTheTextBeforeIt() {
        val session = session()
        session.feed(speech(20) + silence(6) + speech(20))
        nextPass().let {
            assertEquals(22 * 1600, it.samples)
            it.result.complete("Alpha bravo.")
        }
        assertEquals(Event.Update("Alpha bravo.", 22 * 1600L), nextEvent())
        nextPass().let {
            assertEquals(24 * 1600, it.samples)
            it.result.complete("Charlie")
        }
        assertEquals(Event.Update("Alpha bravo. Charlie", 46 * 1600L), nextEvent())
    }

    @Test
    fun wordsBeforeAndAfterALongPauseAreThereOnce() {
        val session = lockedSession(lockMs = 0L)
        repeat(100) { session.feed(silence(1)) }
        nextPass().let {
            assertEquals(PassKind.Lock, it.kind)
            it.result.complete("Charlie.")
        }
        assertEquals("Alpha bravo. Charlie.", (nextEvent() as Event.Update).text)
        assertNoPass()

        session.feed(speech(20))
        nextPass().result.complete("delta")
        assertEquals("Alpha bravo. Charlie. delta", (nextEvent() as Event.Update).text)
        session.finish()
        nextPass().let {
            assertTrue(it.samples < 40 * 1600)
            it.result.complete("Delta.")
        }
        assertEquals(Event.Final("Alpha bravo. Charlie. Delta."), nextEvent())
    }

    @Test
    fun silenceAtTheEndIsNotRecognised() {
        val session = lockedSession(lockMs = 500L)
        repeat(300) { session.feed(silence(1)) }
        nextPass().result.complete("Charlie.")
        nextEvent()
        assertNoPass()
        session.finish()
        assertEquals(Event.Final("Alpha bravo. Charlie."), nextEvent())
        assertNoPass()
    }

    @Test
    fun aQuickLastPassGoesOverTheWholeRecording() {
        lockedSession(lockMs = 400L).finish()
        nextPass().let {
            assertEquals(PassKind.Last, it.kind)
            assertEquals(46 * 1600, it.samples)
            it.result.complete("Alpha, bravo, charlie.")
        }
        assertEquals(Event.Final("Alpha, bravo, charlie."), nextEvent())
        assertNoPass()
    }

    @Test
    fun aSlowLastPassOnlyGoesOverTheAudioAfterTheLockedText() {
        lockedSession(lockMs = 500L).finish()
        nextPass().let {
            assertEquals(PassKind.Last, it.kind)
            assertEquals(24 * 1600, it.samples)
            it.result.complete("Charlie delta.")
        }
        assertEquals(Event.Final("Alpha bravo. Charlie delta."), nextEvent())
        assertNoPass()
    }

    @Test
    fun aHotPhoneOnlyGoesOverTheAudioAfterTheLockedText() {
        var hot = false
        val session = lockedSession(lockMs = 0L, tooHot = { hot })
        hot = true
        session.finish()
        assertEquals(24 * 1600, nextPass().samples)
    }

    @Test
    fun aWholePassThatTakesTooLongIsReplacedByOneAfterTheLockedText() {
        lockedSession(lockMs = 0L, wholePassLimitMs = 50L).finish()
        val whole = nextPass()
        assertEquals(46 * 1600, whole.samples)
        assertNoPass()
        assertTrue(whole.isCancelled)
        whole.result.complete("too late")
        nextPass().let {
            assertEquals(24 * 1600, it.samples)
            assertTrue(!it.isCancelled)
            it.result.complete("Charlie.")
        }
        assertEquals(Event.Final("Alpha bravo. Charlie."), nextEvent())
        assertNoEvent()
    }

    @Test
    fun anEmptyLastPassKeepsTheWordsShown() {
        lockedSession(lockMs = 500L).finish()
        nextPass().result.complete("")
        assertEquals(Event.Final("Alpha bravo. charlie"), nextEvent())
    }

    @Test
    fun aCancelDuringTheWholePassStartsNoOther() {
        val session = lockedSession(lockMs = 0L)
        session.finish()
        val whole = nextPass()
        session.cancel()
        assertTrue(whole.isCancelled)
        whole.result.complete("Alpha")
        assertNoPass()
        assertNoEvent()
    }

    @Test
    fun silenceIsNeverRecognised() {
        val session = session()
        repeat(60) { session.feed(silence(1)) }
        assertNoPass()
        session.finish()
        assertEquals(Event.Final(""), nextEvent())
        assertNoPass()
    }

    @Test
    fun blankResultsAreNotShown() {
        val session = session()
        session.feed(speech(20))
        nextPass().result.complete("you")
        assertNoEvent()
    }

    @Test
    fun liveUpdatesOffOnlyRunsTheFullPass() {
        val session = session(live = false)
        session.feed(speech(40))
        assertNoPass()
        session.finish()
        nextPass().let {
            assertTrue(!it.live)
            it.result.complete("alpha")
        }
        assertEquals(Event.Final("alpha"), nextEvent())
    }

    @Test
    fun aHotPhoneOnlyRunsTheFullPass() {
        val session = session(tooHot = { true })
        repeat(40) { session.feed(speech(1)) }
        assertNoPass()
        session.finish()
        assertTrue(!nextPass().live)
    }

    @Test
    fun shortAudioIsMadeLongEnoughForWhisper() {
        val session = session()
        session.feed(speech(5))
        session.finish()
        nextPass().let {
            assertEquals(24000, it.samples)
            it.result.complete("alpha")
        }
        assertEquals(Event.Final("alpha"), nextEvent())
    }

    @Test
    fun aFailedLivePassStillLeadsToTheFinalText() {
        val session = session()
        session.feed(speech(20))
        nextPass().result.completeExceptionally(IllegalStateException())
        session.feed(speech(20))
        assertNoPass()
        session.finish()
        nextPass().result.complete("alpha")
        assertEquals(Event.Final("alpha"), nextEvent())
    }

    @Test
    fun aFailedFullPassReportsOneError() {
        val session = session()
        session.feed(speech(5))
        session.finish()
        nextPass().result.completeExceptionally(IllegalStateException())
        assertTrue(nextEvent() is Event.Error)
        assertNoEvent()
    }

    @Test
    fun nothingFollowsACancelDuringALivePass() {
        val session = session()
        session.feed(speech(20))
        val live = nextPass()
        session.cancel()
        assertTrue(live.isCancelled)
        live.result.complete("alpha")
        session.finish()
        assertNoEvent()
        assertNoPass()
    }

    @Test
    fun nothingFollowsACancelDuringTheFullPass() {
        val session = session()
        session.feed(speech(5))
        session.finish()
        val full = nextPass()
        session.cancel()
        assertTrue(full.isCancelled)
        full.result.complete("alpha")
        assertNoEvent()
    }

    @Test
    fun finishTwiceGivesOneResultAndLaterAudioIsIgnored() {
        val session = session()
        session.feed(speech(5))
        session.finish()
        session.finish()
        session.feed(speech(40))
        nextPass().let {
            assertEquals(24000, it.samples)
            it.result.complete("alpha")
        }
        assertEquals(Event.Final("alpha"), nextEvent())
        assertNoEvent()
        assertNoPass()
    }
}
