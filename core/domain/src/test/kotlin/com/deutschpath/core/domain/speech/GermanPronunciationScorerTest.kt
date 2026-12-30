package com.deutschpath.core.domain.speech

import com.deutschpath.core.model.SpokenWordTimestamp
import com.deutschpath.core.model.WordMatchStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GermanPronunciationScorerTest {
    private val scorer = GermanPronunciationScorer()

    @Test
    fun `exact match including eszett and digits scores 100`() {
        val result = scorer.score(
            targetText = "Ich heiße Anna und habe zwei Kaffee.",
            transcript = "ich heisse anna und habe 2 kaffee",
        )
        assertEquals(100, result.score)
        assertTrue(result.wordFeedback.all { it.status == WordMatchStatus.MATCH })
    }

    @Test
    fun `empty transcript scores zero with missed words`() {
        val result = scorer.score("Guten Morgen", "")
        assertEquals(0, result.score)
        assertTrue(result.wordFeedback.all { it.status == WordMatchStatus.MISSED })
    }

    @Test
    fun `phonetic confusion with umlaut yields close score and coaching tip`() {
        val result = scorer.score("Ich möchte fünf Äpfel", "ich mochte funf apfel")
        assertTrue("Expected partial high score, got ${result.score}", result.score in 70..98)
        assertTrue(result.tips.any { it.contains("ö") || it.contains("ü") })
    }

    @Test
    fun `german normalizer handles numbers and eszett`() {
        assertEquals(
            "zwölf strasse",
            GermanTextNormalizer.normalizeForComparison("12 Straße!"),
        )
    }

    @Test
    fun `word timestamps propagate into pronunciation result`() {
        val timestamps = listOf(
            SpokenWordTimestamp("Guten", 0.12, 0.45),
            SpokenWordTimestamp("Tag", 0.50, 0.88),
        )
        val result = scorer.score("Guten Tag", "guten tag", wordTimestamps = timestamps)
        assertEquals(100, result.score)
        assertEquals(timestamps, result.wordTimestamps)
    }
}
