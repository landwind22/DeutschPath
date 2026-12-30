package com.deutschpath.app

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.deutschpath.core.ai.ModelMemoryGovernor
import com.deutschpath.core.data.packs.DatabaseSeeder
import com.deutschpath.core.domain.repository.SpeechRecognizerEngine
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

    @Inject
    lateinit var speechRecognizerEngine: SpeechRecognizerEngine

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val timeChangeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            if (action == Intent.ACTION_TIMEZONE_CHANGED || action == Intent.ACTION_TIME_CHANGED) {
                val pendingResult = goAsync()
                appScope.launch {
                    try {
                        studyReminderScheduler.syncOnZoneChangeLatest {
                            userPreferencesRepository.observePreferences().first()
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        Log.e("DeutschPath", "Study reminder zone-change sync failed", e)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
        }
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        ContextCompat.registerReceiver(
            this,
            timeChangeReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
                addAction(Intent.ACTION_TIME_CHANGED)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        appScope.launch {
            try {
                databaseSeeder.ensureSeeded()
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.e("DeutschPath", "Initial curriculum seeding failed", e)
            }
            try {
                studyReminderScheduler.syncOnStartupLatest {
                    userPreferencesRepository.observePreferences().first()
                }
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
        if (level >= ModelMemoryGovernor.TRIM_MEMORY_UNLOAD_THRESHOLD) {
            speechRecognizerEngine.unloadLocalModel()
        }
    }
}
