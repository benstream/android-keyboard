package org.futo.inputmethod.latin.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FastInstructionsTest {
    private val old = "Features\t: fp asimd evtstrm aes pmull sha1 sha2 crc32 cpuid"
    private val new = "Features\t: fp asimd evtstrm aes pmull sha1 sha2 crc32 atomics fphp asimdhp cpuid asimdrdm lrcpc dcpop asimddp"

    private fun phone(vararg cores: String) = cores.withIndex().joinToString("\n\n") { (i, features) ->
        "processor\t: $i\nBogoMIPS\t: 38.40\n$features\nCPU implementer\t: 0x41"
    }

    @Test
    fun newPhonesHaveThem() = assertTrue(FastInstructions.areListedIn(phone(new, new)))

    @Test
    fun oldPhonesDoNot() = assertFalse(FastInstructions.areListedIn(phone(old, old)))

    @Test
    fun everyCoreMustHaveThem() = assertFalse(FastInstructions.areListedIn(phone(new, old)))

    /** On Android 8 it lists instructions that only four of its eight cores have. From golang/go issue 28431. */
    @Test
    fun theGalaxyS9DoesNot() =
        assertFalse(FastInstructions.areListedIn(phone("Features	: fp asimd evtstrm aes pmull sha1 sha2 crc32 atomics fphp asimdhp")))

    @Test
    fun eachOneIsNeeded() {
        for (name in listOf("asimddp", "asimdhp", "fphp", "asimdrdm", "atomics", "crc32")) {
            assertFalse(name, FastInstructions.areListedIn(phone(new.replace(" $name", ""))))
        }
    }

    @Test
    fun unknownProcessorsDoNot() {
        assertFalse(FastInstructions.areListedIn(""))
        assertFalse(FastInstructions.areListedIn("processor\t: 0\nflags\t\t: fpu sse2 avx2"))
    }
}
