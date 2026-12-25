package org.futo.voiceinput.shared.asr4all

import android.content.Context
import org.futo.voiceinput.shared.ggml.WhisperGGML
import org.futo.voiceinput.shared.types.ModelLoader
import java.io.File

/** An imported asr4all model. It only knows English. */
class Asr4AllModel(
    override val name: Int,
    val file: File
) : ModelLoader {
    override fun exists(context: Context): Boolean = file.exists()

    override fun getRequiredDownloadList(context: Context): List<String> = listOf()

    override fun loadGGML(context: Context): WhisperGGML =
        throw UnsupportedOperationException("An asr4all model does not run in Whisper")

    override fun key(context: Context): Any = "Asr4All${file.absolutePath}"
}
