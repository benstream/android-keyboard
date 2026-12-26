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
        return state.copy(windowWords = continueText(state.lockedText, words), coveredSample = audioEnd)
    }

    /**
     * [lockPassText] is the result of a pass over the window up to [cutSample] only. Words already
     * shown from after the cut stay visible until the next window's first pass replaces them.
     */
    fun onLock(state: LiveTextState, lockPassText: String, cutSample: Long): LiveTextState {
        val words = splitWords(lockPassText)
        val shown = state.windowWords
        val shownPastCut = state.coveredSample > cutSample

        val locked = if (words.isEmpty() && !shownPastCut) shown else continueText(state.lockedText, words)
        val tail = if (shownPastCut && startsWithSameWords(shown, words)) shown.drop(words.size) else emptyList()

        return LiveTextState(
            lockedText = (listOf(state.lockedText) + locked).filter { it.isNotEmpty() }.joinToString(" "),
            windowWords = tail,
            coveredSample = if (tail.isEmpty()) cutSample else state.coveredSample
        )
    }

    /** Locks the words shown. The next window then has to start at [LiveTextState.coveredSample]. */
    fun lockShown(state: LiveTextState) =
        LiveTextState(lockedText = state.shownText, coveredSample = state.coveredSample)

    /** The text of the last pass, over the audio after the locked text. */
    fun finish(state: LiveTextState, passText: String): String =
        (listOf(state.lockedText) + continueText(state.lockedText, splitWords(passText)))
            .filter { it.isNotEmpty() }.joinToString(" ")

    /** Whisper starts every pass with a capital, also when the pass goes on in the middle of a sentence. */
    private fun continueText(before: String, words: List<String>): List<String> {
        val first = words.firstOrNull() ?: return words
        val isNewSentence = before.isEmpty() || before.trimEnd('"', '”', '\'', '’', ')', ']').lastOrNull() in SENTENCE_ENDS
        val isEnglishI = first[0] == 'I' && first.getOrNull(1)?.isLetter() != true
        val isAcronym = first.length > 1 && first[0].isUpperCase() && first[1].isUpperCase()
        if (isNewSentence || isEnglishI || isAcronym) return words
        return listOf(first.replaceFirstChar { it.lowercase() }) + words.drop(1)
    }

    private companion object {
        val SENTENCE_ENDS = setOf('.', '!', '?', ':', '…')
    }
}

/** Drops the words at the start of [text] that are also the last of [before]. */
fun dropRepeatedWords(text: String, before: List<String>): String {
    val words = splitWords(text)
    val repeated = (before.size downTo 1).firstOrNull { startsWithSameWords(words, before.takeLast(it)) } ?: return text
    return words.drop(repeated).joinToString(" ")
}

fun splitWords(text: String): List<String> = text.split(whitespace).filter { it.isNotEmpty() }

private fun startsWithSameWords(words: List<String>, prefix: List<String>): Boolean =
    words.size >= prefix.size && prefix.indices.all { normalize(words[it]) == normalize(prefix[it]) }

private fun normalize(word: String): String =
    word.filter { it.isLetterOrDigit() }.lowercase().ifEmpty { word }

private val whitespace = Regex("\\s+")
