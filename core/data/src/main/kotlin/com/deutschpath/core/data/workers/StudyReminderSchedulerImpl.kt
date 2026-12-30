package com.deutschpath.core.data.workers

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.deutschpath.core.domain.progress.StudyReminderSchedule
import com.deutschpath.core.domain.repository.StudyReminderScheduler
import com.deutschpath.core.model.UserPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Singleton
class StudyReminderSchedulerImpl internal constructor(
    private val enqueueUnique: (String, ExistingWorkPolicy, OneTimeWorkRequest) -> Unit,
    private val cancelWork: (String) -> Unit,
    private val readStoredZone: () -> String? = { null },
    private val writeStoredZone: (String?) -> Unit = {},
    private val hasRunningWork: () -> Boolean = { false },
    private val zoneIdProvider: () -> ZoneId = { ZoneId.systemDefault() },
) : StudyReminderScheduler {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        workManager: WorkManager,
    ) : this(
        workManager = workManager,
        metaPrefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
    )

    private constructor(
        workManager: WorkManager,
        metaPrefs: android.content.SharedPreferences,
    ) : this(
        enqueueUnique = { name, policy, request ->
            workManager.enqueueUniqueWork(name, policy, request)
        },
        cancelWork = { name ->
            workManager.cancelUniqueWork(name)
        },
        readStoredZone = { metaPrefs.getString(KEY_LAST_ZONE_ID, null) },
        writeStoredZone = { zoneId ->
            metaPrefs.edit().apply {
                if (zoneId == null) remove(KEY_LAST_ZONE_ID) else putString(KEY_LAST_ZONE_ID, zoneId)
            }.apply()
        },
        hasRunningWork = {
            try {
                workManager.getWorkInfosForUniqueWork(UNIQUE_WORK_NAME)
                    .get()
                    .any { it.state == WorkInfo.State.RUNNING }
            } catch (ie: InterruptedException) {
                Thread.currentThread().interrupt()
                true
            } catch (_: Exception) {
                true
            }
        },
    )

    private val syncMutex = Mutex()

    override fun sync(preferences: UserPreferences) {
        if (!preferences.dailyReminderEnabled) {
            cancel()
            writeStoredZone(null)
            return
        }
        val currentZone = zoneIdProvider()
        enqueueUnique(
            UNIQUE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            buildRequest(preferences.dailyReminderHour, minimumLeadMinutes = 0L, zone = currentZone),
        )
        writeStoredZone(currentZone.id)
    }

    override suspend fun syncLatest(readPreferences: suspend () -> UserPreferences): UserPreferences =
        syncMutex.withLock {
            val latest = readPreferences()
            sync(latest)
            latest
        }

    override fun syncOnStartup(preferences: UserPreferences) {
        applyStartupSync(preferences)
    }

    override suspend fun syncOnStartupLatest(readPreferences: suspend () -> UserPreferences) = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            applyStartupSync(readPreferences())
        }
    }

    private fun applyStartupSync(preferences: UserPreferences) {
        if (!preferences.dailyReminderEnabled) {
            cancel()
            writeStoredZone(null)
            return
        }
        val currentZone = zoneIdProvider()
        val storedZone = readStoredZone()
        val zoneChanged = storedZone != null && storedZone != currentZone.id
        if (zoneChanged && !hasRunningWork()) {
            enqueueUnique(
                UNIQUE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                buildRequest(preferences.dailyReminderHour, minimumLeadMinutes = 0L, zone = currentZone),
            )
            writeStoredZone(currentZone.id)
        } else {
            enqueueUnique(
                UNIQUE_WORK_NAME,
                ExistingWorkPolicy.KEEP,
                buildRequest(preferences.dailyReminderHour, minimumLeadMinutes = 0L, zone = currentZone),
            )
            if (storedZone == null) {
                writeStoredZone(currentZone.id)
            }
        }
    }

    override suspend fun syncOnZoneChange(preferences: UserPreferences) = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            applyZoneChangeSync(preferences)
        }
    }

    override suspend fun syncOnZoneChangeLatest(readPreferences: suspend () -> UserPreferences) = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            applyZoneChangeSync(readPreferences())
        }
    }

    private fun applyZoneChangeSync(preferences: UserPreferences) {
        if (!preferences.dailyReminderEnabled) {
            cancel()
            writeStoredZone(null)
            return
        }
        if (hasRunningWork()) return
        val currentZone = zoneIdProvider()
        enqueueUnique(
            UNIQUE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            buildRequest(preferences.dailyReminderHour, minimumLeadMinutes = 0L, zone = currentZone),
        )
        writeStoredZone(currentZone.id)
    }

    override fun scheduleNextAfterRun(preferences: UserPreferences) {
        if (!preferences.dailyReminderEnabled) return
        val currentZone = zoneIdProvider()
        enqueueUnique(
            UNIQUE_WORK_NAME,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            buildRequest(preferences.dailyReminderHour, minimumLeadMinutes = NEXT_DAY_LEAD_MINUTES, zone = currentZone),
        )
        writeStoredZone(currentZone.id)
    }

    override fun cancel() {
        cancelWork(UNIQUE_WORK_NAME)
    }

    private fun buildRequest(
        targetHour: Int,
        minimumLeadMinutes: Long,
        zone: ZoneId,
    ): OneTimeWorkRequest {
        val delayMs = StudyReminderSchedule.computeNextDelayMillis(
            now = ZonedDateTime.now(zone),
            targetHour = targetHour,
            minimumLeadMinutes = minimumLeadMinutes,
        )
        return OneTimeWorkRequestBuilder<StudyReminderWorker>()
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .addTag(WORK_TAG)
            .build()
    }

    companion object {
        const val UNIQUE_WORK_NAME = "deutschpath_daily_study_reminder"
        const val WORK_TAG = "study_reminder"
        private const val NEXT_DAY_LEAD_MINUTES = 60L
        private const val PREFS_NAME = "deutschpath_reminder_meta"
        private const val KEY_LAST_ZONE_ID = "last_scheduled_zone_id"
    }
}
