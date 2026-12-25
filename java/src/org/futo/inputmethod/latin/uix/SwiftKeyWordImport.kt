package org.futo.inputmethod.latin.uix

import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.io.Reader
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.text.Normalizer
import java.util.Locale

const val IMPORTED_WORD_FREQUENCY = 197
const val MAX_IMPORTED_WORD_LENGTH = 48
const val MAX_SWIFTKEY_FILE_BYTES = 32L * 1024 * 1024
const val MAX_SWIFTKEY_WORDS = 200_000

private const val SNIFF_BYTES = 4096
private const val MAX_LINE_CHARS = 512
private const val MIN_UTF16_NULS = 4
private const val MIN_LINES_FOR_COUNT_LAYOUT = 2
private const val COUNT_LAYOUT_PERCENT = 90

object UserDictionaryImportState {
    @Volatile
    var isImporting: Boolean = false
}

sealed class SwiftKeyWordListError {
    object FileTooLarge : SwiftKeyWordListError()
    object TooManyWords : SwiftKeyWordListError()
    object TypingModelNotSupported : SwiftKeyWordListError()
    object NotText : SwiftKeyWordListError()
    object ReadFailed : SwiftKeyWordListError()
}

enum class SwiftKeyCountLayout(val label: String) {
    None("none"),
    Trailing("trailing"),
    Leading("leading"),
    Comma("comma")
}

data class SwiftKeyWordListParseResult(
    val words: List<String>,
    val totalLines: Int,
    val duplicateLines: Int,
    val skippedBlank: Int,
    val skippedComment: Int,
    val skippedNumberOnly: Int,
    val skippedTooLong: Int,
    val skippedPhrase: Int,
    val skippedNotWord: Int,
    val encoding: String,
    val countLayout: SwiftKeyCountLayout,
    val error: SwiftKeyWordListError? = null
) {
    val skipped: Int
        get() = duplicateLines + skippedBlank + skippedComment + skippedNumberOnly +
            skippedTooLong + skippedPhrase + skippedNotWord

    companion object {
        fun failure(
            error: SwiftKeyWordListError,
            encoding: String = "unknown",
            countLayout: SwiftKeyCountLayout = SwiftKeyCountLayout.None
        ) = SwiftKeyWordListParseResult(
            words = emptyList(),
            totalLines = 0,
            duplicateLines = 0,
            skippedBlank = 0,
            skippedComment = 0,
            skippedNumberOnly = 0,
            skippedTooLong = 0,
            skippedPhrase = 0,
            skippedNotWord = 0,
            encoding = encoding,
            countLayout = countLayout,
            error = error
        )
    }
}

data class SwiftKeyImportPlan(
    val toAdd: List<String>,
    val alreadyPresent: Int
)

enum class SwiftKeyWordListSniff {
    TypingModel,
    Text,
    Binary
}

fun normalizeWordForCompare(word: String): String = Normalizer.normalize(word, Normalizer.Form.NFC)

fun normalizeLocale(locale: String?): String? =
    locale?.trim()?.takeIf { it.isNotEmpty() }?.replace('-', '_')?.lowercase(Locale.ROOT)

fun wordLocaleKey(word: String, locale: String?): Pair<String, String?> =
    normalizeWordForCompare(word) to normalizeLocale(locale)

fun localesOverlap(existing: String?, target: String?): Boolean {
    val e = normalizeLocale(existing)
    val t = normalizeLocale(target)
    if (e == null) return true
    if (t == null) return true
    if (e == t) return true
    return t.startsWith("${e}_")
}

fun isUsableWord(word: String): Boolean {
    if (word.isEmpty() || word.length > MAX_IMPORTED_WORD_LENGTH) return false
    var hasLetter = false
    var i = 0
    while (i < word.length) {
        val cp = word.codePointAt(i)
        val type = Character.getType(cp)
        when {
            Character.isLetter(cp) -> hasLetter = true
            type == Character.NON_SPACING_MARK.toInt() ||
                type == Character.COMBINING_SPACING_MARK.toInt() ||
                type == Character.ENCLOSING_MARK.toInt() -> Unit
            Character.isDigit(cp) -> Unit
            cp == '\''.code || cp == '’'.code || cp == '-'.code ||
                cp == '&'.code || cp == '+'.code || cp == '#'.code -> Unit
            else -> return false
        }
        i += Character.charCount(cp)
    }
    return hasLetter
}

fun isImportedPersonalWord(word: PersonalWord): Boolean = word.frequency == IMPORTED_WORD_FREQUENCY

fun countImportedWords(words: List<PersonalWord>, locale: String? = null): Int = words.count {
    it.frequency == IMPORTED_WORD_FREQUENCY &&
        (locale == null || normalizeLocale(it.locale) == normalizeLocale(locale))
}

fun planSwiftKeyImport(
    parsedWords: List<String>,
    existing: List<PersonalWord>,
    targetLocale: String?
): SwiftKeyImportPlan {
    val existingLocalesByWord = HashMap<String, MutableList<String?>>()
    for (word in existing) {
        val key = normalizeWordForCompare(word.word)
        existingLocalesByWord.getOrPut(key) { ArrayList() }.add(word.locale)
    }
    val toAdd = ArrayList<String>()
    var alreadyPresent = 0
    for (word in parsedWords) {
        val key = normalizeWordForCompare(word)
        val locales = existingLocalesByWord[key]
        if (locales != null && locales.any { localesOverlap(it, targetLocale) }) {
            alreadyPresent++
        } else {
            toAdd.add(word)
            existingLocalesByWord.getOrPut(key) { ArrayList() }.add(targetLocale)
        }
    }
    return SwiftKeyImportPlan(toAdd, alreadyPresent)
}

object SwiftKeyWordListParser {
    fun sniff(input: InputStream): SwiftKeyWordListSniff {
        val buffered = if (input is BufferedInputStream) input else BufferedInputStream(input, 8192)
        val prefix = ByteArray(SNIFF_BYTES)
        var length = 0
        try {
            buffered.mark(SNIFF_BYTES + 4)
            while (length < prefix.size) {
                val n = buffered.read(prefix, length, prefix.size - length)
                if (n < 0) break
                length += n
            }
            buffered.reset()
        } catch (_: Exception) {
            return SwiftKeyWordListSniff.Binary
        }
        if (isTypingModel(prefix, length)) return SwiftKeyWordListSniff.TypingModel
        val detected = detectEncoding(prefix, length)
        val isUtf16 = detected.charset == Charsets.UTF_16LE || detected.charset == Charsets.UTF_16BE
        if (!isUtf16 && looksBinary(prefix, length)) return SwiftKeyWordListSniff.Binary
        return SwiftKeyWordListSniff.Text
    }

    fun parse(
        input: InputStream,
        maxBytes: Long = MAX_SWIFTKEY_FILE_BYTES,
        maxWords: Int = MAX_SWIFTKEY_WORDS
    ): SwiftKeyWordListParseResult {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0L
        try {
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                total += n
                if (total > maxBytes) {
                    return SwiftKeyWordListParseResult.failure(SwiftKeyWordListError.FileTooLarge)
                }
                out.write(buffer, 0, n)
            }
        } catch (_: Exception) {
            return SwiftKeyWordListParseResult.failure(SwiftKeyWordListError.ReadFailed)
        }
        val bytes = out.toByteArray()
        return parse({ ByteArrayInputStream(bytes) }, maxBytes, maxWords)
    }

    fun parse(
        openInput: () -> InputStream,
        maxBytes: Long = MAX_SWIFTKEY_FILE_BYTES,
        maxWords: Int = MAX_SWIFTKEY_WORDS
    ): SwiftKeyWordListParseResult {
        val detected = when (val d = detectStream(openInput, maxBytes)) {
            is StreamDetection.Failed -> return SwiftKeyWordListParseResult.failure(d.error, d.encoding)
            is StreamDetection.Ok -> d
        }
        val layout = when (val l = detectCountLayout(openInput, detected, maxBytes)) {
            is LayoutPass.Failed -> return SwiftKeyWordListParseResult.failure(l.error, detected.name)
            is LayoutPass.Ok -> l.layout
        }

        var skippedBlank = 0
        var skippedComment = 0
        var skippedNumberOnly = 0
        var skippedTooLong = 0
        var skippedPhrase = 0
        var skippedNotWord = 0
        var duplicateLines = 0
        var totalLines = 0
        val words = ArrayList<String>()
        val seen = HashSet<String>()

        var reader: BoundedLineReader? = null
        try {
            val lineReader = openLineReader(openInput, detected, maxBytes)
            reader = lineReader
            while (true) {
                val next = lineReader.nextLine()
                if (next is LineRead.Eof) break
                val line = next as LineRead.Line
                totalLines++
                if (line.truncated) {
                    skippedTooLong++
                    continue
                }
                val trimmed = line.text.trim { it.isWhitespace() || it == '\uFEFF' || it == '\u200B' }
                if (trimmed.isEmpty()) {
                    skippedBlank++
                    continue
                }
                if (isCommentLine(trimmed)) {
                    skippedComment++
                    continue
                }
                val candidate = extractCandidate(trimmed, layout)
                if (candidate.isEmpty()) {
                    skippedBlank++
                    continue
                }
                if (candidate.any { it.isWhitespace() }) {
                    skippedPhrase++
                    continue
                }
                if (candidate.isDigitsOnly()) {
                    skippedNumberOnly++
                    continue
                }
                if (candidate.length > MAX_IMPORTED_WORD_LENGTH) {
                    skippedTooLong++
                    continue
                }
                val normalized = normalizeWordForCompare(candidate)
                if (normalized.length > MAX_IMPORTED_WORD_LENGTH) {
                    skippedTooLong++
                    continue
                }
                if (!isUsableWord(normalized)) {
                    if (normalized.isDigitsOnly()) skippedNumberOnly++ else skippedNotWord++
                    continue
                }
                if (!seen.add(normalized)) {
                    duplicateLines++
                    continue
                }
                if (words.size >= maxWords) {
                    return SwiftKeyWordListParseResult.failure(
                        SwiftKeyWordListError.TooManyWords,
                        detected.name,
                        layout
                    )
                }
                words.add(normalized)
            }
        } catch (_: FileTooLargeException) {
            return SwiftKeyWordListParseResult.failure(
                SwiftKeyWordListError.FileTooLarge,
                detected.name,
                layout
            )
        } catch (_: Exception) {
            return SwiftKeyWordListParseResult.failure(
                SwiftKeyWordListError.ReadFailed,
                detected.name,
                layout
            )
        } finally {
            try {
                reader?.close()
            } catch (_: Exception) {
            }
        }

        return SwiftKeyWordListParseResult(
            words = words,
            totalLines = totalLines,
            duplicateLines = duplicateLines,
            skippedBlank = skippedBlank,
            skippedComment = skippedComment,
            skippedNumberOnly = skippedNumberOnly,
            skippedTooLong = skippedTooLong,
            skippedPhrase = skippedPhrase,
            skippedNotWord = skippedNotWord,
            encoding = detected.name,
            countLayout = layout
        )
    }
}

private sealed class StreamDetection {
    data class Ok(val charset: Charset, val bomLength: Int, val name: String) : StreamDetection()
    data class Failed(
        val error: SwiftKeyWordListError,
        val encoding: String = "unknown"
    ) : StreamDetection()
}

private sealed class LayoutPass {
    data class Ok(val layout: SwiftKeyCountLayout) : LayoutPass()
    data class Failed(val error: SwiftKeyWordListError) : LayoutPass()
}

private sealed class LineRead {
    data class Line(val text: String, val truncated: Boolean) : LineRead()
    object Eof : LineRead()
}

private data class DetectedEncoding(val charset: Charset, val bomLength: Int, val name: String)

private class FileTooLargeException : RuntimeException()

private class BoundedInputStream(
    private val input: InputStream,
    private val maxBytes: Long
) : InputStream() {
    private var count = 0L

    override fun read(): Int {
        val b = input.read()
        if (b >= 0) {
            count++
            if (count > maxBytes) throw FileTooLargeException()
        }
        return b
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        val n = input.read(b, off, len)
        if (n > 0) {
            count += n
            if (count > maxBytes) throw FileTooLargeException()
        }
        return n
    }

    override fun close() {
        input.close()
    }
}

private class BoundedLineReader(
    private val reader: Reader,
    private val maxLineChars: Int
) : java.io.Closeable {
    private val buffer = CharArray(8192)
    private var pos = 0
    private var limit = 0
    private var eof = false

    private fun nextChar(): Int {
        if (pos >= limit) {
            if (eof) return -1
            limit = reader.read(buffer, 0, buffer.size)
            pos = 0
            if (limit <= 0) {
                eof = true
                limit = 0
                return -1
            }
        }
        return buffer[pos++].code
    }

    private fun peekChar(): Int {
        if (pos >= limit) {
            if (eof) return -1
            limit = reader.read(buffer, 0, buffer.size)
            pos = 0
            if (limit <= 0) {
                eof = true
                limit = 0
                return -1
            }
        }
        return buffer[pos].code
    }

    fun nextLine(): LineRead {
        val sb = StringBuilder()
        var truncated = false
        var readAny = false
        while (true) {
            val c = nextChar()
            if (c == -1) {
                if (!readAny) return LineRead.Eof
                break
            }
            readAny = true
            if (c == '\n'.code) break
            if (c == '\r'.code) {
                if (peekChar() == '\n'.code) nextChar()
                break
            }
            if (sb.length < maxLineChars) sb.append(c.toChar()) else truncated = true
        }
        return LineRead.Line(sb.toString(), truncated)
    }

    override fun close() {
        reader.close()
    }
}

private fun detectStream(openInput: () -> InputStream, maxBytes: Long): StreamDetection {
    val stream = try {
        openInput()
    } catch (_: Exception) {
        return StreamDetection.Failed(SwiftKeyWordListError.ReadFailed)
    }
    try {
        val buffered = if (stream is BufferedInputStream) stream else BufferedInputStream(stream, 8192)
        buffered.mark(SNIFF_BYTES + 4)
        val prefix = ByteArray(SNIFF_BYTES)
        var length = 0
        while (length < prefix.size) {
            val n = buffered.read(prefix, length, prefix.size - length)
            if (n < 0) break
            length += n
        }
        if (isTypingModel(prefix, length)) {
            return StreamDetection.Failed(SwiftKeyWordListError.TypingModelNotSupported, "binary")
        }
        val detected = detectEncoding(prefix, length)
        val isUtf16 = detected.charset == Charsets.UTF_16LE || detected.charset == Charsets.UTF_16BE
        if (!isUtf16 && looksBinary(prefix, length)) {
            return StreamDetection.Failed(SwiftKeyWordListError.NotText, "binary")
        }
        if (!isUtf16 && detected.charset == Charsets.UTF_8 && detected.bomLength == 0) {
            when (scanUtf8(buffered, maxBytes)) {
                Utf8Scan.Binary -> return StreamDetection.Failed(SwiftKeyWordListError.NotText, "binary")
                Utf8Scan.Invalid -> return StreamDetection.Ok(Charset.forName("windows-1252"), 0, "Windows-1252")
                Utf8Scan.TooLarge -> return StreamDetection.Failed(SwiftKeyWordListError.FileTooLarge)
                Utf8Scan.Valid -> Unit
            }
        }
        return StreamDetection.Ok(detected.charset, detected.bomLength, detected.name)
    } catch (_: Exception) {
        return StreamDetection.Failed(SwiftKeyWordListError.ReadFailed)
    } finally {
        try {
            stream.close()
        } catch (_: Exception) {
        }
    }
}

private fun openLineReader(
    openInput: () -> InputStream,
    detected: StreamDetection.Ok,
    maxBytes: Long
): BoundedLineReader {
    val stream = openInput()
    try {
        val buffered = if (stream is BufferedInputStream) stream else BufferedInputStream(stream, 8192)
        if (detected.bomLength > 0) skipFully(buffered, detected.bomLength)
        val bounded = BoundedInputStream(buffered, maxBytes)
        return BoundedLineReader(InputStreamReader(bounded, detected.charset), MAX_LINE_CHARS)
    } catch (e: Exception) {
        try {
            stream.close()
        } catch (_: Exception) {
        }
        throw e
    }
}

private fun detectCountLayout(
    openInput: () -> InputStream,
    detected: StreamDetection.Ok,
    maxBytes: Long
): LayoutPass {
    var candidateLines = 0
    var trailing = 0
    var leading = 0
    var comma = 0
    var reader: BoundedLineReader? = null
    try {
        val lineReader = openLineReader(openInput, detected, maxBytes)
        reader = lineReader
        while (true) {
            val next = lineReader.nextLine()
            if (next is LineRead.Eof) break
            val line = next as LineRead.Line
            if (line.truncated) continue
            val trimmed = line.text.trim { it.isWhitespace() || it == '\uFEFF' || it == '\u200B' }
            if (trimmed.isEmpty()) continue
            if (isCommentLine(trimmed)) continue
            candidateLines++
            when (classifyCountPosition(trimmed)) {
                SwiftKeyCountLayout.Trailing -> trailing++
                SwiftKeyCountLayout.Leading -> leading++
                SwiftKeyCountLayout.Comma -> comma++
                SwiftKeyCountLayout.None -> Unit
            }
        }
    } catch (_: FileTooLargeException) {
        return LayoutPass.Failed(SwiftKeyWordListError.FileTooLarge)
    } catch (_: Exception) {
        return LayoutPass.Failed(SwiftKeyWordListError.ReadFailed)
    } finally {
        try {
            reader?.close()
        } catch (_: Exception) {
        }
    }
    if (candidateLines < MIN_LINES_FOR_COUNT_LAYOUT) return LayoutPass.Ok(SwiftKeyCountLayout.None)
    val best = maxOf(trailing, leading, comma)
    if (best == 0) return LayoutPass.Ok(SwiftKeyCountLayout.None)
    if (best * 100 < candidateLines * COUNT_LAYOUT_PERCENT) return LayoutPass.Ok(SwiftKeyCountLayout.None)
    val winners = listOf(trailing, leading, comma).count { it == best }
    if (winners != 1) return LayoutPass.Ok(SwiftKeyCountLayout.None)
    val layout = when (best) {
        trailing -> SwiftKeyCountLayout.Trailing
        leading -> SwiftKeyCountLayout.Leading
        else -> SwiftKeyCountLayout.Comma
    }
    return LayoutPass.Ok(layout)
}

private fun isCommentLine(trimmed: String): Boolean =
    trimmed.length >= 2 && trimmed[0] == '#' && trimmed[1].isWhitespace()

private fun classifyCountPosition(line: String): SwiftKeyCountLayout {
    val commaIndex = line.lastIndexOf(',')
    if (commaIndex > 0 && commaIndex < line.length - 1) {
        val before = line.substring(0, commaIndex).trim()
        val after = line.substring(commaIndex + 1).trim()
        if (before.isNotEmpty() && after.isDigitsOnly() && !before.isDigitsOnly() && !before.contains(',')) {
            return SwiftKeyCountLayout.Comma
        }
    }
    val tokens = splitWhitespace(line)
    if (tokens.size >= 2) {
        val firstDigits = tokens.first().isDigitsOnly()
        val lastDigits = tokens.last().isDigitsOnly()
        if (firstDigits && !lastDigits) return SwiftKeyCountLayout.Leading
        if (lastDigits && !firstDigits) return SwiftKeyCountLayout.Trailing
    }
    return SwiftKeyCountLayout.None
}

private fun extractCandidate(line: String, layout: SwiftKeyCountLayout): String {
    return when (layout) {
        SwiftKeyCountLayout.None -> line
        SwiftKeyCountLayout.Trailing -> {
            val tokens = splitWhitespace(line)
            if (tokens.size >= 2 && tokens.last().isDigitsOnly()) {
                val lastStart = line.lastIndexOf(tokens.last())
                if (lastStart > 0) line.substring(0, lastStart).trim() else line
            } else {
                line
            }
        }
        SwiftKeyCountLayout.Leading -> {
            val tokens = splitWhitespace(line)
            if (tokens.size >= 2 && tokens.first().isDigitsOnly()) {
                val firstEnd = line.indexOf(tokens.first()) + tokens.first().length
                line.substring(firstEnd).trim()
            } else {
                line
            }
        }
        SwiftKeyCountLayout.Comma -> {
            val commaIndex = line.lastIndexOf(',')
            if (commaIndex > 0 && commaIndex < line.length - 1) {
                val before = line.substring(0, commaIndex).trim()
                val after = line.substring(commaIndex + 1).trim()
                if (before.isNotEmpty() && after.isDigitsOnly() && !before.isDigitsOnly()) before else line
            } else {
                line
            }
        }
    }
}

private fun splitWhitespace(line: String): List<String> {
    val tokens = ArrayList<String>(3)
    var i = 0
    while (i < line.length) {
        while (i < line.length && line[i].isWhitespace()) i++
        val start = i
        while (i < line.length && !line[i].isWhitespace()) i++
        if (i > start) tokens.add(line.substring(start, i))
    }
    return tokens
}

private fun String.isDigitsOnly(): Boolean = isNotEmpty() && all { it.isDigit() }

private fun isTypingModel(prefix: ByteArray, length: Int): Boolean {
    val sample = String(prefix, 0, minOf(length, 256), Charsets.ISO_8859_1)
    return sample.startsWith("flue") ||
        sample.contains("Dynamic language model") ||
        sample.contains("DynamicTermModel")
}

private fun looksBinary(prefix: ByteArray, length: Int): Boolean {
    var nul = 0
    var control = 0
    for (i in 0 until length) {
        val b = prefix[i].toInt() and 0xFF
        if (b == 0) {
            nul++
        } else if (b < 0x20 && b != 0x09 && b != 0x0A && b != 0x0D) {
            control++
        }
    }
    return nul > 0 || control > maxOf(8, length / 10)
}

private fun detectEncoding(prefix: ByteArray, length: Int): DetectedEncoding {
    if (length >= 3 && prefix[0] == 0xEF.toByte() && prefix[1] == 0xBB.toByte() && prefix[2] == 0xBF.toByte()) {
        return DetectedEncoding(Charsets.UTF_8, 3, "UTF-8")
    }
    if (length >= 2 && prefix[0] == 0xFF.toByte() && prefix[1] == 0xFE.toByte()) {
        return DetectedEncoding(Charsets.UTF_16LE, 2, "UTF-16LE")
    }
    if (length >= 2 && prefix[0] == 0xFE.toByte() && prefix[1] == 0xFF.toByte()) {
        return DetectedEncoding(Charsets.UTF_16BE, 2, "UTF-16BE")
    }
    val sample = minOf(length, SNIFF_BYTES) and 1.inv()
    var zeroEven = 0
    var zeroOdd = 0
    for (i in 0 until sample) {
        if (prefix[i] == 0.toByte()) {
            if (i % 2 == 0) zeroEven++ else zeroOdd++
        }
    }
    if (zeroOdd >= MIN_UTF16_NULS && zeroEven == 0) return DetectedEncoding(Charsets.UTF_16LE, 0, "UTF-16LE")
    if (zeroEven >= MIN_UTF16_NULS && zeroOdd == 0) return DetectedEncoding(Charsets.UTF_16BE, 0, "UTF-16BE")
    if (isValidUtf8(prefix, length)) return DetectedEncoding(Charsets.UTF_8, 0, "UTF-8")
    return DetectedEncoding(Charset.forName("windows-1252"), 0, "Windows-1252")
}

private fun isValidUtf8(bytes: ByteArray, length: Int): Boolean {
    val decoder = Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
    val out = CharBuffer.allocate(length + 1)
    val result = decoder.decode(ByteBuffer.wrap(bytes, 0, length), out, false)
    return !result.isError()
}

private enum class Utf8Scan { Valid, Invalid, Binary, TooLarge }

private fun scanUtf8(buffered: BufferedInputStream, maxBytes: Long): Utf8Scan {
    val decoder = Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
    val inBuf = ByteBuffer.allocate(8192)
    val outBuf = CharBuffer.allocate(8192)
    val bytes = ByteArray(8192)
    var total = 0L
    var control = 0
    try {
        buffered.reset()
        while (true) {
            val n = buffered.read(bytes)
            if (n < 0) break
            total += n
            if (total > maxBytes) return Utf8Scan.TooLarge
            for (i in 0 until n) {
                val b = bytes[i].toInt() and 0xFF
                if (b == 0) return Utf8Scan.Binary
                if (b < 0x20 && b != 0x09 && b != 0x0A && b != 0x0D) control++
            }
            if (control.toLong() > maxOf(8L, total / 10)) return Utf8Scan.Binary
            var offset = 0
            while (offset < n) {
                val toPut = minOf(inBuf.remaining(), n - offset)
                if (toPut == 0) return Utf8Scan.Invalid
                inBuf.put(bytes, offset, toPut)
                offset += toPut
                inBuf.flip()
                while (true) {
                    outBuf.clear()
                    val result = decoder.decode(inBuf, outBuf, false)
                    if (result.isError()) return Utf8Scan.Invalid
                    if (result.isOverflow()) continue
                    break
                }
                inBuf.compact()
            }
        }
        inBuf.flip()
        while (true) {
            outBuf.clear()
            val result = decoder.decode(inBuf, outBuf, true)
            if (result.isError()) return Utf8Scan.Invalid
            if (result.isOverflow()) continue
            break
        }
        outBuf.clear()
        val flush = decoder.flush(outBuf)
        return if (flush.isError()) Utf8Scan.Invalid else Utf8Scan.Valid
    } catch (_: Exception) {
        return Utf8Scan.Invalid
    }
}

private fun skipFully(input: InputStream, count: Int) {
    var remaining = count.toLong()
    while (remaining > 0) {
        val skipped = input.skip(remaining)
        if (skipped <= 0) {
            if (input.read() < 0) return
            remaining--
        } else {
            remaining -= skipped
        }
    }
}
