package org.futo.voiceinput.shared.live

/** A safety stop for a microphone that was left on. Pauses shorter than the limit change nothing. */
class QuietLimit(private val maxQuietSamples: Long = 16000L * 30) {
    @Volatile
    private var hasActivity = false
    private var lastActivity = 0L

    /** Anything that shows the user is still busy, such as typing or new words. Can be called on any thread. */
    fun onActivity() {
        hasActivity = true
    }

    /** Call on one thread, with the number of samples recorded so far. */
    fun isReached(numRecorded: Long, isSpeech: Boolean): Boolean {
        if (isSpeech || hasActivity) {
            hasActivity = false
            lastActivity = numRecorded
        }
        return numRecorded - lastActivity >= maxQuietSamples
    }
}
