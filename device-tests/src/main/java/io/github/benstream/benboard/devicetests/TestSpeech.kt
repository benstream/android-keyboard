package io.github.benstream.benboard.devicetests

import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The sound file and its words, both made by run-device-tests.sh. */
object TestSpeech {
    private const val FOLDER = "/data/local/tmp/benboard-tests"

    /** The asr4all model, which only the asr4all job in the build workflow downloads. */
    fun copyAsr4AllModelTo(file: File) = open("asr4all.gguf").use { input ->
        file.outputStream().use { input.copyTo(it) }
    }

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
    private fun open(name: String): InputStream {
        val output = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("cat $FOLDER/$name")
        return ParcelFileDescriptor.AutoCloseInputStream(output)
    }

    private fun read(name: String): ByteArray = open(name).use { it.readBytes() }
}
