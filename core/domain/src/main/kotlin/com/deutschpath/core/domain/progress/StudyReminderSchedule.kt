package com.deutschpath.core.domain.progress

import java.time.Duration
import java.time.ZonedDateTime
import java.util.Locale

object StudyReminderSchedule {
    const val DEFAULT_REMINDER_HOUR = 19
    val PRESET_REMINDER_HOURS: List<Int> = listOf(8, 12, 18, 19, 20, 21)
    private val MAX_NOTIFY_DELAY: Duration = Duration.ofHours(3)
    private val EARLY_RUN_ALLOWANCE: Duration = Duration.ofMinutes(5)

    data class ReminderDecision(
        val shouldNotify: Boolean,
        val title: String,
        val body: String,
    )

    fun computeNextDelayMillis(
        now: ZonedDateTime,
        targetHour: Int,
        minimumLeadMinutes: Long = 0L,
    ): Long {
        val hour = targetHour.coerceIn(0, 23)
        val lead = minimumLeadMinutes.coerceAtLeast(0L)
        val earliest = now.plusMinutes(lead)
        var dayOffset = 0L
        var nextTrigger = now.toLocalDate().atTime(hour, 0).atZone(now.zone)
        while (!nextTrigger.isAfter(earliest)) {
            dayOffset++
            nextTrigger = now.toLocalDate().plusDays(dayOffset).atTime(hour, 0).atZone(now.zone)
        }
        return Duration.between(now, nextTrigger).toMillis().coerceAtLeast(1_000L)
    }

    /** Android can hold a reminder back for hours, for example overnight, and it would then come at a bad time. */
    fun isTooLateToNotify(now: ZonedDateTime, targetHour: Int): Boolean {
        val hour = targetHour.coerceIn(0, 23)
        val today = now.toLocalDate()
        val lastTarget = sequenceOf(today.plusDays(1L), today, today.minusDays(1L))
            .map { it.atTime(hour, 0).atZone(now.zone) }
            .first { !it.isAfter(now.plus(EARLY_RUN_ALLOWANCE)) }
        return Duration.between(lastTarget, now) > MAX_NOTIFY_DELAY
    }

    fun formatHourLabel(hour: Int): String =
        String.format(Locale.ROOT, "%02d:00", hour.coerceIn(0, 23))

    fun evaluateNotification(
        todayXp: Int,
        dailyXpGoal: Int,
        currentStreakDays: Int,
        streakFreezeProtected: Boolean,
    ): ReminderDecision {
        val safeGoal = dailyXpGoal.coerceAtLeast(1)
        val safeXp = todayXp.coerceAtLeast(0)
        if (safeXp >= safeGoal) {
            return ReminderDecision(shouldNotify = false, title = "", body = "")
        }
        val remaining = safeGoal - safeXp
        return when {
            streakFreezeProtected && safeXp == 0 -> ReminderDecision(
                shouldNotify = true,
                title = "Your streak freeze is active",
                body = "Earn $remaining XP today to lock in your $currentStreakDays-day German streak.",
            )
            streakFreezeProtected -> ReminderDecision(
                shouldNotify = true,
                title = "Your streak freeze covered yesterday",
                body = "You've earned $safeXp/$safeGoal XP today — just $remaining XP left.",
            )
            currentStreakDays > 0 && safeXp == 0 -> ReminderDecision(
                shouldNotify = true,
                title = "Keep your $currentStreakDays-day German streak alive",
                body = "Take 3 minutes for a quick lesson or review to earn your first XP today.",
            )
            safeXp > 0 -> ReminderDecision(
                shouldNotify = true,
                title = "Almost at your daily German goal",
                body = "You've earned $safeXp/$safeGoal XP today — just $remaining XP left.",
            )
            else -> ReminderDecision(
                shouldNotify = true,
                title = "Time for your daily German practice",
                body = "Start a quick offline lesson or speaking drill toward your $safeGoal XP goal.",
            )
        }
    }
}
