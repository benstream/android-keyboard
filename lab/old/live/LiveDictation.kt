package org.futo.voiceinput.shared.live

import org.futo.voiceinput.shared.engine.SpeechConfig
import org.futo.voiceinput.shared.engine.SpeechEngine
import org.futo.voiceinput.shared.engine.SpeechListener
import org.futo.voiceinput.shared.engine.SpeechSession

/** The text box that is dictated into. Only used on the main thread. */
interface DictationBox {
    /** Starts writing at the cursor. Returns false if nothing can be written now. */
    fun open(): Boolean

    /** Replaces the words written since [open], and returns them exactly as written. */
    fun show(text: String): String

    /** Like [show], but these are the last words. Ends what [open] started. */
    fun commit(text: String)

    /** Leaves the words as they are and the cursor where it is. Ends what [open] started. */
    fun keepShown()

    /** Passes on cursor reports that are still waiting. */
    fun flushReports()

    /** False if the app has replaced the box since [open]. */
    fun isSameBox(): Boolean

    fun isEmpty(): Boolean
    fun textBeforeCursor(length: Int): CharSequence?
    fun selection(): Pair<Int, Int>?
}

interface MainThread {
    fun post(block: () -> Unit)

    /** Returns a function that stops [block] from running. */
    fun postDelayed(delayMs: Long, block: () -> Unit): () -> Unit
}

enum class DictationPhase {
    Listening,
    Finishing,
    Ended
}

/**
 * One dictation, from tapping the microphone until the last words are in the text box. Everything
 * except [feed] must be called on the main thread.
 *
 * The box is only open while words of this session are in it. When someone else changes the text or
 * the cursor, the words stay where they are and a new session starts at the first audio they don't
 * cover, so no word is lost or written twice.
 */
class LiveDictation(
    private val box: DictationBox,
    private val main: MainThread,
    private val onPhase: (DictationPhase) -> Unit
) {
    private class Update(val text: String, val coveredSample: Long)

    private val tracker = SelectionTracker()

    private val lock = Any()
    private val audio = DictationAudio()
    private var session: SpeechSession? = null

    private var engine: SpeechEngine? = null
    private var config: SpeechConfig? = null
    private var sessionId = 0
    private var sessionStart = 0L

    var phase = DictationPhase.Listening
        private set

    private var boxIsOpen = false
    private var shownSample = 0L
    private var shownText = ""
    private var latest: Update? = null
    private var textAtStop: String? = null

    /** Words this session may hear again, because it starts inside the last one. */
    private var repeatableWords = emptyList<String>()

    private var stopTypingTimer: (() -> Unit)? = null
    private var stopWaitingTimer: (() -> Unit)? = null
    private val waitingKeys = mutableListOf<() -> Unit>()

    /** Called on the recording thread. Audio is kept until [start] is called. */
    fun feed(samples: FloatArray) {
        synchronized(lock) {
            if (phase != DictationPhase.Listening) return
            audio.append(samples)
            session?.feed(samples)
        }
    }

    /** Call when the engine is ready. */
    fun start(engine: SpeechEngine, config: SpeechConfig) {
        if (phase == DictationPhase.Ended) return
        this.engine = engine
        this.config = config
        openSession(sessionStart)
    }

    /** Stops listening. The last words are written when they are ready. */
    fun finish() {
        if (phase != DictationPhase.Listening) return
        stopTypingTimer?.invoke()
        stopTypingTimer = null
        textAtStop = readText()
        changePhase(DictationPhase.Finishing)
        synchronized(lock) { session?.finish() }
    }

    /** Ends at once and leaves the words shown so far. */
    fun stopNow() {
        if (phase == DictationPhase.Ended) return
        waitingKeys.clear()
        closeBox()
        end()
    }

    /**
     * Call before a key goes to the keyboard. If this returns true, don't pass it on: [deliver] is
     * called when the last words are in the box, or after [MAX_KEY_WAIT_MS].
     */
    fun beforeKey(isEnter: Boolean, deliver: () -> Unit): Boolean {
        if (phase == DictationPhase.Listening && !isEnter) {
            beforeTyping()
            return false
        }
        if (phase == DictationPhase.Ended) return false

        waitingKeys.add(deliver)
        finish()
        if (stopWaitingTimer == null && phase == DictationPhase.Finishing) {
            stopWaitingTimer = main.postDelayed(MAX_KEY_WAIT_MS) { giveUp() }
        }
        return true
    }

    /** Call before a swipe or cursor gesture on the keyboard, which can't wait. */
    fun beforeGesture() {
        when (phase) {
            DictationPhase.Listening -> beforeTyping()
            DictationPhase.Finishing -> giveUp()
            DictationPhase.Ended -> {}
        }
    }

    fun onSelectionChanged(selStart: Int, selEnd: Int) {
        if (!boxIsOpen) return
        if (tracker.onReport(selStart, selEnd, box::textBeforeCursor) is CursorCheck.Moved) onMoved()
    }

    /** The app replaced the box, but the keyboard stays open. */
    fun onBoxReplaced() {
        if (boxIsOpen) {
            onMoved()
        } else if (phase == DictationPhase.Finishing && (textAtStop == null || textAtStop != readText())) {
            end()
        }
    }

    private fun beforeTyping() {
        if (boxIsOpen) {
            val repeatable = if (isInSpeech(shownSample)) splitWords(shownText).takeLast(MAX_REPEATED_WORDS) else emptyList()
            startAgainAfterShownWords()
            repeatableWords = repeatable
        }
        stopTypingTimer?.invoke()
        stopTypingTimer = main.postDelayed(TYPING_PAUSE_MS) {
            stopTypingTimer = null
            showLatest()
        }
    }

    private fun handleUpdate(text: String, coveredSample: Long) {
        val newText = dropRepeatedWords(text, repeatableWords)
        if (newText.isEmpty()) return
        latest = Update(newText, coveredSample)
        showLatest()
    }

    private fun showLatest() {
        if (stopTypingTimer != null || latest == null) return
        box.flushReports()
        if (boxIsOpen && hasMoved()) return onMoved()
        val update = latest ?: return
        if (!openBox()) return

        latest = null
        shownSample = update.coveredSample
        shownText = box.show(update.text)
        tracker.onShown(shownText, update.coveredSample)
        synchronized(lock) { audio.dropBefore(update.coveredSample - KEPT_SAMPLES) }
    }

    private fun handleFinal(id: Int, text: String) {
        box.flushReports()
        if (id != sessionId || phase != DictationPhase.Finishing) return
        if (boxIsOpen && hasMoved()) return onMoved()
        writeLastWords(dropRepeatedWords(text, repeatableWords))
        end()
    }

    /** Stops waiting for the last pass and keeps the newest words there are. */
    private fun giveUp() {
        if (phase == DictationPhase.Ended) return
        if (boxIsOpen && hasMoved()) closeBox() else writeLastWords("")
        end()
    }

    private fun writeLastWords(text: String) {
        val words = text.ifBlank { latest?.text.orEmpty() }
        if (words.isBlank()) return closeBox()
        val wasSent = !boxIsOpen && !textAtStop.isNullOrEmpty() && box.isEmpty()
        if (wasSent) return
        if (!openBox()) return
        boxIsOpen = false
        box.commit(words)
    }

    private fun onMoved() {
        // After a stop, an empty box means the message was sent, and its last words don't belong in
        // the next one. A replaced box can be another field, unless the words shown are still there.
        val isOtherBox = !box.isSameBox() && !tracker.isAfterShownText(box::textBeforeCursor)
        if (phase == DictationPhase.Finishing && (box.isEmpty() || isOtherBox)) {
            closeBox()
            end()
        } else {
            startAgainAfterShownWords()
        }
    }

    private fun startAgainAfterShownWords() {
        closeBox()
        latest = null
        textAtStop = readText()
        openSession(shownSample)
    }

    private fun isInSpeech(sample: Long): Boolean {
        val buffer = LiveAudioBuffer()
        val start = synchronized(lock) {
            audio.from(audio.start).forEach(buffer::append)
            audio.start
        }
        return AudioWindowCutter().isInSpeech(buffer.framesFrom(0L), sample - start)
    }

    private fun readText(): String? = box.textBeforeCursor(STOP_TEXT_LENGTH)?.toString()

    private fun hasMoved(): Boolean =
        !box.isSameBox() || tracker.beforeUpdate(box::textBeforeCursor, box::selection) is CursorCheck.Moved

    private fun openBox(): Boolean {
        if (boxIsOpen) return true
        if (!box.open()) return false
        boxIsOpen = true
        val (selStart, selEnd) = box.selection() ?: (-1 to -1)
        tracker.startSpan(selStart, selEnd, sessionStart, box.textBeforeCursor(SelectionTracker.CONTEXT_LENGTH))
        return true
    }

    private fun closeBox() {
        if (!boxIsOpen) return
        boxIsOpen = false
        box.keepShown()
    }

    private fun openSession(from: Long) {
        val engine = engine ?: return
        val config = config ?: return
        val id = ++sessionId
        synchronized(lock) {
            session?.cancel()
            audio.dropBefore(from)
            val start = maxOf(from, audio.start)
            sessionStart = start
            shownSample = start
            repeatableWords = emptyList()
            session = engine.open(config, listener(id, start)).also { new ->
                audio.from(start).forEach(new::feed)
                if (phase == DictationPhase.Finishing) new.finish()
            }
        }
    }

    private fun listener(id: Int, start: Long) = object : SpeechListener {
        override fun onUpdate(text: String, coveredSamples: Long) = onMain { handleUpdate(text, start + coveredSamples) }
        override fun onFinal(text: String) = onMain { handleFinal(id, text) }
        override fun onError(error: Throwable) = onMain { giveUp() }

        private fun onMain(block: () -> Unit) = main.post { if (id == sessionId) block() }
    }

    private fun end() {
        sessionId++
        stopTypingTimer?.invoke()
        stopWaitingTimer?.invoke()
        latest = null
        synchronized(lock) {
            session?.cancel()
            session = null
        }
        val keys = waitingKeys.toList()
        waitingKeys.clear()
        changePhase(DictationPhase.Ended)
        keys.forEach { it() }
    }

    private fun changePhase(new: DictationPhase) {
        synchronized(lock) { phase = new }
        onPhase(new)
    }

    companion object {
        const val TYPING_PAUSE_MS = 1000L
        const val MAX_KEY_WAIT_MS = 1500L
        private const val STOP_TEXT_LENGTH = 64

        /** Short words that run together, such as "I'm gonna", can both be heard again. */
        private const val MAX_REPEATED_WORDS = 2

        /** Longer than a window of audio, because a new pass can cover less than the one before it. */
        private const val KEPT_SAMPLES = 16000L * 30
    }
}
