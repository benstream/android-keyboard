package org.futo.inputmethod.latin.uix.actions.clipboard

fun isClipboardEntryExemptFromPruning(entry: ClipboardEntry): Boolean =
    entry.pinned || !entry.shortcut.isNullOrBlank()

fun clipboardEntriesToPruneByAge(entries: List<ClipboardEntry>, minimumTimestamp: Long): List<ClipboardEntry> =
    entries.filter { !isClipboardEntryExemptFromPruning(it) && it.timestamp < minimumTimestamp }

fun clipboardEntriesToPruneByCount(entries: List<ClipboardEntry>, maxItems: Int): List<ClipboardEntry> {
    val removable = entries.filter { !isClipboardEntryExemptFromPruning(it) }
    val excess = removable.size - maxItems
    if (excess <= 0) return emptyList()
    return removable.take(excess)
}
