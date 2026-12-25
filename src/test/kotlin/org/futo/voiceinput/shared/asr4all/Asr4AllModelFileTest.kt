package org.futo.voiceinput.shared.asr4all

import org.futo.inputmethod.latin.uix.FileKind
import org.futo.inputmethod.latin.uix.preferenceKeyFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest

class Asr4AllModelFileTest {
    @Test
    fun acceptsOnlyTheTestedFile() {
        assertTrue(Asr4AllModelFile.isAccepted(Asr4AllModelFile.SIZE_BYTES, Asr4AllModelFile.SHA256))
        assertFalse(
            Asr4AllModelFile.isAccepted(
                Asr4AllModelFile.SIZE_BYTES,
                "5791f76d0f010885f36aa4b93e1d560fef0c8416004c97a843e9c5d640a036d1"
            )
        )
        assertFalse(Asr4AllModelFile.isAccepted(Asr4AllModelFile.SIZE_BYTES + 1, Asr4AllModelFile.SHA256))
        assertFalse(Asr4AllModelFile.isAccepted(Asr4AllModelFile.SIZE_BYTES - 1, Asr4AllModelFile.SHA256))
        assertFalse(Asr4AllModelFile.isAccepted(0, ""))
    }

    @Test
    fun copiesWhileHashing() {
        val output = ByteArrayOutputStream()
        val (size, sha256) = Asr4AllModelFile.copyAndHash(ByteArrayInputStream("abc".toByteArray()), output)
        assertEquals(3L, size)
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", sha256)
        assertEquals("abc", output.toString(Charsets.UTF_8.name()))
    }

    @Test
    fun hashesInputLongerThanTheBuffer() {
        val input = ByteArray(200_000) { (it % 251).toByte() }
        val output = ByteArrayOutputStream()
        val (size, sha256) = Asr4AllModelFile.copyAndHash(ByteArrayInputStream(input), output)
        assertEquals(input.size.toLong(), size)
        assertEquals(input.toList(), output.toByteArray().toList())
        val expected = MessageDigest.getInstance("SHA-256").digest(input).joinToString("") { "%02x".format(it) }
        assertEquals(expected, sha256)
    }

    @Test
    fun asr4AllSettingIsSeparateFromTheWhisperModelSetting() {
        assertNotEquals(FileKind.Asr4All.preferenceKeyFor("en"), FileKind.VoiceInput.preferenceKeyFor("en"))
    }
}
