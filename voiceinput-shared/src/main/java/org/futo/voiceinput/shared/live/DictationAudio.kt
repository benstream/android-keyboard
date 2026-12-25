package org.futo.voiceinput.shared.live

/** Keeps the audio of a dictation, so that a new speech session can start at an earlier position. */
class DictationAudio {
    private class Chunk(val start: Long, val samples: FloatArray) {
        val end get() = start + samples.size
    }

    private val chunks = ArrayDeque<Chunk>()

    var end = 0L
        private set

    val start: Long
        get() = chunks.firstOrNull()?.start ?: end

    fun append(samples: FloatArray) {
        if (samples.isEmpty()) return
        chunks.addLast(Chunk(end, samples))
        end += samples.size
    }

    /** May keep a little more than asked. */
    fun dropBefore(sample: Long) {
        while (chunks.isNotEmpty() && chunks.first().end <= sample) chunks.removeFirst()
    }

    fun from(sample: Long): List<FloatArray> = chunks.filter { it.end > sample }.map {
        if (it.start >= sample) it.samples
        else it.samples.copyOfRange((sample - it.start).toInt(), it.samples.size)
    }
}
