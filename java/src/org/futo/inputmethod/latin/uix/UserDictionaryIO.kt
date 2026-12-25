package org.futo.inputmethod.latin.uix

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.UserDictionary
import org.futo.inputmethod.latin.localeFromString

class UserDictionaryIO(val context: Context) {
    private val contentResolver = context.applicationContext.contentResolver
    private val uri: Uri = UserDictionary.Words.CONTENT_URI

    fun get(): List<PersonalWord> {
        val result = mutableListOf<PersonalWord>()
        val projection = arrayOf(UserDictionary.Words.WORD, UserDictionary.Words.FREQUENCY, UserDictionary.Words.LOCALE, UserDictionary.Words.APP_ID, UserDictionary.Words.SHORTCUT)
        val cursor: Cursor? = contentResolver.query(uri, projection, null, null, null)

        cursor?.use {
            val wordColumn = it.getColumnIndex(UserDictionary.Words.WORD)
            val frequencyColumn = it.getColumnIndex(UserDictionary.Words.FREQUENCY)
            val localeColumn = it.getColumnIndex(UserDictionary.Words.LOCALE)
            val appIdColumn = it.getColumnIndex(UserDictionary.Words.APP_ID)
            val shortcutColumn = it.getColumnIndex(UserDictionary.Words.SHORTCUT)

            while (it.moveToNext()) {
                val word = it.getString(wordColumn)
                val frequency = it.getInt(frequencyColumn)
                val locale = it.getString(localeColumn)
                val appId = it.getInt(appIdColumn)
                val shortcut = it.getString(shortcutColumn)
                result.add(PersonalWord(
                        word,
                        frequency,
                        locale,
                        appId,
                        shortcut
                    ))
            }
        }

        return result
    }

    fun put(from: List<PersonalWord>, clear: Boolean = false) {
        if(clear) {
            contentResolver.delete(uri, null, null)
        }

        val existing = get().map { wordLocaleKey(it.word, it.locale) }.toMutableSet()
        from.forEach {
            val key = wordLocaleKey(it.word, it.locale)
            if (existing.add(key)) {
                UserDictionary.Words.addWord(
                    context,
                    it.word,
                    it.frequency,
                    it.shortcut,
                    it.locale?.let { locale -> localeFromString(locale) }
                )
            }
        }
    }

    fun addImportedWord(word: String, locale: String?): Boolean {
        val values = ContentValues().apply {
            put(UserDictionary.Words.WORD, word)
            put(UserDictionary.Words.FREQUENCY, IMPORTED_WORD_FREQUENCY)
            put(UserDictionary.Words.LOCALE, locale)
            put(UserDictionary.Words.SHORTCUT, null as String?)
        }
        return try {
            contentResolver.insert(uri, values) != null
        } catch (_: Exception) {
            false
        }
    }

    fun countImported(locale: String? = null): Int = countImportedWords(get(), locale)

    fun removeImported(locale: String? = null): Int {
        val selection = StringBuilder("${UserDictionary.Words.FREQUENCY} = ?")
        val args = mutableListOf(IMPORTED_WORD_FREQUENCY.toString())
        if (locale != null) {
            selection.append(" AND ${UserDictionary.Words.LOCALE} = ?")
            args.add(locale)
        }
        return try {
            contentResolver.delete(uri, selection.toString(), args.toTypedArray())
        } catch (_: Exception) {
            val imported = get().filter {
                it.frequency == IMPORTED_WORD_FREQUENCY &&
                    (locale == null || normalizeLocale(it.locale) == normalizeLocale(locale))
            }
            var removed = 0
            imported.forEach { word ->
                val where = StringBuilder("${UserDictionary.Words.WORD} = ? AND ${UserDictionary.Words.FREQUENCY} = ?")
                val whereArgs = mutableListOf(word.word, IMPORTED_WORD_FREQUENCY.toString())
                if (word.locale != null) {
                    where.append(" AND ${UserDictionary.Words.LOCALE} = ?")
                    whereArgs.add(word.locale)
                } else {
                    where.append(" AND ${UserDictionary.Words.LOCALE} IS NULL")
                }
                try {
                    removed += contentResolver.delete(uri, where.toString(), whereArgs.toTypedArray())
                } catch (_: Exception) { }
            }
            removed
        }
    }

    fun remove(words: List<PersonalWord>) {
        words.forEach {
            if(it.locale != null) {
                val where =
                    UserDictionary.Words.WORD + " = ? AND " + UserDictionary.Words.LOCALE + " = ?"
                val args = arrayOf(it.word, it.locale)
                contentResolver.delete(uri, where, args)
            } else {
                val where = UserDictionary.Words.WORD + "=?"
                val args = arrayOf(it.word)
                contentResolver.delete(uri, where, args)
            }
        }
    }
}
