package org.futo.voiceinput.shared.engine

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.futo.voiceinput.shared.ggml.InferenceCancelledException
import org.futo.voiceinput.shared.ggml.InferencePass
import org.futo.voiceinput.shared.live.AudioWindowCutter
import org.futo.voiceinput.shared.live.CutDecision
import org.futo.voiceinput.shared.live.HeardWords
import org.futo.voiceinput.shared.live.LiveAudioBuffer
import org.futo.voiceinput.shared.live.LiveTextJoiner
import org.futo.voiceinput.shared.live.LiveTextState
import org.futo.voiceinput.shared.live.losesWords
import org.futo.voiceinput.shared.whisper.isBlankResult

enum class PassKind {
    /** Shown while listening and soon replaced. */
    Preview,

    /** While listening, over a window that is not recognised again unless the whole recording is. */
    Lock,

    /** After listening. */
    Last
}

fun interface WhisperPassRunner {
    suspend fun run(samples: FloatArray, kind: PassKind, pass: InferencePass): String
}

/**
 * One coroutine runs every pass in turn: live passes while audio arrives, then the last pass. So two
 * passes never run together, the last one starts only after a cancelled live one has really ended,
 * and a slow pass is followed by one over the newest audio instead of a queue.
 *
 * The last pass goes over the whole recording if that is quick, because it is more accurate with
 * small models. Otherwise it only goes over the audio after the last locked window, because its time
 * grows with the length of the recording. It also does that after a long pause, because Whisper can
 * invent words in silence.
 *
 * Whisper can also return a short invented phrase for a whole sentence. A result that loses most of
 * the words shown is not trusted: a preview is skipped, and before a window is locked the same audio is
 * recognised once more. If that loses them too, the words shown are kept.
 */
class WhisperSpeechSession(
    scope: CoroutineScope,
    private val runner: WhisperPassRunner,
    private val listener: SpeechListener,
    private val liveUpdates: Boolean,
    private val isTooHot: () -> Boolean = { false },
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
    private val wholePassLimitMs: Long = 2000L
) : SpeechSession {
    private val audio = LiveAudioBuffer()
    private val cutter = AudioWindowCutter()
    private val joiner = LiveTextJoiner()
    private val wake = Channel<Unit>(Channel.CONFLATED)

    private val lock = Any()
    private var finishing = false
    private var ended = false
    private var runningPass: InferencePass? = null

    // Only used by the coroutine.
    private var text = LiveTextState()
    private var windowStart = 0L
    private var lockedSamples = 0L
    private var lockPassMs = 0L
    private var hadLongPause = false

    private val job: Job = scope.launch { recognise() }

    override fun feed(samples: FloatArray) {
        if (isStopping()) return
        audio.append(samples)
        wake.trySend(Unit)
    }

    override fun finish() {
        synchronized(lock) {
            if (finishing || ended) return
            finishing = true
            runningPass?.cancel()
        }
        wake.trySend(Unit)
    }

    override fun cancel() {
        synchronized(lock) {
            ended = true
            runningPass?.cancel()
        }
        job.cancel()
    }

    private fun isStopping() = synchronized(lock) { finishing || ended }

    private suspend fun recognise() {
        if (liveUpdates) {
            try {
                runLivePasses()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The last pass still runs and reports errors.
            }
        }

        while (!isStopping()) wake.receive()

        val result = try {
            Result.success(runLastPass())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Result.failure(e)
        }
        synchronized(lock) {
            if (!ended) {
                ended = true
                result.fold(listener::onFinal, listener::onError)
            }
        }
    }

    private suspend fun runLivePasses() {
        var lastPassEnd: Long? = null

        while (!isStopping()) {
            val end = audio.size
            val frames = audio.framesFrom(minOf(windowStart, end - BACKGROUND_SAMPLES))
            val decision = cutter.decide(frames, windowStart, end)
            if (decision is CutDecision.SkipSilence) {
                windowStart = decision.newStart
                if (lockedSamples > 0L) hadLongPause = true
                lastPassEnd = null
                continue
            }

            val hasEnoughNewAudio = end - windowStart >= MIN_WINDOW_SAMPLES &&
                    (lastPassEnd == null || end - lastPassEnd >= MIN_NEW_SAMPLES)
            val passEnd = when {
                decision is CutDecision.Cut -> decision.cutSample
                hasEnoughNewAudio -> end
                else -> null
            }
            if (passEnd == null || isTooHot()) {
                wake.receive()
                continue
            }

            val kind = if (decision is CutDecision.Cut) PassKind.Lock else PassKind.Preview
            val passStart = now()
            val passText = runPass(windowStart, passEnd, kind) ?: return
            val newText = if (kind == PassKind.Lock) {
                lockPassMs += now() - passStart
                val checkedText = if (losesShownWords(passText, passEnd)) {
                    runPass(windowStart, passEnd, kind, isSecondTry = true) ?: return
                } else {
                    passText
                }
                val keepShown = text.windowWords.isNotEmpty() &&
                        (checkedText.isEmpty() || losesShownWords(checkedText, passEnd))
                val newStart = if (keepShown) text.coveredSample else passEnd
                lockedSamples += newStart - windowStart
                windowStart = newStart
                lastPassEnd = null
                if (keepShown) joiner.lockShown(text) else joiner.onLock(text, checkedText, passEnd)
            } else {
                lastPassEnd = passEnd
                if (losesShownWords(passText, passEnd)) text else joiner.onPass(text, passText, passEnd)
            }
            if (newText != text && newText.shownText.isNotEmpty()) publish(newText)
            text = newText
        }
    }

    private fun publish(text: LiveTextState) = synchronized(lock) {
        if (!finishing && !ended) listener.onUpdate(text.shownText, text.coveredSample)
    }

    private suspend fun runLastPass(): String {
        if (lockedSamples > 0L && !hadLongPause && isWholePassQuick()) {
            val whole = runPass(0L, audio.size, PassKind.Last, wholePassLimitMs)
            if (!whole.isNullOrEmpty() && !losesWords(heard(text.shownText, 0L, text.coveredSample), heard(whole, 0L, audio.size))) {
                return whole
            }
        }

        val isSilent = if (lockedSamples > 0L) {
            !cutter.hasSpeech(audio.framesFrom(minOf(windowStart, audio.size - BACKGROUND_SAMPLES)), windowStart)
        } else {
            audio.framesFrom(windowStart).none { it.rms >= SILENT_RMS }
        }
        var tail = if (isSilent) null else runPass(windowStart, audio.size, PassKind.Last)
        if (tail != null && losesShownWords(tail, audio.size)) {
            tail = runPass(windowStart, audio.size, PassKind.Last, isSecondTry = true)
        }
        if (tail.isNullOrEmpty() || losesShownWords(tail, audio.size)) return text.shownText
        return joiner.finish(text, tail)
    }

    /** [passText] is the result for the window up to [passEnd]. */
    private fun losesShownWords(passText: String, passEnd: Long): Boolean = text.windowWords.isNotEmpty() && losesWords(
        shown = heard(text.windowWords.joinToString(" "), windowStart, text.coveredSample),
        new = heard(passText, windowStart, passEnd)
    )

    private fun heard(words: String, start: Long, end: Long): HeardWords {
        val frames = audio.framesFrom(minOf(start, end - BACKGROUND_SAMPLES))
        return HeardWords(words, cutter.speechSamples(frames, start, end) / SAMPLES_PER_SECOND)
    }

    private fun isWholePassQuick(): Boolean {
        val estimatedMs = lockPassMs.toDouble() / lockedSamples * audio.size * WHOLE_PASS_FACTOR
        return estimatedMs <= QUICK_PASS_MS && !isTooHot()
    }

    /**
     * Returns null if a live pass was cancelled, the pass took longer than [limitMs], or the session
     * ended before the pass could start. A second try decodes as a preview does, because the same
     * decoding would give the same result again.
     */
    private suspend fun runPass(
        start: Long, end: Long, kind: PassKind, limitMs: Long? = null, isSecondTry: Boolean = false
    ): String? = coroutineScope {
        val pass = InferencePass()
        synchronized(lock) {
            if (ended || (kind != PassKind.Last && finishing)) return@coroutineScope null
            runningPass = pass
        }
        val limit = limitMs?.let {
            launch {
                delay(it)
                pass.cancel()
            }
        }
        try {
            // Whisper returns nothing for a second of audio or less, so short audio gets silence added.
            val samples = audio.copy(start, end).let { it.copyOf(maxOf(it.size, MIN_WINDOW_SAMPLES)) }
            val text = runner.run(samples, if (isSecondTry) PassKind.Preview else kind, pass).trim()
            if (isBlankResult(text)) "" else text
        } catch (e: InferenceCancelledException) {
            if (kind == PassKind.Last && limitMs == null) throw e
            null
        } finally {
            limit?.cancel()
            synchronized(lock) { runningPass = null }
        }
    }

    private companion object {
        const val SAMPLES_PER_SECOND = 16000.0
        const val MIN_WINDOW_SAMPLES = 24000
        const val MIN_NEW_SAMPLES = 12000
        const val BACKGROUND_SAMPLES = 16000 * 30
        const val SILENT_RMS = 0.003f
        const val QUICK_PASS_MS = 1500.0

        /** Measured: a pass over a minute takes about 1.6 times as long as passes over its pieces. */
        const val WHOLE_PASS_FACTOR = 1.7
    }
}
