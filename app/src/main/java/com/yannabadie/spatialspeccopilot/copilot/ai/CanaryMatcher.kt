package com.yannabadie.spatialspeccopilot.copilot.ai

/**
 * Frozen matching rules of the canary, which checks that no computed value is sent to Gemini:
 * - words are matched case-sensitively on strict alphanumeric word boundaries, so "CLEAR"
 *   never matches inside "clearance";
 * - numbers are matched as complete numbers: `(?<![0-9.])N(?![0-9])`.
 */
object CanaryMatcher {
    fun containsWord(text: String, word: String): Boolean =
        Regex("(?<![A-Za-z0-9])" + Regex.escape(word) + "(?![A-Za-z0-9])").containsMatchIn(text)

    fun containsNumber(text: String, number: String): Boolean =
        Regex("(?<![0-9.])" + Regex.escape(number) + "(?![0-9])").containsMatchIn(text)

    fun findWords(text: String, words: List<String>): List<String> =
        words.filter { containsWord(text, it) }

    fun findNumbers(text: String, numbers: List<String>): List<String> =
        numbers.filter { containsNumber(text, it) }
}
