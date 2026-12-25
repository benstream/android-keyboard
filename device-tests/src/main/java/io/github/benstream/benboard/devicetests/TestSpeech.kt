package io.github.benstream.benboard.devicetests

import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The sound file and its words, both made by run-device-tests.sh. */
object TestSpeech {
    private const val FOLDER = "/data/local/tmp/benboard-tests"

    /** 16 kHz mono */
    fun samples(): FloatArray {
        val shorts = ByteBuffer.wrap(read("speech.raw")).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        return FloatArray(shorts.remaining()) { shorts.get(it) / 32768f }
    }

    fun shareOfWordsIn(text: String): Double {
        val expected = words(String(read("speech.txt")))
        val heard = words(text).toSet()
        return expected.count { it in heard }.toDouble() / expected.size
    }

    private fun words(text: String) = text.lowercase().split(Regex("[^a-z']+")).filter { it.isNotEmpty() }

    /** Read as the shell user, because the app may not open files that adb pushed. */
    private fun read(name: String): ByteArray {
        val output = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("cat $FOLDER/$name")
        return ParcelFileDescriptor.AutoCloseInputStream(output).use { it.readBytes() }
    }
}
