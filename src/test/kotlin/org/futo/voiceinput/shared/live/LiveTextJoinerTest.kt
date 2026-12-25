package org.futo.voiceinput.shared.live

import org.junit.Assert.assertEquals
import org.junit.Test

class LiveTextJoinerTest {
    private val joiner = LiveTextJoiner()

    private fun afterPasses(vararg passes: String, from: LiveTextState = LiveTextState()) =
        passes.foldIndexed(from) { i, state, text -> joiner.onPass(state, text, (i + 1) * 100L) }

    @Test
    fun newestPassIsAlwaysShown() {
        val state = afterPasses("alpha bravo", "alpha bravo charlie", "delta echo")
        assertEquals("delta echo", state.shownText)
        assertEquals(300L, state.coveredSample)
    }

    @Test
    fun changedPunctuationDoesNotFreezeTheText() {
        assertEquals(
            "Hello, how are you",
            afterPasses("Hello.", "Hello.", "Hello, how", "Hello, how are you").shownText
        )
    }

    @Test
    fun aWordThatGrowsDoesNotFreezeTheText() {
        assertEquals(
            "see you tomorrow morning",
            afterPasses("see you to", "see you to", "see you tomorrow", "see you tomorrow morning").shownText
        )
    }

    @Test
    fun blankPassChangesNothing() {
        val state = afterPasses("alpha bravo")
        assertEquals(state, joiner.onPass(state, "   ", 300L))
    }

    @Test
    fun lockReplacesTheWindowWithTheLockedWords() {
        assertEquals(
            LiveTextState(lockedText = "Alpha, bravo.", coveredSample = 100L),
            joiner.onLock(afterPasses("alpha bravo"), "Alpha, bravo.", 100L)
        )
    }

    @Test
    fun lockKeepsWordsAlreadyShownFromAfterTheCut() {
        val locked = joiner.onLock(afterPasses("alpha bravo charlie"), "Alpha bravo.", 60L)
        assertEquals("Alpha bravo.", locked.lockedText)
        assertEquals("Alpha bravo. charlie", locked.shownText)
        assertEquals(100L, locked.coveredSample)

        assertEquals("Alpha bravo. Charlie delta", joiner.onPass(locked, "Charlie delta", 200L).shownText)
    }

    @Test
    fun lockThatReadsDifferentlyDropsTheOldWindow() {
        val locked = joiner.onLock(afterPasses("alpha bravo charlie"), "delta echo", 60L)
        assertEquals("delta echo", locked.shownText)
        assertEquals(60L, locked.coveredSample)
    }

    @Test
    fun blankLockDoesNotLoseShownWords() {
        assertEquals("alpha bravo", joiner.onLock(afterPasses("alpha bravo"), " ", 100L).lockedText)

        val pastCut = joiner.onLock(afterPasses("alpha bravo"), " ", 60L)
        assertEquals("", pastCut.lockedText)
        assertEquals("alpha bravo", pastCut.shownText)
    }

    @Test
    fun newWindowAppendsToLockedText() {
        val locked = joiner.onLock(afterPasses("alpha bravo"), "alpha bravo", 100L)
        assertEquals(
            "alpha bravo charlie delta echo",
            afterPasses("charlie delta", "charlie delta echo", from = locked).shownText
        )
    }

    @Test
    fun extraSpacesAreRemovedAndPunctuationIsKept() {
        assertEquals("alpha, bravo!", afterPasses("  alpha,   bravo!  ").shownText)
    }
}
