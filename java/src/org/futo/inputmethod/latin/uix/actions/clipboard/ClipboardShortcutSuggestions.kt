package org.futo.inputmethod.latin.uix.actions.clipboard

import org.futo.inputmethod.latin.SuggestedWords
import org.futo.inputmethod.latin.SuggestedWords.SuggestedWordInfo
import java.util.Locale

object ClipboardShortcutSuggestions {
    @Volatile
    private var shortcuts: Map<String, String> = emptyMap()

    @JvmStatic
    fun updateShortcuts(shortcuts: Map<String, String>) {
        val normalized = HashMap<String, String>()
        for ((shortcut, text) in shortcuts) {
            val key = shortcut.trim().lowercase(Locale.ROOT)
            if (key.isNotEmpty() && !key.any { it.isWhitespace() } && text.isNotEmpty()) {
                normalized[key] = text
            }
        }
        this.shortcuts = normalized
    }

    @JvmStatic
    fun lookup(typedWord: String): String? {
        if (typedWord.isEmpty()) return null
        return shortcuts[typedWord.lowercase(Locale.ROOT)]
    }

    @JvmStatic
    fun applyToSuggestedWords(words: SuggestedWords, typedWord: String): SuggestedWords {
        val clipText = lookup(typedWord) ?: return words
        if (clipText == typedWord) return words

        val list = ArrayList<SuggestedWordInfo>(words.mSuggestedWordInfoList.size + 1)
        list.addAll(words.mSuggestedWordInfoList)
        val insertIndex = if (list.isNotEmpty() && list[0].isKindOf(SuggestedWordInfo.KIND_TYPED)) 1 else 0
        val shortcutInfo = SuggestedWordInfo(
            clipText,
            "",
            SuggestedWordInfo.MAX_SCORE,
            SuggestedWordInfo.KIND_CLIPBOARD_SHORTCUT,
            null,
            SuggestedWordInfo.NOT_AN_INDEX,
            SuggestedWordInfo.NOT_A_CONFIDENCE
        )
        list.add(insertIndex, shortcutInfo)
        return SuggestedWords(
            list,
            words.mRawSuggestions,
            words.mTypedWordInfo,
            words.mTypedWordValid,
            false,
            words.mIsObsoleteSuggestions,
            words.mInputStyle,
            words.mSequenceNumber,
            words.mHighlightedCandidate
        )
    }
}

fun clipboardShortcutPreview(text: String, maxLength: Int = 28): String {
    val singleLine = text.replace(Regex("\\s+"), " ").trim()
    return if (singleLine.length > maxLength) {
        singleLine.substring(0, maxLength) + "…"
    } else {
        singleLine
    }
}
