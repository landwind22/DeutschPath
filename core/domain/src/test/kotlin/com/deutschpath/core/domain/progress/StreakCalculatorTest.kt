package com.deutschpath.core.domain.progress

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreakCalculatorTest {

    @Test
    fun `empty active days returns zero snapshot`() {
        val snap = StreakCalculator.compute(
            activeDays = emptySet(),
            today = 100L,
            freezeAvailable = true,
            frozenDays = setOf(99L),
        )
        assertEquals(0, snap.currentStreakDays)
        assertEquals(0, snap.longestStreakDays)
        assertFalse(snap.isFreezeProtectingGap)
        assertEquals(0, snap.rechargeProgressDays)
    }

    @Test
    fun `consecutive days and yesterday-only compute strict streak without consuming freeze`() {
        val snapToday = StreakCalculator.compute(
            activeDays = setOf(98L, 99L, 100L),
            today = 100L,
            freezeAvailable = true,
            frozenDays = emptySet(),
        )
        assertEquals(3, snapToday.currentStreakDays)
        assertEquals(3, snapToday.longestStreakDays)
        assertFalse(snapToday.isFreezeProtectingGap)
        assertEquals(3, snapToday.rechargeProgressDays)

        val snapYesterday = StreakCalculator.compute(
            activeDays = setOf(98L, 99L),
            today = 100L,
            freezeAvailable = true,
            frozenDays = emptySet(),
        )
        assertEquals(2, snapYesterday.currentStreakDays)
        assertEquals(2, snapYesterday.longestStreakDays)
        assertFalse(snapYesterday.isFreezeProtectingGap)
        assertEquals(2, snapYesterday.rechargeProgressDays)
    }

    @Test
    fun `one-day gap is bridged without inflating streak when freeze is available`() {
        val snap = StreakCalculator.compute(
            activeDays = setOf(10L, 11L, 12L),
            today = 14L,
            freezeAvailable = true,
            frozenDays = emptySet(),
        )
        assertEquals(3, snap.currentStreakDays)
        assertEquals(3, snap.longestStreakDays)
        assertTrue(snap.isFreezeProtectingGap)
        assertEquals(0, snap.rechargeProgressDays)

        val snapNoFreeze = StreakCalculator.compute(
            activeDays = setOf(10L, 11L, 12L),
            today = 14L,
            freezeAvailable = false,
            frozenDays = emptySet(),
        )
        assertEquals(0, snapNoFreeze.currentStreakDays)
        assertEquals(3, snapNoFreeze.longestStreakDays)
        assertFalse(snapNoFreeze.isFreezeProtectingGap)
    }

    @Test
    fun `two-day gap breaks streak even when freeze is available`() {
        val snap = StreakCalculator.compute(
            activeDays = setOf(10L, 11L, 12L),
            today = 15L,
            freezeAvailable = true,
            frozenDays = emptySet(),
        )
        assertEquals(0, snap.currentStreakDays)
        assertEquals(3, snap.longestStreakDays)
        assertFalse(snap.isFreezeProtectingGap)
    }

    @Test
    fun `reconcile consumes freeze once, is idempotent same day, and recharges after 3 active days`() {
        val daysAfterGap = setOf(10L, 11L, 12L, 14L)
        val first = StreakCalculator.reconcileAfterActivity(
            activeDays = daysAfterGap,
            activityEpochDay = 14L,
            freezeAvailable = true,
            frozenDays = emptySet(),
        )
        assertFalse(first.freezeAvailable)
        assertEquals(listOf(13L), first.frozenDaysSortedDesc)

        val repeatSameDay = StreakCalculator.reconcileAfterActivity(
            activeDays = daysAfterGap,
            activityEpochDay = 14L,
            freezeAvailable = first.freezeAvailable,
            frozenDays = first.frozenDaysSortedDesc.toSet(),
        )
        assertFalse(repeatSameDay.freezeAvailable)
        assertEquals(listOf(13L), repeatSameDay.frozenDaysSortedDesc)

        val zeroXpIgnored = StreakCalculator.reconcileAfterActivity(
            activeDays = setOf(10L, 11L, 12L),
            activityEpochDay = 14L,
            freezeAvailable = true,
            frozenDays = emptySet(),
        )
        assertTrue(zeroXpIgnored.freezeAvailable)
        assertEquals(emptyList<Long>(), zeroXpIgnored.frozenDaysSortedDesc)

        val day15Days = setOf(10L, 11L, 12L, 14L, 15L)
        val day15 = StreakCalculator.reconcileAfterActivity(
            activeDays = day15Days,
            activityEpochDay = 15L,
            freezeAvailable = false,
            frozenDays = setOf(13L),
        )
        assertFalse(day15.freezeAvailable)
        assertEquals(listOf(13L), day15.frozenDaysSortedDesc)

        val snap15 = StreakCalculator.compute(day15Days, 15L, freezeAvailable = false, frozenDays = setOf(13L))
        assertEquals(5, snap15.currentStreakDays)
        assertEquals(5, snap15.longestStreakDays)
        assertEquals(2, snap15.rechargeProgressDays)

        val day16Days = setOf(10L, 11L, 12L, 14L, 15L, 16L)
        val day16 = StreakCalculator.reconcileAfterActivity(
            activeDays = day16Days,
            activityEpochDay = 16L,
            freezeAvailable = false,
            frozenDays = setOf(13L),
        )
        assertTrue(day16.freezeAvailable)
        assertEquals(listOf(13L), day16.frozenDaysSortedDesc)

        val snap16 = StreakCalculator.compute(day16Days, 16L, freezeAvailable = true, frozenDays = setOf(13L))
        assertEquals(6, snap16.currentStreakDays)
        assertEquals(6, snap16.longestStreakDays)

        val secondGapDays = day16Days + 18L
        val secondBridge = StreakCalculator.reconcileAfterActivity(
            activeDays = secondGapDays,
            activityEpochDay = 18L,
            freezeAvailable = day16.freezeAvailable,
            frozenDays = day16.frozenDaysSortedDesc.toSet(),
        )
        assertFalse(secondBridge.freezeAvailable)
        assertEquals(listOf(17L, 13L), secondBridge.frozenDaysSortedDesc)

        val snap18 = StreakCalculator.compute(
            activeDays = secondGapDays,
            today = 18L,
            freezeAvailable = secondBridge.freezeAvailable,
            frozenDays = secondBridge.frozenDaysSortedDesc.toSet(),
        )
        assertEquals(7, snap18.currentStreakDays)
        assertEquals(7, snap18.longestStreakDays)
    }

    @Test
    fun `consecutive frozen days from tampered backup cannot bridge a two-day gap`() {
        val snap = StreakCalculator.compute(
            activeDays = setOf(10L, 11L, 14L, 15L),
            today = 15L,
            freezeAvailable = false,
            frozenDays = setOf(12L, 13L),
        )
        assertEquals(2, snap.currentStreakDays)
        assertEquals(2, snap.longestStreakDays)
        assertFalse(snap.isFreezeProtectingGap)
    }

    @Test
    fun `edge cases cover active-day cleanup, 60-day cap, historical shield, two-day reconcile, and extreme longs`() {
        val cleaned = StreakCalculator.reconcileAfterActivity(
            activeDays = setOf(10L, 11L, 12L),
            activityEpochDay = 12L,
            freezeAvailable = true,
            frozenDays = (0L..70L).toSet(),
        )
        assertTrue(cleaned.freezeAvailable)
        assertEquals(StreakCalculator.MAX_STORED_FROZEN_DAYS, cleaned.frozenDaysSortedDesc.size)
        assertTrue(cleaned.frozenDaysSortedDesc.none { it in setOf(10L, 11L, 12L) })

        val twoDayGap = StreakCalculator.reconcileAfterActivity(
            activeDays = setOf(10L, 11L, 14L),
            activityEpochDay = 14L,
            freezeAvailable = true,
            frozenDays = emptySet(),
        )
        assertTrue(twoDayGap.freezeAvailable)
        assertEquals(emptyList<Long>(), twoDayGap.frozenDaysSortedDesc)

        val historicalShield = StreakCalculator.compute(
            activeDays = setOf(1L, 2L, 3L, 4L, 5L, 10L, 11L),
            today = 13L,
            freezeAvailable = false,
            frozenDays = setOf(12L),
        )
        assertEquals(2, historicalShield.currentStreakDays)
        assertEquals(5, historicalShield.longestStreakDays)
        assertTrue(historicalShield.isFreezeProtectingGap)

        val minSnap = StreakCalculator.compute(
            activeDays = setOf(Long.MIN_VALUE),
            today = Long.MIN_VALUE,
            freezeAvailable = true,
            frozenDays = emptySet(),
        )
        assertEquals(1, minSnap.currentStreakDays)
        assertEquals(1, minSnap.longestStreakDays)

        val maxSnap = StreakCalculator.compute(
            activeDays = setOf(Long.MAX_VALUE),
            today = Long.MAX_VALUE,
            freezeAvailable = true,
            frozenDays = emptySet(),
        )
        assertEquals(1, maxSnap.currentStreakDays)
        assertEquals(1, maxSnap.longestStreakDays)
    }

    @Test
    fun `csv helpers drop invalid entries deduplicate sort descending and cap at 60`() {
        assertEquals(emptySet<Long>(), StreakCalculator.parseFrozenDaysCsv(""))
        assertEquals(emptySet<Long>(), StreakCalculator.parseFrozenDaysCsv(" , -5, abc, "))

        val raw = (-3L..70L).toList() + listOf(42L, 42L)
        val csv = StreakCalculator.formatFrozenDaysCsv(raw)
        val parsed = StreakCalculator.parseFrozenDaysCsv(csv)
        assertEquals(StreakCalculator.MAX_STORED_FROZEN_DAYS, parsed.size)
        assertEquals(70L, parsed.first())
        assertEquals(11L, parsed.last())
        assertTrue(parsed.none { it < 0L })

        val dirtyParsed = StreakCalculator.parseFrozenDaysCsv("10, garbage, -2, 30, 30, 20")
        assertEquals(setOf(30L, 20L, 10L), dirtyParsed)
        assertEquals(listOf(30L, 20L, 10L), dirtyParsed.toList())
    }
}
