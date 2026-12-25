package org.futo.inputmethod.latin.xlm

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.UserDictionary
import android.database.Cursor
import android.util.Log
import org.futo.inputmethod.latin.Subtypes
import org.futo.inputmethod.latin.uix.IMPORTED_WORD_FREQUENCY
import org.futo.inputmethod.latin.uix.UserDictionaryImportState
import java.util.Locale

data class Word(val word: String, val frequency: Int, val locale: String?, val shortcut: String?)

fun selectObserverWords(words: List<Word>): List<Word> {
    val eligible = words.filter { it.word.length < 64 && it.frequency != IMPORTED_WORD_FREQUENCY }
    val sorted = eligible.sortedByDescending { it.frequency }
    var approxNumTokens = 0
    var cutoffIndex = -1
    for (index in sorted.indices) {
        approxNumTokens += (4 + sorted[index].word.length) / 4
        if (approxNumTokens > 200) {
            cutoffIndex = index
            break
        }
    }
    return if (cutoffIndex != -1) sorted.subList(0, cutoffIndex) else sorted
}

class UserDictionaryObserver(context: Context) {
    private val contentResolver = context.applicationContext.contentResolver
    private val uri: Uri = UserDictionary.Words.CONTENT_URI
    private val handler = Handler(Looper.getMainLooper())
    private var words = mutableListOf<Word>()

    private val updateRunnable = Runnable { runScheduledUpdate() }

    private val contentObserver = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) {
            super.onChange(selfChange)
            scheduleUpdate()
        }
    }

    init {
        try {
            contentResolver.registerContentObserver(uri, true, contentObserver)
        } catch(_: Exception) { }
        updateWords()
    }

    private fun scheduleUpdate() {
        handler.removeCallbacks(updateRunnable)
        handler.postDelayed(updateRunnable, UPDATE_DEBOUNCE_MS)
    }

    private fun runScheduledUpdate() {
        if (UserDictionaryImportState.isImporting) {
            handler.postDelayed(updateRunnable, UPDATE_DEBOUNCE_MS)
        } else {
            updateWords()
        }
    }

    fun getWords(locales: List<Locale>): List<Word> = words.filter {
        if(it.locale == null) {
            true
        } else {
            val locale = Subtypes.getLocale(it.locale)
            locales.any { it.language == locale.language }
        }
    }

    internal fun updateWords() {
        val projection = arrayOf(
            UserDictionary.Words.WORD,
            UserDictionary.Words.FREQUENCY,
            UserDictionary.Words.LOCALE,
            UserDictionary.Words.SHORTCUT)
        val cursor: Cursor? = contentResolver.query(uri, projection, null, null, null)

        val collected = mutableListOf<Word>()

        cursor?.use {
            val wordColumn = it.getColumnIndex(UserDictionary.Words.WORD)
            val frequencyColumn = it.getColumnIndex(UserDictionary.Words.FREQUENCY)
            val localeColumn = it.getColumnIndex(UserDictionary.Words.LOCALE)
            val shortcutColumn = it.getColumnIndex(UserDictionary.Words.SHORTCUT)

            while (it.moveToNext()) {
                val word = it.getString(wordColumn)
                val frequency = it.getInt(frequencyColumn)
                val locale = it.getString(localeColumn)
                val shortcut = it.getString(shortcutColumn)

                collected.add(Word(word, frequency, locale, shortcut))
            }
        }

        val eligibleCount = collected.count { it.word.length < 64 && it.frequency != IMPORTED_WORD_FREQUENCY }
        val selected = selectObserverWords(collected)
        if (selected.size < eligibleCount) {
            Log.w("UserDictionaryObserver", "User Dictionary is being trimmed to ${selected.size} / $eligibleCount due to reaching num token limit")
        }
        words = selected.toMutableList()
    }

    fun unregister() {
        handler.removeCallbacks(updateRunnable)
        try {
            contentResolver.unregisterContentObserver(contentObserver)
        } catch(_: Exception) { }
    }

    companion object {
        private const val UPDATE_DEBOUNCE_MS = 400L
    }
}
