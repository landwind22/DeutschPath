package com.deutschpath.core.data.workers

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.deutschpath.core.data.R
import com.deutschpath.core.data.db.DailyActivityEntity
import com.deutschpath.core.data.db.ProgressDao
import com.deutschpath.core.data.db.UserStatsEntity
import com.deutschpath.core.domain.progress.StreakCalculator
import com.deutschpath.core.domain.progress.StudyReminderSchedule
import com.deutschpath.core.domain.repository.StudyReminderScheduler
import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.model.UserPreferences
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.time.ZonedDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

@HiltWorker
class StudyReminderWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val progressDao: ProgressDao,
    private val preferencesRepository: UserPreferencesRepository,
    private val reminderScheduler: StudyReminderScheduler,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = try {
        val preferences = preferencesRepository.observePreferences().first()
        val now = ZonedDateTime.now()
        val today = now.toLocalDate().toEpochDay()
        val activities = progressDao.getDailyActivitiesOnce()
        val stats = progressDao.getUserStatsOnce() ?: UserStatsEntity()
        executeReminderCycle(
            preferences = preferences,
            todayEpochDay = today,
            activities = activities,
            stats = stats,
            isTooLate = StudyReminderSchedule.isTooLateToNotify(now, preferences.dailyReminderHour),
            canPostNotifications = ::hasNotificationPermission,
            postNotification = ::showNotification,
            rescheduleNext = reminderScheduler::scheduleNextAfterRun,
        )
        Result.success()
    } catch (ce: CancellationException) {
        throw ce
    } catch (e: Exception) {
        Log.w("DeutschPath", "Study reminder worker attempt $runAttemptCount failed", e)
        Result.retry()
    }

    private fun hasNotificationPermission(): Boolean {
        val permissionGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        return permissionGranted && NotificationManagerCompat.from(applicationContext).areNotificationsEnabled()
    }

    private fun showNotification(title: String, body: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val notificationManager =
            applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Daily Study Reminders",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Offline reminders when your daily German XP goal isn't met yet."
        }
        notificationManager.createNotificationChannel(channel)

        val builder = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_study_reminder)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)

        val launchIntent = applicationContext.packageManager
            .getLaunchIntentForPackage(applicationContext.packageName)
            ?.apply {
                // This is how a launcher starts the app. With the package set, some Android versions open a second copy.
                setPackage(null)
                addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            }
        if (launchIntent != null) {
            val contentIntent = PendingIntent.getActivity(
                applicationContext,
                NOTIFICATION_ID,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.setContentIntent(contentIntent)
        }

        try {
            NotificationManagerCompat.from(applicationContext).notify(NOTIFICATION_ID, builder.build())
        } catch (_: SecurityException) {
        }
    }

    companion object {
        const val CHANNEL_ID = "daily_study_reminders"
        const val NOTIFICATION_ID = 4101
    }
}

internal fun executeReminderCycle(
    preferences: UserPreferences,
    todayEpochDay: Long,
    activities: List<DailyActivityEntity>,
    stats: UserStatsEntity,
    isTooLate: Boolean = false,
    canPostNotifications: () -> Boolean,
    postNotification: (title: String, body: String) -> Unit,
    rescheduleNext: (UserPreferences) -> Unit,
) {
    if (!preferences.dailyReminderEnabled) return
    val todayXp = activities.firstOrNull { it.epochDay == todayEpochDay }?.xpEarned ?: 0
    val activeDays = activities.asSequence().filter { it.xpEarned > 0 }.map { it.epochDay }.toSet()
    val frozenDays = StreakCalculator.parseFrozenDaysCsv(stats.streakFreezeUsedEpochDaysCsv)
    val streak = StreakCalculator.compute(
        activeDays = activeDays,
        today = todayEpochDay,
        freezeAvailable = stats.streakFreezeAvailable,
        frozenDays = frozenDays,
    )
    val decision = StudyReminderSchedule.evaluateNotification(
        todayXp = todayXp,
        dailyXpGoal = preferences.dailyXpGoal,
        currentStreakDays = streak.currentStreakDays,
        streakFreezeProtected = streak.isFreezeProtectingGap,
    )
    if (decision.shouldNotify && !isTooLate && canPostNotifications()) {
        postNotification(decision.title, decision.body)
    }
    rescheduleNext(preferences)
}
