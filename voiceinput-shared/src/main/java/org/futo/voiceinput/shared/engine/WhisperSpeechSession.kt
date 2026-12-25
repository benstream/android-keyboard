package org.futo.voiceinput.shared.engine

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import org.futo.voiceinput.shared.ggml.InferenceCancelledException
import org.futo.voiceinput.shared.ggml.InferencePass
import org.futo.voiceinput.shared.live.AudioWindowCutter
import org.futo.voiceinput.shared.live.CutDecision
import org.futo.voiceinput.shared.live.LiveAudioBuffer
import org.futo.voiceinput.shared.live.LiveTextJoiner
import org.futo.voiceinput.shared.live.LiveTextState
import org.futo.voiceinput.shared.whisper.isBlankResult

fun interface WhisperPassRunner {
    suspend fun run(samples: FloatArray, live: Boolean, pass: InferencePass): String
}

/**
 * One coroutine runs every pass in turn: live passes while audio arrives, then the full pass. So two
 * passes never run together, the full one starts only after a cancelled live one has really ended,
 * and a slow pass is followed by one over the newest audio instead of a queue.
 */
class WhisperSpeechSession(
    scope: CoroutineScope,
    private val runner: WhisperPassRunner,
    private val listener: SpeechListener,
    private val liveUpdates: Boolean,
    private val isTooHot: () -> Boolean = { false }
) : SpeechSession {
    private val audio = LiveAudioBuffer()
    private val cutter = AudioWindowCutter()
    private val joiner = LiveTextJoiner()
    private val wake = Channel<Unit>(Channel.CONFLATED)

    private val lock = Any()
    private var finishing = false
    private var ended = false
    private var runningPass: InferencePass? = null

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
                // Live text is only a preview. The full pass below still runs and reports errors.
            }
        }

        while (!isStopping()) wake.receive()

        val result = try {
            Result.success(runFullPass())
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
        var windowStart = 0L
        var lastPassEnd: Long? = null
        var text = LiveTextState()

        while (!isStopping()) {
            val end = audio.size
            val frames = audio.framesFrom(minOf(windowStart, end - BACKGROUND_SAMPLES))
            val decision = cutter.decide(frames, windowStart, end)
            if (decision is CutDecision.SkipSilence) {
                windowStart = decision.newStart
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

            val passText = runPass(windowStart, passEnd, live = true) ?: return
            val newText = if (decision is CutDecision.Cut) {
                windowStart = passEnd
                lastPassEnd = null
                joiner.onLock(text, passText, passEnd)
            } else {
                lastPassEnd = passEnd
                joiner.onPass(text, passText, passEnd)
            }
            if (newText != text && newText.shownText.isNotEmpty()) publish(newText)
            text = newText
        }
    }

    private fun publish(text: LiveTextState) = synchronized(lock) {
        if (!finishing && !ended) listener.onUpdate(text.shownText, text.coveredSample)
    }

    private suspend fun runFullPass(): String {
        if (audio.framesFrom(0L).none { it.rms >= SILENT_RMS }) return ""
        return runPass(0L, audio.size, live = false).orEmpty()
    }

    /** Returns null if a live pass was cancelled, or the session ended before the pass could start. */
    private suspend fun runPass(start: Long, end: Long, live: Boolean): String? {
        val pass = InferencePass()
        synchronized(lock) {
            if (ended || (live && finishing)) return null
            runningPass = pass
        }
        try {
            // Whisper returns nothing for a second of audio or less, so short audio gets silence added.
            val samples = audio.copy(start, end).let { it.copyOf(maxOf(it.size, MIN_WINDOW_SAMPLES)) }
            val text = runner.run(samples, live, pass).trim()
            return if (isBlankResult(text)) "" else text
        } catch (e: InferenceCancelledException) {
            if (live) return null
            throw e
        } finally {
            synchronized(lock) { runningPass = null }
        }
    }

    private companion object {
        const val MIN_WINDOW_SAMPLES = 24000
        const val MIN_NEW_SAMPLES = 12000
        const val BACKGROUND_SAMPLES = 16000 * 30
        const val SILENT_RMS = 0.003f
    }
}
