package org.futo.voiceinput.shared.live

import org.futo.voiceinput.shared.engine.SpeechConfig
import org.futo.voiceinput.shared.engine.SpeechEngine
import org.futo.voiceinput.shared.engine.SpeechListener
import org.futo.voiceinput.shared.engine.SpeechSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveDictationTest {
    private class FakeMain : MainThread {
        private class Task(val time: Long, val block: () -> Unit) { var stopped = false }

        private val tasks = mutableListOf<Task>()
        private var now = 0L

        override fun post(block: () -> Unit) { tasks.add(Task(now, block)) }

        override fun postDelayed(delayMs: Long, block: () -> Unit): () -> Unit {
            val task = Task(now + delayMs, block).also { tasks.add(it) }
            return { task.stopped = true }
        }

        fun run(ms: Long = 0L) {
            val end = now + ms
            while (true) {
                val next = tasks.filter { it.time <= end }.minByOrNull { it.time } ?: break
                tasks.remove(next)
                now = maxOf(now, next.time)
                if (!next.stopped) next.block()
            }
            now = end
        }
    }

    private class FakeSession(val listener: SpeechListener) : SpeechSession {
        var samples = 0L
        var finished = false
        var cancelled = false
        override fun feed(samples: FloatArray) { this.samples += samples.size }
        override fun finish() { finished = true }
        override fun cancel() { cancelled = true }
    }

    private class FakeEngine : SpeechEngine {
        val sessions = mutableListOf<FakeSession>()
        override suspend fun prepare() {}
        override fun open(config: SpeechConfig, listener: SpeechListener) = FakeSession(listener).also { sessions.add(it) }
        override suspend fun close() {}
    }

    private class FakeBox : DictationBox {
        var text = ""
        var cursor = 0
        var opened = 0
        var same = true
        var isOpen = false
        private var start = 0
        private var length = 0

        fun type(new: String) {
            text = text.substring(0, cursor) + new + text.substring(cursor)
            cursor += new.length
        }

        fun clear() {
            text = ""
            cursor = 0
        }

        override fun open(): Boolean {
            assertFalse(isOpen)
            isOpen = true
            same = true
            opened++
            start = cursor
            length = 0
            return true
        }

        override fun show(text: String): String {
            assertTrue(isOpen)
            this.text = this.text.substring(0, start) + text + this.text.substring(start + length)
            length = text.length
            cursor = start + length
            return text
        }

        override fun commit(text: String) {
            show(text)
            isOpen = false
        }

        override fun keepShown() {
            assertTrue(isOpen)
            isOpen = false
        }

        override fun flushReports() {}
        override fun isSameBox() = same
        override fun isEmpty() = text.isEmpty()
        override fun textBeforeCursor(length: Int) = text.substring(0, cursor).takeLast(length)
        override fun selection() = cursor to cursor
    }

    private val main = FakeMain()
    private val engine = FakeEngine()
    private val box = FakeBox()
    private val phases = mutableListOf<DictationPhase>()
    private val dictation = LiveDictation(box, main) { phases.add(it) }
    private val config = SpeechConfig(emptySet(), emptyList(), suppressSymbols = true, liveUpdates = true)

    private val session get() = engine.sessions.last()

    private fun start() = dictation.start(engine, config)
    private fun speak(samples: Int) = dictation.feed(FloatArray(samples))

    private fun quiet(tenths: Int) = speak(tenths * 1600)
    private fun talk(tenths: Int) = dictation.feed(FloatArray(tenths * 1600) { 0.1f })

    private fun update(text: String, covered: Long, from: FakeSession = session) {
        from.listener.onUpdate(text, covered)
        main.run()
    }

    private fun lastPass(text: String, from: FakeSession = session) {
        from.listener.onFinal(text)
        main.run()
    }

    private fun tap(position: Int) {
        box.cursor = position
        dictation.onSelectionChanged(position, position)
    }

    private fun key(text: String) {
        val taken = dictation.beforeKey(isEnter = false) { box.type(text) }
        if (!taken) box.type(text)
    }

    private fun enter(onEnter: () -> Unit) {
        if (!dictation.beforeKey(isEnter = true, onEnter)) onEnter()
    }

    @Test
    fun wordsAppearWhileSpeakingAndTheLastPassReplacesThem() {
        start()
        speak(1000)
        update("alpha", 1000)
        assertEquals("alpha", box.text)
        update("alpha bravo", 1000)
        assertEquals("alpha bravo", box.text)

        dictation.finish()
        assertTrue(session.finished)
        lastPass("Alpha bravo.")
        assertEquals("Alpha bravo.", box.text)
        assertFalse(box.isOpen)
        assertEquals(listOf(DictationPhase.Finishing, DictationPhase.Ended), phases)
    }

    @Test
    fun theBoxIsLeftAloneUntilThereAreWords() {
        start()
        speak(1000)
        key("hi")
        assertEquals(0, box.opened)
        assertEquals(1, engine.sessions.size)
    }

    @Test
    fun audioFromBeforeTheEngineIsReadyIsKept() {
        speak(1000)
        speak(500)
        start()
        assertEquals(1500L, session.samples)
    }

    @Test
    fun stoppingBeforeTheEngineIsReadyStillGivesTheWords() {
        speak(1000)
        dictation.finish()
        start()
        assertEquals(1000L, session.samples)
        assertTrue(session.finished)
        lastPass("alpha")
        assertEquals("alpha", box.text)
    }

    @Test
    fun typingKeepsTheWordsAndGoesOnAtTheFirstAudioTheyDoNotCover() {
        start()
        speak(1000)
        speak(1000)
        update("alpha", 1500)
        val first = session
        key("x")
        assertEquals("alphax", box.text)
        assertTrue(first.cancelled)
        assertEquals(500L, session.samples)

        speak(1000)
        update("bravo", 1500)
        main.run(999)
        assertEquals("alphax", box.text)
        main.run(1)
        assertEquals("alphaxbravo", box.text)
    }

    @Test
    fun wordsCutInTwoByAKeyAreThereOnce() {
        start()
        quiet(5)
        talk(20)
        update("So I'm gonna", 20 * 1600L)
        key("D")
        talk(20)
        update("I'm gonna bake", 20 * 1600L)
        main.run(1000)
        assertEquals("So I'm gonnaDbake", box.text)
        update("Gonna bake a cake", 20 * 1600L)
        assertEquals("So I'm gonnaDbake a cake", box.text)
        dictation.finish()
        lastPass("I'm gonna bake a cake.")
        assertEquals("So I'm gonnaDbake a cake.", box.text)
    }

    @Test
    fun newWordsAfterAKeyAreAllKept() {
        start()
        quiet(5)
        talk(20)
        update("So I'm gonna", 20 * 1600L)
        key("D")
        talk(20)
        update("bake a cake, so I'm gonna", 20 * 1600L)
        main.run(1000)
        assertEquals("So I'm gonnaDbake a cake, so I'm gonna", box.text)
    }

    @Test
    fun aWordSaidAgainAfterAPauseStays() {
        start()
        quiet(5)
        talk(20)
        quiet(10)
        update("Okay", 30 * 1600L)
        key(",")
        talk(20)
        update("Okay sure", 25 * 1600L)
        main.run(1000)
        assertEquals("Okay,Okay sure", box.text)
    }

    @Test
    fun aWordSaidAgainInTheNextMessageStays() {
        start()
        quiet(5)
        talk(20)
        update("Okay", 20 * 1600L)
        box.clear()
        talk(20)
        update("Okay sure", 40 * 1600L)
        update("Okay sure", 20 * 1600L)
        assertEquals("Okay sure", box.text)
    }

    @Test
    fun everyKeyRestartsTheTypingPause() {
        start()
        speak(1000)
        key("a")
        main.run(800)
        key("b")
        update("alpha", 1000)
        main.run(800)
        assertEquals("ab", box.text)
        main.run(200)
        assertEquals("abalpha", box.text)
    }

    @Test
    fun tapElsewhereKeepsTheWordsAndNewOnesGoThere() {
        box.type("one two")
        start()
        speak(1000)
        update("alpha", 800)
        tap(3)
        assertEquals("one twoalpha", box.text)
        assertEquals(200L, session.samples)
        update("bravo", 200)
        assertEquals("onebravo twoalpha", box.text)
    }

    @Test
    fun lateResultsOfAnEarlierSessionAreDropped() {
        box.type("one two")
        start()
        speak(1000)
        update("alpha", 1000)
        val first = session
        tap(3)
        update("alpha bravo", 1000, from = first)
        lastPass("alpha bravo", from = first)
        assertEquals("one twoalpha", box.text)
        assertEquals(2, engine.sessions.size)
    }

    @Test
    fun aMessageSentWhileListeningNeverComesBack() {
        start()
        speak(1000)
        update("alpha", 1000)
        update("alpha bravo", 1000)
        box.clear()
        speak(1000)
        update("alpha bravo charlie", 2000)
        assertEquals("", box.text)
        assertEquals(1000L, session.samples)
        update("charlie", 1000)
        assertEquals("charlie", box.text)
    }

    @Test
    fun aMessageSentWhileFinishingNeverComesBack() {
        start()
        speak(1000)
        update("alpha", 800)
        dictation.finish()
        box.clear()
        lastPass("Alpha bravo.")
        assertEquals("", box.text)
        assertEquals(DictationPhase.Ended, dictation.phase)
    }

    @Test
    fun tapWhileFinishingPutsTheMissingWordsAtTheNewPlace() {
        box.type("one two")
        start()
        speak(1000)
        update("alpha", 800)
        dictation.finish()
        tap(3)
        assertEquals(200L, session.samples)
        assertTrue(session.finished)
        lastPass("bravo")
        assertEquals("onebravo twoalpha", box.text)
        assertEquals(DictationPhase.Ended, dictation.phase)
    }

    @Test
    fun enterWaitsForTheLastWords() {
        start()
        speak(1000)
        update("alpha", 800)
        var sent: String? = null
        enter { sent = box.text }
        assertNull(sent)
        lastPass("Alpha bravo.")
        assertEquals("Alpha bravo.", sent)
    }

    @Test
    fun enterDoesNotWaitForever() {
        start()
        speak(1000)
        update("alpha", 800)
        var sent: String? = null
        enter { sent = box.text }
        main.run(1499)
        assertNull(sent)
        main.run(1)
        assertEquals("alpha", sent)
        lastPass("Alpha bravo.")
        assertEquals("alpha", box.text)
    }

    @Test
    fun keysTypedWhileFinishingComeAfterTheLastWordsInOrder() {
        start()
        speak(1000)
        update("alpha", 800)
        dictation.finish()
        key("x")
        key("y")
        assertEquals("alpha", box.text)
        lastPass("Alpha bravo.")
        assertEquals("Alpha bravo.xy", box.text)
    }

    @Test
    fun anEmptyLastPassNeverRemovesWords() {
        start()
        speak(1000)
        update("alpha", 1000)
        dictation.finish()
        lastPass("")
        assertEquals("alpha", box.text)
        assertFalse(box.isOpen)
    }

    @Test
    fun anEmptyLastPassKeepsWordsHeldBackByTyping() {
        start()
        speak(1000)
        key("x")
        update("alpha", 1000)
        dictation.finish()
        lastPass("")
        assertEquals("xalpha", box.text)
    }

    @Test
    fun aFailedLastPassKeepsTheWords() {
        start()
        speak(1000)
        update("alpha", 1000)
        dictation.finish()
        session.listener.onError(IllegalStateException())
        main.run()
        assertEquals("alpha", box.text)
        assertEquals(DictationPhase.Ended, dictation.phase)
    }

    @Test
    fun nothingIsWrittenAfterStoppingAtOnce() {
        start()
        speak(1000)
        update("alpha", 1000)
        dictation.stopNow()
        assertTrue(session.cancelled)
        lastPass("Alpha bravo.")
        speak(1000)
        main.run(5000)
        assertEquals("alpha", box.text)
        assertFalse(box.isOpen)
        assertEquals(1000L, session.samples)
    }

    @Test
    fun aReplacedBoxKeepsListening() {
        start()
        speak(1000)
        update("alpha", 1000)
        box.same = false
        dictation.onBoxReplaced()
        assertFalse(box.isOpen)
        assertEquals(2, engine.sessions.size)
        box.same = true
        speak(1000)
        update("bravo", 1000)
        assertEquals("alphabravo", box.text)
    }

    @Test
    fun aBoxRestartedWhileFinishingStillGetsTheLastWords() {
        start()
        speak(1000)
        update("alpha", 800)
        dictation.finish()
        box.same = false
        dictation.onBoxReplaced()
        assertEquals(200L, session.samples)
        assertTrue(session.finished)
        lastPass("bravo")
        assertEquals("alphabravo", box.text)
        assertEquals(DictationPhase.Ended, dictation.phase)
    }

    @Test
    fun lastWordsNeverGoIntoAnotherField() {
        start()
        speak(1000)
        update("alpha", 800)
        dictation.finish()
        box.same = false
        box.text = "other field"
        box.cursor = 11
        dictation.onBoxReplaced()
        lastPass("Alpha bravo.")
        lastPass("bravo")
        assertEquals("other field", box.text)
        assertEquals(DictationPhase.Ended, dictation.phase)
    }

    @Test
    fun wordsNotShownYetNeverGoIntoAnotherField() {
        start()
        speak(1000)
        dictation.finish()
        box.text = "other field"
        box.cursor = 11
        dictation.onBoxReplaced()
        lastPass("alpha")
        assertEquals("other field", box.text)
        assertEquals(DictationPhase.Ended, dictation.phase)
    }

    @Test
    fun aRestartBeforeAnyWordsAreShownKeepsThem() {
        box.type("Hi ")
        start()
        speak(1000)
        dictation.finish()
        dictation.onBoxReplaced()
        lastPass("alpha")
        assertEquals("Hi alpha", box.text)
    }

    @Test
    fun wordsNotShownYetAreDroppedWhenTheMessageIsSent() {
        box.type("Hi ")
        start()
        speak(1000)
        dictation.finish()
        box.clear()
        lastPass("alpha")
        assertEquals("", box.text)
        assertEquals(DictationPhase.Ended, dictation.phase)
    }

    @Test
    fun aRestartNoticedOnlyWithTheLastPassStillGetsTheLastWords() {
        start()
        speak(1000)
        update("alpha", 800)
        dictation.finish()
        box.same = false
        lastPass("Alpha bravo.")
        assertEquals("alpha", box.text)
        lastPass("bravo")
        assertEquals("alphabravo", box.text)
    }

    @Test
    fun aGestureWhileFinishingDoesNotWait() {
        start()
        speak(1000)
        update("alpha", 1000)
        dictation.finish()
        dictation.beforeGesture()
        assertEquals(DictationPhase.Ended, dictation.phase)
        assertEquals("alpha", box.text)
    }
}
