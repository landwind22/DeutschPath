package com.deutschpath.core.domain.progress

object StreakCalculator {
    const val FREEZE_RECHARGE_ACTIVE_DAYS = 3
    const val MAX_STORED_FROZEN_DAYS = 60

    data class StreakSnapshot(
        val currentStreakDays: Int,
        val longestStreakDays: Int,
        val isFreezeProtectingGap: Boolean,
        val rechargeProgressDays: Int,
    )

    data class FreezeReconciliation(
        val freezeAvailable: Boolean,
        val frozenDaysSortedDesc: List<Long>,
    )

    fun compute(
        activeDays: Set<Long>,
        today: Long,
        freezeAvailable: Boolean,
        frozenDays: Set<Long>,
    ): StreakSnapshot {
        if (activeDays.isEmpty()) {
            return StreakSnapshot(0, 0, isFreezeProtectingGap = false, rechargeProgressDays = 0)
        }
        val cleanFrozen = frozenDays - activeDays
        val yesterday = if (today > Long.MIN_VALUE) today - 1L else null
        val twoDaysAgo = if (today > Long.MIN_VALUE + 1L) today - 2L else null
        val pendingFreezeDay = if (
            freezeAvailable &&
            yesterday != null &&
            twoDaysAgo != null &&
            yesterday !in activeDays &&
            yesterday !in cleanFrozen &&
            twoDaysAgo in activeDays
        ) {
            yesterday
        } else {
            null
        }
        val effectiveFrozen = if (pendingFreezeDay != null) cleanFrozen + pendingFreezeDay else cleanFrozen

        val startCursor = when {
            today in activeDays -> today
            yesterday != null && yesterday in activeDays -> yesterday
            yesterday != null && twoDaysAgo != null && yesterday in effectiveFrozen && twoDaysAgo in activeDays -> yesterday
            else -> null
        }

        var currentStreak = 0
        if (startCursor != null) {
            var cursor = startCursor
            var prevWasFrozen = false
            while (true) {
                when {
                    cursor in activeDays -> {
                        currentStreak++
                        prevWasFrozen = false
                        if (cursor == Long.MIN_VALUE) break
                        cursor--
                    }
                    cursor in effectiveFrozen && !prevWasFrozen -> {
                        prevWasFrozen = true
                        if (cursor == Long.MIN_VALUE) break
                        cursor--
                    }
                    else -> break
                }
            }
        }

        var longestStreak = 0
        var run = 0
        var prevDay: Long? = null
        var prevWasFrozen = false
        for (day in (activeDays + effectiveFrozen).sorted()) {
            if (prevDay != null && (prevDay == Long.MAX_VALUE || day != prevDay + 1L)) {
                run = 0
                prevWasFrozen = false
            }
            if (day in activeDays) {
                run++
                if (run > longestStreak) longestStreak = run
                prevWasFrozen = false
            } else {
                if (prevWasFrozen) {
                    run = 0
                }
                prevWasFrozen = true
            }
            prevDay = day
        }

        val isFreezeProtectingGap = yesterday != null &&
            twoDaysAgo != null &&
            yesterday in effectiveFrozen &&
            twoDaysAgo in activeDays

        val strictStart = when {
            today in activeDays -> today
            yesterday != null && yesterday in activeDays -> yesterday
            else -> null
        }
        val strictRun = if (strictStart != null) countStrictRunEndingAt(activeDays, strictStart) else 0

        return StreakSnapshot(
            currentStreakDays = currentStreak,
            longestStreakDays = longestStreak,
            isFreezeProtectingGap = isFreezeProtectingGap,
            rechargeProgressDays = strictRun.coerceAtMost(FREEZE_RECHARGE_ACTIVE_DAYS),
        )
    }

    fun reconcileAfterActivity(
        activeDays: Set<Long>,
        activityEpochDay: Long,
        freezeAvailable: Boolean,
        frozenDays: Set<Long>,
    ): FreezeReconciliation {
        val cleanFrozen = frozenDays - activeDays
        if (activityEpochDay !in activeDays) {
            return FreezeReconciliation(
                freezeAvailable = freezeAvailable,
                frozenDaysSortedDesc = cleanFrozen.normalizeFrozenDays(),
            )
        }
        return if (freezeAvailable) {
            val bridgedDay = if (activityEpochDay > Long.MIN_VALUE) activityEpochDay - 1L else null
            val twoDaysPrior = if (activityEpochDay > Long.MIN_VALUE + 1L) activityEpochDay - 2L else null
            if (
                bridgedDay != null &&
                twoDaysPrior != null &&
                bridgedDay !in activeDays &&
                bridgedDay !in cleanFrozen &&
                twoDaysPrior in activeDays
            ) {
                FreezeReconciliation(
                    freezeAvailable = false,
                    frozenDaysSortedDesc = (cleanFrozen + bridgedDay).normalizeFrozenDays(),
                )
            } else {
                FreezeReconciliation(
                    freezeAvailable = true,
                    frozenDaysSortedDesc = cleanFrozen.normalizeFrozenDays(),
                )
            }
        } else {
            val strictRun = countStrictRunEndingAt(activeDays, activityEpochDay)
            FreezeReconciliation(
                freezeAvailable = strictRun >= FREEZE_RECHARGE_ACTIVE_DAYS,
                frozenDaysSortedDesc = cleanFrozen.normalizeFrozenDays(),
            )
        }
    }

    private fun countStrictRunEndingAt(activeDays: Set<Long>, start: Long): Int {
        var count = 0
        var cursor = start
        while (cursor in activeDays) {
            count++
            if (cursor == Long.MIN_VALUE) break
            cursor--
        }
        return count
    }

    private fun Sequence<Long>.normalizeFrozenDays(): List<Long> =
        filter { it >= 0L }
            .distinct()
            .sortedDescending()
            .take(MAX_STORED_FROZEN_DAYS)
            .toList()

    private fun Set<Long>.normalizeFrozenDays(): List<Long> =
        asSequence().normalizeFrozenDays()

    fun parseFrozenDaysCsv(csv: String): Set<Long> =
        csv.split(',')
            .asSequence()
            .mapNotNull { it.trim().toLongOrNull() }
            .normalizeFrozenDays()
            .toSet()

    fun formatFrozenDaysCsv(days: Collection<Long>): String =
        days.asSequence()
            .normalizeFrozenDays()
            .joinToString(",")
}
