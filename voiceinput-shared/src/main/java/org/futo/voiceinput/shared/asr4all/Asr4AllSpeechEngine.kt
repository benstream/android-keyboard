package org.futo.voiceinput.shared.asr4all

import android.content.Context
import android.os.Build
import android.os.PowerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.futo.voiceinput.shared.engine.SpeechConfig
import org.futo.voiceinput.shared.engine.SpeechEngine
import org.futo.voiceinput.shared.engine.SpeechListener
import org.futo.voiceinput.shared.engine.SpeechSession
import java.io.File
import java.io.IOException
import java.util.Collections
import java.util.WeakHashMap

private const val THREADS = 4

/** FUTO tuned the dictionary for up to this many words. */
private const val MAX_DICTIONARY_WORDS = 1000

class Asr4AllSpeechEngine(
    private val context: Context,
    private val file: File
) : SpeechEngine {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val sessions = Collections.synchronizedMap(WeakHashMap<SpeechSession, Unit>())

    /** Held while a stream is open, so that a session starts only after a cancelled one has really ended. */
    private val streamLock = Mutex()

    /** Taken after [streamLock] when both are needed. */
    private val modelLock = Mutex()
    private var model = 0L

    override suspend fun prepare() {
        withContext(Dispatchers.Default) { loadModel() }
    }

    override fun open(config: SpeechConfig, listener: SpeechListener): SpeechSession {
        val streams = NativeStreams(config.glossary)
        return Asr4AllSpeechSession(scope, streams, listener, config.liveUpdates, ::isTooHot)
            .also { sessions[it] = Unit }
    }

    override suspend fun close() {
        synchronized(sessions) { sessions.keys.toList() }.forEach { it.cancel() }
        withContext(NonCancellable + Dispatchers.Default) {
            streamLock.withLock {
                modelLock.withLock {
                    if (model != 0L) Asr4AllNative.closeModel(model)
                    model = 0L
                }
            }
        }
    }

    private suspend fun loadModel(): Long = modelLock.withLock {
        if (model == 0L) model = Asr4AllNative.openModel(file.absolutePath)
        if (model == 0L) throw IOException("The asr4all model could not be loaded")
        model
    }

    private fun isTooHot(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return power.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE
    }

    private inner class NativeStreams(glossary: List<String>) : Asr4AllStreams {
        /** The most used words come first in the glossary. */
        private val dictionary = glossary.take(MAX_DICTIONARY_WORDS)
            .joinToString("\n") { it.replace('\n', ' ') }
            .toByteArray()

        override suspend fun <T> withStream(mode: Asr4AllMode, block: suspend (Asr4AllStream) -> T): T =
            streamLock.withLock {
                val handle = Asr4AllNative.openStream(
                    loadModel(), THREADS, mode.commitFrames, mode.rightContextFrames, dictionary
                )
                if (handle == 0L) throw IOException("asr4all could not start")
                try {
                    block(NativeStream(handle))
                } finally {
                    Asr4AllNative.closeStream(handle)
                }
            }
    }

    private class NativeStream(private val handle: Long) : Asr4AllStream {
        override val text get() = Asr4AllNative.text(handle).decodeToString()
        override val coveredSamples get() = Asr4AllNative.coveredSamples(handle)
        override fun feed(samples: FloatArray) = check(Asr4AllNative.feed(handle, samples))
        override fun preview() = check(Asr4AllNative.preview(handle))
        override fun finish() = check(Asr4AllNative.finish(handle))
        override fun cancel() = Asr4AllNative.cancel(handle)

        private fun check(status: Int) {
            if (status != Asr4AllNative.STATUS_OK) throw IOException("asr4all failed with status $status")
        }
    }
}
