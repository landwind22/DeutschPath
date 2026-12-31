package com.deutschpath.core.domain.progress

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StudyReminderScheduleTest {
    private val utc = ZoneId.of("UTC")
    private val berlin = ZoneId.of("Europe/Berlin")

    @Test
    fun `computeNextDelayMillis schedules same day when target is in the future`() {
        val now = ZonedDateTime.of(2026, 12, 30, 14, 0, 0, 0, utc)
        val delay = StudyReminderSchedule.computeNextDelayMillis(now, targetHour = 19)
        assertEquals(5L * 3_600_000L, delay)
    }

    @Test
    fun `computeNextDelayMillis rolls to tomorrow when target passed or matches now`() {
        val exact = ZonedDateTime.of(2026, 12, 30, 19, 0, 0, 0, utc)
        assertEquals(24L * 3_600_000L, StudyReminderSchedule.computeNextDelayMillis(exact, targetHour = 19))

        val later = ZonedDateTime.of(2026, 12, 30, 21, 30, 0, 0, utc)
        assertEquals(21L * 3_600_000L + 30L * 60_000L, StudyReminderSchedule.computeNextDelayMillis(later, targetHour = 19))
    }

    @Test
    fun `minimumLeadMinutes prevents immediate re-fire when triggered seconds early`() {
        val slightlyEarly = ZonedDateTime.of(2026, 12, 30, 18, 59, 55, 0, utc)
        val delay = StudyReminderSchedule.computeNextDelayMillis(
            now = slightlyEarly,
            targetHour = 19,
            minimumLeadMinutes = 60L,
        )
        assertEquals(24L * 3_600_000L + 5_000L, delay)

        val nearMidnight = ZonedDateTime.of(2026, 12, 30, 23, 59, 55, 0, utc)
        val midnightDelay = StudyReminderSchedule.computeNextDelayMillis(
            now = nearMidnight,
            targetHour = 0,
            minimumLeadMinutes = 60L,
        )
        assertEquals(24L * 3_600_000L + 5_000L, midnightDelay)
    }

    @Test
    fun `doze delayed wake at 0200 targets same day evening hour`() {
        val wake = ZonedDateTime.of(2026, 12, 31, 2, 0, 0, 0, utc)
        val delay = StudyReminderSchedule.computeNextDelayMillis(wake, targetHour = 19, minimumLeadMinutes = 60L)
        assertEquals(17L * 3_600_000L, delay)
    }

    @Test
    fun `europe berlin DST transitions preserve wall-clock target hour`() {
        val beforeSpringForward = ZonedDateTime.of(2026, 3, 28, 20, 0, 0, 0, berlin)
        val springDelay = StudyReminderSchedule.computeNextDelayMillis(beforeSpringForward, targetHour = 19)
        assertEquals(22L * 3_600_000L, springDelay)

        val beforeFallBack = ZonedDateTime.of(2026, 10, 24, 20, 0, 0, 0, berlin)
        val fallDelay = StudyReminderSchedule.computeNextDelayMillis(beforeFallBack, targetHour = 19)
        assertEquals(24L * 3_600_000L, fallDelay)
    }

    @Test
    fun `out of range hour clamps safely and formats cleanly`() {
        val now = ZonedDateTime.of(2026, 12, 30, 10, 0, 0, 0, utc)
        assertEquals(14L * 3_600_000L, StudyReminderSchedule.computeNextDelayMillis(now, targetHour = -5))
        assertEquals(13L * 3_600_000L, StudyReminderSchedule.computeNextDelayMillis(now, targetHour = 99))
        assertEquals("00:00", StudyReminderSchedule.formatHourLabel(-1))
        assertEquals("23:00", StudyReminderSchedule.formatHourLabel(30))
        assertEquals("08:00", StudyReminderSchedule.formatHourLabel(8))
    }

    @Test
    fun `a reminder is too late from three hours after its time until shortly before the next one`() {
        fun isTooLate(hour: Int, minute: Int, targetHour: Int) = StudyReminderSchedule.isTooLateToNotify(
            now = ZonedDateTime.of(2026, 12, 30, hour, minute, 0, 0, utc),
            targetHour = targetHour,
        )

        assertFalse("A run may start a moment early", isTooLate(hour = 18, minute = 59, targetHour = 19))
        assertFalse(isTooLate(hour = 19, minute = 0, targetHour = 19))
        assertFalse(isTooLate(hour = 22, minute = 0, targetHour = 19))
        assertTrue(isTooLate(hour = 22, minute = 1, targetHour = 19))
        assertTrue("Held back over night", isTooLate(hour = 3, minute = 0, targetHour = 19))
        assertFalse("Just after midnight", isTooLate(hour = 0, minute = 30, targetHour = 23))
        assertFalse("A moment before midnight", isTooLate(hour = 23, minute = 59, targetHour = 0))
    }

    @Test
    fun `evaluateNotification covers all five decision branches`() {
        assertFalse(
            StudyReminderSchedule.evaluateNotification(50, 50, 5, false).shouldNotify,
        )
        val freezeZero = StudyReminderSchedule.evaluateNotification(0, 50, 7, true)
        assertTrue(freezeZero.shouldNotify)
        assertTrue(freezeZero.title.contains("freeze", ignoreCase = true))
        assertTrue(freezeZero.body.contains("50 XP"))
        assertTrue(freezeZero.body.contains("7-day"))

        val freezePartial = StudyReminderSchedule.evaluateNotification(10, 50, 7, true)
        assertTrue(freezePartial.shouldNotify)
        assertTrue(freezePartial.title.contains("covered yesterday", ignoreCase = true))
        assertTrue(freezePartial.body.contains("10/50 XP"))
        assertTrue(freezePartial.body.contains("40 XP"))

        val streakAtRisk = StudyReminderSchedule.evaluateNotification(0, 50, 4, false)
        assertTrue(streakAtRisk.shouldNotify)
        assertTrue(streakAtRisk.title.contains("4-day"))

        val partial = StudyReminderSchedule.evaluateNotification(30, 50, 2, false)
        assertTrue(partial.shouldNotify)
        assertTrue(partial.body.contains("30/50 XP"))
        assertTrue(partial.body.contains("20 XP"))

        val fresh = StudyReminderSchedule.evaluateNotification(0, 50, 0, false)
        assertTrue(fresh.shouldNotify)
        assertTrue(fresh.body.contains("50 XP"))
    }
}
