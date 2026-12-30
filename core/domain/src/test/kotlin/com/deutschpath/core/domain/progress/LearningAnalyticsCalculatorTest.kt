package com.deutschpath.core.domain.progress

import com.deutschpath.core.model.DailyActivity
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LearningAnalyticsCalculatorTest {
    private val today = LocalDate.of(2026, 12, 30).toEpochDay()

    @Test
    fun `empty activities produces 14 zero-XP bars ending with today`() {
        val summary = LearningAnalyticsCalculator.compute(
            activities = emptyList(),
            todayEpochDay = today,
            dailyGoalXp = 50,
        )
        assertEquals(14, summary.days.size)
        assertEquals(today - 13L, summary.days.first().epochDay)
        assertEquals(today, summary.days.last().epochDay)
        assertTrue(summary.days.last().isToday)
        assertTrue(summary.days.dropLast(1).none { it.isToday })
        assertEquals(0, summary.totalXp14Days)
        assertEquals(0, summary.totalXp7Days)
        assertEquals(0, summary.activeDays14)
        assertEquals(0, summary.goalMetDays14)
        assertEquals(0, summary.bestDayXp14)
    }

    @Test
    fun `mixed activities compute exact totals goal counts fill fractions and frozen state`() {
        val summary = LearningAnalyticsCalculator.compute(
            activities = listOf(
                DailyActivity(today, xpEarned = 60, lessonsCompleted = 2, reviewsCompleted = 5, speakingAttempts = 3),
                DailyActivity(today - 1L, xpEarned = 25, lessonsCompleted = 1, reviewsCompleted = 2, speakingAttempts = 0),
                DailyActivity(today - 6L, xpEarned = 55, lessonsCompleted = 1, reviewsCompleted = 4, speakingAttempts = 1),
                DailyActivity(today - 10L, xpEarned = 40, lessonsCompleted = 1, reviewsCompleted = 0, speakingAttempts = 2),
                DailyActivity(today - 14L, xpEarned = 999, lessonsCompleted = 9, reviewsCompleted = 9, speakingAttempts = 9),
                DailyActivity(today + 1L, xpEarned = 999, lessonsCompleted = 9, reviewsCompleted = 9, speakingAttempts = 9),
            ),
            todayEpochDay = today,
            dailyGoalXp = 50,
            frozenEpochDays = setOf(today - 2L, today - 10L),
        )

        assertEquals(180, summary.totalXp14Days)
        assertEquals(140, summary.totalXp7Days)
        assertEquals(60, summary.todayXp)
        assertEquals(4, summary.activeDays14)
        assertEquals(2, summary.goalMetDays14)
        assertEquals(5, summary.lessons14Days)
        assertEquals(11, summary.reviews14Days)
        assertEquals(6, summary.speaking14Days)
        assertEquals(60, summary.bestDayXp14)

        val todayBar = summary.days.last()
        assertTrue(todayBar.goalMet)

        val yesterdayBar = summary.days.first { it.epochDay == today - 1L }
        assertFalse(yesterdayBar.goalMet)

        val frozenGapBar = summary.days.first { it.epochDay == today - 2L }
        assertTrue(frozenGapBar.isFrozen)

        val studiedOnFrozenDay = summary.days.first { it.epochDay == today - 10L }
        assertFalse(studiedOnFrozenDay.isFrozen)
    }

    @Test
    fun `duplicate epochDay rows are aggregated and negative values are clamped to zero`() {
        val summary = LearningAnalyticsCalculator.compute(
            activities = listOf(
                DailyActivity(today, xpEarned = 30, lessonsCompleted = 1, reviewsCompleted = 1, speakingAttempts = 0),
                DailyActivity(today, xpEarned = 25, lessonsCompleted = 1, reviewsCompleted = -3, speakingAttempts = 2),
            ),
            todayEpochDay = today,
            dailyGoalXp = 0,
        )
        assertEquals(1, summary.dailyGoalXp)
        assertEquals(55, summary.todayXp)
        assertEquals(2, summary.lessons14Days)
        assertEquals(1, summary.reviews14Days)
        assertEquals(2, summary.speaking14Days)
        assertTrue(summary.days.last().goalMet)
    }
}
