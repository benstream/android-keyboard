package org.futo.inputmethod.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MoreKeysPopupSelectionTest {
    private val labels = listOf(".", "?", ",", "!")

    private fun periodPopupParams(): MoreKeysKeyboard.MoreKeysKeyboardParams {
        val params = MoreKeysKeyboard.MoreKeysKeyboardParams()
        params.setParameters(4, 5, 132, 317, 1150, 1440, false, false, 0)
        params.mLeftKeys = 2
        params.mRightKeys = 2
        return params
    }

    private fun labelAtX(params: MoreKeysKeyboard.MoreKeysKeyboardParams, x: Int): String? {
        for (i in labels.indices) {
            val keyX = params.getX(i, 0)
            if (keyX <= x && x < keyX + params.mDefaultKeyWidth) {
                return labels[i]
            }
        }
        return null
    }

    @Test
    fun periodPopupColumnsMatchSwiftKeyOrder() {
        val params = periodPopupParams()
        assertEquals(264, params.getX(0, 0))
        assertEquals(396, params.getX(1, 0))
        assertEquals(132, params.getX(2, 0))
        assertEquals(0, params.getX(3, 0))
    }

    @Test
    fun fingerPositionSelectsOptionUnderIt() {
        val params = periodPopupParams()
        val columnWidth = params.mDefaultKeyWidth
        assertEquals("!", labelAtX(params, columnWidth / 2))
        assertEquals(",", labelAtX(params, columnWidth + columnWidth / 2))
        assertEquals(".", labelAtX(params, 2 * columnWidth + columnWidth / 2))
        assertEquals("?", labelAtX(params, 3 * columnWidth + columnWidth / 2))
    }

    @Test
    fun defaultColumnIsPeriod() {
        val params = periodPopupParams()
        val defaultColumnX = params.getDefaultKeyCoordX()
        assertEquals(264, defaultColumnX)
        assertEquals(".", labelAtX(params, defaultColumnX + params.mDefaultKeyWidth / 2))
        val defaultX = defaultColumnX + params.mDefaultKeyWidth / 2
        assertEquals(330, defaultX)
        assertTrue(defaultColumnX <= defaultX && defaultX < defaultColumnX + params.mDefaultKeyWidth)
    }
}
