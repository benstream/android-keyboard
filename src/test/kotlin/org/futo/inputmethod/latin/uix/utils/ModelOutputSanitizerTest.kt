package org.futo.inputmethod.latin.uix.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelOutputSanitizerTest {
    @Test
    fun iKeepsItsCapital() {
        for (text in listOf("I", "I think so", "I'm late", "I’m late", "I'll call", "I've been there")) {
            assertTrue(text, ModelOutputSanitizer.startsWithEnglishI(text))
        }
    }

    @Test
    fun otherWordsWithICanBecomeLowercase() {
        for (text in listOf("", "It's late", "In the morning", "If so", "Is it")) {
            assertFalse(text, ModelOutputSanitizer.startsWithEnglishI(text))
        }
    }
}
