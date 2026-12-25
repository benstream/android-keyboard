package io.github.benstream.benboard.devicetests

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.futo.inputmethod.latin.uix.DataStoreHelper
import org.futo.inputmethod.latin.uix.FileKind
import org.futo.inputmethod.latin.uix.ResourceHelper
import org.futo.inputmethod.latin.uix.preferenceKeyFor
import org.futo.inputmethod.latin.uix.setSetting
import org.futo.voiceinput.shared.asr4all.Asr4AllModel
import org.futo.voiceinput.shared.engine.SpeechConfig
import org.futo.voiceinput.shared.engine.SpeechEngine
import org.futo.voiceinput.shared.engine.SpeechListener
import org.futo.voiceinput.shared.engine.SpeechSession
import org.futo.voiceinput.shared.engine.createSpeechEngine
import org.futo.voiceinput.shared.types.Language
import org.futo.voiceinput.shared.types.ModelLoader
import org.futo.voiceinput.shared.whisper.ModelManager
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Locale
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Needs an x86_64 build on an emulator, because FUTO's swipe library stops an ARM build there. */
@RunWith(AndroidJUnit4::class)
class Asr4AllTest {
    private class Update(val text: String, val coveredSamples: Long)

    private class Listener : SpeechListener {
        val updates = LinkedBlockingQueue<Update>()
        val results = LinkedBlockingQueue<Result<String>>()
        override fun onUpdate(text: String, coveredSamples: Long) { updates.add(Update(text, coveredSamples)) }
        override fun onFinal(text: String) { results.add(Result.success(text)) }
        override fun onError(error: Throwable) { results.add(Result.failure(error)) }

        fun result(): String {
            val result = results.poll(2, TimeUnit.MINUTES)
            assertNotNull("no result", result)
            return result!!.getOrThrow()
        }
    }

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val file = File(context.cacheDir, "asr4all.gguf")
    private val speech = TestSpeech.samples()
    private lateinit var engine: SpeechEngine

    @Before
    fun setUp() {
        TestSpeech.copyAsr4AllModelTo(file)
        engine = createSpeechEngine(Asr4AllModel(0, file), ModelManager(context))
        runBlocking { engine.prepare() }
    }

    @After
    fun tearDown() {
        runBlocking { engine.close() }
        file.delete()
    }

    private fun open(listener: Listener, liveUpdates: Boolean = true, glossary: List<String> = listOf()): SpeechSession =
        engine.open(SpeechConfig(setOf(Language.English), glossary, suppressSymbols = true, liveUpdates), listener)

    private fun SpeechSession.feedAll(samples: FloatArray) =
        samples.asList().chunked(1600).forEach { feed(it.toFloatArray()) }

    private fun assertHeard(text: String) {
        Log.i("DeviceTests", "asr4all heard: $text")
        assertTrue("asr4all heard: $text", TestSpeech.shareOfWordsIn(text) >= 0.7)
    }

    private val imported = File(context.getExternalFilesDir(null), "asr4all_en.gguf")

    private fun importModel() {
        TestSpeech.copyAsr4AllModelTo(imported)
        // LatinIME.onCreate does this in the app; without it getSetting never sees the new value
        DataStoreHelper.init(context)
        runBlocking { context.setSetting(FileKind.Asr4All.preferenceKeyFor("en"), imported.name) }
    }

    /** getSetting sees a new value a moment after setSetting returns. */
    private fun englishModelOnceAsr4AllIs(used: Boolean): ModelLoader? {
        val deadline = System.currentTimeMillis() + 5000
        while (true) {
            val model = ResourceHelper.tryFindingVoiceInputModelForLocale(context, Locale.US)
            if ((model is Asr4AllModel) == used || System.currentTimeMillis() > deadline) return model
            Thread.sleep(100)
        }
    }

    /** Leaves the model imported, so the screenshots taken after the tests show it. */
    @Test
    fun importedAsr4AllModelIsUsedForEnglish() {
        importModel()
        val model = englishModelOnceAsr4AllIs(used = true)
        assertTrue("English model is $model", model is Asr4AllModel)
        assertEquals(imported.absolutePath, (model as Asr4AllModel).file.absolutePath)
    }

    /** Leaves the model imported too. */
    @Test
    fun removingTheModelGoesBackToWhisper() {
        importModel()
        englishModelOnceAsr4AllIs(used = true)
        ResourceHelper.deleteResourceForLanguage(context, FileKind.Asr4All, Locale.US)
        val model = englishModelOnceAsr4AllIs(used = false)
        assertTrue("English model is $model", model != null && model !is Asr4AllModel)
        assertFalse(imported.exists())
        importModel()
    }

    @Test
    fun asr4AllModelIsNeverLoadedAsWhisper() {
        assertThrows(UnsupportedOperationException::class.java) { Asr4AllModel(0, file).loadGGML(context) }
    }

    @Test
    fun wordsArriveBeforeTheEnd() {
        val listener = Listener()
        val session = open(listener)
        session.feedAll(speech)
        val update = listener.updates.poll(2, TimeUnit.MINUTES)
        assertNotNull("no words before the end", update)
        assertTrue(update!!.coveredSamples in 1L..speech.size.toLong())
        Log.i("DeviceTests", "asr4all showed: ${update.text}")

        session.finish()
        assertHeard(listener.result())
    }

    @Test
    fun textAtTheEndOnly() {
        val listener = Listener()
        val session = open(listener, liveUpdates = false)
        session.feedAll(speech)
        session.finish()
        assertHeard(listener.result())
        assertTrue(listener.updates.isEmpty())
    }

    /** The keyboard does this when a key is pressed while someone speaks. */
    @Test
    fun aNewSessionContinuesWhereTheShownWordsEnd() {
        val listener = Listener()
        val session = open(listener, glossary = listOf("printer", "whether", "folder"))
        session.feedAll(speech.copyOf(speech.size / 2))
        val shown = listener.updates.poll(2, TimeUnit.MINUTES)!!
        session.cancel()

        val next = Listener()
        val nextSession = open(next)
        nextSession.feedAll(speech.copyOfRange(shown.coveredSamples.toInt(), speech.size))
        nextSession.finish()
        assertHeard(shown.text + " " + next.result())
    }

    @Test
    fun nothingFollowsACancelAndTheEngineCanBeUsedAgain() {
        val cancelled = Listener()
        open(cancelled).apply {
            feedAll(speech)
            cancel()
            finish()
        }
        val closed = Listener()
        open(closed).feedAll(speech)
        runBlocking {
            engine.close()
            engine.prepare()
        }

        val listener = Listener()
        val session = open(listener)
        session.feedAll(speech)
        session.finish()
        assertHeard(listener.result())
        assertNull(cancelled.results.poll())
        assertNull(closed.results.poll())
    }
}
