package com.deutschpath.core.domain.progress

import com.deutschpath.core.model.DailyActivity
import com.deutschpath.core.model.DailyStudyBar
import com.deutschpath.core.model.StudyAnalyticsSummary
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

object LearningAnalyticsCalculator {
    const val DEFAULT_WINDOW_DAYS = 14

    fun compute(
        activities: List<DailyActivity>,
        todayEpochDay: Long,
        dailyGoalXp: Int,
        frozenEpochDays: Set<Long> = emptySet(),
    ): StudyAnalyticsSummary {
        val safeGoal = dailyGoalXp.coerceAtLeast(1)
        val startDay = todayEpochDay - (DEFAULT_WINDOW_DAYS - 1).toLong()

        val byDay = HashMap<Long, DailyActivity>()
        activities.forEach { raw ->
            if (raw.epochDay in startDay..todayEpochDay) {
                val xp = raw.xpEarned.coerceAtLeast(0)
                val lessons = raw.lessonsCompleted.coerceAtLeast(0)
                val reviews = raw.reviewsCompleted.coerceAtLeast(0)
                val speaking = raw.speakingAttempts.coerceAtLeast(0)
                val existing = byDay[raw.epochDay]
                byDay[raw.epochDay] = if (existing == null) {
                    DailyActivity(raw.epochDay, xp, lessons, reviews, speaking)
                } else {
                    DailyActivity(
                        epochDay = raw.epochDay,
                        xpEarned = existing.xpEarned + xp,
                        lessonsCompleted = existing.lessonsCompleted + lessons,
                        reviewsCompleted = existing.reviewsCompleted + reviews,
                        speakingAttempts = existing.speakingAttempts + speaking,
                    )
                }
            }
        }

        val bars = (startDay..todayEpochDay).map { day ->
            val date = LocalDate.ofEpochDay(day)
            val entry = byDay[day]
            val xp = entry?.xpEarned ?: 0
            DailyStudyBar(
                epochDay = day,
                shortDayLabel = date.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.ENGLISH),
                fullDateLabel = "${date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)}, ${date.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)} ${date.dayOfMonth}",
                xpEarned = xp,
                goalXp = safeGoal,
                goalMet = xp >= safeGoal,
                isToday = day == todayEpochDay,
                isFrozen = xp == 0 && day in frozenEpochDays,
                lessonsCompleted = entry?.lessonsCompleted ?: 0,
                reviewsCompleted = entry?.reviewsCompleted ?: 0,
                speakingAttempts = entry?.speakingAttempts ?: 0,
            )
        }

        val last7 = bars.takeLast(minOf(7, bars.size))
        return StudyAnalyticsSummary(
            days = bars,
            todayXp = bars.lastOrNull()?.xpEarned ?: 0,
            dailyGoalXp = safeGoal,
            totalXp14Days = bars.sumOf { it.xpEarned },
            totalXp7Days = last7.sumOf { it.xpEarned },
            activeDays14 = bars.count { it.xpEarned > 0 },
            goalMetDays14 = bars.count { it.goalMet },
            lessons14Days = bars.sumOf { it.lessonsCompleted },
            reviews14Days = bars.sumOf { it.reviewsCompleted },
            speaking14Days = bars.sumOf { it.speakingAttempts },
            bestDayXp14 = bars.maxOfOrNull { it.xpEarned } ?: 0,
        )
    }
}
