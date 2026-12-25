package org.futo.voiceinput.shared.engine

import org.futo.voiceinput.shared.types.Language

data class SpeechConfig(
    val languages: Set<Language>,
    val glossary: List<String>,
    val suppressSymbols: Boolean,
    /** When false, nothing is recognised until [SpeechSession.finish] and onUpdate is never called. */
    val liveUpdates: Boolean
)

interface SpeechEngine {
    /** Loads the model. Safe to call again, and needed again after [close]. */
    suspend fun prepare()

    fun open(config: SpeechConfig, listener: SpeechListener): SpeechSession

    /** Cancels open sessions and frees the model. */
    suspend fun close()
}

/** None of these wait for recognition, so they can be called from the main or recording thread. */
interface SpeechSession {
    /** Takes 16 kHz mono audio in order. The array is copied. Ignored after [finish] or [cancel]. */
    fun feed(samples: FloatArray)

    /** Exactly one onFinal or onError follows, and no more onUpdate, unless [cancel] is called. */
    fun finish()

    /** Nothing follows. */
    fun cancel()
}

/**
 * Called on an engine thread, one call at a time. Return quickly and never wait for the main thread,
 * because [SpeechSession.finish] and [SpeechSession.cancel] wait for a call that is in progress.
 */
interface SpeechListener {
    /** [text] is all text of this session so far, for its first [coveredSamples] samples. */
    fun onUpdate(text: String, coveredSamples: Long)
    fun onFinal(text: String)
    fun onError(error: Throwable)
}
