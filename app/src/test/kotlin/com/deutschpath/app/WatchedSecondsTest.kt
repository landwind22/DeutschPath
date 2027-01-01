package com.deutschpath.app

import com.deutschpath.app.ui.common.WatchedSeconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which seconds of a clip count as watched. The clips of the app last 12 seconds. */
class WatchedSecondsTest {

    private val clipMs = 12_000L

    private fun WatchedSeconds.playedThrough(fromMs: Long, toMs: Long): WatchedSeconds =
        (fromMs..toMs step 200L).fold(jumpedTo(fromMs)) { watched, ms -> watched.playedTo(ms) }

    @Test
    fun `a clip is watched after nine tenths of its seconds, rounded up`() {
        assertEquals(11, WatchedSeconds().secondsLeft(clipMs))
        assertEquals(1, WatchedSeconds().playedThrough(0, 10_800).secondsLeft(clipMs))
        assertEquals(0, WatchedSeconds().playedThrough(0, 11_000).secondsLeft(clipMs))
        assertEquals(0, WatchedSeconds().playedThrough(0, clipMs).secondsLeft(clipMs))
        assertEquals("The last part of a second is no second", 18, WatchedSeconds().secondsLeft(20_900))
    }

    @Test
    fun `a second counts once the clip ran through all of it`() {
        assertEquals(emptySet<Int>(), WatchedSeconds().playedThrough(0, 800).seen)
        assertEquals(setOf(0), WatchedSeconds().playedThrough(0, 1_000).seen)
        assertEquals(setOf(5), WatchedSeconds().playedThrough(4_400, 6_800).seen)
    }

    @Test
    fun `a slow phone loses no second`() {
        assertEquals((0..6).toSet(), WatchedSeconds().playedTo(300).playedTo(7_100).seen)
    }

    @Test
    fun `a jump fills nothing in either direction`() {
        val forward = WatchedSeconds().playedTo(2_500).jumpedTo(8_000).playedTo(9_000)
        assertEquals(setOf(0, 1, 8), forward.seen)
        assertEquals(setOf(0, 1, 8, 4), forward.jumpedTo(4_000).playedTo(5_500).seen)
    }

    @Test
    fun `playing a part again changes nothing`() {
        val watched = WatchedSeconds().playedThrough(0, 5_000)
        assertEquals(watched.seen, watched.playedThrough(0, 3_000).seen)
    }

    @Test
    fun `the first missing second is the first gap`() {
        assertEquals(0, WatchedSeconds().firstMissing())
        assertEquals(0, WatchedSeconds().playedThrough(8_000, clipMs).firstMissing())
        assertEquals(3, WatchedSeconds().playedThrough(0, 3_400).playedThrough(4_000, clipMs).firstMissing())
    }

    @Test
    fun `a clip runs through a second only when it came from before it`() {
        assertTrue(WatchedSeconds().playedTo(3_400).isRunningThrough(3))
        assertFalse(WatchedSeconds().playedTo(3_400).isRunningThrough(2))
        assertFalse(WatchedSeconds().jumpedTo(3_200).playedTo(3_400).isRunningThrough(3))
    }
}
