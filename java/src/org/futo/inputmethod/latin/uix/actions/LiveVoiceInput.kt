package org.futo.inputmethod.latin.uix.actions

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.futo.inputmethod.engine.general.ActionInputTransactionIME
import org.futo.inputmethod.engine.general.LiveInput
import org.futo.inputmethod.event.Event
import org.futo.inputmethod.latin.InputConnectionUtil
import org.futo.inputmethod.latin.LatinIME
import org.futo.inputmethod.latin.R
import org.futo.inputmethod.latin.common.Constants
import org.futo.inputmethod.latin.settings.Settings
import org.futo.inputmethod.latin.uix.ENABLE_SOUND
import org.futo.inputmethod.latin.uix.KeyboardManagerForAction
import org.futo.inputmethod.latin.uix.LIVE_VOICE_TEXT
import org.futo.inputmethod.latin.uix.ResourceHelper
import org.futo.inputmethod.latin.uix.getSetting
import org.futo.inputmethod.latin.uix.isDirectBootUnlocked
import org.futo.inputmethod.latin.uix.utils.ModelOutputSanitizer
import org.futo.inputmethod.latin.utils.InputTypeUtils
import org.futo.voiceinput.shared.AudioRecognizer
import org.futo.voiceinput.shared.AudioRecognizerSettings
import org.futo.voiceinput.shared.ModelDoesNotExistException
import org.futo.voiceinput.shared.engine.SpeechConfig
import org.futo.voiceinput.shared.ggml.InvalidModelException
import org.futo.voiceinput.shared.live.DictationBox
import org.futo.voiceinput.shared.live.DictationPhase
import org.futo.voiceinput.shared.live.LiveDictation
import org.futo.voiceinput.shared.live.MainThread
import org.futo.voiceinput.shared.types.AudioRecognizerListener
import org.futo.voiceinput.shared.types.InferenceState
import org.futo.voiceinput.shared.types.Language
import org.futo.voiceinput.shared.types.MagnitudeState
import org.futo.voiceinput.shared.types.ModelLoader
import org.futo.voiceinput.shared.ui.MicrophoneDeviceState
import java.util.Locale

enum class LiveVoiceStatus {
    Listening,
    MicrophoneBlocked,
    Finishing
}

/** Voice input that keeps the keyboard open and writes the words into the text box while listening. */
class LiveVoiceInput(
    private val latinIME: LatinIME,
    private val manager: KeyboardManagerForAction,
    private val persistentState: () -> VoiceInputPersistentState,
    private val openVoiceWindow: () -> Unit
) : LiveInput {
    private val mutableStatus = mutableStateOf<LiveVoiceStatus?>(null)

    /** Null while the microphone is off and nothing more will be written. */
    val status: State<LiveVoiceStatus?> = mutableStatus

    val isActive: Boolean get() = dictation != null

    private var dictation: LiveDictation? = null
    private var recognizer: AudioRecognizer? = null
    private val box = TextBox()

    /** Starts or stops. Returns false if the voice window has to be used here. */
    fun onMicrophoneTapped(): Boolean {
        dictation?.let {
            it.finish()
            return true
        }

        if (!latinIME.isDirectBootUnlocked || !latinIME.getSetting(LIVE_VOICE_TEXT) || !canWriteHere()) return false
        if (latinIME.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return false

        val locales = manager.getActiveLocales()
        val model = ResourceHelper.tryFindingVoiceInputModelForLocale(latinIME, locales.firstOrNull() ?: Locale.ROOT)
            ?: return false

        return start(model, locales)
    }

    /** Stops the microphone at once. The words shown so far stay. */
    fun stopNow() {
        dictation?.stopNow()
    }

    fun finish() {
        dictation?.finish()
    }

    private fun start(model: ModelLoader, locales: List<Locale>): Boolean {
        val state = persistentState()
        val settings = loadRecognizerSettings(latinIME, state, model, locales)
        val dictation = LiveDictation(box, HandlerMainThread, ::onPhase)
        val recognizer = try {
            AudioRecognizer(
                context = latinIME,
                lifecycleScope = latinIME.lifecycleScope,
                modelManager = state.modelManager,
                listener = RecorderListener(state),
                settings = AudioRecognizerSettings(
                    modelRunConfiguration = settings.modelRunConfiguration,
                    decodingConfiguration = settings.decodingConfiguration,
                    recordingConfiguration = settings.recordingConfiguration
                ),
                onAudio = dictation::feed
            )
        } catch (_: ModelDoesNotExistException) {
            return false
        }

        this.dictation = dictation
        this.recognizer = recognizer
        mutableStatus.value = LiveVoiceStatus.Listening
        latinIME.imeManager.liveInput = this
        latinIME.registerReceiver(screenOffReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF))
        latinIME.window.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        try {
            recognizer.start()
        } catch (_: IllegalStateException) {
            dictation.stopNow()
            return false
        }
        if (this.dictation !== dictation) return true

        manager.announce(latinIME.getString(R.string.live_voice_listening))
        loadEngine(dictation, state, model, SpeechConfig(
            languages = settings.decodingConfiguration.languages,
            glossary = settings.decodingConfiguration.glossary,
            suppressSymbols = settings.decodingConfiguration.suppressSymbols,
            liveUpdates = true
        ))
        return true
    }

    private fun loadEngine(
        dictation: LiveDictation, state: VoiceInputPersistentState, model: ModelLoader, config: SpeechConfig
    ) = latinIME.lifecycleScope.launch(Dispatchers.Main) {
        try {
            val engine = state.speechEngineFor(model)
            withContext(Dispatchers.Default) { engine.prepare() }
            dictation.start(engine, config)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (this@LiveVoiceInput.dictation !== dictation) return@launch
            dictation.stopNow()
            if (e is InvalidModelException) {
                openVoiceWindow()
            } else {
                Toast.makeText(latinIME, R.string.live_voice_model_error, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun onPhase(phase: DictationPhase) {
        when (phase) {
            DictationPhase.Listening -> {}
            DictationPhase.Finishing -> {
                recognizer?.reset()
                mutableStatus.value = LiveVoiceStatus.Finishing
            }
            DictationPhase.Ended -> {
                recognizer?.reset()
                recognizer = null
                dictation = null
                latinIME.imeManager.liveInput = null
                latinIME.unregisterReceiver(screenOffReceiver)
                latinIME.window.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                mutableStatus.value = null
            }
        }
    }

    private fun canWriteHere(): Boolean {
        val inputType = latinIME.currentInputEditorInfo?.inputType ?: return false
        return latinIME.imeManager.isInInput
                && !latinIME.isInputConnectionOverridden
                && latinIME.currentInputConnection != null
                && inputType and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT
                && !InputTypeUtils.isPasswordInputType(inputType)
                && !InputTypeUtils.isVisiblePasswordInputType(inputType)
    }

    override fun beforeEvent(event: Event): Boolean {
        val dictation = dictation ?: return false
        when (event.mKeyCode) {
            // The microphone was already started or stopped before this event is sent.
            Constants.CODE_SHORTCUT -> return true
            VoiceInputAction.keyCode, SystemVoiceInputAction.keyCode -> {
                dictation.finish()
                return true
            }
            in keysThatWriteNothing -> return box.isOpen
        }

        recognizer?.quietLimit?.onActivity()
        val leavesText = event.mCodePoint == Constants.CODE_ENTER
                || event.mKeyCode == Constants.CODE_ACTION_NEXT
                || event.mKeyCode == Constants.CODE_ACTION_PREVIOUS
        return dictation.beforeKey(leavesText) {
            latinIME.imeManager.getActiveIME(Settings.getInstance().current).onEvent(event)
        }
    }

    override fun beforeGesture() {
        recognizer?.quietLimit?.onActivity()
        dictation?.beforeGesture()
    }

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        dictation?.onSelectionChanged(selStart, selEnd)
    }

    override fun onInputRestarted() {
        if (canWriteHere()) dictation?.onBoxReplaced() else stopNow()
    }

    override fun onInputFinished() = stopNow()

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) = stopNow()
    }

    private inner class TextBox : DictationBox {
        private var transaction: ActionInputTransactionIME? = null
        private var newestText = ""

        val isOpen: Boolean get() = transaction != null

        override fun open(): Boolean {
            if (!canWriteHere()) return false
            transaction = latinIME.imeManager.createInputTransaction(live = true)
            return true
        }

        override fun show(text: String): String {
            val transaction = transaction ?: return ""
            if (text != newestText) recognizer?.quietLimit?.onActivity()
            newestText = text
            return ModelOutputSanitizer.sanitize(text, transaction.textContext).also(transaction::updatePartial)
        }

        override fun commit(text: String) {
            val transaction = transaction ?: return
            val sanitized = ModelOutputSanitizer.sanitize(text, transaction.textContext)
            this.transaction = null
            if (sanitized.isEmpty()) transaction.keepPartial() else transaction.commit(sanitized)
            manager.announce(sanitized)
        }

        override fun keepShown() {
            val transaction = transaction ?: return
            this.transaction = null
            transaction.keepPartial()
        }

        override fun flushReports() = latinIME.imeManager.ensureUpdateSelectionFinished()

        override fun isSameBox(): Boolean = transaction?.isSameBox() ?: true

        override fun isEmpty(): Boolean {
            val connection = latinIME.currentInputConnection ?: return true
            return connection.getTextBeforeCursor(1, 0)?.isEmpty() == true
                    && connection.getTextAfterCursor(1, 0)?.isEmpty() == true
        }

        override fun textBeforeCursor(length: Int): CharSequence? =
            latinIME.currentInputConnection?.getTextBeforeCursor(length, 0)

        override fun selection(): Pair<Int, Int>? =
            latinIME.currentInputConnection?.let { InputConnectionUtil.extractSelection(it) }?.takeIf { it.first >= 0 }
    }

    private inner class RecorderListener(private val state: VoiceInputPersistentState) : AudioRecognizerListener {
        override fun recordingStarted(device: MicrophoneDeviceState) {
            if (latinIME.getSetting(ENABLE_SOUND)) state.soundPlayer?.playStartSound()
        }

        override fun updateMagnitude(magnitude: Float, state: MagnitudeState) {
            if (dictation?.phase != DictationPhase.Listening) return
            mutableStatus.value = when (state) {
                MagnitudeState.MIC_MAY_BE_BLOCKED -> LiveVoiceStatus.MicrophoneBlocked
                else -> LiveVoiceStatus.Listening
            }
        }

        override fun processing() = finish()

        override fun needPermission(onResult: (Boolean) -> Unit) {
            stopNow()
            openVoiceWindow()
        }

        override fun loading() {}
        override fun cancelled() {}
        override fun finished(result: String) {}
        override fun languageDetected(language: Language) {}
        override fun partialResult(result: String) {}
        override fun decodingStatus(status: InferenceState) {}
        override fun modelLoadingFailed() {}
    }

    private object HandlerMainThread : MainThread {
        private val handler = Handler(Looper.getMainLooper())

        override fun post(block: () -> Unit) {
            handler.post(block)
        }

        override fun postDelayed(delayMs: Long, block: () -> Unit): () -> Unit {
            val runnable = Runnable(block)
            handler.postDelayed(runnable, delayMs)
            return { handler.removeCallbacks(runnable) }
        }
    }

    private companion object {
        val keysThatWriteNothing = setOf(
            Constants.CODE_SHIFT,
            Constants.CODE_CAPSLOCK,
            Constants.CODE_SWITCH_ALPHA_SYMBOL,
            Constants.CODE_SYMBOL_SHIFT,
            Constants.CODE_ALPHA_FROM_EMOJI,
            Constants.CODE_TO_NUMBER_LAYOUT,
            Constants.CODE_TO_ALT_0_LAYOUT,
            Constants.CODE_TO_ALT_1_LAYOUT,
            Constants.CODE_TO_ALT_2_LAYOUT,
            Constants.CODE_TO_ALPHA_0_LAYOUT,
            Constants.CODE_TO_ALPHA_1_LAYOUT,
            Constants.CODE_TO_ALPHA_2_LAYOUT,
            Constants.CODE_TO_ALPHA_3_LAYOUT,
            Constants.CODE_UNSPECIFIED
        )
    }
}
