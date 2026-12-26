package org.futo.voiceinput.shared.whisper

import android.content.Context
import org.futo.voiceinput.shared.ggml.WhisperGGML
import org.futo.voiceinput.shared.types.ModelLoader
import java.util.concurrent.ConcurrentHashMap


class ModelManager(
    val context: Context
) {
    // Loading takes a while, so it has its own lock and cancelAll never waits for it.
    private val loadedModels = ConcurrentHashMap<Any, WhisperGGML>()
    private val loadLock = Any()

    fun obtainModel(model: ModelLoader): WhisperGGML {
        val key = model.key(context)
        return loadedModels[key] ?: synchronized(loadLock) {
            loadedModels[key] ?: model.loadGGML(context).also { loadedModels[key] = it }
        }
    }

    fun cancelAll() {
        loadedModels.values.forEach { it.cancel() }
    }

    suspend fun cleanUp() {
        for (model in loadedModels.entries) {
            model.value.cancel()
            model.value.close()
        }

        loadedModels.clear()
    }
}
