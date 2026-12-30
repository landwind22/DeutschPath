package com.deutschpath.app

import android.app.Application
import android.util.Log
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.deutschpath.core.ai.ModelMemoryGovernor
import com.deutschpath.core.data.packs.DatabaseSeeder
import com.deutschpath.core.domain.repository.StudyReminderScheduler
import com.deutschpath.core.domain.repository.UserPreferencesRepository
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@HiltAndroidApp
class DeutschPathApplication : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var databaseSeeder: DatabaseSeeder

    @Inject
    lateinit var modelMemoryGovernor: ModelMemoryGovernor

    @Inject
    lateinit var userPreferencesRepository: UserPreferencesRepository

    @Inject
    lateinit var studyReminderScheduler: StudyReminderScheduler

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        appScope.launch {
            try {
                databaseSeeder.ensureSeeded()
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.e("DeutschPath", "Initial curriculum seeding failed", e)
            }
            try {
                studyReminderScheduler.syncOnStartup(userPreferencesRepository.observePreferences().first())
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.e("DeutschPath", "Study reminder sync failed", e)
            }
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        modelMemoryGovernor.onTrimMemory(level)
    }
}
