package com.deutschpath.core.data

import com.deutschpath.core.data.repository.SrsCardPlanner
import com.deutschpath.core.model.GrammaticalGender
import com.deutschpath.core.model.SrsCard
import com.deutschpath.core.model.VocabEntry
import org.junit.Assert.assertEquals
import org.junit.Test

class SrsCardPlannerTest {
    private val today = 20_818L

    @Test
    fun `new words get a card that is due on the given day and carries the text of the word`() {
        val card = SrsCardPlanner.newCards(listOf(word("v_brot", "Brot")), emptyList(), today + 1L).single()

        assertEquals("srs_v_brot", card.id)
        assertEquals("das Brot", card.frontGerman)
        assertEquals(today + 1L, card.nextReviewEpochDay)
        assertEquals(0, card.totalReviews)
    }

    @Test
    fun `a word that already has a card gets no second one, also under another id`() {
        val existing = listOf(card("v_brot", "das Brot"))
        val words = listOf(
            word("v_brot", "Brot"),
            word("v9_brot", "Brot"),
            word("v_ei", "Ei"),
            word("v9_ei", "Ei"),
        )

        assertEquals(listOf("v_ei"), SrsCardPlanner.newCards(words, existing, today).map { it.vocabId })
    }

    @Test
    fun `a missed word with a card lapses and is due today`() {
        val existing = card("v_brot", "das Brot").copy(repetitions = 4, intervalDays = 30, nextReviewEpochDay = today + 20L)

        val missed = SrsCardPlanner.missedCards(listOf("v_brot"), listOf(word("v_brot", "Brot")), listOf(existing), today).single()

        assertEquals(existing.id, missed.id)
        assertEquals(today, missed.nextReviewEpochDay)
        assertEquals(0, missed.repetitions)
        assertEquals(1, missed.lapses)
    }

    @Test
    fun `a missed word without a card gets one that is due today`() {
        val missed = SrsCardPlanner.missedCards(listOf("v_ei"), listOf(word("v_ei", "Ei")), emptyList(), today).single()

        assertEquals("v_ei", missed.vocabId)
        assertEquals(today, missed.nextReviewEpochDay)
        assertEquals(0, missed.lapses)
    }

    @Test
    fun `missing the same word under two ids lapses its one card once`() {
        val existing = card("v_brot", "das Brot").copy(repetitions = 2, intervalDays = 6, nextReviewEpochDay = today + 3L)
        val words = listOf(word("v_brot", "Brot"), word("v9_brot", "Brot"))

        val missed = SrsCardPlanner.missedCards(listOf("v9_brot", "v_brot"), words, listOf(existing), today).single()

        assertEquals("srs_v_brot", missed.id)
        assertEquals(1, missed.lapses)
    }

    @Test
    fun `a missed card without a vocabulary entry still lapses`() {
        val handmade = card("custom_1", "die Rolltreppe").copy(repetitions = 1, intervalDays = 1, nextReviewEpochDay = today + 1L)

        val missed = SrsCardPlanner.missedCards(listOf("custom_1", "unknown"), emptyList(), listOf(handmade), today).single()

        assertEquals("srs_custom_1", missed.id)
        assertEquals(today, missed.nextReviewEpochDay)
    }

    private fun word(id: String, german: String) = VocabEntry(
        id = id,
        unitId = "unit_1",
        german = german,
        article = GrammaticalGender.DAS,
        english = "english of $german",
        ipa = "[x]",
        partOfSpeech = "noun",
        exampleGerman = "Hier ist $german.",
        exampleEnglish = "Here it is.",
    )

    private fun card(vocabId: String, front: String) = SrsCard(
        id = "srs_$vocabId",
        vocabId = vocabId,
        unitId = "unit_1",
        frontGerman = front,
        backEnglish = "english",
        ipa = "[x]",
        article = GrammaticalGender.DAS,
        exampleGerman = "",
    )
}
