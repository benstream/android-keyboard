package org.futo.voiceinput.shared.engine

import org.futo.voiceinput.shared.types.ModelLoader
import org.futo.voiceinput.shared.whisper.ModelManager

fun createSpeechEngine(model: ModelLoader, modelManager: ModelManager): SpeechEngine =
    WhisperSpeechEngine(model, modelManager)
