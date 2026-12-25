package org.futo.voiceinput.shared.live

import org.junit.Assert.assertEquals
import org.junit.Test

class SelectionTrackerTest {
    private val tracker = SelectionTracker()

    private fun state(sel: Int, compStart: Int = -1, compEnd: Int = -1) =
        SelectionState(sel, sel, compStart, compEnd)

    @Test
    fun normalReportMatchesExpectedUpdate() {
        tracker.onInitialSelection(state(10))
        tracker.onPartialShown(state(15, 10, 15), 16000L)
        assertEquals(SelectionEvent.OwnUpdate(1), tracker.onSelectionReport(state(15, 10, 15)))
    }

    @Test
    fun lateReportMatchesOlderExpectedUpdate() {
        tracker.onInitialSelection(state(10))
        tracker.onPartialShown(state(15, 10, 15), 16000L)
        tracker.onPartialShown(state(21, 10, 21), 32000L)
        assertEquals(SelectionEvent.OwnUpdate(1), tracker.onSelectionReport(state(15, 10, 15)))
        assertEquals(SelectionEvent.OwnUpdate(2), tracker.onSelectionReport(state(21, 10, 21)))
    }

    @Test
    fun reportMatchingNoRecentUpdateIsATap() {
        tracker.onInitialSelection(state(10))
        tracker.onPartialShown(state(15, 10, 15), 16000L)
        tracker.onPartialShown(state(21, 10, 21), 32000L)
        assertEquals(
            SelectionEvent.Tap(32000L, state(50)),
            tracker.onSelectionReport(state(50))
        )
    }

    @Test
    fun repeatedTapReportIsNotASecondTap() {
        tracker.onInitialSelection(state(10))
        tracker.onPartialShown(state(15, 10, 15), 16000L)
        assertEquals(SelectionEvent.Tap(16000L, state(50)), tracker.onSelectionReport(state(50)))
        assertEquals(SelectionEvent.RepeatedTap(state(50)), tracker.onSelectionReport(state(50)))
    }

    @Test
    fun missingReportIsCaughtByPreUpdateCheck() {
        tracker.onInitialSelection(state(10))
        tracker.onPartialShown(state(15, 10, 15), 16000L)
        tracker.onPartialShown(state(21, 10, 21), 32000L)
        assertEquals(SelectionEvent.Tap(32000L, state(50)), tracker.onPreUpdateCheck(state(50)))
    }

    @Test
    fun preUpdateCheckMatchingExpectedStateIsNotATap() {
        tracker.onInitialSelection(state(10))
        tracker.onPartialShown(state(15, 10, 15), 16000L)
        assertEquals(SelectionEvent.OwnUpdate(1), tracker.onPreUpdateCheck(state(15, 10, 15)))
    }

    @Test
    fun preUpdateCheckMatchingOlderExpectedStateIsNotATap() {
        tracker.onInitialSelection(state(10))
        tracker.onPartialShown(state(15, 10, 15), 16000L)
        tracker.onPartialShown(state(21, 10, 21), 32000L)
        assertEquals(SelectionEvent.OwnUpdate(1), tracker.onPreUpdateCheck(state(15, 10, 15)))
    }

    @Test
    fun tapBeforeAnyPartialSplitsAtZero() {
        tracker.onInitialSelection(state(10))
        assertEquals(SelectionEvent.Tap(0L, state(50)), tracker.onSelectionReport(state(50)))
    }

    @Test
    fun reportWithoutComposingSpanMatchesExpectedWithComposingSpan() {
        tracker.onInitialSelection(state(10))
        tracker.onPartialShown(state(15, 10, 15), 16000L)
        assertEquals(SelectionEvent.OwnUpdate(1), tracker.onSelectionReport(state(15)))
    }

    @Test
    fun reportWithDifferentComposingSpanIsATap() {
        tracker.onInitialSelection(state(10))
        tracker.onPartialShown(state(15, 10, 15), 16000L)
        assertEquals(
            SelectionEvent.Tap(16000L, state(15, 10, 14)),
            tracker.onSelectionReport(state(15, 10, 14))
        )
    }

    @Test
    fun negativeSelectionIsIgnored() {
        tracker.onInitialSelection(state(10))
        assertEquals(SelectionEvent.Ignored, tracker.onSelectionReport(SelectionState(-1, -1)))
        assertEquals(SelectionEvent.Ignored, tracker.onPreUpdateCheck(SelectionState(-1, -1)))
    }

    @Test
    fun repeatedTapAfterNewComposingSpanIsStillIgnored() {
        tracker.onInitialSelection(state(10))
        tracker.onPartialShown(state(15, 10, 15), 16000L)
        assertEquals(SelectionEvent.Tap(16000L, state(50)), tracker.onSelectionReport(state(50)))
        tracker.onNewComposingSpan(state(50), 16000L)
        tracker.onPartialShown(state(55, 50, 55), 32000L)
        assertEquals(SelectionEvent.RepeatedTap(state(50)), tracker.onSelectionReport(state(50)))
        assertEquals(SelectionEvent.OwnUpdate(3), tracker.onSelectionReport(state(55, 50, 55)))
        assertEquals(SelectionEvent.Tap(32000L, state(80)), tracker.onSelectionReport(state(80)))
    }

    @Test
    fun reportOlderThanHistoryIsTreatedAsTap() {
        val small = SelectionTracker(maxHistory = 2)
        small.onInitialSelection(state(10))
        small.onPartialShown(state(15, 10, 15), 16000L)
        small.onPartialShown(state(21, 10, 21), 32000L)
        small.onPartialShown(state(27, 10, 27), 48000L)
        assertEquals(
            SelectionEvent.Tap(48000L, state(15, 10, 15)),
            small.onSelectionReport(state(15, 10, 15))
        )
    }

    @Test
    fun repeatedOwnUpdateReportIsNotATap() {
        tracker.onInitialSelection(state(10))
        tracker.onPartialShown(state(15, 10, 15), 16000L)
        assertEquals(SelectionEvent.OwnUpdate(1), tracker.onSelectionReport(state(15, 10, 15)))
        assertEquals(SelectionEvent.OwnUpdate(1), tracker.onSelectionReport(state(15, 10, 15)))
    }
}
