package org.futo.voiceinput.shared.live

data class LivePassSchedulerState(
    val lastPassStartAudio: Long? = null,
    val passRunning: Boolean = false,
    val thermalPaused: Boolean = false
)

sealed class LivePassDecision {
    data class Start(val windowStart: Long, val audioEnd: Long) : LivePassDecision()
    object Wait : LivePassDecision()
}

class LivePassScheduler(
    private val sampleRate: Int = 16000,
    private val minWindowMs: Int = 1500,
    private val minNewAudioMs: Int = 750
) {
    private val minWindowSamples = sampleRate.toLong() * minWindowMs / 1000
    private val minNewAudioSamples = sampleRate.toLong() * minNewAudioMs / 1000

    fun decide(state: LivePassSchedulerState, windowStart: Long, audioEnd: Long): LivePassDecision {
        if (state.passRunning || state.thermalPaused) return LivePassDecision.Wait
        if (audioEnd - windowStart < minWindowSamples) return LivePassDecision.Wait

        val lastStart = state.lastPassStartAudio
        if (lastStart == null || audioEnd - lastStart >= minNewAudioSamples) {
            return LivePassDecision.Start(windowStart, audioEnd)
        }
        return LivePassDecision.Wait
    }
}
