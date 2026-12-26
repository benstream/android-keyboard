package org.futo.voiceinput.shared.ggml

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Cancels one pass and no other. The native code reads the flag from this buffer while it runs, so
 * a cancel also works before the pass starts, and a late one can't reach the pass after it.
 */
class InferencePass {
    internal val cancelFlag: ByteBuffer = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder())

    val isCancelled: Boolean
        get() = cancelFlag.getInt(0) != 0

    fun cancel() {
        cancelFlag.putInt(0, 1)
    }
}
