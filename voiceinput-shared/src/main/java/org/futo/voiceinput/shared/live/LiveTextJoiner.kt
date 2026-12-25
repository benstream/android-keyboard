package org.futo.voiceinput.shared.live

data class LiveTextState(
    val lockedText: String = "",
    val lastPassText: String = "",
    val stableWords: List<String> = emptyList(),
    val shownText: String = ""
)

class LiveTextJoiner {
    fun onPass(state: LiveTextState, passText: String): LiveTextState {
        val newWords = splitWords(passText)
        if (newWords.isEmpty()) return state

        if (state.stableWords.isNotEmpty() && !startsWith(newWords, state.stableWords)) {
            return state
        }

        val lastWords = splitWords(state.lastPassText)
        val common = commonPrefix(lastWords, newWords)
        val stable = if (common.size >= state.stableWords.size) common else state.stableWords
        val windowText = newWords.joinToString(" ")
        val shown = joinText(state.lockedText, windowText)
        return state.copy(
            lastPassText = passText.trim(),
            stableWords = stable,
            shownText = shown
        )
    }

    fun onLock(state: LiveTextState, lockedPassText: String): LiveTextState {
        val lockedWords = splitWords(lockedPassText)
        val locked = if (lockedWords.isEmpty()) {
            state.lockedText
        } else {
            joinText(state.lockedText, lockedWords.joinToString(" "))
        }
        return LiveTextState(
            lockedText = locked,
            lastPassText = "",
            stableWords = emptyList(),
            shownText = locked
        )
    }

    private fun splitWords(text: String): List<String> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return emptyList()
        return trimmed.split(Regex("\\s+"))
    }

    private fun startsWith(words: List<String>, prefix: List<String>): Boolean {
        if (words.size < prefix.size) return false
        for (i in prefix.indices) {
            if (words[i] != prefix[i]) return false
        }
        return true
    }

    private fun commonPrefix(a: List<String>, b: List<String>): List<String> {
        val count = minOf(a.size, b.size)
        var i = 0
        while (i < count && a[i] == b[i]) i++
        return b.subList(0, i).toList()
    }

    private fun joinText(a: String, b: String): String {
        val left = a.trimEnd()
        val right = b.trimStart()
        return when {
            left.isEmpty() -> right
            right.isEmpty() -> left
            else -> "$left $right"
        }
    }
}
