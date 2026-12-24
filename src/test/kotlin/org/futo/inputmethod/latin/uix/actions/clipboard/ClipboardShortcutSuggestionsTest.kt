package org.futo.inputmethod.latin.uix.actions.clipboard

import org.futo.inputmethod.latin.SuggestedWords
import org.futo.inputmethod.latin.SuggestedWords.SuggestedWordInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class ClipboardShortcutSuggestionsTest {
    private fun wordInfo(word: String, kind: Int) = SuggestedWordInfo(
        word,
        "",
        SuggestedWordInfo.MAX_SCORE,
        kind,
        null,
        SuggestedWordInfo.NOT_AN_INDEX,
        SuggestedWordInfo.NOT_A_CONFIDENCE
    )

    private fun suggestedWords(vararg words: SuggestedWordInfo) = SuggestedWords(
        arrayListOf(*words),
        null,
        null,
        false,
        false,
        false,
        SuggestedWords.INPUT_STYLE_TYPING,
        SuggestedWords.NOT_A_SEQUENCE_NUMBER
    )

    @Test
    fun lookupIsCaseInsensitive() {
        ClipboardShortcutSuggestions.updateShortcuts(mapOf("Addr" to "123 Main Street"))
        assertEquals("123 Main Street", ClipboardShortcutSuggestions.lookup("addr"))
        assertEquals("123 Main Street", ClipboardShortcutSuggestions.lookup("ADDR"))
        assertNull(ClipboardShortcutSuggestions.lookup("other"))
    }

    @Test
    fun updateShortcutsIgnoresBlankEntries() {
        ClipboardShortcutSuggestions.updateShortcuts(mapOf(" " to "text", "key" to ""))
        assertNull(ClipboardShortcutSuggestions.lookup(" "))
        assertNull(ClipboardShortcutSuggestions.lookup("key"))
    }

    @Test
    fun updateShortcutsIgnoresMultiWordKeys() {
        ClipboardShortcutSuggestions.updateShortcuts(mapOf("two words" to "text"))
        assertNull(ClipboardShortcutSuggestions.lookup("two words"))
    }

    @Test
    fun applyToSuggestedWordsInsertsShortcutAfterTypedWord() {
        ClipboardShortcutSuggestions.updateShortcuts(mapOf("addr" to "123 Main Street"))
        val typed = wordInfo("addr", SuggestedWordInfo.KIND_TYPED)
        val correction = wordInfo("address", SuggestedWordInfo.KIND_CORRECTION)
        val original = suggestedWords(typed, correction)

        val result = ClipboardShortcutSuggestions.applyToSuggestedWords(original, "addr")

        assertEquals(3, result.size())
        assertEquals("addr", result.mSuggestedWordInfoList[0].mWord)
        assertEquals("123 Main Street", result.mSuggestedWordInfoList[1].mWord)
        assertEquals(SuggestedWordInfo.KIND_CLIPBOARD_SHORTCUT, result.mSuggestedWordInfoList[1].getKind())
        assertEquals("address", result.mSuggestedWordInfoList[2].mWord)
        assertEquals(false, result.mWillAutoCorrect)
    }

    @Test
    fun applyToSuggestedWordsKeepsOneSpaceClipOutOfAutocorrect() {
        ClipboardShortcutSuggestions.updateShortcuts(mapOf("ben" to "Ben Smith"))
        val typed = wordInfo("ben", SuggestedWordInfo.KIND_TYPED)
        val correction = wordInfo("Ben", SuggestedWordInfo.KIND_CORRECTION)
        val original = SuggestedWords(
            arrayListOf(typed, correction),
            null,
            typed,
            false,
            true,
            false,
            SuggestedWords.INPUT_STYLE_TYPING,
            SuggestedWords.NOT_A_SEQUENCE_NUMBER
        )

        val result = ClipboardShortcutSuggestions.applyToSuggestedWords(original, "ben")

        assertEquals(false, result.mWillAutoCorrect)
        val shortcut = result.mSuggestedWordInfoList[1]
        assertEquals("Ben Smith", shortcut.mWord)
        assertEquals(SuggestedWordInfo.KIND_CLIPBOARD_SHORTCUT, shortcut.getKind())
        assertEquals(SuggestedWordInfo.KIND_CLIPBOARD_SHORTCUT, shortcut.mKindAndFlags)
    }

    @Test
    fun applyToSuggestedWordsPreservesClipTextForCapitalizedTypedWord() {
        ClipboardShortcutSuggestions.updateShortcuts(mapOf("addr" to "addr@example.com"))
        for (typedWord in listOf("Addr", "ADDR")) {
            val typed = wordInfo(typedWord, SuggestedWordInfo.KIND_TYPED)
            val original = suggestedWords(typed)

            val result = ClipboardShortcutSuggestions.applyToSuggestedWords(original, typedWord)

            assertEquals("addr@example.com", result.mSuggestedWordInfoList[1].mWord)
            assertEquals(SuggestedWordInfo.KIND_CLIPBOARD_SHORTCUT, result.mSuggestedWordInfoList[1].getKind())
        }
    }

    @Test
    fun applyToSuggestedWordsLeavesWordsUnchangedWithoutShortcut() {
        ClipboardShortcutSuggestions.updateShortcuts(mapOf("addr" to "123 Main Street"))
        val original = suggestedWords(wordInfo("hello", SuggestedWordInfo.KIND_TYPED))

        val result = ClipboardShortcutSuggestions.applyToSuggestedWords(original, "hello")

        assertSame(original, result)
    }

    @Test
    fun applyToSuggestedWordsSkipsShortcutEqualToTypedWord() {
        ClipboardShortcutSuggestions.updateShortcuts(mapOf("same" to "same"))
        val original = suggestedWords(wordInfo("same", SuggestedWordInfo.KIND_TYPED))

        val result = ClipboardShortcutSuggestions.applyToSuggestedWords(original, "same")

        assertSame(original, result)
    }

    @Test
    fun previewCollapsesWhitespaceAndTruncates() {
        assertEquals("hello world", clipboardShortcutPreview("  hello\n\tworld  "))
        assertEquals("abcdefghij…", clipboardShortcutPreview("abcdefghijklmnopqrstuvwxyz", maxLength = 10))
    }
}
