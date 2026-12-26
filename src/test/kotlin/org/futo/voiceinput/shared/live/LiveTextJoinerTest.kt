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
    fun lockedShownWordsStayWhenTheNextWindowIsHeard() {
        val locked = joiner.lockShown(afterPasses("alpha bravo"))
        assertEquals(LiveTextState(lockedText = "alpha bravo", coveredSample = 100L), locked)
        assertEquals("alpha bravo charlie", joiner.onPass(locked, "charlie", 200L).shownText)
    }

    @Test
    fun newWindowAppendsToLockedText() {
        val locked = joiner.onLock(afterPasses("alpha bravo"), "alpha bravo", 100L)
        assertEquals(
            "alpha bravo charlie delta echo",
            afterPasses("charlie delta", "charlie delta echo", from = locked).shownText
        )
    }

    private fun joined(before: String, after: String): String {
        val locked = joiner.onLock(LiveTextState(), before, 100L)
        val shown = joiner.onPass(locked, after, 200L)
        assertEquals(shown.shownText, joiner.onLock(shown, after, 200L).lockedText)
        assertEquals(shown.shownText, joiner.finish(locked, after))
        return shown.shownText
    }

    @Test
    fun aSentenceThatGoesOnAfterAPauseGetsNoCapital() {
        assertEquals("we walked with it's not far", joined("we walked with", "It's not far"))
        assertEquals("after lunch, a small cake", joined("after lunch,", "A small cake"))
    }

    @Test
    fun aNewSentenceKeepsItsCapital() {
        assertEquals("We walked. It's far", joined("We walked.", "It's far"))
        assertEquals("\"Shall we?\" She laughed", joined("\"Shall we?\"", "She laughed"))
        assertEquals("It's far", joined("", "It's far"))
    }

    @Test
    fun iAndAcronymsKeepTheirCapital() {
        assertEquals("we walked I'm tired", joined("we walked", "I'm tired"))
        assertEquals("we walked I think", joined("we walked", "I think"))
        assertEquals("we watched TV shows", joined("we watched", "TV shows"))
    }

    @Test
    fun extraSpacesAreRemovedAndPunctuationIsKept() {
        assertEquals("alpha, bravo!", afterPasses("  alpha,   bravo!  ").shownText)
    }
}
