package com.deutschpath.core.domain.speech

import com.deutschpath.core.model.PronunciationResult
import com.deutschpath.core.model.SpokenWordTimestamp
import com.deutschpath.core.model.WordMatchStatus
import com.deutschpath.core.model.WordPronunciationFeedback
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class GermanPronunciationScorer {
    fun score(
        targetText: String,
        transcript: String,
        wordTimestamps: List<SpokenWordTimestamp> = emptyList(),
    ): PronunciationResult {
        val expectedDisplay = GermanTextNormalizer.displayTokens(targetText)
        val expectedNorm = GermanTextNormalizer.tokenize(targetText)
        val spokenNorm = GermanTextNormalizer.tokenize(transcript)

        if (expectedNorm.isEmpty()) {
            return PronunciationResult(
                targetText = targetText,
                transcript = transcript,
                score = 0,
                wordFeedback = emptyList(),
                tips = listOf("Select a German phrase to practice."),
                wordTimestamps = wordTimestamps,
            )
        }

        if (spokenNorm.isEmpty()) {
            return PronunciationResult(
                targetText = targetText,
                transcript = transcript,
                score = 0,
                wordFeedback = expectedDisplay.map {
                    WordPronunciationFeedback(
                        expected = it,
                        spoken = null,
                        status = WordMatchStatus.MISSED,
                        similarity = 0f,
                    )
                },
                tips = listOf("No speech detected. Hold closer to the microphone and speak clearly."),
                wordTimestamps = wordTimestamps,
            )
        }

        val feedback = alignWords(expectedDisplay, expectedNorm, spokenNorm)
        val expectedItems = feedback.filter { it.status != WordMatchStatus.EXTRA }
        val baseScore = if (expectedItems.isEmpty()) {
            0.0
        } else {
            expectedItems.sumOf { it.similarity.toDouble() } / expectedItems.size.toDouble() * 100.0
        }
        val extraPenalty = feedback.count { it.status == WordMatchStatus.EXTRA } * 4
        val finalScore = (baseScore.roundToInt() - extraPenalty).coerceIn(0, 100)

        return PronunciationResult(
            targetText = targetText,
            transcript = transcript,
            score = finalScore,
            wordFeedback = feedback,
            tips = generateTips(feedback, targetText),
            wordTimestamps = wordTimestamps,
        )
    }

    private fun alignWords(
        expectedDisplay: List<String>,
        expectedNorm: List<String>,
        spokenNorm: List<String>,
    ): List<WordPronunciationFeedback> {
        val m = expectedNorm.size
        val n = spokenNorm.size
        val dp = Array(m + 1) { FloatArray(n + 1) }

        for (i in 1..m) dp[i][0] = dp[i - 1][0] - 0.8f
        for (j in 1..n) dp[0][j] = dp[0][j - 1] - 0.4f

        for (i in 1..m) {
            for (j in 1..n) {
                val sim = wordSimilarity(expectedNorm[i - 1], spokenNorm[j - 1])
                val matchScore = dp[i - 1][j - 1] + (sim * 1.6f - 0.4f)
                val skipExpected = dp[i - 1][j] - 0.8f
                val skipSpoken = dp[i][j - 1] - 0.4f
                dp[i][j] = max(matchScore, max(skipExpected, skipSpoken))
            }
        }

        val aligned = mutableListOf<WordPronunciationFeedback>()
        var i = m
        var j = n
        while (i > 0 || j > 0) {
            when {
                i > 0 && j > 0 -> {
                    val sim = wordSimilarity(expectedNorm[i - 1], spokenNorm[j - 1])
                    val matchScore = dp[i - 1][j - 1] + (sim * 1.6f - 0.4f)
                    if (dp[i][j] == matchScore) {
                        val status = when {
                            sim >= 0.99f -> WordMatchStatus.MATCH
                            sim >= 0.58f -> WordMatchStatus.CLOSE_PHONETIC
                            else -> WordMatchStatus.MISSED
                        }
                        aligned += WordPronunciationFeedback(
                            expected = expectedDisplay.getOrElse(i - 1) { expectedNorm[i - 1] },
                            spoken = spokenNorm[j - 1],
                            status = status,
                            similarity = if (status == WordMatchStatus.MATCH) 1f else sim,
                        )
                        i--
                        j--
                    } else if (dp[i][j] == dp[i - 1][j] - 0.8f) {
                        aligned += WordPronunciationFeedback(
                            expected = expectedDisplay.getOrElse(i - 1) { expectedNorm[i - 1] },
                            spoken = null,
                            status = WordMatchStatus.MISSED,
                            similarity = 0f,
                        )
                        i--
                    } else {
                        aligned += WordPronunciationFeedback(
                            expected = "",
                            spoken = spokenNorm[j - 1],
                            status = WordMatchStatus.EXTRA,
                            similarity = 0f,
                        )
                        j--
                    }
                }
                i > 0 -> {
                    aligned += WordPronunciationFeedback(
                        expected = expectedDisplay.getOrElse(i - 1) { expectedNorm[i - 1] },
                        spoken = null,
                        status = WordMatchStatus.MISSED,
                        similarity = 0f,
                    )
                    i--
                }
                else -> {
                    aligned += WordPronunciationFeedback(
                        expected = "",
                        spoken = spokenNorm[j - 1],
                        status = WordMatchStatus.EXTRA,
                        similarity = 0f,
                    )
                    j--
                }
            }
        }
        return aligned.reversed()
    }

    private fun wordSimilarity(expected: String, spoken: String): Float {
        if (expected == spoken) return 1f
        val rawSim = normalizedLevenshtein(expected, spoken)
        val phoneticExpected = GermanTextNormalizer.toGermanPhoneticKey(expected)
        val phoneticSpoken = GermanTextNormalizer.toGermanPhoneticKey(spoken)
        if (phoneticExpected == phoneticSpoken) return max(rawSim, 0.82f)
        val phoneticSim = normalizedLevenshtein(phoneticExpected, phoneticSpoken)
        return (rawSim * 0.55f + phoneticSim * 0.45f).coerceIn(0f, 1f)
    }

    private fun normalizedLevenshtein(a: String, b: String): Float {
        if (a == b) return 1f
        val maxLen = max(a.length, b.length)
        if (maxLen == 0) return 1f
        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = min(min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
            }
            for (j in 0..b.length) prev[j] = curr[j]
        }
        return 1f - (prev[b.length].toFloat() / maxLen.toFloat())
    }

    private fun generateTips(
        feedback: List<WordPronunciationFeedback>,
        targetText: String,
    ): List<String> {
        val tips = mutableListOf<String>()
        val targetLower = targetText.lowercase()
        val needsWork = feedback.filter {
            it.status == WordMatchStatus.CLOSE_PHONETIC || it.status == WordMatchStatus.MISSED
        }

        if (needsWork.isEmpty()) {
            return listOf("Ausgezeichnet! Your German pronunciation matched clearly.")
        }

        val focusWords = needsWork.joinToString(" ") { it.expected.lowercase() }
        if (focusWords.any { it in setOf('ä', 'ö', 'ü') }) {
            tips += "Round your lips tightly for ö and ü: say 'ee' while rounding lips for ü, and 'eh' while rounding for ö."
        }
        if ("ch" in focusWords) {
            tips += "German 'ch' shifts: soft hiss after e/i/ä/ö/ü (ich), gentle throat sound after a/o/u (auch)."
        }
        if ("ei" in focusWords || "ie" in focusWords) {
            tips += "Remember the rhyme: 'ei' sounds like English 'eye', and 'ie' sounds like English 'ee'."
        }
        if ('z' in focusWords) {
            tips += "Pronounce German 'z' sharply as 'ts' (like the end of 'cats')."
        }
        if ('w' in focusWords) {
            tips += "Pronounce German 'w' like an English 'v' (e.g., Wasser -> 'Vasser')."
        }
        if ("ß" in targetLower && feedback.any { it.expected.contains('ß') && it.status != WordMatchStatus.MATCH }) {
            tips += "Keep the vowel before 'ß' long and follow it with a crisp voiceless 's'."
        }
        if ("sch" in focusWords || focusWords.startsWith("sp") || focusWords.startsWith("st")) {
            tips += "Pronounce 'sch' as English 'sh', and initial 'sp'/'st' as 'shp'/'sht'."
        }
        if (tips.isEmpty()) {
            val missedList = needsWork.take(3).joinToString(", ") { "'${it.expected}'" }
            tips += "Try shadowing at 0.7x speed and focus on: $missedList."
        }
        return tips.distinct().take(3)
    }
}
