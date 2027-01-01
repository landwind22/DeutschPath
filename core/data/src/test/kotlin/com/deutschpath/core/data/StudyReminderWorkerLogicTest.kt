package com.deutschpath.core.data

import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import com.deutschpath.core.data.db.DailyActivityEntity
import com.deutschpath.core.data.db.UserStatsEntity
import com.deutschpath.core.data.workers.StudyReminderSchedulerImpl
import com.deutschpath.core.data.workers.executeReminderCycle
import com.deutschpath.core.model.UserPreferences
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StudyReminderWorkerLogicTest {
    private val today = 20_818L

    @Test
    fun `disabled preference neither notifies nor reschedules`() {
        var notified = 0
        var rescheduled = 0
        executeReminderCycle(
            preferences = UserPreferences(dailyReminderEnabled = false, dailyXpGoal = 50),
            todayEpochDay = today,
            activities = emptyList(),
            stats = UserStatsEntity(),
            canPostNotifications = { true },
            postNotification = { _, _ -> notified++ },
            rescheduleNext = { rescheduled++ },
        )
        assertEquals(0, notified)
        assertEquals(0, rescheduled)
    }

    @Test
    fun `goal already met suppresses notification but still reschedules next day`() {
        var notified = 0
        var rescheduled = 0
        executeReminderCycle(
            preferences = UserPreferences(dailyReminderEnabled = true, dailyXpGoal = 50),
            todayEpochDay = today,
            activities = listOf(DailyActivityEntity(today, xpEarned = 55, lessonsCompleted = 2, reviewsCompleted = 0, speakingAttempts = 0)),
            stats = UserStatsEntity(),
            canPostNotifications = { true },
            postNotification = { _, _ -> notified++ },
            rescheduleNext = { rescheduled++ },
        )
        assertEquals(0, notified)
        assertEquals(1, rescheduled)
    }

    @Test
    fun `unmet goal with active streak posts streak copy and reschedules`() {
        var capturedTitle = ""
        var capturedBody = ""
        var rescheduled = 0
        executeReminderCycle(
            preferences = UserPreferences(dailyReminderEnabled = true, dailyXpGoal = 50),
            todayEpochDay = today,
            activities = listOf(
                DailyActivityEntity(today - 1L, xpEarned = 50, lessonsCompleted = 1, reviewsCompleted = 0, speakingAttempts = 0),
                DailyActivityEntity(today - 2L, xpEarned = 30, lessonsCompleted = 1, reviewsCompleted = 0, speakingAttempts = 0),
            ),
            stats = UserStatsEntity(),
            canPostNotifications = { true },
            postNotification = { title, body ->
                capturedTitle = title
                capturedBody = body
            },
            rescheduleNext = { rescheduled++ },
        )
        assertTrue(capturedTitle.contains("2-day"))
        assertTrue(capturedBody.isNotBlank())
        assertEquals(1, rescheduled)
    }

    @Test
    fun `a run hours after the chosen time stays quiet but still reschedules`() {
        var notified = 0
        var rescheduled = 0
        executeReminderCycle(
            preferences = UserPreferences(dailyReminderEnabled = true, dailyXpGoal = 50),
            todayEpochDay = today,
            activities = emptyList(),
            stats = UserStatsEntity(),
            isTooLate = true,
            canPostNotifications = { true },
            postNotification = { _, _ -> notified++ },
            rescheduleNext = { rescheduled++ },
        )
        assertEquals(0, notified)
        assertEquals(1, rescheduled)
    }

    @Test
    fun `permission denied skips posting notification but still reschedules`() {
        var notified = 0
        var rescheduled = 0
        executeReminderCycle(
            preferences = UserPreferences(dailyReminderEnabled = true, dailyXpGoal = 50),
            todayEpochDay = today,
            activities = emptyList(),
            stats = UserStatsEntity(),
            canPostNotifications = { false },
            postNotification = { _, _ -> notified++ },
            rescheduleNext = { rescheduled++ },
        )
        assertEquals(0, notified)
        assertEquals(1, rescheduled)
    }

    @Test
    fun `freeze-protected partial progress day posts covered-yesterday copy and reschedules`() {
        var capturedTitle = ""
        var capturedBody = ""
        var rescheduled = 0
        executeReminderCycle(
            preferences = UserPreferences(dailyReminderEnabled = true, dailyXpGoal = 50),
            todayEpochDay = today,
            activities = listOf(
                DailyActivityEntity(today, xpEarned = 15, lessonsCompleted = 1, reviewsCompleted = 0, speakingAttempts = 0),
                DailyActivityEntity(today - 2L, xpEarned = 40, lessonsCompleted = 1, reviewsCompleted = 0, speakingAttempts = 0),
            ),
            stats = UserStatsEntity(streakFreezeAvailable = false, streakFreezeUsedEpochDaysCsv = "${today - 1L}"),
            canPostNotifications = { true },
            postNotification = { title, body ->
                capturedTitle = title
                capturedBody = body
            },
            rescheduleNext = { rescheduled++ },
        )
        assertTrue(capturedTitle.contains("covered yesterday", ignoreCase = true))
        assertTrue(capturedBody.contains("15/50 XP"))
        assertEquals(1, rescheduled)
    }

    @Test
    fun `scheduler uses KEEP on startup REPLACE on edit APPEND_OR_REPLACE after run and cancels when disabled`() {
        val enqueued = mutableListOf<Triple<String, ExistingWorkPolicy, OneTimeWorkRequest>>()
        val cancelled = mutableListOf<String>()
        val scheduler = StudyReminderSchedulerImpl(
            enqueueUnique = { name, policy, request -> enqueued += Triple(name, policy, request) },
            cancelWork = { name -> cancelled += name },
        )

        val enabled = UserPreferences(dailyReminderEnabled = true, dailyReminderHour = 19)
        val disabled = UserPreferences(dailyReminderEnabled = false, dailyReminderHour = 19)

        scheduler.syncOnStartup(enabled)
        assertEquals(ExistingWorkPolicy.KEEP, enqueued.last().second)

        scheduler.sync(enabled)
        assertEquals(ExistingWorkPolicy.REPLACE, enqueued.last().second)

        scheduler.scheduleNextAfterRun(enabled)
        assertEquals(ExistingWorkPolicy.APPEND_OR_REPLACE, enqueued.last().second)

        val countBeforeDisabledRun = enqueued.size
        scheduler.scheduleNextAfterRun(disabled)
        assertEquals(countBeforeDisabledRun, enqueued.size)
        assertTrue(cancelled.isEmpty())

        scheduler.syncOnStartup(disabled)
        scheduler.sync(disabled)
        assertEquals(
            listOf(
                StudyReminderSchedulerImpl.UNIQUE_WORK_NAME,
                StudyReminderSchedulerImpl.UNIQUE_WORK_NAME,
            ),
            cancelled,
        )
    }

    @Test
    fun `scheduler replaces pending run on zone change when idle and keeps running work`() = kotlinx.coroutines.test.runTest {
        val enqueued = mutableListOf<Triple<String, ExistingWorkPolicy, OneTimeWorkRequest>>()
        val cancelled = mutableListOf<String>()
        var storedZone: String? = "UTC"
        var running = false
        val activeZone = java.time.ZoneId.of("Europe/Berlin")
        val scheduler = StudyReminderSchedulerImpl(
            enqueueUnique = { name, policy, request -> enqueued += Triple(name, policy, request) },
            cancelWork = { name -> cancelled += name },
            readStoredZone = { storedZone },
            writeStoredZone = { storedZone = it },
            hasRunningWork = { running },
            zoneIdProvider = { activeZone },
        )
        val enabled = UserPreferences(dailyReminderEnabled = true, dailyReminderHour = 19)

        scheduler.syncOnStartupLatest { enabled }
        assertEquals(ExistingWorkPolicy.REPLACE, enqueued.last().second)
        assertEquals("Europe/Berlin", storedZone)

        storedZone = "UTC"
        running = true
        scheduler.syncOnStartupLatest { enabled }
        assertEquals(ExistingWorkPolicy.KEEP, enqueued.last().second)
        assertEquals("UTC", storedZone)

        val countWhileRunning = enqueued.size
        scheduler.syncOnZoneChangeLatest { enabled }
        assertEquals(countWhileRunning, enqueued.size)

        running = false
        scheduler.syncOnZoneChangeLatest { enabled }
        assertEquals(ExistingWorkPolicy.REPLACE, enqueued.last().second)
        assertEquals("Europe/Berlin", storedZone)

        var currentPrefs = UserPreferences(dailyReminderEnabled = true, dailyReminderHour = 20)
        val synced = scheduler.syncLatest { currentPrefs }
        assertEquals(currentPrefs, synced)
        assertEquals(ExistingWorkPolicy.REPLACE, enqueued.last().second)

        currentPrefs = UserPreferences(dailyReminderEnabled = false, dailyReminderHour = 20)
        scheduler.syncLatest { currentPrefs }
        assertEquals(listOf(StudyReminderSchedulerImpl.UNIQUE_WORK_NAME), cancelled)
        assertEquals(null, storedZone)
    }

    @Test
    fun `a reminder turned on while a restore is scheduling stays scheduled`() = kotlinx.coroutines.test.runTest {
        val steps = mutableListOf<String>()
        val scheduler = StudyReminderSchedulerImpl(
            enqueueUnique = { _, _, _ -> steps += "scheduled" },
            cancelWork = { steps += "cancelled" },
        )
        var saved = UserPreferences(dailyReminderEnabled = false)

        coroutineScope {
            launch { scheduler.syncLatest { saved.also { delay(100L) } } }
            launch {
                delay(50L)
                saved = saved.copy(dailyReminderEnabled = true)
                scheduler.syncLatest { saved }
            }
        }

        assertEquals(listOf("cancelled", "scheduled"), steps)
    }
}
