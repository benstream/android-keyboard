package org.futo.voiceinput.shared.live

data class SelectionState(
    val selStart: Int,
    val selEnd: Int,
    val composingStart: Int = -1,
    val composingEnd: Int = -1
) {
    fun matches(other: SelectionState): Boolean {
        if (selStart != other.selStart || selEnd != other.selEnd) return false
        if (composingStart >= 0 && composingEnd >= 0 && other.composingStart >= 0 && other.composingEnd >= 0) {
            return composingStart == other.composingStart && composingEnd == other.composingEnd
        }
        return true
    }
}

sealed class SelectionEvent {
    data class OwnUpdate(val matchedIndex: Int) : SelectionEvent()
    data class RepeatedTap(val state: SelectionState) : SelectionEvent()
    data class Tap(val splitAudioPos: Long, val state: SelectionState) : SelectionEvent()
    object Ignored : SelectionEvent()
}

class SelectionTracker(
    private val maxHistory: Int = 16
) {
    private data class Expected(val selection: SelectionState, val audioEnd: Long)

    private val history = ArrayDeque<Expected>()
    private var currentExpected: Expected? = null
    private var lastTapState: SelectionState? = null
    private var lastShownAudioEnd: Long = 0L

    fun reset() {
        history.clear()
        currentExpected = null
        lastTapState = null
        lastShownAudioEnd = 0L
    }

    fun onInitialSelection(selection: SelectionState) {
        val entry = Expected(selection, 0L)
        currentExpected = entry
        history.addLast(entry)
        trimHistory()
    }

    fun onPartialShown(expected: SelectionState, audioEnd: Long) {
        val entry = Expected(expected, audioEnd)
        currentExpected = entry
        lastShownAudioEnd = audioEnd
        history.addLast(entry)
        trimHistory()
    }

    fun onNewComposingSpan(expected: SelectionState, audioEnd: Long) {
        val entry = Expected(expected, audioEnd)
        currentExpected = entry
        lastShownAudioEnd = audioEnd
        history.addLast(entry)
        trimHistory()
    }

    fun onSelectionReport(report: SelectionState): SelectionEvent {
        if (report.selStart < 0 || report.selEnd < 0) return SelectionEvent.Ignored
        lastTapState?.let { tap ->
            if (tap.matches(report)) return SelectionEvent.RepeatedTap(tap)
        }
        for (i in history.indices.reversed()) {
            if (history[i].selection.matches(report)) {
                return SelectionEvent.OwnUpdate(i)
            }
        }
        lastTapState = report
        return SelectionEvent.Tap(lastShownAudioEnd, report)
    }

    fun onPreUpdateCheck(actual: SelectionState): SelectionEvent {
        if (actual.selStart < 0 || actual.selEnd < 0) return SelectionEvent.Ignored
        currentExpected?.let { expected ->
            if (expected.selection.matches(actual)) return SelectionEvent.OwnUpdate(history.size - 1)
        }
        lastTapState?.let { tap ->
            if (tap.matches(actual)) return SelectionEvent.RepeatedTap(tap)
        }
        for (i in history.indices.reversed()) {
            if (history[i].selection.matches(actual)) {
                return SelectionEvent.OwnUpdate(i)
            }
        }
        lastTapState = actual
        return SelectionEvent.Tap(lastShownAudioEnd, actual)
    }

    private fun trimHistory() {
        while (history.size > maxHistory) history.removeFirst()
    }
}
