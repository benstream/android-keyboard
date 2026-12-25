package org.futo.inputmethod.latin.uix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class SwiftKeyWordImportTest {
    private fun parseBytes(
        bytes: ByteArray,
        maxBytes: Long = MAX_SWIFTKEY_FILE_BYTES,
        maxWords: Int = MAX_SWIFTKEY_WORDS
    ) = SwiftKeyWordListParser.parse({ ByteArrayInputStream(bytes) }, maxBytes, maxWords)

    private fun parseText(text: String) = parseBytes(text.toByteArray(Charsets.UTF_8))

    private fun pw(
        word: String,
        locale: String? = "en_US",
        frequency: Int = 250
    ) = PersonalWord(word = word, frequency = frequency, locale = locale, appId = 0, shortcut = null)

    @Test
    fun readsPlainWordsAndKeepsCapitalsAndApostrophes() {
        val result = parseText("Kolkata\nO'Brien\nrock’n’roll\nwell-known\ncafé\nmp3\n")
        assertEquals(
            listOf("Kolkata", "O'Brien", "rock’n’roll", "well-known", "café", "mp3"),
            result.words
        )
        assertEquals("UTF-8", result.encoding)
        assertEquals(SwiftKeyCountLayout.None, result.countLayout)
        assertNull(result.error)
    }

    @Test
    fun readsCrLfAndCrLineEndings() {
        val result = parseText("hello\r\nworld\rfoo\n")
        assertEquals(listOf("hello", "world", "foo"), result.words)
    }

    @Test
    fun readsUtf8WithBom() {
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
            "hello\nworld\n".toByteArray(Charsets.UTF_8)
        val result = parseBytes(bytes)
        assertEquals(listOf("hello", "world"), result.words)
        assertEquals("UTF-8", result.encoding)
    }

    @Test
    fun readsUtf16WithBom() {
        val le = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "hello\nworld\n".toByteArray(Charsets.UTF_16LE)
        val leResult = parseBytes(le)
        assertEquals(listOf("hello", "world"), leResult.words)
        assertEquals("UTF-16LE", leResult.encoding)

        val be = byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + "hello\nworld\n".toByteArray(Charsets.UTF_16BE)
        val beResult = parseBytes(be)
        assertEquals(listOf("hello", "world"), beResult.words)
        assertEquals("UTF-16BE", beResult.encoding)
    }

    @Test
    fun readsUtf16WithoutBom() {
        val le = "hello\nworld\n".toByteArray(Charsets.UTF_16LE)
        val leResult = parseBytes(le)
        assertEquals(listOf("hello", "world"), leResult.words)
        assertEquals("UTF-16LE", leResult.encoding)

        val be = "hello\nworld\n".toByteArray(Charsets.UTF_16BE)
        val beResult = parseBytes(be)
        assertEquals(listOf("hello", "world"), beResult.words)
        assertEquals("UTF-16BE", beResult.encoding)
    }

    @Test
    fun readsWindows1252WhenNotUtf8() {
        val bytes = byteArrayOf(
            'c'.code.toByte(), 'a'.code.toByte(), 'f'.code.toByte(), 0xE9.toByte(), '\n'.code.toByte(),
            'n'.code.toByte(), 'a'.code.toByte(), 0xEF.toByte(), 'v'.code.toByte(), 'e'.code.toByte(), '\n'.code.toByte()
        )
        val result = parseBytes(bytes)
        assertEquals(listOf("café", "naïve"), result.words)
        assertEquals("Windows-1252", result.encoding)
    }

    @Test
    fun readsWindows1252WhenAccentsAppearAfterThePrefix() {
        val ascii = (1..1000).joinToString("\n") { "word$it" }.toByteArray(Charsets.US_ASCII) + "\n".toByteArray(Charsets.US_ASCII)
        val accented = byteArrayOf(
            'c'.code.toByte(), 'a'.code.toByte(), 'f'.code.toByte(), 0xE9.toByte(), '\n'.code.toByte()
        )
        val result = parseBytes(ascii + accented)
        assertEquals("Windows-1252", result.encoding)
        assertEquals(1001, result.words.size)
        assertTrue(result.words.contains("café"))
    }

    @Test
    fun skipsBlankNumbersPhrasesAndJunk() {
        val text = "\n   \n12345\n!!!\nhttps://example.com\na@b.com\n@Meta\n.com\nNew York\n" +
            "a".repeat(49) + "\n" + "b".repeat(48) + "\n"
        val result = parseText(text)
        assertEquals(listOf("b".repeat(48)), result.words)
        assertEquals(2, result.skippedBlank)
        assertEquals(1, result.skippedNumberOnly)
        assertEquals(1, result.skippedPhrase)
        assertEquals(1, result.skippedTooLong)
        assertEquals(5, result.skippedNotWord)
    }

    @Test
    fun dotsInsideWordsAreKept() {
        val result = parseText("Google.com\nexample.com\n.com\ngoogle.\n@Meta\n")
        assertEquals(listOf("Google.com", "example.com"), result.words)
        assertEquals(3, result.skippedNotWord)
    }

    @Test
    fun duplicatesAreSkippedButCaseVariantsAreKept() {
        val result = parseText("Will\nwill\nWill\nO'Brien\nO’Brien\ncafé\ncafe\u0301\n")
        assertEquals(listOf("Will", "will", "O'Brien", "O’Brien", "café"), result.words)
        assertEquals(2, result.duplicateLines)
    }

    @Test
    fun hashWordIsImportedButHashSpaceIsAComment() {
        val result = parseText("#MondayMotivation\n# comment\n#\n# 123\n")
        assertEquals(listOf("#MondayMotivation"), result.words)
        assertEquals(2, result.skippedComment)
        assertEquals(1, result.skippedNotWord)
    }

    @Test
    fun trailingCountsAreStrippedWhenNearlyEveryLineHasOne() {
        val result = parseText("hello 5\nworld 3\niphone 15\n")
        assertEquals(SwiftKeyCountLayout.Trailing, result.countLayout)
        assertEquals(listOf("hello", "world", "iphone"), result.words)
    }

    @Test
    fun plainFileKeepsNumbersInPhrases() {
        val result = parseText("hello\nworld\niphone 15\n")
        assertEquals(SwiftKeyCountLayout.None, result.countLayout)
        assertEquals(listOf("hello", "world"), result.words)
        assertEquals(1, result.skippedPhrase)
    }

    @Test
    fun leadingCountsAreStripped() {
        val result = parseText("5 hello\n3 world\n")
        assertEquals(SwiftKeyCountLayout.Leading, result.countLayout)
        assertEquals(listOf("hello", "world"), result.words)
    }

    @Test
    fun commaCountsAreStripped() {
        val result = parseText("hello,5\nworld, 3\n")
        assertEquals(SwiftKeyCountLayout.Comma, result.countLayout)
        assertEquals(listOf("hello", "world"), result.words)
    }

    @Test
    fun countLayoutNeedsNinetyPercentOfLines() {
        val nineCounts = (1..9).joinToString("\n") { "word$it $it" } + "\nplain\n"
        val r1 = parseText(nineCounts)
        assertEquals(SwiftKeyCountLayout.Trailing, r1.countLayout)
        assertEquals((1..9).map { "word$it" } + "plain", r1.words)

        val eightCounts = (1..8).joinToString("\n") { "word$it $it" } + "\nplain\nother\n"
        val r2 = parseText(eightCounts)
        assertEquals(SwiftKeyCountLayout.None, r2.countLayout)
        assertEquals(listOf("plain", "other"), r2.words)
        assertEquals(8, r2.skippedPhrase)
    }

    @Test
    fun singleLineIsNotEnoughToDecideCounts() {
        val result = parseText("iphone 15\n")
        assertEquals(SwiftKeyCountLayout.None, result.countLayout)
        assertEquals(emptyList<String>(), result.words)
        assertEquals(1, result.skippedPhrase)
    }

    @Test
    fun commentLinesDoNotCountTowardLayout() {
        val result = parseText("# comment\n# another\nhello 5\nworld 3\n")
        assertEquals(SwiftKeyCountLayout.Trailing, result.countLayout)
        assertEquals(listOf("hello", "world"), result.words)
        assertEquals(2, result.skippedComment)
    }

    @Test
    fun emptyFileHasNoWordsAndNoError() {
        val result = parseText("")
        assertEquals(emptyList<String>(), result.words)
        assertNull(result.error)
    }

    @Test
    fun rejectsBinaryAndTypingModel() {
        val binary = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x00, 0x00, 0x00, 0x00)
        assertEquals(SwiftKeyWordListError.NotText, parseBytes(binary).error)

        val flue = "flue".toByteArray(Charsets.ISO_8859_1) + ByteArray(64)
        assertEquals(SwiftKeyWordListError.TypingModelNotSupported, parseBytes(flue).error)

        val dynamic = "Dynamic language model created in DynamicTermModel\n".toByteArray(Charsets.UTF_8)
        assertEquals(SwiftKeyWordListError.TypingModelNotSupported, parseBytes(dynamic).error)
    }

    @Test
    fun enforcesSizeAndWordLimits() {
        val big = "hello\n".repeat(100)
        val tooBig = parseBytes(big.toByteArray(Charsets.UTF_8), maxBytes = 10)
        assertEquals(SwiftKeyWordListError.FileTooLarge, tooBig.error)

        val tooMany = parseBytes("one\ntwo\nthree\n".toByteArray(Charsets.UTF_8), maxWords = 2)
        assertEquals(SwiftKeyWordListError.TooManyWords, tooMany.error)
    }

    @Test
    fun sniffDetectsTextTypingModelAndBinary() {
        assertEquals(
            SwiftKeyWordListSniff.Text,
            SwiftKeyWordListParser.sniff(ByteArrayInputStream("hello\n".toByteArray(Charsets.UTF_8)))
        )
        assertEquals(
            SwiftKeyWordListSniff.TypingModel,
            SwiftKeyWordListParser.sniff(ByteArrayInputStream("flue".toByteArray(Charsets.ISO_8859_1) + ByteArray(16)))
        )
        assertEquals(
            SwiftKeyWordListSniff.Binary,
            SwiftKeyWordListParser.sniff(ByteArrayInputStream(byteArrayOf(0, 1, 2, 3, 0, 0)))
        )
    }

    @Test
    fun usableWordRules() {
        assertTrue(isUsableWord("Kolkata"))
        assertTrue(isUsableWord("O'Brien"))
        assertTrue(isUsableWord("rock’n’roll"))
        assertTrue(isUsableWord("well-known"))
        assertTrue(isUsableWord("café"))
        assertTrue(isUsableWord("mp3"))
        assertTrue(isUsableWord("#MondayMotivation"))
        assertTrue(isUsableWord("AT&T"))
        assertTrue(isUsableWord("C++"))
        assertTrue(isUsableWord("Google.com"))
        assertTrue(isUsableWord("example.com"))
        assertTrue(isUsableWord("a".repeat(48)))
        assertFalse(isUsableWord(""))
        assertFalse(isUsableWord("123"))
        assertFalse(isUsableWord("!!!"))
        assertFalse(isUsableWord("https://example.com"))
        assertFalse(isUsableWord("a@b.com"))
        assertFalse(isUsableWord("@Meta"))
        assertFalse(isUsableWord(".com"))
        assertFalse(isUsableWord("google."))
        assertFalse(isUsableWord("a".repeat(49)))
    }

    @Test
    fun planSkipsWordsAlreadyPresentInSameLanguage() {
        val existing = listOf(
            pw("Kolkata"),
            pw("Will"),
            pw("Mumbai", locale = null),
            pw("Delhi", locale = "en"),
            pw("Paris", locale = "fr")
        )
        val plan = planSwiftKeyImport(
            listOf("Kolkata", "will", "Mumbai", "Delhi", "Paris", "Newword"),
            existing,
            "en_US"
        )
        assertEquals(listOf("will", "Paris", "Newword"), plan.toAdd)
        assertEquals(3, plan.alreadyPresent)
    }

    @Test
    fun planDoesNotTreatMoreSpecificExistingLocaleAsDuplicate() {
        val existing = listOf(pw("Kolkata", locale = "en_US"))
        val plan = planSwiftKeyImport(listOf("Kolkata"), existing, "en")
        assertEquals(listOf("Kolkata"), plan.toAdd)
        assertEquals(0, plan.alreadyPresent)
    }

    @Test
    fun planDeduplicatesWithinInput() {
        val plan = planSwiftKeyImport(listOf("alpha", "alpha"), emptyList(), "en_US")
        assertEquals(listOf("alpha"), plan.toAdd)
        assertEquals(1, plan.alreadyPresent)
    }

    @Test
    fun importedMarkerIsDistinctFromHandAddedFrequencies() {
        assertEquals(197, IMPORTED_WORD_FREQUENCY)
        assertTrue(isImportedPersonalWord(pw("word", frequency = IMPORTED_WORD_FREQUENCY)))
        assertFalse(isImportedPersonalWord(pw("word", frequency = 250)))
        assertFalse(isImportedPersonalWord(pw("word", frequency = 1)))
        val words = listOf(
            pw("a", frequency = IMPORTED_WORD_FREQUENCY),
            pw("b", frequency = 250),
            pw("c", frequency = IMPORTED_WORD_FREQUENCY, locale = "fr")
        )
        assertEquals(2, countImportedWords(words))
        assertEquals(1, countImportedWords(words, "en_US"))
        assertEquals(1, countImportedWords(words, "fr"))
    }
}
