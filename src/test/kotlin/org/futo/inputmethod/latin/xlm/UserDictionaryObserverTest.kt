package org.futo.inputmethod.latin.xlm

import org.futo.inputmethod.latin.uix.IMPORTED_WORD_FREQUENCY
import org.junit.Assert.assertEquals
import org.junit.Test

class UserDictionaryObserverTest {
    private fun word(text: String, frequency: Int, locale: String? = "en_US") =
        Word(text, frequency, locale, null)

    @Test
    fun importedWordsAreExcludedFromTheTransformerGlossary() {
        val words = listOf(
            word("imported", IMPORTED_WORD_FREQUENCY),
            word("handadded", 250),
            word("japanese", 1)
        )
        val selected = selectObserverWords(words)
        assertEquals(listOf("handadded", "japanese"), selected.map { it.word })
    }

    @Test
    fun importedWordsDoNotConsumeTheTokenBudget() {
        val imported = (1..300).map { word("imported$it", IMPORTED_WORD_FREQUENCY) }
        val handAdded = (1..5).map { word("hand$it", 250) }
        val selected = selectObserverWords(imported + handAdded)
        assertEquals(5, selected.size)
        assertEquals(handAdded.map { it.word }.toSet(), selected.map { it.word }.toSet())
    }

    @Test
    fun longWordsAreExcluded() {
        val selected = selectObserverWords(listOf(word("a".repeat(64), 250), word("short", 250)))
        assertEquals(listOf("short"), selected.map { it.word })
    }

    @Test
    fun wordsAreSortedByFrequencyAndTrimmedToTokenLimit() {
        val words = (1..100).map { word("word%04d".format(it), 250) }
        val selected = selectObserverWords(words)
        assertEquals(66, selected.size)

        val ordered = selectObserverWords(listOf(word("low", 1), word("high", 250)))
        assertEquals(listOf("high", "low"), ordered.map { it.word })
    }
}
