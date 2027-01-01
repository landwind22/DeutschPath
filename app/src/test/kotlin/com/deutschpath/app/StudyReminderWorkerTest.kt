package com.deutschpath.app

import android.content.Context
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StudyReminderWorkerTest {

    @Test
    fun `a reminder whose settings cannot be read tries again and never works with the defaults`() = runBlocking {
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
            .build()

        assertEquals(ListenableWorker.Result.retry(), worker.doWork())
        assertEquals(emptyList<String>(), touched)
    }

    private inline fun <reified T : Any> recordingCalls(calls: MutableList<String>): T = Proxy.newProxyInstance(
        T::class.java.classLoader,
        arrayOf<Class<*>>(T::class.java),
    ) { _, method, _ ->
        calls += method.name
        error("Unexpected call to ${method.name}")
    } as T
}
