package com.deutschpath.core.domain.srs

import com.deutschpath.core.model.GrammaticalGender
import com.deutschpath.core.model.ReviewRating
import com.deutschpath.core.model.SrsCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Sm2SchedulerTest {
    private val scheduler = Sm2Scheduler()
    private val baseCard = SrsCard(
        id = "c1",
        vocabId = "v1",
        unitId = "unit_1",
        frontGerman = "der Kaffee",
        backEnglish = "coffee",
        ipa = "[ˈkafe]",
        article = GrammaticalGender.DER,
        exampleGerman = "Ich trinke einen Kaffee.",
    )

    @Test
    fun `first good review schedules 1 day and second schedules 6 days`() {
        val afterFirst = scheduler.schedule(baseCard, ReviewRating.GOOD, todayEpochDay = 100)
        assertEquals(1, afterFirst.repetitions)
        assertEquals(1, afterFirst.intervalDays)
        assertEquals(101L, afterFirst.nextReviewEpochDay)

        val afterSecond = scheduler.schedule(afterFirst, ReviewRating.GOOD, todayEpochDay = 101)
        assertEquals(2, afterSecond.repetitions)
        assertEquals(6, afterSecond.intervalDays)
        assertEquals(107L, afterSecond.nextReviewEpochDay)
    }

    @Test
    fun `third good review multiplies interval by ease factor`() {
        val r1 = scheduler.schedule(baseCard, ReviewRating.EASY, 10)
        val r2 = scheduler.schedule(r1, ReviewRating.EASY, 11)
        val r3 = scheduler.schedule(r2, ReviewRating.GOOD, 17)
        assertEquals(3, r3.repetitions)
        assertTrue("Expected interval > 6 days, got ${r3.intervalDays}", r3.intervalDays > 6)
    }

    @Test
    fun `again rating resets repetitions and increments lapses`() {
        val learned = baseCard.copy(repetitions = 4, intervalDays = 20, easeFactor = 2.4, lapses = 1)
        val lapsed = scheduler.schedule(learned, ReviewRating.AGAIN, todayEpochDay = 50)
        assertEquals(0, lapsed.repetitions)
        assertEquals(1, lapsed.intervalDays)
        assertEquals(2, lapsed.lapses)
        assertEquals(51L, lapsed.nextReviewEpochDay)
        assertTrue(lapsed.easeFactor < learned.easeFactor)
    }

    @Test
    fun `ease factor never drops below minimum 1_3`() {
        var card = baseCard.copy(easeFactor = 1.35)
        repeat(10) {
            card = scheduler.schedule(card, ReviewRating.AGAIN, 1)
        }
        assertEquals(Sm2Scheduler.MIN_EASE_FACTOR, card.easeFactor, 0.0001)
    }

    @Test
    fun `preview intervals covers all review ratings`() {
        val preview = scheduler.previewIntervals(baseCard.copy(repetitions = 2, intervalDays = 6), 20)
        assertEquals(ReviewRating.entries.toSet(), preview.intervalByRating.keys)
        assertEquals(1, preview.intervalByRating[ReviewRating.AGAIN])
        assertTrue(preview.intervalByRating[ReviewRating.EASY]!! >= preview.intervalByRating[ReviewRating.HARD]!!)
    }
}
