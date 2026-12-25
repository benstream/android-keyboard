package org.futo.voiceinput.shared.live

import org.junit.Assert.assertEquals
import org.junit.Test

class LiveTextJoinerTest {
    private val joiner = LiveTextJoiner()

    @Test
    fun firstPassShowsItsWords() {
        val state = joiner.onPass(LiveTextState(), "alpha bravo")
        assertEquals("alpha bravo", state.shownText)
        assertEquals(emptyList<String>(), state.stableWords)
    }

    @Test
    fun secondPassAgreesOnPrefixAndExtends() {
        val first = joiner.onPass(LiveTextState(), "alpha bravo")
        val second = joiner.onPass(first, "alpha bravo charlie")
        assertEquals("alpha bravo charlie", second.shownText)
        assertEquals(listOf("alpha", "bravo"), second.stableWords)
    }

    @Test
    fun stablePrefixGrowsAcrossPasses() {
        var state = joiner.onPass(LiveTextState(), "alpha bravo")
        state = joiner.onPass(state, "alpha bravo charlie")
        state = joiner.onPass(state, "alpha bravo charlie delta")
        assertEquals("alpha bravo charlie delta", state.shownText)
        assertEquals(listOf("alpha", "bravo", "charlie"), state.stableWords)
    }

    @Test
    fun passThatDisagreesWithStablePrefixIsIgnored() {
        var state = joiner.onPass(LiveTextState(), "alpha bravo")
        state = joiner.onPass(state, "alpha bravo charlie")
        val after = joiner.onPass(state, "alpha bravo charlie delta")
        assertEquals("alpha bravo charlie delta", after.shownText)
        assertEquals(listOf("alpha", "bravo", "charlie"), after.stableWords)

        val disagreeing = joiner.onPass(after, "alpha bravo delta echo")
        assertEquals("alpha bravo charlie delta", disagreeing.shownText)
        assertEquals(after.lastPassText, disagreeing.lastPassText)
        assertEquals(after.stableWords, disagreeing.stableWords)
    }

    @Test
    fun shorterPassDoesNotShrinkShownText() {
        var state = joiner.onPass(LiveTextState(), "alpha bravo")
        state = joiner.onPass(state, "alpha bravo charlie")
        val after = joiner.onPass(state, "alpha")
        assertEquals("alpha bravo charlie", after.shownText)
        assertEquals(state.lastPassText, after.lastPassText)
    }

    @Test
    fun blankPassIsIgnored() {
        var state = joiner.onPass(LiveTextState(), "alpha bravo")
        state = joiner.onPass(state, "alpha bravo charlie")
        val after = joiner.onPass(state, "   ")
        assertEquals(state, after)
    }

    @Test
    fun lockAppendsTextAndResetsWindow() {
        var state = joiner.onPass(LiveTextState(), "alpha bravo")
        state = joiner.onPass(state, "alpha bravo charlie")
        val locked = joiner.onLock(state, "alpha bravo")
        assertEquals("alpha bravo", locked.lockedText)
        assertEquals("alpha bravo", locked.shownText)
        assertEquals("", locked.lastPassText)
        assertEquals(emptyList<String>(), locked.stableWords)
    }

    @Test
    fun newWindowPassAppendsToLockedText() {
        var state = joiner.onLock(LiveTextState(), "alpha bravo")
        state = joiner.onPass(state, "charlie delta")
        assertEquals("alpha bravo charlie delta", state.shownText)
        state = joiner.onPass(state, "charlie delta echo")
        assertEquals("alpha bravo charlie delta echo", state.shownText)
        assertEquals(listOf("charlie", "delta"), state.stableWords)
    }

    @Test
    fun lockWithBlankTextKeepsLockedTextAndResetsWindow() {
        var state = joiner.onPass(LiveTextState(), "alpha bravo")
        state = joiner.onLock(state, "alpha bravo")
        val after = joiner.onLock(state, "   ")
        assertEquals("alpha bravo", after.lockedText)
        assertEquals("alpha bravo", after.shownText)
    }

    @Test
    fun normalizesWhitespaceAndKeepsPunctuation() {
        val state = joiner.onPass(LiveTextState(), "  alpha,   bravo!  ")
        assertEquals("alpha, bravo!", state.shownText)
        val next = joiner.onPass(state, "alpha, bravo! charlie?")
        assertEquals("alpha, bravo! charlie?", next.shownText)
        assertEquals(listOf("alpha,", "bravo!"), next.stableWords)
    }

    @Test
    fun multipleLocksJoinWithSingleSpaces() {
        var state = joiner.onLock(LiveTextState(), "alpha bravo")
        state = joiner.onLock(state, "charlie delta")
        assertEquals("alpha bravo charlie delta", state.lockedText)
        assertEquals("alpha bravo charlie delta", state.shownText)
    }
}
