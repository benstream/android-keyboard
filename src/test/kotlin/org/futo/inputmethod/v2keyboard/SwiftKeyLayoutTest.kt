package org.futo.inputmethod.v2keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SwiftKeyLayoutTest {
    private val keyboard = parseKeyboardYamlString(
        File("java/assets/swiftkey/swiftkey_parity.yaml").readText()
    )

    @Test
    fun parsesRows() {
        assertEquals("SwiftKey", keyboard.name)
        val rows = keyboard.getEffectiveRows(0)
        assertEquals(5, rows.size)
        assertTrue(rows[0].isNumberRow)
        assertTrue(rows[4].isBottomRow)
        assertEquals(10, rows[0].keys.size)
        assertEquals(10, rows[1].keys.size)
        assertEquals(9, rows[2].keys.size)
        assertEquals(9, rows[3].keys.size)
        assertEquals(6, rows[4].keys.size)
    }

    @Test
    fun parsesHintsAndLabels() {
        val rows = keyboard.getEffectiveRows(0)
        val q = rows[1].keys[0] as BaseKey
        assertEquals("q", q.spec)
        assertEquals("%", q.hint)
        val m = rows[3].keys[7] as BaseKey
        assertEquals("m", m.spec)
        assertEquals("/", m.hint)
        val space = rows[4].keys[3] as BaseKey
        assertEquals("benboard|!code/key_space", space.spec)
        val period = rows[4].keys[4] as BaseKey
        assertEquals(",!?", period.hint)
        assertEquals(listOf(".", "?", ",", "!"), period.moreKeys)
        assertTrue(rows[4].keys[1] is ActionKey)
    }
}
