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

    private fun sound(frames: Int, volume: Float) = FloatArray(frames * 1600) { volume }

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

    private val sentence = "tomorrow morning. Please bring the blue folder with you. We can have lunch together after the meeting."

    private fun nextPass(kind: PassKind, frames: Int, result: String) = nextPass().let {
        assertEquals(kind, it.kind)
        assertEquals(frames * 1600, it.samples)
        it.result.complete(result)
    }

    private fun assertShown(text: String) = assertEquals(text, (nextEvent() as Event.Update).text)

    /** Speaks for six seconds after half a second of silence, and shows the sentence. */
    private fun sentenceSession(shown: String = sentence): SpeechSession {
        val session = session()
        session.feed(silence(5) + speech(60))
        nextPass(PassKind.Preview, 65, shown)
        assertShown(shown)
        return session
    }

    /** From run 51905007838, where "Until next time" replaced the sentence. */
    @Test
    fun anInventedPhraseDoesNotReplaceASentence() {
        val session = sentenceSession()
        session.feed(silence(6))
        nextPass(PassKind.Lock, 67, "Until next time")
        nextPass(PassKind.Preview, 67, "To $sentence")
        assertShown("To $sentence")
        session.feed(speech(20))
        nextPass().result.complete("Bye")
        assertShown("To $sentence Bye")
    }

    @Test
    fun theSentenceStaysWhenBothTriesLoseIt() {
        val session = sentenceSession()
        session.feed(silence(6))
        nextPass(PassKind.Lock, 67, "Until next time")
        nextPass(PassKind.Preview, 67, "Thank you.")
        assertShown(sentence)
        session.feed(silence(20))
        assertNoPass()
        session.finish()
        assertEquals(Event.Final(sentence), nextEvent())
    }

    @Test
    fun theSentenceStaysWhenThePreviewEndedAfterTheCut() {
        val session = session()
        session.feed(silence(5) + speech(60) + silence(4))
        nextPass(PassKind.Preview, 69, sentence)
        assertShown(sentence)
        session.feed(silence(2))
        nextPass(PassKind.Lock, 67, "Until next time")
        nextPass(PassKind.Preview, 67, "Until next time")
        assertShown(sentence)
        session.feed(speech(20))
        nextPass(PassKind.Preview, 22, "Bye")
        assertShown("$sentence Bye")
    }

    /** The pause only counts as one after louder speech, so the preview already shows what follows it. */
    @Test
    fun aLockThatEndsAtAnEarlierPauseWritesNothingTwice() {
        val session = session()
        session.feed(silence(10) + speech(14) + sound(6, 0.03f) + speech(40))
        val early = "to tomorrow morning. Please bring the blue folder with you. We can have lunch together after the"
        nextPass(PassKind.Preview, 70, early)
        assertShown(early)
        session.feed(sound(5, 0.4f))
        nextPass(PassKind.Lock, 26, "Station tomorrow morning.")
        assertShown("Station tomorrow morning.")
        val rest = "Please bring the blue folder with you. We can have lunch together after the meeting."
        nextPass(PassKind.Preview, 49, rest)
        assertShown("Station tomorrow morning. $rest")
    }

    @Test
    fun anInventedPreviewIsSkippedAndAKeyThenLosesNothing() {
        val session = sentenceSession()
        session.feed(speech(8))
        nextPass(PassKind.Preview, 73, "Thank you.")
        assertNoEvent()
        session.feed(speech(8))
        nextPass(PassKind.Preview, 81, "$sentence See you there.")
        assertEquals(Event.Update("$sentence See you there.", 81 * 1600L), nextEvent())
    }

    @Test
    fun aRealThankYouIsWritten() {
        val session = session()
        session.feed(silence(8) + speech(8))
        nextPass(PassKind.Preview, 16, "Thank you.")
        assertShown("Thank you.")
        session.feed(silence(6))
        nextPass(PassKind.Lock, 18, "Thank you.")
        assertShown("Thank you.")
    }

    @Test
    fun aRepeatedPreviewGivesWayToAShortLock() {
        val session = sentenceSession(List(60) { "morning" }.joinToString(" "))
        session.feed(silence(6))
        nextPass(PassKind.Lock, 67, "Tomorrow morning.")
        assertShown("Tomorrow morning.")
    }

    @Test
    fun anEmptyLockKeepsTheShownWordsAndTheNextOnesFollow() {
        val session = session()
        session.feed(speech(19))
        nextPass().let { preview ->
            session.feed(silence(3))
            preview.result.complete("alpha")
        }
        assertShown("alpha")
        session.feed(silence(3) + speech(20))
        nextPass(PassKind.Lock, 21, "")
        assertShown("alpha")
        nextPass(PassKind.Preview, 26, "bravo")
        assertShown("alpha bravo")
    }

    @Test
    fun anInventedLastPassKeepsTheSentence() {
        val session = sentenceSession()
        session.finish()
        nextPass(PassKind.Last, 65, "Until next time")
        nextPass(PassKind.Preview, 65, "Thank you.")
        assertEquals(Event.Final(sentence), nextEvent())
    }

    @Test
    fun aSecondLastPassCanBringTheSentenceBack() {
        val session = sentenceSession()
        session.finish()
        nextPass(PassKind.Last, 65, "Until next time")
        nextPass(PassKind.Preview, 65, "To $sentence")
        assertEquals(Event.Final("To $sentence"), nextEvent())
    }

    @Test
    fun anInventedWholePassDoesNotReplaceEverything() {
        val session = sentenceSession()
        session.feed(silence(6) + speech(20))
        nextPass(PassKind.Lock, 67, sentence)
        assertShown(sentence)
        nextPass(PassKind.Preview, 24, "See you there")
        assertShown("$sentence See you there")
        session.finish()
        nextPass(PassKind.Last, 91, "Thank you.")
        nextPass(PassKind.Last, 24, "See you there.")
        assertEquals(Event.Final("$sentence See you there."), nextEvent())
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
