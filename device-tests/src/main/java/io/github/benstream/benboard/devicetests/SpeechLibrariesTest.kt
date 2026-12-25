package io.github.benstream.benboard.devicetests

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.futo.inputmethod.latin.utils.JniUtils
import org.futo.voiceinput.shared.BUILTIN_ENGLISH_MODEL
import org.futo.voiceinput.shared.engine.SpeechConfig
import org.futo.voiceinput.shared.engine.SpeechListener
import org.futo.voiceinput.shared.engine.createSpeechEngine
import org.futo.voiceinput.shared.types.Language
import org.futo.voiceinput.shared.whisper.ModelManager
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class SpeechLibrariesTest {
    /** Each library has its own version of ggml, so using one must not disturb the other. */
    @Test
    fun whisperStillWorksWithAsr4AllLoaded() {
        JniUtils.loadNativeLibrary()
        Class.forName("org.futo.voiceinput.shared.asr4all.Asr4AllNative")

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val engine = createSpeechEngine(BUILTIN_ENGLISH_MODEL, ModelManager(context))
        val result = CompletableFuture<String>()
        val session = engine.open(
            SpeechConfig(setOf(Language.English), listOf(), suppressSymbols = true, liveUpdates = false),
            object : SpeechListener {
                override fun onUpdate(text: String, coveredSamples: Long) {}
                override fun onFinal(text: String) { result.complete(text) }
                override fun onError(error: Throwable) { result.completeExceptionally(error) }
            }
        )
        session.feed(TestSpeech.samples())
        session.finish()

        val text = result.get(5, TimeUnit.MINUTES)
        runBlocking { engine.close() }
        Log.i("DeviceTests", "Whisper heard: $text")
        assertTrue("Whisper heard: $text", TestSpeech.shareOfWordsIn(text) >= 0.7)
    }
}
