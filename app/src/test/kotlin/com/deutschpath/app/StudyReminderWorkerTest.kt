package com.deutschpath.app

import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import com.deutschpath.core.data.db.ProgressDao
import com.deutschpath.core.data.workers.StudyReminderWorker
import com.deutschpath.core.domain.repository.StudyReminderScheduler
import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.model.UserPreferences
import java.io.IOException
import java.lang.reflect.Proxy
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StudyReminderWorkerTest {

    @Test
    fun `a reminder whose settings cannot be read keeps trying and never works with the defaults`() = runBlocking {
        val unreadable = object : UserPreferencesRepository {
            override fun observePreferences(): Flow<UserPreferences> = flowOf(UserPreferences())
            override suspend fun savedPreferences(): UserPreferences = throw IOException("settings file is damaged")
            override suspend fun update(transform: (UserPreferences) -> UserPreferences) = Unit
        }
        val touched = mutableListOf<String>()
        val worker = TestListenableWorkerBuilder<StudyReminderWorker>(ApplicationProvider.getApplicationContext())
            .setWorkerFactory(
                object : WorkerFactory() {
                    override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters) =
                        StudyReminderWorker(
                            appContext,
                            workerParameters,
                            recordingCalls<ProgressDao>(touched),
                            unreadable,
                            recordingCalls<StudyReminderScheduler>(touched),
                        )
                },
            )
            .setRunAttemptCount(20)
            .build()

        assertEquals(ListenableWorker.Result.retry(), worker.doWork())
        assertEquals(emptyList<String>(), touched)
    }

    @Test
    fun `a new time zone or clock time reschedules the reminder while the app runs`() {
        val app = ApplicationProvider.getApplicationContext<DeutschPathApplication>()
        val resynced = Semaphore(0)
        app.studyReminderScheduler = object : StudyReminderScheduler {
            override fun sync(preferences: UserPreferences) = Unit
            override fun syncOnStartup(preferences: UserPreferences) = Unit
            override suspend fun syncOnZoneChangeLatest(readPreferences: suspend () -> UserPreferences) = resynced.release()
            override fun scheduleNextAfterRun(preferences: UserPreferences) = Unit
            override fun cancel() = Unit
        }

        for (action in listOf(Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_TIME_CHANGED)) {
            app.sendBroadcast(Intent(action))
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(action, resynced.tryAcquire(5L, TimeUnit.SECONDS))
        }
    }

    private inline fun <reified T : Any> recordingCalls(calls: MutableList<String>): T = Proxy.newProxyInstance(
        T::class.java.classLoader,
        arrayOf<Class<*>>(T::class.java),
    ) { _, method, _ ->
        calls += method.name
        error("Unexpected call to ${method.name}")
    } as T
}
