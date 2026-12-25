package org.futo.voiceinput.shared.live

/** [coveredSample] is the end of the audio that [shownText] accounts for. */
data class LiveTextState(
    val lockedText: String = "",
    val windowWords: List<String> = emptyList(),
    val coveredSample: Long = 0L
) {
    val shownText: String
        get() = (listOf(lockedText) + windowWords).filter { it.isNotEmpty() }.joinToString(" ")
}

/** Joins the text of finished windows with the newest pass over the current one. */
class LiveTextJoiner {
    fun onPass(state: LiveTextState, passText: String, audioEnd: Long): LiveTextState {
        val words = splitWords(passText)
        if (words.isEmpty()) return state
        return state.copy(windowWords = words, coveredSample = audioEnd)
    }

    /**
     * [lockPassText] is the result of a pass over the window up to [cutSample] only. Words already
     * shown from after the cut stay visible until the next window's first pass replaces them.
     */
    fun onLock(state: LiveTextState, lockPassText: String, cutSample: Long): LiveTextState {
        val words = splitWords(lockPassText)
        val shown = state.windowWords
        val shownPastCut = state.coveredSample > cutSample

        val locked = if (words.isEmpty() && !shownPastCut) shown else words
        val tail = if (shownPastCut && startsWithSameWords(shown, words)) shown.drop(words.size) else emptyList()

        return LiveTextState(
            lockedText = (listOf(state.lockedText) + locked).filter { it.isNotEmpty() }.joinToString(" "),
            windowWords = tail,
            coveredSample = if (tail.isEmpty()) cutSample else state.coveredSample
        )
    }

    private fun splitWords(text: String): List<String> =
        text.split(whitespace).filter { it.isNotEmpty() }

    private fun startsWithSameWords(words: List<String>, prefix: List<String>): Boolean =
        words.size >= prefix.size && prefix.indices.all { normalize(words[it]) == normalize(prefix[it]) }

    private fun normalize(word: String): String =
        word.filter { it.isLetterOrDigit() }.lowercase().ifEmpty { word }

    private companion object {
        val whitespace = Regex("\\s+")
    }
}
