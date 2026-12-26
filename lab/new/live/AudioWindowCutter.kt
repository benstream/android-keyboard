package org.futo.voiceinput.shared.live

data class AudioFrame(
    val startSample: Long,
    val endSample: Long,
    val rms: Float
)

enum class CutReason {
    Pause,
    Quietest
}

sealed class CutDecision {
    /** Lock the text of everything before [cutSample] and start the next window there. */
    data class Cut(val cutSample: Long, val reason: CutReason) : CutDecision()

    /** Nothing was said in this window, so move its start without recognising it. */
    data class SkipSilence(val newStart: Long) : CutDecision()

    object NoCut : CutDecision()
}

/**
 * Decides where a window of audio can end. Call again with the new start until it returns
 * [CutDecision.NoCut]. The window left over is then shorter than 25 seconds, however far behind
 * recognition is.
 */
class AudioWindowCutter(
    sampleRate: Int = 16000,
    pauseDurationMs: Int = 500,
    pausePaddingMs: Int = 200,
    maxWindowMs: Int = 25000,
    quietSearchMs: Int = 5000,
    minLockedMs: Int = 1500,
    speechLeadInMs: Int = 300
) {
    private val pauseDurationSamples = sampleRate.toLong() * pauseDurationMs / 1000
    private val pausePaddingSamples = sampleRate.toLong() * pausePaddingMs / 1000
    private val maxWindowSamples = sampleRate.toLong() * maxWindowMs / 1000
    private val quietSearchSamples = sampleRate.toLong() * quietSearchMs / 1000
    private val minLockedSamples = sampleRate.toLong() * minLockedMs / 1000
    private val speechLeadInSamples = sampleRate.toLong() * speechLeadInMs / 1000

    /**
     * [recentFrames] must be in order and without gaps. They can start before the window, and should
     * when there is earlier audio, because they set the background level.
     */
    fun decide(recentFrames: List<AudioFrame>, windowStart: Long, audioEnd: Long): CutDecision {
        val searchEnd = minOf(audioEnd, windowStart + maxWindowSamples)
        if (searchEnd - windowStart < minLockedSamples) return CutDecision.NoCut

        val window = recentFrames.filter { it.startSample >= windowStart && it.endSample <= searchEnd }
        if (window.isEmpty()) return CutDecision.NoCut

        val quietLevel = quietLevel(window, recentFrames)
        if (quietLevel == null) {
            val newStart = window.last().endSample - speechLeadInSamples
            return if (newStart > windowStart) CutDecision.SkipSilence(newStart) else CutDecision.NoCut
        }

        findLastPauseCut(window.dropWhile { it.rms < quietLevel }, quietLevel, windowStart)?.let {
            return CutDecision.Cut(it, CutReason.Pause)
        }

        if (audioEnd - windowStart >= maxWindowSamples) {
            return CutDecision.Cut(findQuietestCut(window, searchEnd), CutReason.Quietest)
        }

        return CutDecision.NoCut
    }

    /** Whether any frame stands out from the background. */
    fun hasSpeech(recentFrames: List<AudioFrame>, windowStart: Long): Boolean {
        val loudest = recentFrames.filter { it.startSample >= windowStart }.maxOfOrNull { it.rms } ?: return false
        return loudest >= maxOf(MIN_SPEECH_RMS, background(recentFrames) * 2)
    }

    /** How much of the audio from [start] to [end] is louder than the pauses in it. */
    fun speechSamples(recentFrames: List<AudioFrame>, start: Long, end: Long): Long {
        val window = recentFrames.filter { it.startSample >= start && it.endSample <= end }
        if (window.isEmpty()) return 0L
        val quietLevel = quietLevel(window, recentFrames) ?: return 0L
        return window.filter { it.rms >= quietLevel }.sumOf { it.endSample - it.startSample }
    }

    /** Whether there is speech right before and right after [sample], so that a word may be cut in two there. */
    fun isInSpeech(frames: List<AudioFrame>, sample: Long): Boolean {
        if (frames.isEmpty()) return false
        val quietLevel = quietLevel(frames, frames) ?: return false
        val around = frames.filter { it.startSample <= sample && it.endSample >= sample }
        return around.isNotEmpty() && around.all { it.rms >= quietLevel }
    }

    private fun background(frames: List<AudioFrame>): Float =
        frames.map { it.rms }.sorted().let { it[it.size / 10] }

    /**
     * The volume below which the window is quiet, or null if nothing in it stands out from the
     * background. The third loudest frame is used so that one click doesn't count as speech.
     */
    private fun quietLevel(window: List<AudioFrame>, recentFrames: List<AudioFrame>): Float? {
        val background = background(recentFrames)
        val loud = window.map { it.rms }.sortedDescending().let { it[minOf(2, it.size - 1)] }
        if (loud < maxOf(MIN_SPEECH_RMS, background * 2)) return null
        return maxOf(MIN_SPEECH_RMS, background * 1.5f, background + 0.15f * (loud - background))
    }

    private fun findLastPauseCut(frames: List<AudioFrame>, quietLevel: Float, windowStart: Long): Long? {
        var pauseStart: Long? = null
        var cut: Long? = null
        for (frame in frames) {
            if (frame.rms >= quietLevel) {
                pauseStart = null
                continue
            }
            val start = pauseStart ?: frame.startSample
            pauseStart = start
            if (frame.endSample - start >= pauseDurationSamples) {
                val candidate = maxOf(start + pausePaddingSamples, windowStart + minLockedSamples)
                if (candidate < frame.endSample) cut = candidate
            }
        }
        return cut
    }

    private fun findQuietestCut(window: List<AudioFrame>, searchEnd: Long): Long {
        val best = window.indices
            .filter { window[it].startSample >= searchEnd - quietSearchSamples }
            .minByOrNull { i ->
                val before = window[maxOf(i - 1, 0)].rms
                val after = window[minOf(i + 1, window.size - 1)].rms
                2 * window[i].rms + before + after
            } ?: return searchEnd
        return (window[best].startSample + window[best].endSample) / 2
    }

    private companion object {
        const val MIN_SPEECH_RMS = 0.004f
    }
}
