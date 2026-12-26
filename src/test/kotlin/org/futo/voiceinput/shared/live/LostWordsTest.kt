package org.futo.voiceinput.shared.live

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LostWordsTest {
    private val sentence = "tomorrow morning. Please bring the blue folder with you. We can have lunch together after the meeting."

    private fun loses(shown: String, shownSeconds: Double, new: String, newSeconds: Double) =
        losesWords(HeardWords(shown, shownSeconds), HeardWords(new, newSeconds))

    @Test
    fun anInventedPhraseForAWholeSentenceLosesWords() {
        for (phrase in listOf("Until next time", "Thank you.", "Today I am going to talk to you.", "♪ ♪", "")) {
            assertTrue(phrase, loses(sentence, 5.6, phrase, 5.6))
            assertTrue(phrase, loses(sentence, 5.6, phrase, 5.0))
            assertTrue(phrase, loses(sentence, 5.0, phrase, 5.6))
        }
    }

    @Test
    fun aLockThatEndsAtAnEarlierPauseLosesNone() =
        assertFalse(loses("to $sentence", 5.6, "station tomorrow morning.", 1.4))

    @Test
    fun correctionsLoseNone() {
        assertFalse(loses("to my role in", 1.2, "tomorrow morning", 1.1))
        assertFalse(loses("Let's stay here tomorrow morning", 1.6, "mustation tomorrow morning", 1.6))
    }

    @Test
    fun wordsRepeatedOverAndOverAreNotKept() {
        assertFalse(loses(List(40) { "morning" }.joinToString(" "), 3.0, "Tomorrow morning.", 3.0))
    }

    @Test
    fun aNumberIsAsLongAsItsDigits() {
        assertFalse(loses("nine zero seven five five five one two three four", 4.0, "907-555-1234", 4.0))
    }
}
