package org.futo.voiceinput.shared.live

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.concurrent.thread

class LiveAudioBufferTest {
    @Test
    fun framesAreBuiltFromPiecesOfAnySize() {
        val audio = LiveAudioBuffer(frameSize = 4)
        audio.append(floatArrayOf(1f, 1f, 1f))
        assertEquals(emptyList<AudioFrame>(), audio.framesFrom(0L))
        audio.append(floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f))
        assertEquals(listOf(AudioFrame(0, 4, 1f), AudioFrame(4, 8, 0f)), audio.framesFrom(-10L))
        assertEquals(listOf(AudioFrame(4, 8, 0f)), audio.framesFrom(1L))
        assertEquals(emptyList<AudioFrame>(), audio.framesFrom(100L))
        assertArrayEquals(floatArrayOf(1f, 0f), audio.copy(3L, 5L), 0f)
        assertEquals(9L, audio.size)
    }

    @Test
    fun copiesStayCorrectWhileAnotherThreadRecords() {
        val audio = LiveAudioBuffer()
        val chunks = 1200
        val writer = thread {
            repeat(chunks) { i -> audio.append(FloatArray(1600) { i.toFloat() }) }
        }
        var checked = 0L
        while (checked < chunks * 1600L) {
            val end = audio.size
            assertEquals(0L, end % 1600)
            if (end > checked) {
                val copy = audio.copy(end - 1600, end)
                assertTrue(copy.all { it == (end / 1600 - 1).toFloat() })
                checked = end
            }
        }
        writer.join()
        assertEquals(chunks, audio.framesFrom(0L).size)
    }
}
