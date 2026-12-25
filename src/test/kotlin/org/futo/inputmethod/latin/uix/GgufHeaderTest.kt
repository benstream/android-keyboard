package org.futo.inputmethod.latin.uix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class GgufHeaderTest {
    private class Builder {
        private val out = ByteArrayOutputStream()

        fun u32(value: Long) {
            for (i in 0 until 4) out.write(((value shr (8 * i)) and 0xff).toInt())
        }

        fun u64(value: Long) {
            for (i in 0 until 8) out.write(((value shr (8 * i)) and 0xff).toInt())
        }

        fun string(text: String) {
            val bytes = text.toByteArray(Charsets.UTF_8)
            u64(bytes.size.toLong())
            out.write(bytes)
        }

        fun bytes(bytes: ByteArray) = out.write(bytes)

        fun build(): ByteArray = out.toByteArray()
    }

    private fun gguf(pairs: List<Pair<String, Any>>, version: Int = 3): ByteArray {
        val b = Builder()
        b.bytes("GGUF".toByteArray(Charsets.US_ASCII))
        b.u32(version.toLong())
        b.u64(0)
        b.u64(pairs.size.toLong())
        for ((key, value) in pairs) {
            b.string(key)
            when (value) {
                is String -> {
                    b.u32(8)
                    b.string(value)
                }
                is Int -> {
                    b.u32(4)
                    b.u32(value.toLong() and 0xffffffffL)
                }
                is Long -> {
                    b.u32(10)
                    b.u64(value)
                }
                is Boolean -> {
                    b.u32(7)
                    b.bytes(byteArrayOf(if (value) 1 else 0))
                }
                is Float -> {
                    b.u32(6)
                    b.u32(value.toBits().toLong() and 0xffffffffL)
                }
                is List<*> -> {
                    b.u32(9)
                    if (value.all { it is String }) {
                        b.u32(8)
                        b.u64(value.size.toLong())
                        value.forEach { b.string(it as String) }
                    } else {
                        b.u32(4)
                        b.u64(value.size.toLong())
                        value.forEach { b.u32((it as Int).toLong() and 0xffffffffL) }
                    }
                }
                else -> throw IllegalArgumentException("unsupported value $value")
            }
        }
        return b.build()
    }

    private fun architecture(bytes: ByteArray) = GgufHeader.architecture(ByteArrayInputStream(bytes))

    private fun kind(bytes: ByteArray) = determineFileKind(ByteArrayInputStream(bytes)).kind

    private val asr4All = gguf(listOf("general.architecture" to "asr4all", "general.name" to "asr4all-m"))

    @Test
    fun asr4AllModelIsRecognised() {
        assertEquals("asr4all", architecture(asr4All))
        assertEquals(FileKind.Asr4All, kind(asr4All))
    }

    @Test
    fun theRealModelHeaderIsRecognised() {
        // The first 80 bytes of asr4all-m-gptq-Q8_0.gguf: header, key, type and "asr4all"
        val hex = "47 47 55 46 03 00 00 00 6d 03 00 00 00 00 00 00 75 00 00 00 00 00 00 00 " +
                "14 00 00 00 00 00 00 00 67 65 6e 65 72 61 6c 2e 61 72 63 68 69 74 65 63 74 75 72 65 " +
                "08 00 00 00 07 00 00 00 00 00 00 00 61 73 72 34 61 6c 6c 0c 00 00 00 00 00 00 00 67"
        val bytes = hex.split(" ").map { it.toInt(16).toByte() }.toByteArray()
        assertEquals("asr4all", architecture(bytes))
        assertEquals(FileKind.Asr4All, kind(bytes))
    }

    @Test
    fun otherArchitecturesStayTransformerModels() {
        val llama = gguf(listOf("general.architecture" to "llama", "general.name" to "keyboard"))
        assertEquals("llama", architecture(llama))
        assertEquals(FileKind.Transformer, kind(llama))
    }

    @Test
    fun architectureIsFoundAfterOtherValues() {
        val bytes = gguf(
            listOf(
                "general.name" to "keyboard",
                "tokenizer.ggml.tokens" to listOf("a", "b", "c"),
                "tokenizer.ggml.scores" to listOf(1, 2, 3),
                "flag" to true,
                "scale" to 1.5f,
                "count" to 1234567890123L,
                "general.architecture" to "asr4all"
            )
        )
        assertEquals("asr4all", architecture(bytes))
    }

    @Test
    fun aCutOffHeaderIsNotRecognisedAndDoesNotCrash() {
        // 24 bytes of header, 28 for the key, 4 for the type, 8 for the length, then "asr4all"
        val complete = 71
        for (length in 0 until asr4All.size) {
            val bytes = asr4All.copyOf(length)
            if (length < complete) {
                assertNull("length $length", architecture(bytes))
                // Fewer than 4 bytes are not any known file kind
                val expected = if (length < 4) FileKind.Invalid else FileKind.Transformer
                assertEquals("length $length", expected, kind(bytes))
            } else {
                assertEquals("length $length", "asr4all", architecture(bytes))
                assertEquals("length $length", FileKind.Asr4All, kind(bytes))
            }
        }
    }

    @Test
    fun hugeLengthsAreRejected() {
        val hugeKey = Builder().apply {
            bytes("GGUF".toByteArray(Charsets.US_ASCII))
            u32(3)
            u64(0)
            u64(1)
            u64(Long.MAX_VALUE)
        }.build()
        assertNull(architecture(hugeKey))

        val hugeString = Builder().apply {
            bytes("GGUF".toByteArray(Charsets.US_ASCII))
            u32(3)
            u64(0)
            u64(1)
            string("general.architecture")
            u32(8)
            u64(1L shl 40)
        }.build()
        assertNull(architecture(hugeString))

        val hugeArray = Builder().apply {
            bytes("GGUF".toByteArray(Charsets.US_ASCII))
            u32(3)
            u64(0)
            u64(2)
            string("tokenizer.ggml.tokens")
            u32(9)
            u32(8)
            u64(Long.MAX_VALUE)
        }.build()
        assertNull(architecture(hugeArray))

        val hugeArrayOfStrings = Builder().apply {
            bytes("GGUF".toByteArray(Charsets.US_ASCII))
            u32(3)
            u64(0)
            u64(2)
            string("tokenizer.ggml.tokens")
            u32(9)
            u32(8)
            u64(1)
            u64(1L shl 40)
        }.build()
        assertNull(architecture(hugeArrayOfStrings))
    }

    @Test
    fun unknownTypesAndVersionsAreRejected() {
        val unknownType = Builder().apply {
            bytes("GGUF".toByteArray(Charsets.US_ASCII))
            u32(3)
            u64(0)
            u64(2)
            string("some.key")
            u32(99)
            string("general.architecture")
            u32(8)
            string("asr4all")
        }.build()
        assertNull(architecture(unknownType))

        assertNull(architecture(gguf(listOf("general.architecture" to "asr4all"), version = 4)))
        assertNull(architecture("not a gguf file".toByteArray()))
        assertNull(architecture(ByteArray(0)))
    }

    @Test
    fun otherFileKindsAreUnchanged() {
        // determineFileKind reads the magic as a big-endian number, so these are the bytes of 0x6c6d6767
        val voiceInput = Builder().apply { bytes(byteArrayOf(0x6c, 0x6d, 0x67, 0x67)) }.build()
        assertEquals(FileKind.VoiceInput, kind(voiceInput))
    }
}
