package org.futo.voiceinput.shared.live

import kotlin.math.sqrt

/** Audio of one session. Written by the recording thread while recognition reads copies of it. */
class LiveAudioBuffer(
    private val frameSize: Int = 1600
) {
    private var samples = FloatArray(16000 * 30)
    private var length = 0
    private val frames = ArrayList<AudioFrame>()

    val size: Long
        @Synchronized get() = length.toLong()

    @Synchronized
    fun append(new: FloatArray) {
        if (length + new.size > samples.size) {
            samples = samples.copyOf(maxOf(samples.size + 16000 * 30, length + new.size))
        }
        new.copyInto(samples, length)
        length += new.size

        while ((frames.size + 1) * frameSize <= length) {
            val start = frames.size * frameSize
            var sum = 0.0
            for (i in start until start + frameSize) sum += samples[i].toDouble() * samples[i]
            frames.add(AudioFrame(start.toLong(), (start + frameSize).toLong(), sqrt(sum / frameSize).toFloat()))
        }
    }

    @Synchronized
    fun copy(start: Long, end: Long): FloatArray = samples.copyOfRange(start.toInt(), end.toInt())

    /** Complete frames that start at or after [sample]. */
    @Synchronized
    fun framesFrom(sample: Long): List<AudioFrame> {
        val first = ((sample.coerceAtLeast(0L) + frameSize - 1) / frameSize).toInt()
        return if (first >= frames.size) emptyList() else frames.subList(first, frames.size).toList()
    }
}
