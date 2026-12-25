package org.futo.voiceinput.shared.asr4all

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.futo.voiceinput.shared.engine.SpeechListener
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

class Asr4AllSpeechSessionTest {
    private sealed class Event {
        data class Update(val text: String, val covered: Long) : Event()
        data class Final(val text: String) : Event()
        data class Error(val error: Throwable) : Event()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val events = LinkedBlockingQueue<Event>()
    private val listener = object : SpeechListener {
        override fun onUpdate(text: String, coveredSamples: Long) { events.add(Event.Update(text, coveredSamples)) }
        override fun onFinal(text: String) { events.add(Event.Final(text)) }
        override fun onError(error: Throwable) { events.add(Event.Error(error)) }
    }

    private val time = AtomicLong()
    private val streams = FakeStreams()

    /** Its text says how much audio it has heard, and the first sample of every second. */
    private inner class FakeStream(val mode: Asr4AllMode) : Asr4AllStream {
        val heard = ArrayList<Float>()
        @Volatile var isCancelled = false
        override var text = ""
        override var coveredSamples = 0L

        override fun feed(samples: FloatArray) {
            streams.feeds.acquire()
            if (isCancelled || streams.failsIn == mode) throw IOException()
            heard.addAll(samples.toList())
        }

        override fun preview() {
            if (isCancelled) throw IOException()
            streams.previews.incrementAndGet()
            time.addAndGet(streams.previewMs)
            show()
        }

        override fun finish() {
            if (isCancelled) throw IOException()
            show()
        }

        override fun cancel() { isCancelled = true }

        private fun show() {
            coveredSamples = heard.size.toLong()
            text = heard.chunked(16000).joinToString(" ", prefix = " ") { it.first().toInt().toString() }
        }
    }

    private inner class FakeStreams : Asr4AllStreams {
        private val turn = Mutex()
        val opened = LinkedBlockingQueue<FakeStream>()
        val feeds = Semaphore(100_000)
        val previews = AtomicLong()
        @Volatile var previewMs = 0L
        @Volatile var failsIn: Asr4AllMode? = null

        override suspend fun <T> withStream(mode: Asr4AllMode, block: suspend (Asr4AllStream) -> T): T = turn.withLock {
            block(FakeStream(mode).also(opened::add))
        }
    }

    private fun session(live: Boolean = true, tooHot: () -> Boolean = { false }) =
        Asr4AllSpeechSession(scope, streams, listener, live, tooHot, time::get)

    /** One second of audio whose samples are all [number]. */
    private fun second(number: Int) = FloatArray(16000) { number.toFloat() }

    private fun nextEvent(): Event = events.poll(5, TimeUnit.SECONDS).also { assertNotNull("nothing reported", it) }!!
    private fun assertNoEvent() = assertNull(events.poll(200, TimeUnit.MILLISECONDS))
    private fun nextStream(): FakeStream = streams.opened.poll(5, TimeUnit.SECONDS).also { assertNotNull("no stream", it) }!!

    private fun waitUntilFeedIsBlocked() {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!streams.feeds.hasQueuedThreads()) {
            assertTrue("nothing was fed", System.nanoTime() < end)
            Thread.sleep(5)
        }
    }

    /** Updates depend on timing, so this only checks that each one is a start of [text]. */
    private fun finalAfterUpdates(text: String): Event {
        while (true) {
            val event = nextEvent()
            if (event !is Event.Update) return event
            assertTrue("${event.text} is not a start of $text", text.startsWith(event.text))
        }
    }

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun wordsArriveBeforeTheEnd() {
        val session = session()
        session.feed(second(1))
        assertEquals(Event.Update("1", 16000L), nextEvent())
        session.feed(second(2))
        assertEquals(Event.Update("1 2", 32000L), nextEvent())
        session.finish()
        assertEquals(Event.Final("1 2"), nextEvent())
        assertNoEvent()
        assertEquals(Asr4AllMode.Live, nextStream().mode)
        assertTrue(streams.opened.isEmpty())
    }

    @Test
    fun aSlowPhoneKeepsTheWordsShownAndGetsLiveWordsBackWhenItCatchesUp() {
        val session = session()
        session.feed(second(1))
        assertEquals(Event.Update("1", 16000L), nextEvent())

        streams.feeds.drainPermits()
        for (i in 2..9) session.feed(second(i))
        streams.feeds.release(5)
        assertNoEvent()
        assertEquals(1L, streams.previews.get())

        streams.feeds.release(100_000)
        assertEquals(Event.Update("1 2 3 4 5 6 7 8 9", 9 * 16000L), nextEvent())
        session.finish()
        assertEquals(Event.Final("1 2 3 4 5 6 7 8 9"), nextEvent())
    }

    @Test
    fun aPhoneThatNeverCatchesUpStillGivesTheWholeText() {
        streams.feeds.drainPermits()
        val session = session()
        for (i in 1..5) session.feed(second(i))
        session.finish()
        assertNoEvent()
        streams.feeds.release(100_000)
        assertEquals(Event.Final("1 2 3 4 5"), nextEvent())
        assertEquals(0L, streams.previews.get())
    }

    @Test
    fun slowPreviewsTakeAtMostAThirdOfTheTime() {
        streams.previewMs = 500L
        val session = session()
        session.feed(second(1))
        nextEvent()
        time.addAndGet(900L)
        session.feed(second(2))
        assertNoEvent()
        time.addAndGet(100L)
        session.feed(second(3))
        assertEquals(Event.Update("1 2 3", 48000L), nextEvent())
    }

    @Test
    fun aHotPhoneOnlyShowsTheTextAtTheEnd() {
        val session = session(tooHot = { true })
        session.feed(second(1))
        assertNoEvent()
        session.finish()
        assertEquals(Event.Final("1"), nextEvent())
        assertEquals(0L, streams.previews.get())
    }

    @Test
    fun audioShorterThanAStepIsNotLost() {
        val session = session()
        session.feed(FloatArray(100) { 7f })
        session.finish()
        assertEquals(Event.Final("7"), nextEvent())
        assertEquals(100, nextStream().heard.size)
    }

    @Test
    fun noAudioGivesEmptyText() {
        session().finish()
        assertEquals(Event.Final(""), nextEvent())
    }

    @Test
    fun liveUpdatesOffWaitsForTheEnd() {
        val session = session(live = false)
        session.feed(second(1))
        session.feed(second(2))
        assertNoEvent()
        assertTrue(streams.opened.isEmpty())
        session.finish()
        assertEquals(Event.Final("1 2"), nextEvent())
        assertEquals(Asr4AllMode.Whole, nextStream().mode)
    }

    @Test
    fun aFailedLiveStreamStillLeadsToTheWholeText() {
        streams.failsIn = Asr4AllMode.Live
        val session = session()
        session.feed(second(1))
        session.feed(second(2))
        assertNoEvent()
        session.finish()
        assertEquals(Event.Final("1 2"), nextEvent())
    }

    @Test
    fun aFailedLastPassReportsOneError() {
        streams.failsIn = Asr4AllMode.Whole
        val session = session(live = false)
        session.feed(second(1))
        session.finish()
        assertTrue(nextEvent() is Event.Error)
        assertNoEvent()
    }

    @Test
    fun nothingFollowsACancel() {
        streams.feeds.drainPermits()
        val session = session()
        session.feed(second(1))
        waitUntilFeedIsBlocked()
        val stream = nextStream()
        session.cancel()
        assertTrue(stream.isCancelled)
        session.feed(second(2))
        session.finish()
        streams.feeds.release(100_000)
        assertNoEvent()
    }

    @Test
    fun aNewSessionWaitsForTheCancelledOne() {
        streams.feeds.drainPermits()
        val first = session()
        first.feed(second(1))
        waitUntilFeedIsBlocked()
        nextStream()
        first.cancel()

        val second = session()
        second.feed(second(2))
        assertNull(streams.opened.poll(200, TimeUnit.MILLISECONDS))
        streams.feeds.release(100_000)
        second.finish()
        assertEquals(Event.Final("2"), finalAfterUpdates("2"))
    }

    @Test
    fun finishTwiceGivesOneResultAndLaterAudioIsIgnored() {
        val session = session()
        session.feed(second(1))
        session.finish()
        session.finish()
        session.feed(second(2))
        assertEquals(Event.Final("1"), finalAfterUpdates("1"))
        assertNoEvent()
    }
}
