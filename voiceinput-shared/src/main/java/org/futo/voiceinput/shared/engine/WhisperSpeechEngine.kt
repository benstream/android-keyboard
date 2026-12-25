package org.futo.voiceinput.shared.engine

import android.content.Context
import android.os.Build
import android.os.PowerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withContext
import org.futo.voiceinput.shared.ggml.DecodingMode
import org.futo.voiceinput.shared.types.InferenceState
import org.futo.voiceinput.shared.types.Language
import org.futo.voiceinput.shared.types.ModelInferenceCallback
import org.futo.voiceinput.shared.types.ModelLoader
import org.futo.voiceinput.shared.whisper.DecodingConfiguration
import org.futo.voiceinput.shared.whisper.ModelManager
import org.futo.voiceinput.shared.whisper.MultiModelRunConfiguration
import org.futo.voiceinput.shared.whisper.MultiModelRunner
import java.util.Collections
import java.util.WeakHashMap

private const val LIVE_PASS_THREADS = 4

private object IgnoreProgress : ModelInferenceCallback {
    override fun updateStatus(state: InferenceState) {}
    override fun languageDetected(language: Language) {}
    override fun partialResult(string: String) {}
}

class WhisperSpeechEngine(
    model: ModelLoader,
    private val modelManager: ModelManager
) : SpeechEngine {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val modelRunner = MultiModelRunner(modelManager)
    private val models = MultiModelRunConfiguration(model, emptyMap())
    private val sessions = Collections.synchronizedMap(WeakHashMap<SpeechSession, Unit>())

    override suspend fun prepare() = withContext(Dispatchers.Default) {
        modelRunner.preload(models)
    }

    override fun open(config: SpeechConfig, listener: SpeechListener): SpeechSession {
        val decoding = DecodingConfiguration(config.glossary, config.languages, config.suppressSymbols)
        val runner = WhisperPassRunner { samples, kind, pass ->
            modelRunner.run(
                samples, models, decoding, IgnoreProgress,
                decodingMode = if (kind == PassKind.Preview) DecodingMode.Greedy else DecodingMode.BeamSearch5,
                maxThreads = if (kind == PassKind.Last) 0 else LIVE_PASS_THREADS,
                pass = pass
            )
        }
        return WhisperSpeechSession(scope, runner, listener, config.liveUpdates, ::isTooHot)
            .also { sessions[it] = Unit }
    }

    override suspend fun close() {
        synchronized(sessions) { sessions.keys.toList() }.forEach { it.cancel() }
        modelManager.cleanUp()
    }

    private fun isTooHot(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val power = modelManager.context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return power.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE
    }
}
