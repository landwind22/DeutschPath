package com.deutschpath.core.data.workers

import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.deutschpath.core.domain.progress.StudyReminderSchedule
import com.deutschpath.core.domain.repository.StudyReminderScheduler
import com.deutschpath.core.model.UserPreferences
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StudyReminderSchedulerImpl internal constructor(
    private val enqueueUnique: (String, ExistingWorkPolicy, OneTimeWorkRequest) -> Unit,
    private val cancelWork: (String) -> Unit,
) : StudyReminderScheduler {

    @Inject
    constructor(workManager: WorkManager) : this(
        enqueueUnique = { name, policy, request ->
            workManager.enqueueUniqueWork(name, policy, request)
        },
        cancelWork = { name ->
            workManager.cancelUniqueWork(name)
        },
    )

    override fun sync(preferences: UserPreferences) {
        if (!preferences.dailyReminderEnabled) {
            cancel()
            return
        }
        enqueueUnique(
            UNIQUE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            buildRequest(preferences.dailyReminderHour, minimumLeadMinutes = 0L),
        )
    }

    override fun syncOnStartup(preferences: UserPreferences) {
        if (!preferences.dailyReminderEnabled) {
            cancel()
            return
        }
        enqueueUnique(
            UNIQUE_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            buildRequest(preferences.dailyReminderHour, minimumLeadMinutes = 0L),
        )
    }

    override fun scheduleNextAfterRun(preferences: UserPreferences) {
        if (!preferences.dailyReminderEnabled) return
        enqueueUnique(
            UNIQUE_WORK_NAME,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            buildRequest(preferences.dailyReminderHour, minimumLeadMinutes = NEXT_DAY_LEAD_MINUTES),
        )
    }

    override fun cancel() {
        cancelWork(UNIQUE_WORK_NAME)
    }

    private fun buildRequest(
        targetHour: Int,
        minimumLeadMinutes: Long,
    ): OneTimeWorkRequest {
        val delayMs = StudyReminderSchedule.computeNextDelayMillis(
            now = ZonedDateTime.now(),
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
    }
}
