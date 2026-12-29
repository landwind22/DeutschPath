package com.deutschpath.core.domain.ai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleBasedGermanTutorTest {
    private val tutor = RuleBasedGermanTutor()

    @Test
    fun `detects wrong sein conjugation`() {
        val res = tutor.correctSentence("Ich ist müde.")
        assertFalse(res.isCorrect)
        assertTrue(res.corrected.contains("Ich bin"))
    }

    @Test
    fun `detects missing accusative masculine article`() {
        val res = tutor.correctSentence("Ich möchte ein Kaffee.")
        assertFalse(res.isCorrect)
        assertTrue("Expected einen Kaffee, got ${res.corrected}", res.corrected.contains("einen Kaffee"))
    }

    @Test
    fun `detects nicht ein negation`() {
        val res = tutor.correctSentence("Ich habe nicht ein Auto.")
        assertFalse(res.isCorrect)
        assertTrue(res.corrected.contains("kein"))
    }

    @Test
    fun `detects lowercase noun capitalization`() {
        val res = tutor.correctSentence("Das wasser ist kalt.")
        assertFalse(res.isCorrect)
        assertTrue(res.corrected.contains("Wasser"))
    }

    @Test
    fun `detects V2 inversion after fronted adverb`() {
        val res = tutor.correctSentence("Heute ich gehe nach Berlin.")
        assertFalse(res.isCorrect)
        assertTrue(res.corrected.startsWith("Heute gehe ich"))
    }

    @Test
    fun `clean A1 sentence passes with zero issues`() {
        val res = tutor.correctSentence("Ich möchte einen Kaffee, bitte.")
        assertTrue(res.isCorrect)
        assertTrue(res.issues.isEmpty())
    }

    @Test
    fun `roleplay scenarios reply naturally and include grammar corrections`() {
        val cafe = tutor.roleplayScenarios().first { it.id == "cafe_order" }
        val reply = tutor.replyToRoleplay(cafe, "Ich möchte ein Kaffee und Kuchen", 1)
        assertFalse(reply.isUser)
        assertTrue(reply.text.isNotBlank())
        assertTrue(reply.correction != null)
    }
}
