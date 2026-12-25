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
    data class Cut(val cutSample: Long, val reason: CutReason) : CutDecision()
    object NoCut : CutDecision()
}

class AudioWindowCutter(
    private val sampleRate: Int = 16000,
    private val pauseRmsThreshold: Float = 0.01f,
    private val pauseDurationMs: Int = 500,
    private val maxWindowMs: Int = 25000,
    private val quietSearchMs: Int = 5000,
    private val minLockedMs: Int = 1500
) {
    private val pauseDurationSamples = sampleRate.toLong() * pauseDurationMs / 1000
    private val maxWindowSamples = sampleRate.toLong() * maxWindowMs / 1000
    private val quietSearchSamples = sampleRate.toLong() * quietSearchMs / 1000
    private val minLockedSamples = sampleRate.toLong() * minLockedMs / 1000

    fun decide(frames: List<AudioFrame>, windowStart: Long, audioEnd: Long): CutDecision {
        if (audioEnd - windowStart < minLockedSamples) return CutDecision.NoCut

        val windowFrames = frames.filter {
            it.startSample >= windowStart && it.endSample <= audioEnd && it.endSample > it.startSample
        }
        if (windowFrames.isEmpty()) return CutDecision.NoCut

        val pauseCut = findPauseCut(windowFrames, windowStart)
        if (pauseCut != null) return CutDecision.Cut(pauseCut, CutReason.Pause)

        if (audioEnd - windowStart >= maxWindowSamples) {
            val quietCut = findQuietestCut(windowFrames, audioEnd)
            if (quietCut != null) return CutDecision.Cut(quietCut, CutReason.Quietest)
        }

        return CutDecision.NoCut
    }

    private fun findPauseCut(frames: List<AudioFrame>, windowStart: Long): Long? {
        var runStart: Long? = null
        var runEnd: Long? = null
        for (frame in frames) {
            if (frame.rms < pauseRmsThreshold) {
                if (runStart == null) runStart = frame.startSample
                runEnd = frame.endSample
                val start = runStart!!
                val end = runEnd!!
                if (end - start >= pauseDurationSamples) {
                    val candidate = maxOf(start, windowStart + minLockedSamples)
                    if (candidate < end) return candidate
                }
            } else {
                runStart = null
                runEnd = null
            }
        }
        return null
    }

    private fun findQuietestCut(frames: List<AudioFrame>, audioEnd: Long): Long? {
        val searchStart = audioEnd - quietSearchSamples
        val candidates = frames.filter { it.startSample >= searchStart && it.endSample <= audioEnd }
        if (candidates.isEmpty()) return null
        val quietest = candidates.minByOrNull { it.rms } ?: return null
        return maxOf(quietest.startSample, searchStart)
    }
}
