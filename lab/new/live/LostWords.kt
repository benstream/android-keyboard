package org.futo.voiceinput.shared.live

/** Words, and how much speech they were heard in. Pauses don't count as speech. */
class HeardWords(text: String, val speechSeconds: Double) {
    /** Digits count one by one, because a phone number is written as one word. */
    val count = splitWords(text).sumOf { word -> if (word.any(Char::isLetterOrDigit)) maxOf(1, word.count(Char::isDigit)) else 0 }
}

/**
 * Whisper sometimes returns a short invented phrase, such as "Thank you.", for many seconds of clear
 * speech. Then [new] has fewer words than anyone says in that time, and far fewer than the part of
 * [shown] that belongs to the same speech. [shown] can cover more or less speech than [new].
 */
fun losesWords(shown: HeardWords, new: HeardWords): Boolean {
    if (new.speechSeconds < MIN_SPEECH_SECONDS || shown.speechSeconds <= 0.0) return false
    if (new.count >= new.speechSeconds * FEWEST_WORDS_PER_SECOND) return false
    if (shown.count > shown.speechSeconds * MOST_WORDS_PER_SECOND) return false
    val shownInSameSpeech = shown.count * minOf(1.0, new.speechSeconds / shown.speechSeconds)
    return shownInSameSpeech >= maxOf(1.0, new.count * 1.5)
}

private const val MIN_SPEECH_SECONDS = 2.0

// Measured on recorded speech: 99.5% of the right results have more than 2 words per second of speech,
// and 99% have fewer than 6.4.
private const val FEWEST_WORDS_PER_SECOND = 2.0
private const val MOST_WORDS_PER_SECOND = 6.5
