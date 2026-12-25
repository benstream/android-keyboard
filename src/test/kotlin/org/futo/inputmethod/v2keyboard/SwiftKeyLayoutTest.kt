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

    private fun AbstractKey.effectiveWidth(row: Row, keyboard: Keyboard): KeyWidth = when (this) {
        is BaseKey -> attributes.getEffectiveAttributes(row, keyboard).width!!
        is GapKey -> attributes.getEffectiveAttributes(row, keyboard).width!!
        is TemplatedKey -> templateKey.effectiveWidth(row, keyboard)
        is CaseSelector -> normal.effectiveWidth(row, keyboard)
        is ActionKeySelector -> enabled.effectiveWidth(row, keyboard)
        is EnterKey -> attributes.getEffectiveAttributes(row, keyboard).width!!
        is ActionKey -> attributes.getEffectiveAttributes(row, keyboard).width!!
        is ContextualKey -> attributes.getEffectiveAttributes(row, keyboard).width!!
        is OptionalZWNJKey -> attributes.getEffectiveAttributes(row, keyboard).width!!
        else -> error("Unsupported key type ${this::class.simpleName}")
    }

    @Test
    fun swiftKeyRowsFitAt1440px() {
        val layoutWidth = 1440f
        val layouts = listOf(
            "swiftkey_parity.yaml" to 5,
            "swiftkey_symbols.yaml" to 4,
            "swiftkey_symbols_shift.yaml" to 4
        )
        for ((fileName, expectedRows) in layouts) {
            val keyboard = parseKeyboardYamlString(
                File("java/assets/swiftkey/$fileName").readText()
            )
            val rows = keyboard.getEffectiveRows(0).filter { row ->
                when (keyboard.numberRowMode) {
                    NumberRowMode.UserConfigurable -> true
                    NumberRowMode.AlwaysEnabled -> true
                    NumberRowMode.AlwaysDisabled -> !row.isNumberRow
                }
            }.filter { it.numRowMode.displayByDefault }
            assertEquals("$fileName row count", expectedRows, rows.size)

            val regularKeyWidth = keyboard.overrideWidths[KeyWidth.Regular]?.let { it * layoutWidth } ?: run {
                (layoutWidth / rows.filter { it.isLetterRow }.maxOf { it.keys.size }.toFloat()) - EPS
            }
            assertTrue("$fileName regular key width $regularKeyWidth is not finite", regularKeyWidth.isFinite())

            for ((rowIndex, row) in rows.withIndex()) {
                val widths = row.keys.map { it.effectiveWidth(row, keyboard) }
                val fixedWidth = widths.sumOf { width ->
                    when (width) {
                        KeyWidth.Grow, KeyWidth.FunctionalKey -> 0.0
                        KeyWidth.Regular -> regularKeyWidth.toDouble()
                        else -> (keyboard.overrideWidths[width]
                            ?: error("$fileName row $rowIndex uses undeclared width $width")) * layoutWidth.toDouble()
                    }
                }
                assertTrue(
                    "$fileName row $rowIndex fixed widths $fixedWidth exceed $layoutWidth",
                    fixedWidth <= layoutWidth.toDouble() + 1e-3
                )

                val regularCount = widths.count { it == KeyWidth.Regular }
                val remainingSpace = layoutWidth.toDouble() - fixedWidth
                val localRegularKeyWidth = if (regularCount == 0) {
                    if (remainingSpace < 0.0) Double.NEGATIVE_INFINITY else regularKeyWidth.toDouble()
                } else {
                    minOf(regularKeyWidth.toDouble(), remainingSpace / regularCount)
                }
                assertTrue(
                    "$fileName row $rowIndex regular key width $localRegularKeyWidth is not finite",
                    localRegularKeyWidth.isFinite()
                )
            }
        }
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
