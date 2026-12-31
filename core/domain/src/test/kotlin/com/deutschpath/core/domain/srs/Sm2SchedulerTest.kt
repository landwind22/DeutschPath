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
    fun `again rating resets repetitions, increments lapses and brings the card back today`() {
        val learned = baseCard.copy(repetitions = 4, intervalDays = 20, easeFactor = 2.4, lapses = 1)
        val lapsed = scheduler.schedule(learned, ReviewRating.AGAIN, todayEpochDay = 50)
        assertEquals(0, lapsed.repetitions)
        assertEquals(0, lapsed.intervalDays)
        assertEquals(2, lapsed.lapses)
        assertEquals(50L, lapsed.nextReviewEpochDay)
        assertTrue(lapsed.easeFactor < learned.easeFactor)
    }

    @Test
    fun `a relearned card starts over with one day`() {
        val lapsed = scheduler.schedule(baseCard.copy(repetitions = 4, intervalDays = 20), ReviewRating.AGAIN, todayEpochDay = 50)
        val relearned = scheduler.schedule(lapsed, ReviewRating.GOOD, todayEpochDay = 50)
        assertEquals(1, relearned.intervalDays)
        assertEquals(51L, relearned.nextReviewEpochDay)
    }

    @Test
    fun `tapping again several times in one session is one lapse`() {
        val once = scheduler.schedule(baseCard, ReviewRating.AGAIN, todayEpochDay = 50)
        val often = scheduler.schedule(scheduler.schedule(once, ReviewRating.AGAIN, 50), ReviewRating.AGAIN, 50)
        assertEquals(1, once.lapses)
        assertEquals(once.copy(totalReviews = once.totalReviews + 2), often)
    }

    @Test
    fun `easy gives a new card a longer first interval than good`() {
        val intervals = scheduler.previewIntervals(baseCard, 20).intervalByRating
        assertEquals(1, intervals[ReviewRating.GOOD])
        assertEquals(4, intervals[ReviewRating.EASY])
    }

    @Test
    fun `a missed word is due today and repeating the miss does not add a lapse`() {
        val learned = baseCard.copy(repetitions = 3, intervalDays = 15, nextReviewEpochDay = 65)
        val missed = scheduler.markMissed(learned, todayEpochDay = 50)
        assertEquals(50L, missed.nextReviewEpochDay)
        assertEquals(1, missed.lapses)
        assertEquals(missed, scheduler.markMissed(missed, todayEpochDay = 50))
    }

    @Test
    fun `ease factor never drops below minimum 1_3`() {
        var card = baseCard.copy(easeFactor = 1.35)
        repeat(10) {
            card = scheduler.schedule(card.copy(repetitions = 2), ReviewRating.AGAIN, 1)
        }
        assertEquals(Sm2Scheduler.MIN_EASE_FACTOR, card.easeFactor, 0.0001)
    }

    @Test
    fun `preview intervals covers all review ratings`() {
        val preview = scheduler.previewIntervals(baseCard.copy(repetitions = 2, intervalDays = 6), 20)
        assertEquals(ReviewRating.entries.toSet(), preview.intervalByRating.keys)
        assertEquals(0, preview.intervalByRating[ReviewRating.AGAIN])
        assertTrue(preview.intervalByRating[ReviewRating.EASY]!! >= preview.intervalByRating[ReviewRating.HARD]!!)
    }
}
