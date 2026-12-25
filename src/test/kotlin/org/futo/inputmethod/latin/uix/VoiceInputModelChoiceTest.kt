package org.futo.inputmethod.latin.uix

import org.futo.inputmethod.latin.R
import org.futo.voiceinput.shared.BUILTIN_ENGLISH_MODEL
import org.futo.voiceinput.shared.asr4all.Asr4AllModel
import org.futo.voiceinput.shared.types.ModelFileFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale

class VoiceInputModelChoiceTest {
    private val asr4All = File("asr4all_en.gguf")
    private val whisper = File("voiceinput_en.bin")

    @Test
    fun englishUsesAsr4AllWhenImported() {
        val model = ResourceHelper.chooseVoiceInputModel(Locale.US, asr4All, null)
        assertTrue(model is Asr4AllModel)
        assertEquals(asr4All, (model as Asr4AllModel).file)
        assertEquals(R.string.asr4all_m_name, model.name)
    }

    @Test
    fun englishUsesWhisperWithoutAsr4All() {
        assertSame(BUILTIN_ENGLISH_MODEL, ResourceHelper.chooseVoiceInputModel(Locale.US, null, null))
        val imported = ResourceHelper.chooseVoiceInputModel(Locale.US, null, whisper)
        assertTrue(imported is ModelFileFile)
        assertEquals(whisper, (imported as ModelFileFile).file)
    }

    @Test
    fun otherLanguagesNeverUseAsr4All() {
        assertNull(ResourceHelper.chooseVoiceInputModel(Locale.FRENCH, asr4All, null))
        val imported = ResourceHelper.chooseVoiceInputModel(Locale.FRENCH, asr4All, whisper)
        assertTrue(imported is ModelFileFile)
        assertEquals(whisper, (imported as ModelFileFile).file)
    }
}
