package org.futo.voiceinput.shared.ggml

import androidx.annotation.Keep
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.newSingleThreadContext
import kotlinx.coroutines.withContext
import java.nio.Buffer
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap

@OptIn(DelicateCoroutinesApi::class)
val inferenceContext = newSingleThreadContext("whisper-ggml-inference")

enum class DecodingMode(val value: Int) {
    Greedy(0),
    BeamSearch5(5)
}

class BailLanguageException(val language: String): Exception()
class InferenceCancelledException : Exception()
class InvalidModelException : Exception("The Whisper model could not be loaded from the given buffer")

@Keep
class WhisperGGML(
    modelBuffer: Buffer
) {
    private var handle: Long = 0L
    init {
        handle = openFromBufferNative(modelBuffer)

        if(handle == 0L) {
            throw InvalidModelException()
        }
    }

    private val passes: MutableSet<InferencePass> = ConcurrentHashMap.newKeySet()

    private var partialResultCallback: (String) -> Unit = { }

    @Keep
    private fun invokePartialResult(text: String) {
        partialResultCallback(text.trim())
    }

    // empty languages = autodetect any language
    // 1 language = will force that language
    // 2 or more languages = autodetect between those languages
    // maxThreads = 0 means one thread per CPU core
    @Throws(BailLanguageException::class, InferenceCancelledException::class)
    suspend fun infer(
        samples: FloatArray,
        prompt: String,
        languages: Array<String>,
        bailLanguages: Array<String>,
        decodingMode: DecodingMode,
        suppressNonSpeechTokens: Boolean,
        maxThreads: Int = 0,
        pass: InferencePass = InferencePass(),
        partialResultCallback: (String) -> Unit
    ): String {
        passes.add(pass)
        try {
            return withContext(inferenceContext) {
                if(handle == 0L) {
                    throw IllegalStateException("WhisperGGML has already been closed, cannot infer")
                }
                if(pass.isCancelled) throw InferenceCancelledException()
                this@WhisperGGML.partialResultCallback = partialResultCallback

                val result = inferNative(handle, samples, prompt, languages, bailLanguages, decodingMode.value, suppressNonSpeechTokens, maxThreads, pass.cancelFlag).trim()

                if(result.contains("<>CANCELLED<>")) {
                    if(result.contains("flag")) {
                        throw InferenceCancelledException()
                    } else if(result.contains("lang=")) {
                        val language = result.split("lang=")[1]
                        throw BailLanguageException(language)
                    } else {
                        throw IllegalStateException("Cancelled for unknown reason")
                    }

                } else {
                    return@withContext result
                }
            }
        } finally {
            passes.remove(pass)
        }
    }

    // Cancels every pass that is running or waiting right now. Later ones are not affected.
    fun cancel() {
        passes.forEach { it.cancel() }
    }

    suspend fun close() = withContext(inferenceContext) {
        if(handle != 0L) {
            closeNative(handle)
        }
        handle = 0L
    }

    private external fun openNative(path: String): Long
    private external fun openFromBufferNative(buffer: Buffer): Long
    private external fun inferNative(handle: Long, samples: FloatArray, prompt: String, languages: Array<String>, bailLanguages: Array<String>, decodingMode: Int, suppressNonSpeechTokens: Boolean, maxThreads: Int, cancelFlag: ByteBuffer): String
    private external fun closeNative(handle: Long)
}
