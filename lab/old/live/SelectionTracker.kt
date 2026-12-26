package org.futo.voiceinput.shared.live

sealed class CursorCheck {
    /** The cursor is where the dictation left it, or nothing has been shown that could be split. */
    object Ours : CursorCheck()

    /** The cursor or the text was changed by someone else. Dictation goes on from [splitSample]. */
    data class Moved(val splitSample: Long) : CursorCheck()
}

/**
 * Tells a tap, or an app clearing its text box, from reports caused by the dictation itself.
 *
 * Reports arrive in order but late, and some never arrive. A report is ours if it matches an update
 * that hasn't been reported yet. Anything else is settled by the text in front of the cursor, which
 * already includes every update sent. That text only counts once it has been seen to match, because
 * some apps never return it.
 */
class SelectionTracker(
    private val maxPending: Int = 16
) {
    private data class Selection(val start: Int, val end: Int)

    private val pending = ArrayDeque<Selection>()
    private var spanStart = -1
    private var shownText = ""
    private var coveredSample = 0L
    private var textIsReadable = false
    private var textBeforeSpan = ""
    private var spanStartsBox = false

    /** [textBefore] is up to [CONTEXT_LENGTH] characters before the cursor, or null if it can't be read. */
    fun startSpan(selStart: Int, selEnd: Int, sample: Long, textBefore: CharSequence? = null) {
        pending.clear()
        shownText = ""
        coveredSample = sample
        setSpanStart(selStart, selEnd)
        setTextBeforeSpan(textBefore)
    }

    /** [text] is everything shown in this span so far, exactly as sent to the text box. */
    fun onShown(text: String, sample: Long) {
        shownText = text
        coveredSample = sample
        if (spanStart < 0) return
        val end = spanStart + text.length
        pending.addLast(Selection(end, end))
        while (pending.size > maxPending) pending.removeFirst()
    }

    fun onReport(selStart: Int, selEnd: Int, readTextBeforeCursor: (Int) -> CharSequence?): CursorCheck {
        if (selStart < 0 || selEnd < 0) return CursorCheck.Ours
        if (shownText.isEmpty()) {
            pending.clear()
            setSpanStart(selStart, selEnd)
            setTextBeforeSpan(readTextBeforeCursor(CONTEXT_LENGTH))
            return CursorCheck.Ours
        }

        val match = pending.indexOf(Selection(selStart, selEnd))
        if (match >= 0) {
            repeat(match) { pending.removeFirst() }
            return CursorCheck.Ours
        }

        val follows = cursorFollowsShownText(readTextBeforeCursor)
        val firstKnownPosition = follows == null && spanStart < 0
        if (selStart == selEnd && (follows == true || firstKnownPosition)) {
            pending.clear()
            pending.addLast(Selection(selStart, selEnd))
            spanStart = selStart - shownText.length
            return CursorCheck.Ours
        }
        return moved(selStart, selEnd)
    }

    /**
     * Call before every update and before the final commit, in case a report is late or missing.
     * [readSelection] is only used if the text can't be read, and must match the newest update.
     */
    fun beforeUpdate(
        readTextBeforeCursor: (Int) -> CharSequence?,
        readSelection: () -> Pair<Int, Int>?
    ): CursorCheck {
        if (shownText.isEmpty()) return CursorCheck.Ours
        val follows = cursorFollowsShownText(readTextBeforeCursor)
        if (follows != null) return if (follows) CursorCheck.Ours else moved(-1, -1)

        val newest = pending.lastOrNull() ?: return CursorCheck.Ours
        val (start, end) = readSelection() ?: return CursorCheck.Ours
        if (start < 0 || end < 0 || newest == Selection(start, end)) return CursorCheck.Ours
        return moved(start, end)
    }

    /** True only if the text box can be read and the cursor is right after the words shown. */
    fun isAfterShownText(readTextBeforeCursor: (Int) -> CharSequence?): Boolean =
        cursorFollowsShownText(readTextBeforeCursor) == true

    private fun moved(selStart: Int, selEnd: Int): CursorCheck {
        val split = coveredSample
        startSpan(selStart, selEnd, split)
        return CursorCheck.Moved(split)
    }

    private fun setSpanStart(selStart: Int, selEnd: Int) {
        spanStart = minOf(selStart, selEnd)
        if (spanStart >= 0) pending.addLast(Selection(selStart, selEnd))
    }

    private fun setTextBeforeSpan(text: CharSequence?) {
        textBeforeSpan = text?.takeLast(CONTEXT_LENGTH)?.lettersAndDigits().orEmpty()
        spanStartsBox = text != null && text.length < CONTEXT_LENGTH
    }

    /**
     * Null means the text box gives no usable answer. Spaces and symbols are ignored, as some apps
     * change them. A short text is compared together with what was in front of it, because the same
     * word can also be somewhere else in the box.
     */
    private fun cursorFollowsShownText(readTextBeforeCursor: (Int) -> CharSequence?): Boolean? {
        val shown = shownText.takeLast(TAIL_LENGTH).lettersAndDigits()
        if (shown.isEmpty()) return null
        val isWholeText = shownText.length <= TAIL_LENGTH
        val expected = if (isWholeText) textBeforeSpan + shown else shown
        val actual = readTextBeforeCursor(CONTEXT_LENGTH + TAIL_LENGTH + TAIL_MARGIN)?.lettersAndDigits() ?: return null
        val matches = if (isWholeText && spanStartsBox) actual == expected else actual.endsWith(expected)
        if (matches) textIsReadable = true
        return if (matches || textIsReadable) matches else null
    }

    private fun CharSequence.lettersAndDigits(): String = filter { it.isLetterOrDigit() }.toString()

    companion object {
        const val CONTEXT_LENGTH = 8
        private const val TAIL_LENGTH = 48
        private const val TAIL_MARGIN = 16
    }
}
