package org.futo.voiceinput.shared.asr4all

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
}
