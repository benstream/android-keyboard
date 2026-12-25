package org.futo.voiceinput.shared.engine

import org.futo.voiceinput.shared.asr4all.Asr4AllModel
import org.futo.voiceinput.shared.asr4all.Asr4AllSpeechEngine
import org.futo.voiceinput.shared.types.ModelLoader
import org.futo.voiceinput.shared.whisper.ModelManager

fun createSpeechEngine(model: ModelLoader, modelManager: ModelManager): SpeechEngine =
    if (model is Asr4AllModel) Asr4AllSpeechEngine(modelManager.context, model.file)
    else WhisperSpeechEngine(model, modelManager)
