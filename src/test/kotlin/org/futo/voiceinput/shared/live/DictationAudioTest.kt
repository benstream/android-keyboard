package org.futo.voiceinput.shared.live

import org.junit.Assert.assertEquals
import org.junit.Test

class DictationAudioTest {
    private fun audio() = DictationAudio().apply {
        append(floatArrayOf(0f, 1f, 2f))
        append(floatArrayOf(3f, 4f))
        append(floatArrayOf(5f))
    }

    private fun DictationAudio.values(from: Long) = from(from).flatMap { it.toList() }

    @Test
    fun startsAtTheExactSample() {
        assertEquals(listOf(1f, 2f, 3f, 4f, 5f), audio().values(1))
        assertEquals(listOf(3f, 4f, 5f), audio().values(3))
        assertEquals(emptyList<Float>(), audio().values(6))
    }

    @Test
    fun droppingKeepsPositions() {
        val audio = audio()
        audio.dropBefore(4)
        assertEquals(3L, audio.start)
        assertEquals(6L, audio.end)
        assertEquals(listOf(4f, 5f), audio.values(4))
        audio.dropBefore(6)
        assertEquals(6L, audio.start)
    }
}
