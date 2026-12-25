package org.futo.voiceinput.shared.asr4all

import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

/**
 * The asr4all-m model file that benboard accepts. FUTO publishes no checksum, so the size and SHA-256
 * were taken from their download on 2026-12-25. The weights have their own licence:
 * https://huggingface.co/futo-org/asr4all-m/blob/main/LICENSE
 */
object Asr4AllModelFile {
    /** Opened in the browser, because benboard has no internet permission. */
    const val DOWNLOAD_URL = "https://dl.voiceinput.futo.org/VoiceInput/asr4all-m-gptq-Q8_0.gguf"
    const val SIZE_BYTES = 69_890_496L
    const val SHA256 = "5791f76d0f010885f36aa4b93e1d560fef0c8416004c97a843e9c5d640a036d0"

    /** True only for the exact asr4all-m file that benboard was tested with. */
    fun isAccepted(size: Long, sha256: String): Boolean = size == SIZE_BYTES && sha256 == SHA256

    /** Copies [input] to [output] and returns the number of bytes and the SHA-256 of what was copied. */
    fun copyAndHash(input: InputStream, output: OutputStream): Pair<Long, String> {
        val digest = MessageDigest.getInstance("SHA-256")
        var size = 0L
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            digest.update(buffer, 0, read)
            output.write(buffer, 0, read)
            size += read
        }
        val sha256 = digest.digest().joinToString("") { "%02x".format(it) }
        return size to sha256
    }
}
