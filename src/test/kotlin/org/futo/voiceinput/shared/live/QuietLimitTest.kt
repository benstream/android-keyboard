package org.futo.voiceinput.shared.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QuietLimitTest {
    private val limit = QuietLimit()
    private var recorded = 0L

    /** Records for [seconds], and returns after how many of them the limit was reached. */
    private fun record(seconds: Int, isSpeech: Boolean): Double? {
        for (i in 1..seconds * 10) {
            recorded += 1600
            if (limit.isReached(recorded, isSpeech)) return i / 10.0
        }
        return null
    }

    @Test
    fun goesOnThroughAPause() {
        assertNull(record(5, isSpeech = true))
        assertNull(record(10, isSpeech = false))
        assertNull(record(5, isSpeech = true))
        assertNull(record(29, isSpeech = false))
    }

    @Test
    fun stopsThirtySecondsAfterTheLastSpeech() {
        assertNull(record(5, isSpeech = true))
        assertEquals(30.0, record(60, isSpeech = false))
    }

    @Test
    fun stopsAfterThirtySecondsWithoutAnySpeech() {
        assertEquals(30.0, record(60, isSpeech = false))
    }

    @Test
    fun neverStopsWhileTalking() {
        assertNull(record(600, isSpeech = true))
    }

    @Test
    fun typingAndNewWordsStartTheCountAgain() {
        assertNull(record(20, isSpeech = false))
        limit.onActivity()
        assertEquals(30.1, record(60, isSpeech = false)!!, 0.01)
    }
}
