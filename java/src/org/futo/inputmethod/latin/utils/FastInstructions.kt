package org.futo.inputmethod.latin.utils

import java.io.File
import java.io.IOException

/** Whether the processor has every instruction that the library jni_latinime_fast is built with. */
object FastInstructions {
    private val needed = setOf("asimddp", "asimdhp", "fphp", "asimdrdm", "atomics", "crc32")

    @JvmStatic
    fun areSupported(): Boolean = try {
        areListedIn(File("/proc/cpuinfo").readText())
    } catch (_: IOException) {
        false
    }

    fun areListedIn(cpuInfo: String): Boolean {
        val cores = cpuInfo.lines().filter { it.startsWith("Features") }
        return cores.isNotEmpty() && cores.all { it.substringAfter(':').trim().split(' ').containsAll(needed) }
    }
}
