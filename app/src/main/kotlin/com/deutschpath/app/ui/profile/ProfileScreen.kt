package com.deutschpath.app.ui.profile

import android.Manifest
import android.content.BroadcastReceiver
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.deutschpath.app.ui.common.STORAGE_HINT
import com.deutschpath.app.ui.common.openNotificationSettings
import com.deutschpath.core.data.packs.DatabaseSeeder
import com.deutschpath.core.domain.progress.LearningAnalyticsCalculator
import com.deutschpath.core.domain.progress.StreakCalculator
import com.deutschpath.core.domain.progress.StudyReminderSchedule
import com.deutschpath.core.domain.repository.ContentPackRepository
import com.deutschpath.core.domain.repository.CurriculumRepository
import com.deutschpath.core.domain.repository.LocalAiTutorEngine
import com.deutschpath.core.domain.repository.ProgressBackupRepository
import com.deutschpath.core.domain.repository.ProgressRepository
import com.deutschpath.core.domain.repository.SpeechRecognizerEngine
import com.deutschpath.core.domain.repository.SrsRepository
import com.deutschpath.core.domain.repository.StudyReminderScheduler
import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.domain.repository.VoiceCallRepository
import com.deutschpath.core.domain.usecase.ComputeCefrEstimateUseCase
import com.deutschpath.core.domain.usecase.ExportBackupUseCase
import com.deutschpath.core.domain.usecase.ImportBackupUseCase
import com.deutschpath.core.model.Achievement
import com.deutschpath.core.model.AiEnginePreference
import com.deutschpath.core.model.AiModelKind
import com.deutschpath.core.model.AiModelSpec
import com.deutschpath.core.model.BackupImport
import com.deutschpath.core.model.BackupPreview
import com.deutschpath.core.model.CefrEstimate
import com.deutschpath.core.model.ContentPack
import com.deutschpath.core.model.DailyActivity
import com.deutschpath.core.model.DeviceAiCapabilities
import com.deutschpath.core.model.LearnerMemoryFact
import com.deutschpath.core.model.LocalSttModelPaths
import com.deutschpath.core.model.ModelRamFit
import com.deutschpath.core.model.PackInstallState
import com.deutschpath.core.model.SttEnginePreference
import com.deutschpath.core.model.StudyAnalyticsSummary
import com.deutschpath.core.model.ThemeMode
import com.deutschpath.core.model.TtsSpeed
import com.deutschpath.core.model.UserPreferences
import com.deutschpath.core.model.UserProgress
import com.deutschpath.core.ui.components.CefrReadinessCard
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Empties the chosen file first. Plain "w" can leave the end of a longer, older backup behind the new one. */
private const val REPLACE_FILE = "wt"

private fun count(number: Int, noun: String): String = if (number == 1) "1 $noun" else "$number ${noun}s"

/** The name a learner reads for a remembered fact's key. */
internal fun memoryFactLabel(key: String): String =
    key.replace('_', ' ').replaceFirstChar { it.uppercaseChar() }

/** Engine and model texts come from other modules and use "STT" and "TTS". */
private fun plainSpeechTerms(text: String): String =
    text.replace(" STT", "").replace("TTS", "voice")

data class ProfileStatusEvent(
    val seq: Long,
    val message: String,
    val offersNotificationSettings: Boolean = false,
)

@Singleton
class LocalModelOperationsCoordinator private constructor(
    private val aiTutorEngine: LocalAiTutorEngine,
    private val onLocalSttModelChanged: () -> Unit,
    private val openInputStream: (Uri) -> InputStream?,
    private val resolveDisplayName: (Uri) -> String?,
    dispatcher: CoroutineDispatcher,
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        aiTutorEngine: LocalAiTutorEngine,
        speechRecognizerEngine: SpeechRecognizerEngine,
    ) : this(
        aiTutorEngine = aiTutorEngine,
        speechRecognizerEngine = speechRecognizerEngine,
        contentResolver = context.applicationContext.contentResolver,
        dispatcher = Dispatchers.IO,
    )

    private constructor(
        aiTutorEngine: LocalAiTutorEngine,
        speechRecognizerEngine: SpeechRecognizerEngine,
        contentResolver: ContentResolver,
        dispatcher: CoroutineDispatcher,
    ) : this(
        aiTutorEngine = aiTutorEngine,
        onLocalSttModelChanged = {
            speechRecognizerEngine.unloadLocalModel()
        },
        openInputStream = { uri -> contentResolver.openInputStream(uri) },
        resolveDisplayName = { uri -> resolveUriDisplayName(uri, contentResolver) },
        dispatcher = dispatcher,
    )

    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val statusSeq = AtomicLong(0L)
    private val _busyModelId = MutableStateFlow<String?>(null)
    val busyModelId: StateFlow<String?> = _busyModelId.asStateFlow()
    private val _status = MutableStateFlow<ProfileStatusEvent?>(null)
    val status: StateFlow<ProfileStatusEvent?> = _status.asStateFlow()

    fun nextStatusEvent(message: String): ProfileStatusEvent =
        ProfileStatusEvent(seq = statusSeq.incrementAndGet(), message = message)

    fun onStatusShown(seq: Long) {
        _status.update { it.unlessShown(seq) }
    }

    fun importModelFromUri(
        modelId: String,
        uri: Uri,
        expectedSha256: String? = null,
    ) {
        if (!_busyModelId.compareAndSet(null, modelId)) return
        _status.value = nextStatusEvent("Importing local model and computing SHA-256...")
        scope.launch {
            try {
                val fileName = resolveDisplayName(uri)
                aiTutorEngine.importLocalModel(
                    modelId = modelId,
                    sourceFileName = fileName,
                    openInputStream = { openInputStream(uri) },
                    expectedSha256 = expectedSha256,
                )
                    .onSuccess { imported ->
                        val warningSuffix = imported.ramCheckWarning?.let { " Warning: $it" }.orEmpty()
                        _status.value = nextStatusEvent(
                            "Imported ${imported.spec.name} (${formatByteSize(imported.bytesWritten)}, SHA-256 ${imported.sha256.take(12)}…).$warningSuffix",
                        )
                    }
                    .onFailure { error -> reportImportFailure(error) }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                reportImportFailure(e)
            } finally {
                notifyIfLocalSttModel(modelId)
                _busyModelId.value = null
            }
        }
    }

    fun verifyModel(modelId: String) {
        if (!_busyModelId.compareAndSet(null, modelId)) return
        _status.value = nextStatusEvent("Verifying model SHA-256 on disk...")
        scope.launch {
            try {
                aiTutorEngine.verifyLocalModelIntegrity(modelId)
                    .onSuccess { sha ->
                        _status.value = nextStatusEvent("Integrity verified (SHA-256 ${sha.take(12)}…).")
                    }
                    .onFailure { error ->
                        notifyIfLocalSttModel(modelId)
                        reportVerifyFailure(error)
                    }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                reportVerifyFailure(e)
            } finally {
                _busyModelId.value = null
            }
        }
    }

    fun removeModel(modelId: String) {
        if (!_busyModelId.compareAndSet(null, modelId)) return
        _status.value = nextStatusEvent("Removing local model file...")
        scope.launch {
            try {
                aiTutorEngine.removeLocalModel(modelId)
                    .onSuccess {
                        _status.value = nextStatusEvent("Removed local model file and released RAM if active.")
                    }
                    .onFailure { error -> reportRemoveFailure(error) }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                reportRemoveFailure(e)
            } finally {
                notifyIfLocalSttModel(modelId)
                _busyModelId.value = null
            }
        }
    }

    private fun reportImportFailure(error: Throwable) {
        val advice = when (error) {
            is IOException -> STORAGE_HINT
            is IllegalArgumentException -> "Check the file's format, size and SHA-256."
            else -> "Try again."
        }
        report("The model was not imported. $advice", error)
    }

    private fun reportVerifyFailure(error: Throwable) {
        val message = if (error is IOException) {
            "The model file could not be read. Try again."
        } else {
            "The model file did not pass the check. Import it again."
        }
        report(message, error)
    }

    private fun reportRemoveFailure(error: Throwable) {
        report("The model was not removed. Close anything that uses it, then try again.", error)
    }

    private fun report(message: String, error: Throwable) {
        Log.e("DeutschPath", message, error)
        _status.value = nextStatusEvent(message)
    }

    private fun notifyIfLocalSttModel(modelId: String) {
        if (modelId == LocalSttModelPaths.TINY_ASR_MODEL_ID ||
            modelId == LocalSttModelPaths.SILERO_VAD_MODEL_ID
        ) {
            onLocalSttModelChanged()
        }
    }

    internal companion object {
        fun createForTest(
            aiTutorEngine: LocalAiTutorEngine,
            onLocalSttModelChanged: () -> Unit = {},
            openInputStream: (Uri) -> InputStream? = { null },
            resolveDisplayName: (Uri) -> String? = { it.lastPathSegment },
            dispatcher: CoroutineDispatcher = Dispatchers.IO,
        ): LocalModelOperationsCoordinator = LocalModelOperationsCoordinator(
            aiTutorEngine = aiTutorEngine,
            onLocalSttModelChanged = onLocalSttModelChanged,
            openInputStream = openInputStream,
            resolveDisplayName = resolveDisplayName,
            dispatcher = dispatcher,
        )
    }
}

private fun ProfileStatusEvent?.unlessShown(shownSeq: Long): ProfileStatusEvent? = this?.takeIf { it.seq > shownSeq }

private fun resolveUriDisplayName(uri: Uri, contentResolver: ContentResolver): String? {
    val fallback = uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
    return try {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst() && !cursor.isNull(index)) {
                cursor.getString(index)?.takeIf { it.isNotBlank() }
            } else {
                null
            }
        } ?: fallback
    } catch (_: SecurityException) {
        fallback
    } catch (_: IllegalArgumentException) {
        fallback
    } catch (_: IllegalStateException) {
        fallback
    }
}

/** A backup that was read and checked, and waits for the learner to confirm that it replaces their progress. */
data class PendingImport(
    val fileName: String,
    val json: String,
    val preview: BackupPreview,
)

data class ProfileUiState(
    val progress: UserProgress = UserProgress(),
    val cefrEstimate: CefrEstimate? = null,
    val studyAnalytics: StudyAnalyticsSummary = StudyAnalyticsSummary(),
    val achievements: List<Achievement> = emptyList(),
    val packs: List<ContentPack> = emptyList(),
    val preferences: UserPreferences = UserPreferences(),
    val aiCapabilities: DeviceAiCapabilities? = null,
    val modelCatalog: List<AiModelSpec> = emptyList(),
    val modelRamFitById: Map<String, ModelRamFit> = emptyMap(),
    val busyModelId: String? = null,
    val memoryFacts: List<LearnerMemoryFact> = emptyList(),
    val activeSttEngine: String = "Android Offline STT (de-DE)",
    val status: ProfileStatusEvent? = null,
    val pendingImport: PendingImport? = null,
)

@HiltViewModel
class ProfileViewModel @Inject constructor(
    curriculumRepository: CurriculumRepository,
    private val progressRepository: ProgressRepository,
    srsRepository: SrsRepository,
    private val packRepository: ContentPackRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val voiceCallRepository: VoiceCallRepository,
    private val aiTutorEngine: LocalAiTutorEngine,
    private val speechRecognizerEngine: SpeechRecognizerEngine,
    private val modelOpsCoordinator: LocalModelOperationsCoordinator,
    private val studyReminderScheduler: StudyReminderScheduler,
    private val computeCefrEstimate: ComputeCefrEstimateUseCase,
    private val exportBackup: ExportBackupUseCase,
    private val importBackup: ImportBackupUseCase,
) : ViewModel() {

    private val localStatusFlow = MutableStateFlow<ProfileStatusEvent?>(null)
    private val pendingImportFlow = MutableStateFlow<PendingImport?>(null)
    private val currentEpochDayFlow = MutableStateFlow(LocalDate.now().toEpochDay())

    fun refreshCurrentDay() {
        currentEpochDayFlow.value = LocalDate.now().toEpochDay()
    }

    private fun setLocalStatus(message: String, offersNotificationSettings: Boolean = false) {
        localStatusFlow.value = modelOpsCoordinator.nextStatusEvent(message)
            .copy(offersNotificationSettings = offersNotificationSettings)
    }

    private fun reportFailure(message: String, error: Throwable) {
        Log.e("DeutschPath", message, error)
        setLocalStatus(message)
    }

    fun onStatusShown(seq: Long) {
        localStatusFlow.update { it.unlessShown(seq) }
        modelOpsCoordinator.onStatusShown(seq)
    }

    val uiState: StateFlow<ProfileUiState> = combine(
        combine(
            curriculumRepository.observeRoadmap(),
            progressRepository.observeUserProgress(),
            progressRepository.observeAchievements(),
            srsRepository.observeAllCards(),
            progressRepository.observeDailyActivities(),
        ) { roadmap, progress, ach, cards, activities ->
            CoreSnapshot(
                progress = progress,
                achievements = ach,
                cefrEstimate = computeCefrEstimate(roadmap, cards, progress.totalVocabCount),
                dailyActivities = activities,
            )
        },
        combine(
            packRepository.observePacks(),
            preferencesRepository.observePreferences(),
            combine(
                aiTutorEngine.capabilities,
                aiTutorEngine.modelCatalog,
                speechRecognizerEngine.activeEngineName,
            ) { caps, catalog, sttName ->
                AiAndSpeechMeta(
                    caps = caps,
                    catalog = catalog,
                    ramFitById = catalog.associate { it.id to aiTutorEngine.evaluateModelRamFit(it.id, caps) },
                    activeSttEngine = sttName,
                )
            },
            combine(
                localStatusFlow,
                modelOpsCoordinator.status,
                modelOpsCoordinator.busyModelId,
                voiceCallRepository.observeMemoryFacts(),
                currentEpochDayFlow,
            ) { localStatus, modelStatus, busyId, facts, todayEpochDay ->
                ProfileExtras(
                    status = listOfNotNull(localStatus, modelStatus).maxByOrNull { it.seq },
                    busyModelId = busyId,
                    memoryFacts = facts,
                    todayEpochDay = todayEpochDay,
                )
            },
        ) { packs, prefs, aiState, extras ->
            ProfileMeta(
                packs = packs,
                prefs = prefs,
                caps = aiState.caps,
                catalog = aiState.catalog,
                ramFitById = aiState.ramFitById,
                activeSttEngine = aiState.activeSttEngine,
                busyModelId = extras.busyModelId,
                memoryFacts = extras.memoryFacts,
                status = extras.status,
                todayEpochDay = extras.todayEpochDay,
            )
        },
        pendingImportFlow,
    ) { core, meta, pendingImport ->
        ProfileUiState(
            progress = core.progress,
            cefrEstimate = core.cefrEstimate,
            studyAnalytics = LearningAnalyticsCalculator.compute(
                activities = core.dailyActivities,
                todayEpochDay = meta.todayEpochDay,
                dailyGoalXp = meta.prefs.dailyXpGoal,
                frozenEpochDays = core.progress.streakFreezeUsedEpochDays.toSet(),
            ),
            achievements = core.achievements,
            packs = meta.packs,
            preferences = meta.prefs,
            aiCapabilities = meta.caps,
            modelCatalog = meta.catalog,
            modelRamFitById = meta.ramFitById,
            busyModelId = meta.busyModelId,
            memoryFacts = meta.memoryFacts,
            activeSttEngine = meta.activeSttEngine,
            status = meta.status,
            pendingImport = pendingImport,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProfileUiState())

    fun updatePreferences(transform: (UserPreferences) -> UserPreferences) {
        launchReporting(doneMessage = null) {
            var sttChanged = false
            preferencesRepository.update { current ->
                val next = transform(current)
                sttChanged = next.sttEnginePreference != current.sttEnginePreference
                next
            }
            if (sttChanged) {
                speechRecognizerEngine.refreshAvailability()
            }
        }
    }

    private val reminderWriteMutex = Mutex()

    private suspend fun persistAndSyncReminder(
        transform: (UserPreferences) -> UserPreferences,
    ): UserPreferences = withContext(NonCancellable) {
        reminderWriteMutex.withLock {
            withContext(Dispatchers.IO) {
                preferencesRepository.update(transform)
                studyReminderScheduler.syncLatest {
                    preferencesRepository.savedPreferences()
                }
            }
        }
    }

    fun setDailyReminderEnabled(enabled: Boolean, notificationsEnabled: Boolean = true) {
        viewModelScope.launch {
            try {
                val latest = persistAndSyncReminder { current ->
                    current.copy(dailyReminderEnabled = enabled)
                }
                setLocalStatus(
                    when {
                        !latest.dailyReminderEnabled -> "Daily offline reminder turned off."
                        !notificationsEnabled -> "Daily offline reminder saved for ${StudyReminderSchedule.formatHourLabel(latest.dailyReminderHour)}, but notifications are turned off in Android settings."
                        else -> "Daily offline reminder scheduled for ${StudyReminderSchedule.formatHourLabel(latest.dailyReminderHour)}."
                    },
                    offersNotificationSettings = latest.dailyReminderEnabled && !notificationsEnabled,
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                reportFailure("The reminder was not changed. $STORAGE_HINT", e)
            }
        }
    }

    fun setDailyReminderHour(hour: Int) {
        val clamped = hour.coerceIn(0, 23)
        viewModelScope.launch {
            try {
                val latest = persistAndSyncReminder { current ->
                    current.copy(dailyReminderHour = clamped)
                }
                if (latest.dailyReminderEnabled) {
                    setLocalStatus("Daily offline reminder updated to ${StudyReminderSchedule.formatHourLabel(latest.dailyReminderHour)}.")
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                reportFailure("The reminder time was not changed. $STORAGE_HINT", e)
            }
        }
    }

    fun onNotificationPermissionDenied() {
        viewModelScope.launch {
            try {
                persistAndSyncReminder { it.copy(dailyReminderEnabled = false) }
                setLocalStatus(
                    "Enable notification permission in Android settings to receive daily study reminders.",
                    offersNotificationSettings = true,
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                reportFailure("The reminder was not changed. $STORAGE_HINT", e)
            }
        }
    }

    private fun launchReporting(doneMessage: String?, action: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                action()
                doneMessage?.let { setLocalStatus(it) }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                reportFailure("That was not saved. $STORAGE_HINT", e)
            }
        }
    }

    fun installPack(packId: String) {
        launchReporting("Installing the pack in the background.") { packRepository.installPack(packId) }
    }

    fun removePack(packId: String) {
        launchReporting("Removed the pack.") { packRepository.removePack(packId) }
    }

    fun unloadModel() {
        viewModelScope.launch {
            aiTutorEngine.unloadActiveModel("Manual RAM release")
            speechRecognizerEngine.unloadLocalModel()
            setLocalStatus("Released active on-device model RAM.")
        }
    }

    fun importModelFromUri(
        modelId: String,
        uri: Uri,
        expectedSha256: String? = null,
    ) {
        modelOpsCoordinator.importModelFromUri(
            modelId = modelId,
            uri = uri,
            expectedSha256 = expectedSha256,
        )
    }

    fun verifyModel(modelId: String) {
        modelOpsCoordinator.verifyModel(modelId)
    }

    fun removeModel(modelId: String) {
        modelOpsCoordinator.removeModel(modelId)
    }

    fun exportToUri(uri: Uri, contentResolver: ContentResolver) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val bytes = exportBackup().toByteArray(Charsets.UTF_8)
                    val stream = contentResolver.openOutputStream(uri, REPLACE_FILE)
                        ?: throw IOException("Could not open destination file.")
                    stream.use { it.write(bytes) }
                    check(fileHolds(uri, contentResolver, bytes)) { "The exported file differs from the backup." }
                }
                setLocalStatus("Exported DeutschPath backup successfully.")
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                reportFailure("The backup could not be confirmed. Do not rely on that file. $STORAGE_HINT", e)
            }
        }
    }

    /** Compares chunk by chunk, so a large backup is not held in memory a second time. */
    private fun fileHolds(uri: Uri, contentResolver: ContentResolver, expected: ByteArray): Boolean {
        val stream = contentResolver.openInputStream(uri) ?: return false
        return stream.use { input ->
            val buffer = ByteArray(8192)
            var offset = 0
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                if (read > expected.size - offset) return false
                for (i in 0 until read) if (buffer[i] != expected[offset + i]) return false
                offset += read
            }
            offset == expected.size
        }
    }

    /** Reads the backup, then waits for [confirmImport], because an import replaces all current progress. */
    fun prepareImport(uri: Uri, contentResolver: ContentResolver) {
        viewModelScope.launch {
            try {
                pendingImportFlow.value = withContext(Dispatchers.IO) {
                    val json = readBoundedUtf8(uri, contentResolver, ProgressBackupRepository.MAX_BACKUP_BYTES)
                    PendingImport(
                        fileName = resolveUriDisplayName(uri, contentResolver) ?: "The selected file",
                        json = json,
                        preview = importBackup.preview(json).getOrThrow(),
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                reportFailure("Import failed. Choose a DeutschPath backup file. Your progress did not change.", e)
            }
        }
    }

    fun cancelImport() {
        pendingImportFlow.value = null
    }

    private fun BackupImport.summary(): String = buildString {
        append("Restored backup (${count(backup.completedLessonIds.size, "lesson")}, ")
        append("${count(backup.srsCards.size, "review card")}).")
        if (!settingsRestored) append(" Your settings were not restored.")
        if (!packsInstalled) append(" Some content packs were not installed. Install them here in Profile.")
    }

    fun confirmImport() {
        val pending = pendingImportFlow.value ?: return
        pendingImportFlow.value = null
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { importBackup(pending.json) }
                    .onSuccess { setLocalStatus(it.summary()) }
                    .onFailure { reportFailure("The backup was not restored. $STORAGE_HINT", it) }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                reportFailure("The backup was not restored. $STORAGE_HINT", e)
            }
        }
    }

    private fun readBoundedUtf8(uri: Uri, contentResolver: ContentResolver, maxBytes: Int): String {
        val stream = contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Could not open selected backup file.")
        return stream.use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                total += read
                if (total > maxBytes) {
                    throw IllegalArgumentException("Backup file exceeds maximum allowed size of 5 MB.")
                }
                out.write(buffer, 0, read)
            }
            out.toString(Charsets.UTF_8.name())
        }
    }

    fun refillHearts() {
        launchReporting("Refilled hearts back to 5.") { progressRepository.refillHearts() }
    }

    fun deleteMemoryFact(factId: String) {
        launchReporting("Klara and Bruno forgot that fact.") { voiceCallRepository.deleteMemoryFact(factId) }
    }

    fun clearMemoryFacts() {
        launchReporting("Cleared all remembered facts for Klara & Bruno.") { voiceCallRepository.clearMemoryFacts() }
    }

    fun resetAllProgress() {
        launchReporting("All learning progress and review cards have been cleared.") { progressRepository.resetAllProgress() }
    }

    private data class CoreSnapshot(
        val progress: UserProgress,
        val achievements: List<Achievement>,
        val cefrEstimate: CefrEstimate,
        val dailyActivities: List<DailyActivity>,
    )
    private data class ProfileExtras(
        val status: ProfileStatusEvent?,
        val busyModelId: String?,
        val memoryFacts: List<LearnerMemoryFact>,
        val todayEpochDay: Long,
    )
    private data class AiAndSpeechMeta(
        val caps: DeviceAiCapabilities,
        val catalog: List<AiModelSpec>,
        val ramFitById: Map<String, ModelRamFit>,
        val activeSttEngine: String,
    )
    private data class ProfileMeta(
        val packs: List<ContentPack>,
        val prefs: UserPreferences,
        val caps: DeviceAiCapabilities,
        val catalog: List<AiModelSpec>,
        val ramFitById: Map<String, ModelRamFit>,
        val activeSttEngine: String,
        val busyModelId: String?,
        val memoryFacts: List<LearnerMemoryFact>,
        val status: ProfileStatusEvent?,
        val todayEpochDay: Long,
    )
}

@Composable
fun ProfileRoute(
    viewModel: ProfileViewModel = hiltViewModel(),
    showPacks: Boolean = false,
    onPacksShown: () -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var pendingModelIdForSaf by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingExpectedSha256ForSaf by rememberSaveable { mutableStateOf<String?>(null) }
    var notificationsEnabled by remember(context) {
        mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled())
    }

    DisposableEffect(context, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshCurrentDay()
                notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                viewModel.refreshCurrentDay()
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_DATE_CHANGED)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            val now = ZonedDateTime.now()
            val nextMidnight = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
            val delayMs = Duration.between(now, nextMidnight).toMillis().coerceAtLeast(1_000L)
            delay(delayMs)
            viewModel.refreshCurrentDay()
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            viewModel.exportToUri(uri, context.contentResolver)
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.prepareImport(uri, context.contentResolver)
        }
    }

    val modelImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        val modelId = pendingModelIdForSaf
        val expectedSha = pendingExpectedSha256ForSaf
        pendingModelIdForSaf = null
        pendingExpectedSha256ForSaf = null
        if (uri != null && modelId != null) {
            viewModel.importModelFromUri(
                modelId = modelId,
                uri = uri,
                expectedSha256 = expectedSha,
            )
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            viewModel.setDailyReminderEnabled(
                enabled = true,
                notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled(),
            )
        } else {
            viewModel.onNotificationPermissionDenied()
        }
    }

    ProfileScreen(
        state = state,
        onClearMemoryFacts = viewModel::clearMemoryFacts,
        onDeleteMemoryFact = viewModel::deleteMemoryFact,
        onInstallPack = viewModel::installPack,
        onRemovePack = viewModel::removePack,
        onUnloadModel = viewModel::unloadModel,
        onLaunchModelImport = { modelId, expectedSha ->
            pendingModelIdForSaf = modelId
            pendingExpectedSha256ForSaf = expectedSha
            modelImportLauncher.launch(arrayOf("*/*"))
        },
        onVerifyModel = viewModel::verifyModel,
        onRemoveModel = viewModel::removeModel,
        onUpdatePreferences = viewModel::updatePreferences,
        onToggleDailyReminder = { enabled ->
            if (!enabled) {
                viewModel.setDailyReminderEnabled(false)
            } else if (
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                viewModel.setDailyReminderEnabled(
                    enabled = true,
                    notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled(),
                )
            }
        },
        onSelectReminderHour = viewModel::setDailyReminderHour,
        onRefillHearts = viewModel::refillHearts,
        onExportBackup = { exportLauncher.launch("deutschpath-backup.json") },
        onImportBackup = {
            importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
        },
        onResetAllProgress = viewModel::resetAllProgress,
        notificationsEnabled = notificationsEnabled,
        onOpenNotificationSettings = { context.openNotificationSettings() },
        onConfirmImport = viewModel::confirmImport,
        onCancelImport = viewModel::cancelImport,
        onStatusShown = viewModel::onStatusShown,
        showPacks = showPacks,
        onPacksShown = onPacksShown,
    )
}

@Composable
internal fun ProfileScreen(
    state: ProfileUiState,
    onClearMemoryFacts: () -> Unit,
    onDeleteMemoryFact: (String) -> Unit,
    onInstallPack: (String) -> Unit,
    onRemovePack: (String) -> Unit,
    onUnloadModel: () -> Unit,
    onLaunchModelImport: (modelId: String, expectedSha256: String?) -> Unit,
    onVerifyModel: (String) -> Unit,
    onRemoveModel: (String) -> Unit,
    onUpdatePreferences: ((UserPreferences) -> UserPreferences) -> Unit,
    onRefillHearts: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onResetAllProgress: () -> Unit,
    modifier: Modifier = Modifier,
    onToggleDailyReminder: (Boolean) -> Unit = {},
    onSelectReminderHour: (Int) -> Unit = {},
    notificationsEnabled: Boolean = true,
    onOpenNotificationSettings: () -> Unit = {},
    onConfirmImport: () -> Unit = {},
    onCancelImport: () -> Unit = {},
    onStatusShown: (Long) -> Unit = {},
    showPacks: Boolean = false,
    onPacksShown: () -> Unit = {},
) {
    var showResetDialog by rememberSaveable { mutableStateOf(false) }
    var showClearMemoriesDialog by rememberSaveable { mutableStateOf(false) }
    var pendingForgetFactId by rememberSaveable { mutableStateOf<String?>(null) }
    val pendingForgetFact = pendingForgetFactId?.let { id -> state.memoryFacts.firstOrNull { it.id == id } }
    var pendingRemovePackId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingImportModelId by rememberSaveable { mutableStateOf<String?>(null) }
    var expectedSha256Input by rememberSaveable { mutableStateOf("") }
    var sha256InputError by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingRemoveModelId by rememberSaveable { mutableStateOf<String?>(null) }
    val pendingImportSpec = pendingImportModelId?.let { id -> state.modelCatalog.firstOrNull { it.id == id } }
    val pendingRemoveSpec = pendingRemoveModelId?.let { id -> state.modelCatalog.firstOrNull { it.id == id } }
    val pendingRemovePack = pendingRemovePackId?.let { id -> state.packs.firstOrNull { it.id == id } }
    val snackbarHostState = remember { SnackbarHostState() }
    val phoneListState = rememberLazyListState()

    LaunchedEffect(state.status?.seq) {
        val status = state.status ?: return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = status.message,
            actionLabel = if (status.offersNotificationSettings) "Open settings" else null,
            withDismissAction = true,
            duration = SnackbarDuration.Long,
        )
        if (result == SnackbarResult.ActionPerformed) onOpenNotificationSettings()
        onStatusShown(status.seq)
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        val isWide = maxWidth >= 700.dp

        // A wide screen has the packs at the top of its second column already. The packs arrive after the first frame,
        // and the cards above them with them.
        LaunchedEffect(showPacks, state.packs.isNotEmpty()) {
            if (!showPacks || state.packs.isEmpty()) return@LaunchedEffect
            if (!isWide) phoneListState.scrollToItem(packsHeaderIndex(state))
            onPacksShown()
        }

        if (isWide) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text("Profile & Offline Lab", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        profileOverviewItems(
                            state = state,
                            onClearMemoryFacts = { showClearMemoriesDialog = true },
                            onDeleteMemoryFact = { pendingForgetFactId = it },
                        )
                        profileSettingsAndBackupItems(
                            state = state,
                            onUpdatePreferences = onUpdatePreferences,
                            notificationsEnabled = notificationsEnabled,
                            onOpenNotificationSettings = onOpenNotificationSettings,
                            onToggleDailyReminder = onToggleDailyReminder,
                            onSelectReminderHour = onSelectReminderHour,
                            onRefillHearts = onRefillHearts,
                            onExportBackup = onExportBackup,
                            onImportBackup = onImportBackup,
                            onRequestReset = { showResetDialog = true },
                        )
                    }
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        profilePacksAndAiItems(
                            state = state,
                            onInstallPack = onInstallPack,
                            onRemovePack = { pendingRemovePackId = it },
                            onUnloadModel = onUnloadModel,
                            onRequestImportModel = { spec ->
                                expectedSha256Input = ""
                                sha256InputError = null
                                pendingImportModelId = spec.id
                            },
                            onVerifyModel = onVerifyModel,
                            onRequestRemoveModel = { spec -> pendingRemoveModelId = spec.id },
                        )
                        profileAchievementsItems(state)
                    }
                }
            }
        } else {
            LazyColumn(
                state = phoneListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item {
                    Text("Profile & Offline Lab", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
                }
                profileOverviewItems(
                    state = state,
                    onClearMemoryFacts = { showClearMemoriesDialog = true },
                    onDeleteMemoryFact = { pendingForgetFactId = it },
                )
                profilePacksAndAiItems(
                    state = state,
                    onInstallPack = onInstallPack,
                    onRemovePack = { pendingRemovePackId = it },
                    onUnloadModel = onUnloadModel,
                    onRequestImportModel = { spec ->
                        expectedSha256Input = ""
                        sha256InputError = null
                        pendingImportModelId = spec.id
                    },
                    onVerifyModel = onVerifyModel,
                    onRequestRemoveModel = { spec -> pendingRemoveModelId = spec.id },
                )
                profileAchievementsItems(state)
                profileSettingsAndBackupItems(
                    state = state,
                    onUpdatePreferences = onUpdatePreferences,
                    notificationsEnabled = notificationsEnabled,
                    onOpenNotificationSettings = onOpenNotificationSettings,
                    onToggleDailyReminder = onToggleDailyReminder,
                    onSelectReminderHour = onSelectReminderHour,
                    onRefillHearts = onRefillHearts,
                    onExportBackup = onExportBackup,
                    onImportBackup = onImportBackup,
                    onRequestReset = { showResetDialog = true },
                )
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }

    state.pendingImport?.let { (fileName, _, backup) ->
        val progress = state.progress
        ConfirmDialog(
            title = "Replace my current progress?",
            text = "In $fileName: ${count(backup.lessonsCompleted, "completed lesson")}, ${backup.totalXp} XP " +
                "and ${count(backup.srsCardCount, "review card")}.\n\n" +
                "On this device now: ${count(progress.lessonsCompletedCount, "completed lesson")}, ${progress.totalXp} XP " +
                "and a ${progress.currentStreakDays}-day streak.\n\n" +
                "The backup replaces all progress, call memories and settings on this device. You cannot undo this. " +
                "To keep them, cancel and export a JSON backup first.",
            confirmLabel = "Replace",
            onConfirm = onConfirmImport,
            onDismiss = onCancelImport,
        )
    }

    pendingImportSpec?.let { spec ->
        val ramFit = state.modelRamFitById[spec.id] ?: ModelRamFit(fits = true)
        val formats = spec.acceptedExtensions.joinToString(", ") { ".$it" }
        AlertDialog(
            onDismissRequest = {
                pendingImportModelId = null
                sha256InputError = null
            },
            title = { Text(if (spec.isDownloaded) "Replace ${spec.name}" else "Import ${spec.name}") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        "Pick a local file ($formats). Files are copied locally, hashed with SHA-256, and never uploaded.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    ramFit.reason?.takeIf { !ramFit.fits && it.isNotBlank() }?.let { reason ->
                        Text(
                            reason,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    OutlinedTextField(
                        value = expectedSha256Input,
                        onValueChange = {
                            expectedSha256Input = it
                            sha256InputError = null
                        },
                        label = { Text("Expected SHA-256 (optional)") },
                        placeholder = { Text("64-character hex checksum") },
                        isError = sha256InputError != null,
                        supportingText = sha256InputError?.let { err -> { Text(err) } },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val sha = expectedSha256Input.trim().takeIf { it.isNotEmpty() }
                        if (sha != null && !SHA256_INPUT_REGEX.matches(sha)) {
                            sha256InputError = "Enter exactly 64 hexadecimal characters or leave blank."
                            return@TextButton
                        }
                        pendingImportModelId = null
                        sha256InputError = null
                        onLaunchModelImport(spec.id, sha)
                    },
                ) {
                    Text("Choose File")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        pendingImportModelId = null
                        sha256InputError = null
                    },
                ) {
                    Text("Cancel")
                }
            },
        )
    }

    pendingRemoveSpec?.let { spec ->
        ConfirmDialog(
            title = "Remove ${spec.name}?",
            text = "Deletes the local model file and its checksum sidecar from device storage. Active RAM will be unloaded automatically.",
            confirmLabel = "Remove",
            onConfirm = {
                pendingRemoveModelId = null
                onRemoveModel(spec.id)
            },
            onDismiss = { pendingRemoveModelId = null },
        )
    }

    pendingRemovePack?.let { pack ->
        ConfirmDialog(
            title = "Remove ${pack.title}?",
            text = "Deletes the lessons, stories, radio episodes, and videos of this pack from this device. You can install it again later.",
            confirmLabel = "Remove pack",
            onConfirm = {
                pendingRemovePackId = null
                onRemovePack(pack.id)
            },
            onDismiss = { pendingRemovePackId = null },
        )
    }

    pendingForgetFact?.let { fact ->
        ConfirmDialog(
            title = "Forget this fact?",
            text = "Klara and Bruno forget: ${memoryFactLabel(fact.factKey)}: ${fact.factValue}. You cannot undo this.",
            confirmLabel = "Forget",
            onConfirm = {
                pendingForgetFactId = null
                onDeleteMemoryFact(fact.id)
            },
            onDismiss = { pendingForgetFactId = null },
        )
    }

    if (showClearMemoriesDialog) {
        ConfirmDialog(
            title = "Clear all memories?",
            text = "Klara and Bruno forget everything they know about you. You cannot undo this.",
            confirmLabel = "Clear memories",
            onConfirm = {
                showClearMemoriesDialog = false
                onClearMemoryFacts()
            },
            onDismiss = { showClearMemoriesDialog = false },
        )
    }

    if (showResetDialog) {
        ConfirmDialog(
            title = "Reset all progress?",
            text = "This clears all completed lessons, stories, XP streaks, achievements, and review cards on this device. Export a JSON backup first if you want to save them.",
            confirmLabel = "Reset",
            onConfirm = {
                showResetDialog = false
                onResetAllProgress()
            },
            onDismiss = { showResetDialog = false },
        )
    }
}

@Composable
private fun ConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text, modifier = Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

private fun LazyListScope.profileOverviewItems(
    state: ProfileUiState,
    onClearMemoryFacts: () -> Unit,
    onDeleteMemoryFact: (String) -> Unit,
) {
    state.cefrEstimate?.let { est ->
        item(key = "cefr_card") { CefrReadinessCard(estimate = est) }
    }

    item(key = "stats_grid") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("Level", "${state.progress.level}", Modifier.weight(1f))
                StatTile("Total XP", "${state.progress.totalXp}", Modifier.weight(1f))
                StatTile("Streak", "${state.progress.currentStreakDays}d", Modifier.weight(1f))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("Radio", "${state.progress.radioCompleted}", Modifier.weight(1f))
                StatTile("Videos", "${state.progress.videosCompleted}", Modifier.weight(1f))
                StatTile("Match Best", "${state.progress.matchBlitzBestScore}", Modifier.weight(1f))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("Call Streak", "${state.progress.callStreakDays}d", Modifier.weight(1f))
                StatTile("Voice Calls", "${state.progress.totalCallsCompleted}", Modifier.weight(1f))
                val freezeValue = when {
                    state.progress.streakFreezeProtected -> "Shield"
                    state.progress.streakFreezeAvailable -> "Ready"
                    else -> "${state.progress.streakFreezeRechargeDays}/${StreakCalculator.FREEZE_RECHARGE_ACTIVE_DAYS}d"
                }
                StatTile("Freeze", freezeValue, Modifier.weight(1f))
            }
        }
    }

    if (state.studyAnalytics.days.isNotEmpty()) {
        item(key = "study_analytics") {
            StudyActivityAnalyticsCard(analytics = state.studyAnalytics)
        }
    }

    item(key = "call_memories") {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "What Klara & Bruno Remember",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier
                            .weight(1f)
                            .semantics { heading() },
                    )
                    if (state.memoryFacts.isNotEmpty()) {
                        TextButton(
                            onClick = onClearMemoryFacts,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text("Clear All")
                        }
                    }
                }
                Text(
                    "Kept only on this device to make calls personal. Delete any item anytime.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (state.memoryFacts.isEmpty()) {
                    Text(
                        "No call memories saved yet. Try saying your name, city, or hobby during a call.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    state.memoryFacts.forEach { fact ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "${memoryFactLabel(fact.factKey)}: ${fact.factValue}",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = { onDeleteMemoryFact(fact.id) },
                                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete memory: ${memoryFactLabel(fact.factKey)}")
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Where "packs_header" sits in the one-column list: the title and the overview items come before it. */
private fun packsHeaderIndex(state: ProfileUiState): Int {
    var index = 1
    if (state.cefrEstimate != null) index++
    index++ // stats
    if (state.studyAnalytics.days.isNotEmpty()) index++
    return index + 1 // call memories
}

private fun LazyListScope.profilePacksAndAiItems(
    state: ProfileUiState,
    onInstallPack: (String) -> Unit,
    onRemovePack: (String) -> Unit,
    onUnloadModel: () -> Unit,
    onRequestImportModel: (AiModelSpec) -> Unit,
    onVerifyModel: (String) -> Unit,
    onRequestRemoveModel: (AiModelSpec) -> Unit,
) {
    item(key = "packs_header") {
        val installedCount = state.packs.count { it.installState == PackInstallState.INSTALLED }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Offline Content Packs",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )
            Text(
                "$installedCount / ${state.packs.size} installed",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
    items(state.packs, key = { it.id }) { pack ->
        val packBadge = when {
            pack.isBundledCore -> "Core"
            pack.id == DatabaseSeeder.IMMERSION_PACK_ID -> "Immersion Media"
            else -> "Expansion"
        }
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(pack.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
                        Text(
                            "$packBadge · ${pack.sizeKb} KB · ${pack.cefrLevel.code}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    when (pack.installState) {
                        PackInstallState.INSTALLED -> if (pack.isBundledCore) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = "Core installed", tint = MaterialTheme.colorScheme.primary)
                        } else {
                            IconButton(
                                onClick = { onRemovePack(pack.id) },
                                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove ${pack.title}")
                            }
                        }
                        PackInstallState.DOWNLOADING -> Text("${pack.progressPercent}%", style = MaterialTheme.typography.labelLarge)
                        else -> Button(
                            onClick = { onInstallPack(pack.id) },
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .semantics { contentDescription = "Install ${pack.title}" },
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text(if (pack.installState == PackInstallState.FAILED) "Retry" else "Install")
                        }
                    }
                }
                Text(pack.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (pack.installState == PackInstallState.DOWNLOADING) {
                    LinearProgressIndicator(
                        progress = { pack.progressPercent / 100f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(
                        onClick = { onInstallPack(pack.id) },
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .semantics { contentDescription = "Restart installing ${pack.title}" },
                    ) {
                        Text("Restart")
                    }
                }
            }
        }
    }

    state.aiCapabilities?.let { caps ->
        item(key = "ai_governor") {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("On-device AI and memory", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                    }
                    Text(
                        "Device RAM: ${caps.totalRamMb} MB total · ${caps.availableRamMb} MB free · Safe model budget: ${caps.safeModelBudgetMb} MB",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        "AICore Gemini Nano: ${if (caps.aiCoreAvailable) "Available" else "Unavailable (using offline fallback)"} · Active: ${caps.activeBackend.label}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (caps.previousOomDetected) {
                        Text(
                            "Recent low-memory exit detected: safe RAM budget tightened by 25% automatically.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    OutlinedButton(
                        onClick = onUnloadModel,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    ) {
                        Text("Unload Active Model RAM")
                    }
                }
            }
        }
    }

    item(key = "model_catalog_header") {
        Text("On-Device Model Catalog", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
    }
    items(state.modelCatalog.filter { it.isUsedByApp || it.isDownloaded }, key = { "model_${it.id}" }) { spec ->
        LocalModelCatalogCard(
            spec = spec,
            ramFit = state.modelRamFitById[spec.id] ?: ModelRamFit(fits = true),
            isBusy = state.busyModelId == spec.id,
            anyModelBusy = state.busyModelId != null,
            onImportClick = { onRequestImportModel(spec) },
            onVerifyClick = { onVerifyModel(spec.id) },
            onRemoveClick = { onRequestRemoveModel(spec) },
        )
    }
}

private fun LazyListScope.profileAchievementsItems(state: ProfileUiState) {
    item(key = "achievements_header") {
        val unlockedCount = state.achievements.count { it.isUnlocked }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Achievements", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            Text(
                "$unlockedCount / ${state.achievements.size}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
    items(
        items = state.achievements.chunked(2),
        key = { row -> row.first().id.name },
    ) { row ->
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            row.forEach { ach ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = if (ach.isUnlocked) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    border = BorderStroke(
                        1.dp,
                        if (ach.isUnlocked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    ),
                    modifier = Modifier.weight(1f),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                if (ach.isUnlocked) Icons.Rounded.CheckCircle else Icons.Rounded.Lock,
                                contentDescription = if (ach.isUnlocked) "Unlocked" else "Locked",
                                tint = if (ach.isUnlocked) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                            Text(ach.id.title, style = MaterialTheme.typography.titleSmall)
                        }
                        Text(
                            ach.id.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (ach.isUnlocked) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
            }
            if (row.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

private fun LazyListScope.profileSettingsAndBackupItems(
    state: ProfileUiState,
    notificationsEnabled: Boolean,
    onOpenNotificationSettings: () -> Unit,
    onUpdatePreferences: ((UserPreferences) -> UserPreferences) -> Unit,
    onToggleDailyReminder: (Boolean) -> Unit,
    onSelectReminderHour: (Int) -> Unit,
    onRefillHearts: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onRequestReset: () -> Unit,
) {
    item(key = "settings_header") {
        Text("Settings", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
    }
    item(key = "settings_card") {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Theme", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = state.preferences.themeMode == mode,
                            onClick = { onUpdatePreferences { it.copy(themeMode = mode) } },
                            label = { Text(mode.label) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        )
                    }
                }

                Text("Daily XP Goal", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(30, 50, 75, 100).forEach { goal ->
                        FilterChip(
                            selected = state.preferences.dailyXpGoal == goal,
                            onClick = { onUpdatePreferences { it.copy(dailyXpGoal = goal) } },
                            label = { Text("$goal XP") },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        )
                    }
                }

                ToggleRow(
                    label = "Daily Offline Reminder",
                    checked = state.preferences.dailyReminderEnabled,
                    onCheckedChange = onToggleDailyReminder,
                )
                Text(
                    "A nudge when today's XP goal isn't met yet. Works without internet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (state.preferences.dailyReminderEnabled && !notificationsEnabled) {
                    Text(
                        "Notifications are off in Android settings, so your reminder cannot reach you.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    OutlinedButton(
                        onClick = onOpenNotificationSettings,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    ) {
                        Text("Open settings")
                    }
                } else if (state.preferences.dailyReminderEnabled) {
                    Text("Reminder Time", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StudyReminderSchedule.PRESET_REMINDER_HOURS.forEach { hour ->
                            FilterChip(
                                selected = state.preferences.dailyReminderHour == hour,
                                onClick = { onSelectReminderHour(hour) },
                                label = { Text(StudyReminderSchedule.formatHourLabel(hour)) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            )
                        }
                    }
                }

                Text("Default Audio Speed", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TtsSpeed.entries.forEach { speed ->
                        FilterChip(
                            selected = state.preferences.defaultTtsSpeed == speed,
                            onClick = { onUpdatePreferences { it.copy(defaultTtsSpeed = speed) } },
                            label = { Text(speed.label) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        )
                    }
                }

                Text("AI Tutor Engine", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AiEnginePreference.entries
                        .filter { it != AiEnginePreference.LITERT_LOCAL || it == state.preferences.aiEnginePreference }
                        .forEach { pref ->
                            FilterChip(
                                selected = state.preferences.aiEnginePreference == pref,
                                onClick = { onUpdatePreferences { it.copy(aiEnginePreference = pref) } },
                                label = { Text(pref.label) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            )
                        }
                }

                Text("Speech Recognition Engine", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SttEnginePreference.entries.forEach { pref ->
                        FilterChip(
                            selected = state.preferences.sttEnginePreference == pref,
                            onClick = { onUpdatePreferences { it.copy(sttEnginePreference = pref) } },
                            label = { Text(plainSpeechTerms(pref.label)) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        )
                    }
                }
                Text(
                    "In use now: ${plainSpeechTerms(state.activeSttEngine)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    ToggleRow(
                        label = "Dynamic Color (Android 12+)",
                        checked = state.preferences.useDynamicColor,
                        onCheckedChange = { checked -> onUpdatePreferences { it.copy(useDynamicColor = checked) } },
                    )
                }
                ToggleRow(
                    label = "Optional Hearts Mode",
                    checked = state.preferences.heartsEnabled,
                    onCheckedChange = { checked -> onUpdatePreferences { it.copy(heartsEnabled = checked) } },
                )
                ToggleRow(
                    label = "Haptic Feedback",
                    checked = state.preferences.hapticsEnabled,
                    onCheckedChange = { checked -> onUpdatePreferences { it.copy(hapticsEnabled = checked) } },
                )
                ToggleRow(
                    label = "Sound Effects",
                    checked = state.preferences.soundEffectsEnabled,
                    onCheckedChange = { checked -> onUpdatePreferences { it.copy(soundEffectsEnabled = checked) } },
                )
                if (state.preferences.heartsEnabled && state.progress.heartsRemaining < 5) {
                    OutlinedButton(
                        onClick = onRefillHearts,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    ) {
                        Text("Refill Hearts (${state.progress.heartsRemaining}/5)")
                    }
                }
            }
        }
    }

    item(key = "backup_actions") {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onExportBackup,
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 52.dp),
            ) {
                Icon(Icons.Rounded.Download, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Export JSON")
            }
            OutlinedButton(
                onClick = onImportBackup,
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 52.dp),
            ) {
                Icon(Icons.Rounded.Upload, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Import JSON")
            }
        }
    }

    item(key = "reset_progress") {
        TextButton(
            onClick = onRequestReset,
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp),
        ) {
            Text("Reset All Progress")
        }
    }
}

private val AiModelKind.plainLabel: String
    get() = when (this) {
        AiModelKind.LLM -> label
        AiModelKind.TTS -> "Neural voice"
        AiModelKind.STT -> "Speech recognition"
    }

/** No code loads the other slots yet, so importing a file of more than 1 GB there would do nothing. */
private val AiModelSpec.isUsedByApp: Boolean
    get() = isBuiltInSystemService ||
        id == LocalSttModelPaths.TINY_ASR_MODEL_ID ||
        id == LocalSttModelPaths.SILERO_VAD_MODEL_ID

@Composable
internal fun LocalModelCatalogCard(
    spec: AiModelSpec,
    ramFit: ModelRamFit,
    isBusy: Boolean,
    anyModelBusy: Boolean,
    onImportClick: () -> Unit,
    onVerifyClick: () -> Unit,
    onRemoveClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val statusLabel = when {
        spec.isBuiltInSystemService && spec.isDownloaded -> "System Ready"
        spec.isBuiltInSystemService -> "System NPU"
        spec.isActive -> "Active"
        spec.isDownloaded -> "Installed"
        else -> "Not installed"
    }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            1.dp,
            if (spec.isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${spec.name} (${spec.quantization})",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { heading() },
                )
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = if (spec.isDownloaded || spec.isActive) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    },
                    contentColor = if (spec.isDownloaded || spec.isActive) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                ) {
                    Text(
                        statusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    "${spec.kind.plainLabel} · ${spec.estimatedSizeMb} MB disk · ~${spec.estimatedPeakRamMb} MB peak RAM",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (!spec.isBuiltInSystemService) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = if (ramFit.fits) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.errorContainer
                        },
                        contentColor = if (ramFit.fits) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onErrorContainer
                        },
                    ) {
                        Text(
                            if (ramFit.fits) "Fits RAM" else "Tight RAM",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }

            ramFit.reason?.takeIf { !ramFit.fits && it.isNotBlank() }?.let { reason ->
                Text(
                    reason,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            if (!spec.isBuiltInSystemService && spec.acceptedExtensions.isNotEmpty()) {
                Text(
                    "Formats: ${spec.acceptedExtensions.joinToString(", ") { ".$it" }}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (!spec.isBuiltInSystemService && spec.isDownloaded) {
                val shaText = spec.installedSha256?.let { " · SHA-256: ${it.take(12)}…" }.orEmpty()
                Text(
                    "On disk: ${formatByteSize(spec.installedSizeBytes)}$shaText",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Text(
                if (spec.isUsedByApp) spec.notes.replace("STT", "speech recognition").replace("TTS", "voice") else "The app cannot use this file yet. Remove it to free storage.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (isBusy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            if (!spec.isBuiltInSystemService) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (!spec.isDownloaded) {
                        Button(
                            onClick = onImportClick,
                            enabled = !anyModelBusy,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) {
                            Icon(Icons.Rounded.Upload, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Import File")
                        }
                    }
                    if (spec.isDownloaded && spec.isUsedByApp) {
                        OutlinedButton(
                            onClick = onVerifyClick,
                            enabled = !anyModelBusy,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) {
                            Icon(Icons.Rounded.VerifiedUser, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Verify SHA-256")
                        }
                        OutlinedButton(
                            onClick = onImportClick,
                            enabled = !anyModelBusy,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) {
                            Icon(Icons.Rounded.Upload, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Replace")
                        }
                    }
                    if (spec.isDownloaded) {
                        TextButton(
                            onClick = onRemoveClick,
                            enabled = !anyModelBusy,
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Remove")
                        }
                    }
                }
            }
        }
    }
}

private val SHA256_INPUT_REGEX = Regex("^[0-9a-fA-F]{64}$")

private fun formatByteSize(bytes: Long): String = when {
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0)
    bytes < 1024L * 1024L * 1024L -> String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0))
    else -> String.format(Locale.ROOT, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
}

@Composable
internal fun StudyActivityAnalyticsCard(
    analytics: StudyAnalyticsSummary,
    modifier: Modifier = Modifier,
) {
    val maxScale = maxOf(analytics.dailyGoalXp, analytics.bestDayXp14, 1)
    val goalFraction = (analytics.dailyGoalXp.toFloat() / maxScale.toFloat()).coerceIn(0f, 1f)
    val goalLineColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "14-Day Study Activity",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { heading() },
                )
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = if (analytics.goalMetDays14 > 0) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    },
                    contentColor = if (analytics.goalMetDays14 > 0) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                ) {
                    Text(
                        "${analytics.goalMetDays14}/${analytics.days.size} goals",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            Text(
                "Today: ${analytics.todayXp} / ${analytics.dailyGoalXp} XP · Last 7d: ${analytics.totalXp7Days} XP",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(88.dp),
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokePx = 1.dp.toPx()
                    val goalY = (size.height * (1f - goalFraction))
                        .coerceIn(strokePx / 2f, size.height - strokePx / 2f)
                    drawLine(
                        color = goalLineColor,
                        start = Offset(0f, goalY),
                        end = Offset(size.width, goalY),
                        strokeWidth = strokePx,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    analytics.days.forEach { day ->
                        val heightDp = when {
                            day.xpEarned > 0 -> (88f * (day.xpEarned.toFloat() / maxScale.toFloat())).coerceAtLeast(8f).dp
                            day.isFrozen -> 12.dp
                            else -> 4.dp
                        }
                        val barColor = when {
                            day.goalMet -> MaterialTheme.colorScheme.primary
                            day.xpEarned > 0 -> MaterialTheme.colorScheme.secondary
                            day.isFrozen -> MaterialTheme.colorScheme.tertiary
                            else -> MaterialTheme.colorScheme.surfaceContainerHighest
                        }
                        val statusSuffix = when {
                            day.goalMet -> ", goal met"
                            day.isFrozen -> ", streak freeze"
                            else -> ""
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .semantics {
                                    contentDescription = "${day.fullDateLabel}: ${day.xpEarned} of ${day.goalXp} XP$statusSuffix"
                                },
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(heightDp)
                                    .clip(MaterialTheme.shapes.extraSmall)
                                    .background(barColor),
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                analytics.days.forEach { day ->
                    Text(
                        text = day.shortDayLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (day.isToday) FontWeight.Bold else FontWeight.Normal,
                        color = if (day.isToday) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        softWrap = false,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clearAndSetSemantics {},
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                AnalyticsLegendDot("Goal met", MaterialTheme.colorScheme.primary)
                AnalyticsLegendDot("Partial", MaterialTheme.colorScheme.secondary)
                AnalyticsLegendDot("Freeze", MaterialTheme.colorScheme.tertiary)
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text("14d XP: ${analytics.totalXp14Days}", style = MaterialTheme.typography.labelSmall)
                Text("Active: ${analytics.activeDays14}/${analytics.days.size}d", style = MaterialTheme.typography.labelSmall)
                Text("Lessons: ${analytics.lessons14Days}", style = MaterialTheme.typography.labelSmall)
                Text("Reviews: ${analytics.reviews14Days}", style = MaterialTheme.typography.labelSmall)
                Text("Speaking: ${analytics.speaking14Days}", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun AnalyticsLegendDot(label: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color),
        )
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(vertical = 14.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(value, style = MaterialTheme.typography.titleLarge)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}
