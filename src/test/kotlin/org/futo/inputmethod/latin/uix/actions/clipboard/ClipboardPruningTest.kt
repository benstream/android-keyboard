package org.futo.inputmethod.latin.uix.actions.clipboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipboardPruningTest {
    private fun entry(
        timestamp: Long,
        pinned: Boolean = false,
        shortcut: String? = null,
        text: String = "text"
    ) = ClipboardEntry(
        timestamp = timestamp,
        pinned = pinned,
        text = text,
        uri = null,
        mimeTypes = emptyList(),
        shortcut = shortcut
    )

    @Test
    fun pinnedAndShortcutEntriesAreExempt() {
        assertTrue(isClipboardEntryExemptFromPruning(entry(0, pinned = true)))
        assertTrue(isClipboardEntryExemptFromPruning(entry(0, shortcut = "addr")))
        assertFalse(isClipboardEntryExemptFromPruning(entry(0)))
    }

    @Test
    fun agePruningRemovesOnlyOldUnpinnedWithoutShortcut() {
        val old = entry(100, text = "old")
        val oldPinned = entry(100, pinned = true, text = "old pinned")
        val oldShortcut = entry(100, shortcut = "addr", text = "old shortcut")
        val recent = entry(500, text = "recent")

        val result = clipboardEntriesToPruneByAge(
            listOf(old, oldPinned, oldShortcut, recent),
            minimumTimestamp = 300
        )

        assertEquals(listOf(old), result)
    }

    @Test
    fun countPruningIgnoresPinnedAndShortcutEntries() {
        val first = entry(100, text = "first")
        val second = entry(200, text = "second")
        val third = entry(300, text = "third")
        val pinned = entry(400, pinned = true, text = "pinned")
        val shortcut = entry(500, shortcut = "addr", text = "shortcut")

        val result = clipboardEntriesToPruneByCount(
            listOf(first, second, third, pinned, shortcut),
            maxItems = 2
        )

        assertEquals(listOf(first), result)
    }
}
