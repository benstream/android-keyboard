package org.futo.voiceinput.shared.asr4all

import androidx.annotation.Keep

/**
 * Functions in libasr4all.so, which finds this class by name. Handles are 0 when opening failed, and
 * status 0 means success. Only [cancel] may be called while another call uses the same stream.
 */
@Keep
internal object Asr4AllNative {
    const val STATUS_OK = 0

    init {
        System.loadLibrary("asr4all")
    }

    external fun openModel(path: String): Long

    /** Every stream of the model must be closed first. */
    external fun closeModel(model: Long)

    /**
     * Frames are 40 ms. More [commitFrames] need less work per second of audio, but text arrives later.
     * [dictionary] is UTF-8 with one word or phrase per line.
     */
    external fun openStream(model: Long, threads: Int, commitFrames: Int, rightContextFrames: Int, dictionary: ByteArray): Long
    external fun closeStream(stream: Long)

    /** With [decodeTail], [text] also includes the newest audio, which may still change. */
    external fun feed(stream: Long, samples: FloatArray, decodeTail: Boolean): Int
    external fun finish(stream: Long): Int

    /** Makes the call that is running, and every later one, fail quickly. */
    external fun cancel(stream: Long)

    /** How much of the audio [text] covers. */
    external fun coveredSamples(stream: Long): Long
    external fun text(stream: Long): ByteArray
}
