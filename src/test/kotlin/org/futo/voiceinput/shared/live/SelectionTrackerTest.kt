package org.futo.voiceinput.shared.live

import org.futo.voiceinput.shared.live.CursorCheck.Moved
import org.futo.voiceinput.shared.live.CursorCheck.Ours
import org.junit.Assert.assertEquals
import org.junit.Test

class SelectionTrackerTest {
    private val tracker = SelectionTracker()

    /** What the text box would return for the text before the cursor, and for the selection. */
    private var before: String? = ""
    private var selection: Pair<Int, Int>? = null

    private fun report(position: Int, end: Int = position) =
        tracker.onReport(position, end) { n -> before?.takeLast(n) }

    private fun beforeUpdate() = tracker.beforeUpdate({ n -> before?.takeLast(n) }, { selection })

    private fun show(text: String, sample: Long, prefix: String = "") {
        tracker.onShown(text, sample)
        if (before != null) before = prefix + text
    }

    @Test
    fun ownReportsInOrderAreOurs() {
        tracker.startSpan(0, 0, 0L)
        show("alpha", 100L)
        assertEquals(Ours, report(5))
        show("alpha bravo", 200L)
        assertEquals(Ours, report(11))
    }

    @Test
    fun lateReportsAreOurs() {
        before = null
        tracker.startSpan(0, 0, 0L)
        show("alpha", 100L)
        show("alpha bravo", 200L)
        assertEquals(Ours, report(0))
        assertEquals(Ours, report(5))
        assertEquals(Ours, report(11))
    }

    @Test
    fun repeatedReportsAreOurs() {
        before = null
        tracker.startSpan(0, 0, 0L)
        show("alpha", 100L)
        assertEquals(Ours, report(5))
        assertEquals(Ours, report(5))
    }

    @Test
    fun tapElsewhereSplitsAtTheAudioShownSoFar() {
        tracker.startSpan(0, 0, 0L)
        show("alpha", 100L)
        report(5)
        before = "other text"
        assertEquals(Moved(100L), report(50))
    }

    @Test
    fun repeatedTapReportSplitsOnlyOnce() {
        tracker.startSpan(0, 0, 0L)
        show("alpha", 100L)
        before = "other text"
        assertEquals(Moved(100L), report(50))
        assertEquals(Ours, report(50))
        show("bravo", 200L, prefix = "other text")
        assertEquals(Ours, report(50))
        assertEquals(Ours, report(55))
    }

    @Test
    fun tapBackToAnEarlierPlaceIsNoticed() {
        tracker.startSpan(0, 0, 0L)
        show("alpha", 100L)
        report(5)
        before = "other text"
        report(50)
        show("bravo", 200L, prefix = "other text")
        report(55)
        before = "alpha"
        assertEquals(Moved(200L), report(5))
    }

    @Test
    fun sendingTheMessageFromAnEmptyBoxIsNoticed() {
        tracker.startSpan(0, 0, 0L)
        show("alpha", 100L)
        report(5)
        before = ""
        assertEquals(Moved(100L), report(0))
    }

    @Test
    fun sendingTheMessageIsNoticedEvenIfItsReportLooksLikeOurOldOne() {
        tracker.startSpan(0, 0, 0L)
        show("alpha", 100L)
        assertEquals(Ours, beforeUpdate())
        before = ""
        assertEquals(Ours, report(0))
        assertEquals(Moved(100L), beforeUpdate())
    }

    @Test
    fun tapWithoutAReportIsNoticedBeforeTheNextUpdate() {
        tracker.startSpan(0, 0, 0L)
        show("alpha", 100L)
        assertEquals(Ours, beforeUpdate())
        before = "other text"
        assertEquals(Moved(100L), beforeUpdate())
        assertEquals(Ours, beforeUpdate())
    }

    @Test
    fun lateReportsAfterATapFoundEarlyDoNotSplitAgain() {
        tracker.startSpan(0, 0, 0L)
        show("alpha", 100L)
        beforeUpdate()
        before = "other text"
        assertEquals(Moved(100L), beforeUpdate())
        assertEquals(Ours, report(5))
        show("bravo", 200L, prefix = "other text")
        assertEquals(Ours, report(50))
        assertEquals(Ours, report(55))
    }

    @Test
    fun positionInTheMiddleOfAnEditIsOursIfTheTextIsStillThere() {
        tracker.startSpan(0, 0, 0L)
        show("alpha bravo", 100L)
        report(11)
        show("alpha charlie", 200L)
        assertEquals(Ours, report(6))
        assertEquals(Ours, report(13))
    }

    @Test
    fun selectingTextIsATap() {
        tracker.startSpan(0, 0, 0L)
        show("alpha", 100L)
        report(5)
        assertEquals(Moved(100L), report(0, 5))
    }

    @Test
    fun nothingShownMeansNothingToSplit() {
        tracker.startSpan(0, 0, 0L)
        assertEquals(Ours, report(50))
        assertEquals(Ours, beforeUpdate())
        before = null
        show("alpha", 100L)
        assertEquals(Ours, report(55))
    }

    @Test
    fun appThatReturnsNoUsefulTextIsJudgedByPosition() {
        before = null
        tracker.startSpan(0, 0, 0L)
        show("alpha", 100L)
        assertEquals(Ours, beforeUpdate())
        assertEquals(Ours, report(5))
        assertEquals(Moved(100L), report(50))

        val always = SelectionTracker()
        always.startSpan(0, 0, 0L)
        always.onShown("alpha", 100L)
        assertEquals(Ours, always.beforeUpdate({ "" }, { null }))
        assertEquals(Ours, always.onReport(5, 5) { "" })
        assertEquals(Moved(100L), always.onReport(50, 50) { "" })
    }

    @Test
    fun withoutReadableTextOnlyTheNewestPositionIsOurs() {
        before = null
        tracker.startSpan(0, 0, 0L)
        show("alpha", 100L)
        show("alpha bravo", 200L)
        selection = 11 to 11
        assertEquals(Ours, beforeUpdate())
        selection = 5 to 5
        assertEquals(Moved(200L), beforeUpdate())
    }

    @Test
    fun sendingRightAfterTheFirstWordsIsNoticed() {
        tracker.startSpan(0, 0, 0L)
        show("alpha", 100L)
        before = ""
        selection = 0 to 0
        assertEquals(Ours, report(0))
        assertEquals(Moved(100L), beforeUpdate())
    }

    @Test
    fun tapAtTheEndOfAWordShownEarlierIsNoticed() {
        tracker.startSpan(0, 0, 0L)
        show("alpha", 100L)
        report(5)
        show("alpha bravo", 200L)
        report(11)
        before = "alpha"
        assertEquals(Moved(200L), report(5))
    }

    @Test
    fun aSecondTapInTheSamePlaceIsNoticed() {
        tracker.startSpan(0, 0, 0L)
        show("alpha", 100L)
        report(5)
        before = "other text"
        assertEquals(Moved(100L), report(50))
        show("bravo", 200L, prefix = "other text")
        report(55)
        before = "other text"
        assertEquals(Moved(200L), report(50))
    }

    @Test
    fun tapAfterTheSameWordElsewhereIsNoticed() {
        before = "how "
        tracker.startSpan(4, 4, 0L, before)
        show("to", 100L, prefix = "how ")
        assertEquals(Ours, report(6))
        before = "how to do it, go to"
        assertEquals(Moved(100L), report(19))
    }

    @Test
    fun tapAfterTheSameWordIsNoticedWhenTheDictationStartsTheBox() {
        tracker.startSpan(0, 0, 0L, "")
        show("to", 100L)
        assertEquals(Ours, report(2))
        before = "to do it, go to"
        assertEquals(Moved(100L), report(15))
    }

    @Test
    fun wordsAfterOtherTextAreOursWhileTheCursorStaysThere() {
        before = "Go, "
        tracker.startSpan(4, 4, 0L, before)
        show("to", 100L, prefix = "Go, ")
        assertEquals(Ours, report(6))
        show("to the shop", 200L, prefix = "Go, ")
        assertEquals(Ours, beforeUpdate())
        assertEquals(Ours, report(15))
    }

    @Test
    fun firstPositionFromAnAppThatGivesNoTextOrStartIsOurs() {
        before = null
        tracker.startSpan(-1, -1, 0L)
        show("alpha", 100L)
        assertEquals(Ours, report(25))
        assertEquals(Moved(100L), report(3))
    }

    @Test
    fun appThatChangesSpacesOrSymbolsIsStillOurs() {
        tracker.startSpan(0, 0, 0L)
        show("alpha, bravo", 100L)
        before = "alpha bravo "
        assertEquals(Ours, report(12))
        assertEquals(Ours, beforeUpdate())
    }

    @Test
    fun unknownPositionIsIgnored() {
        tracker.startSpan(0, 0, 0L)
        show("alpha", 100L)
        assertEquals(Ours, report(-1))
    }
}
