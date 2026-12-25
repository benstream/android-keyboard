package org.futo.inputmethod.latin.uix

import java.io.EOFException
import java.io.IOException
import java.io.InputStream

/**
 * Reads the model architecture from the header of a GGUF file. benboard's word prediction models and
 * FUTO's asr4all speech models are both GGUF files, so the file's contents decide which one it is.
 *
 * Every length in the header is checked before it is used, because the file may be damaged or may
 * not be a GGUF file at all.
 */
object GgufHeader {
    private const val MAGIC = 0x46554747L // "GGUF" as a little-endian number
    private const val ARCHITECTURE_KEY = "general.architecture"
    private const val MAX_BYTES_READ = 16L * 1024 * 1024
    private const val MAX_KEY_BYTES = 1024L
    private const val MAX_STRING_BYTES = 1024L * 1024
    private const val MAX_ARRAY_ELEMENTS = 1_000_000L
    private const val MAX_PAIRS = 100_000L

    private const val TYPE_UINT8 = 0L
    private const val TYPE_INT8 = 1L
    private const val TYPE_UINT16 = 2L
    private const val TYPE_INT16 = 3L
    private const val TYPE_UINT32 = 4L
    private const val TYPE_INT32 = 5L
    private const val TYPE_FLOAT32 = 6L
    private const val TYPE_BOOL = 7L
    private const val TYPE_STRING = 8L
    private const val TYPE_ARRAY = 9L
    private const val TYPE_UINT64 = 10L
    private const val TYPE_INT64 = 11L
    private const val TYPE_FLOAT64 = 12L

    /** Returns the `general.architecture` text, or null if the file is not a GGUF file or is damaged. */
    fun architecture(input: InputStream): String? = try {
        readArchitecture(Reader(input))
    } catch (_: IOException) {
        null
    }

    private fun readArchitecture(reader: Reader): String? {
        if (reader.u32() != MAGIC) return null
        val version = reader.u32()
        if (version < 1 || version > 3) return null
        reader.u64() // tensor count
        val pairs = reader.u64()
        if (pairs < 0 || pairs > MAX_PAIRS) return null
        var i = 0L
        while (i < pairs) {
            val key = reader.string(MAX_KEY_BYTES) ?: return null
            val type = reader.u32()
            if (key == ARCHITECTURE_KEY) {
                return if (type == TYPE_STRING) reader.string(MAX_STRING_BYTES) else null
            }
            reader.skipValue(type, 0)
            i++
        }
        return null
    }

    private class Reader(private val input: InputStream) {
        private var read = 0L

        fun u8(): Int {
            val b = input.read()
            if (b < 0) throw EOFException()
            count(1)
            return b
        }

        fun u32(): Long {
            var value = 0L
            for (i in 0 until 4) value = value or (u8().toLong() shl (8 * i))
            return value
        }

        fun u64(): Long {
            var value = 0L
            for (i in 0 until 8) value = value or (u8().toLong() shl (8 * i))
            return value
        }

        fun string(maxBytes: Long): String? {
            val length = u64()
            if (length < 0 || length > maxBytes) return null
            val bytes = ByteArray(length.toInt())
            var done = 0
            while (done < bytes.size) {
                val n = input.read(bytes, done, bytes.size - done)
                if (n < 0) throw EOFException()
                done += n
            }
            count(length)
            return String(bytes, Charsets.UTF_8)
        }

        fun skip(length: Long) {
            if (length < 0) throw IOException("negative length")
            count(length)
            var left = length
            val buffer = ByteArray(8192)
            while (left > 0) {
                val n = input.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
                if (n < 0) throw EOFException()
                left -= n
            }
        }

        fun skipValue(type: Long, depth: Int) {
            when (type) {
                TYPE_UINT8, TYPE_INT8, TYPE_BOOL -> skip(1)
                TYPE_UINT16, TYPE_INT16 -> skip(2)
                TYPE_UINT32, TYPE_INT32, TYPE_FLOAT32 -> skip(4)
                TYPE_UINT64, TYPE_INT64, TYPE_FLOAT64 -> skip(8)
                TYPE_STRING -> {
                    val length = u64()
                    if (length < 0 || length > MAX_STRING_BYTES) throw IOException("string too long")
                    skip(length)
                }
                TYPE_ARRAY -> {
                    if (depth > 0) throw IOException("nested array")
                    val elementType = u32()
                    val count = u64()
                    if (count < 0 || count > MAX_ARRAY_ELEMENTS) throw IOException("array too long")
                    val size = fixedSize(elementType)
                    if (size > 0) {
                        if (count > Long.MAX_VALUE / size) throw IOException("array too long")
                        skip(count * size)
                    } else {
                        var i = 0L
                        while (i < count) {
                            skipValue(elementType, depth + 1)
                            i++
                        }
                    }
                }
                else -> throw IOException("unknown type")
            }
        }

        private fun fixedSize(type: Long): Long = when (type) {
            TYPE_UINT8, TYPE_INT8, TYPE_BOOL -> 1
            TYPE_UINT16, TYPE_INT16 -> 2
            TYPE_UINT32, TYPE_INT32, TYPE_FLOAT32 -> 4
            TYPE_UINT64, TYPE_INT64, TYPE_FLOAT64 -> 8
            else -> 0
        }

        private fun count(n: Long) {
            read += n
            if (read > MAX_BYTES_READ) throw IOException("header too long")
        }
    }
}
