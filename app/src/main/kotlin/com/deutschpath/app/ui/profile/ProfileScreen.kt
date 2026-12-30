package com.deutschpath.app.ui.profile

import android.content.ContentResolver
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.deutschpath.core.data.packs.DatabaseSeeder
import com.deutschpath.core.domain.progress.StreakCalculator
import com.deutschpath.core.domain.repository.ContentPackRepository
import com.deutschpath.core.domain.repository.CurriculumRepository
import com.deutschpath.core.domain.repository.LocalAiTutorEngine
import com.deutschpath.core.domain.repository.ProgressBackupRepository
import com.deutschpath.core.domain.repository.ProgressRepository
import com.deutschpath.core.domain.repository.SrsRepository
import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.domain.repository.VoiceCallRepository
import com.deutschpath.core.domain.usecase.ComputeCefrEstimateUseCase
import com.deutschpath.core.domain.usecase.ExportBackupUseCase
import com.deutschpath.core.domain.usecase.ImportBackupUseCase
import com.deutschpath.core.model.Achievement
import com.deutschpath.core.model.AiEnginePreference
import com.deutschpath.core.model.AiModelSpec
import com.deutschpath.core.model.CefrEstimate
import com.deutschpath.core.model.ContentPack
import com.deutschpath.core.model.DeviceAiCapabilities
import com.deutschpath.core.model.LearnerMemoryFact
import com.deutschpath.core.model.PackInstallState
import com.deutschpath.core.model.SttEnginePreference
import com.deutschpath.core.model.ThemeMode
import com.deutschpath.core.model.TtsSpeed
import com.deutschpath.core.model.UserPreferences
import com.deutschpath.core.model.UserProgress
import com.deutschpath.core.ui.components.CefrReadinessCard
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ProfileUiState(
    val progress: UserProgress = UserProgress(),
    val cefrEstimate: CefrEstimate? = null,
    val achievements: List<Achievement> = emptyList(),
    val packs: List<ContentPack> = emptyList(),
    val preferences: UserPreferences = UserPreferences(),
    val aiCapabilities: DeviceAiCapabilities? = null,
    val modelCatalog: List<AiModelSpec> = emptyList(),
    val memoryFacts: List<LearnerMemoryFact> = emptyList(),
    val statusMessage: String? = null,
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
    private val computeCefrEstimate: ComputeCefrEstimateUseCase,
    private val exportBackup: ExportBackupUseCase,
    private val importBackup: ImportBackupUseCase,
) : ViewModel() {

    private val statusFlow = MutableStateFlow<String?>(null)

    val uiState: StateFlow<ProfileUiState> = combine(
        combine(
            curriculumRepository.observeRoadmap(),
            progressRepository.observeUserProgress(),
            progressRepository.observeAchievements(),
            srsRepository.observeAllCards(),
        ) { roadmap, progress, ach, cards ->
            Quad(roadmap, progress, ach, computeCefrEstimate(roadmap, cards, progress.totalVocabCount))
        },
        combine(
            packRepository.observePacks(),
            preferencesRepository.observePreferences(),
            aiTutorEngine.capabilities,
            aiTutorEngine.modelCatalog,
            combine(statusFlow, voiceCallRepository.observeMemoryFacts()) { msg, facts -> msg to facts },
        ) { packs, prefs, caps, catalog, msgAndFacts ->
            ProfileMeta(packs, prefs, caps, catalog, msgAndFacts.second, msgAndFacts.first)
        },
    ) { core, meta ->
        ProfileUiState(
            progress = core.second,
            cefrEstimate = core.fourth,
            achievements = core.third,
            packs = meta.packs,
            preferences = meta.prefs,
            aiCapabilities = meta.caps,
            modelCatalog = meta.catalog,
            memoryFacts = meta.memoryFacts,
            statusMessage = meta.status,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProfileUiState())

    fun updatePreferences(transform: (UserPreferences) -> UserPreferences) {
        viewModelScope.launch { preferencesRepository.update(transform) }
    }

    fun installPack(packId: String) {
        viewModelScope.launch {
            packRepository.installPack(packId)
            statusFlow.value = "Queued offline pack installation via WorkManager."
        }
    }

    fun removePack(packId: String) {
        viewModelScope.launch {
            packRepository.removePack(packId)
            statusFlow.value = "Removed expansion pack from local database."
        }
    }

    fun unloadModel() {
        viewModelScope.launch {
            aiTutorEngine.unloadActiveModel("Manual RAM release")
            statusFlow.value = "Released active on-device model RAM."
        }
    }

    fun exportToUri(uri: Uri, contentResolver: ContentResolver) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val json = exportBackup()
                    val stream = contentResolver.openOutputStream(uri)
                        ?: throw IllegalStateException("Could not open destination file.")
                    stream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                }
                statusFlow.value = "Exported DeutschPath backup successfully."
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                statusFlow.value = "Export failed: ${e.message}"
            }
        }
    }

    fun importFromUri(uri: Uri, contentResolver: ContentResolver) {
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val raw = readBoundedUtf8(uri, contentResolver, ProgressBackupRepository.MAX_BACKUP_BYTES)
                    importBackup(raw)
                }
                result
                    .onSuccess {
                        statusFlow.value = "Restored backup (${it.completedLessonIds.size} lessons, ${it.srsCards.size} SRS cards)."
                    }
                    .onFailure { statusFlow.value = "Import failed: ${it.message}" }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                statusFlow.value = "Import failed: ${e.message}"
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
        viewModelScope.launch {
            progressRepository.refillHearts()
            statusFlow.value = "Refilled hearts back to 5."
        }
    }

    fun deleteMemoryFact(factId: String) {
        viewModelScope.launch {
            voiceCallRepository.deleteMemoryFact(factId)
            statusFlow.value = "Removed remembered fact from local device memory."
        }
    }

    fun clearMemoryFacts() {
        viewModelScope.launch {
            voiceCallRepository.clearMemoryFacts()
            statusFlow.value = "Cleared all remembered facts for Klara & Bruno."
        }
    }

    fun resetAllProgress() {
        viewModelScope.launch {
            progressRepository.resetAllProgress()
            statusFlow.value = "All learning progress and SRS cards have been cleared."
        }
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
    private data class ProfileMeta(
        val packs: List<ContentPack>,
        val prefs: UserPreferences,
        val caps: DeviceAiCapabilities,
        val catalog: List<AiModelSpec>,
        val memoryFacts: List<LearnerMemoryFact>,
        val status: String?,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileRoute(
    viewModel: ProfileViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showResetDialog by remember { mutableStateOf(false) }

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
            viewModel.importFromUri(uri, context.contentResolver)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Text("Profile & Offline Lab", style = MaterialTheme.typography.headlineMedium)
        }

        state.statusMessage?.let { msg ->
            item {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(msg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
                }
            }
        }

        state.cefrEstimate?.let { est ->
            item { CefrReadinessCard(estimate = est) }
        }

        item {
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
                        state.preferences.streakFreezeAvailable -> "Ready"
                        else -> "${state.progress.streakFreezeRechargeDays}/${StreakCalculator.FREEZE_RECHARGE_ACTIVE_DAYS}d"
                    }
                    StatTile("Freeze", freezeValue, Modifier.weight(1f))
                }
            }
        }

        item {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("What Klara & Bruno Remember", style = MaterialTheme.typography.titleMedium)
                        if (state.memoryFacts.isNotEmpty()) {
                            TextButton(
                                onClick = viewModel::clearMemoryFacts,
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            ) {
                                Text("Clear All")
                            }
                        }
                    }
                    Text(
                        "Stored 100% locally in Room to personalize calls. Delete any item anytime.",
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
                                    "${fact.factKey.replace('_', ' ').replaceFirstChar { it.uppercaseChar() }}: ${fact.factValue}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = { viewModel.deleteMemoryFact(fact.id) },
                                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                                ) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete memory ${fact.factKey}")
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            val installedCount = state.packs.count { it.installState == PackInstallState.INSTALLED }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Offline Content Packs", style = MaterialTheme.typography.titleLarge)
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
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(pack.title, style = MaterialTheme.typography.titleSmall)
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
                                    onClick = { viewModel.removePack(pack.id) },
                                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                                ) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove ${pack.title}")
                                }
                            }
                            PackInstallState.DOWNLOADING -> Text("${pack.progressPercent}%", style = MaterialTheme.typography.labelLarge)
                            else -> Button(
                                onClick = { viewModel.installPack(pack.id) },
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
                    }
                }
            }
        }

        state.aiCapabilities?.let { caps ->
            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("6 GB RAM & On-Device AI Governor", style = MaterialTheme.typography.titleMedium)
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
                            onClick = viewModel::unloadModel,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text("Unload Active Model RAM")
                        }
                    }
                }
            }
        }

        item {
            Text("On-Device Model Catalog", style = MaterialTheme.typography.titleMedium)
        }
        items(state.modelCatalog, key = { it.id }) { spec ->
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("${spec.name} (${spec.quantization})", style = MaterialTheme.typography.titleSmall)
                    Text("${spec.kind.label} · ${spec.estimatedSizeMb} MB disk · ~${spec.estimatedPeakRamMb} MB peak RAM", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    Text(spec.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        item {
            val unlockedCount = state.achievements.count { it.isUnlocked }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Achievements", style = MaterialTheme.typography.titleLarge)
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
                                if (ach.isUnlocked) {
                                    Icon(
                                        Icons.Rounded.CheckCircle,
                                        contentDescription = "Unlocked",
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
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

        item {
            Text("Settings", style = MaterialTheme.typography.titleLarge)
        }
        item {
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
                                onClick = { viewModel.updatePreferences { it.copy(themeMode = mode) } },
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
                                onClick = { viewModel.updatePreferences { it.copy(dailyXpGoal = goal) } },
                                label = { Text("$goal XP") },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            )
                        }
                    }

                    Text("Default Audio Speed", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TtsSpeed.entries.forEach { speed ->
                            FilterChip(
                                selected = state.preferences.defaultTtsSpeed == speed,
                                onClick = { viewModel.updatePreferences { it.copy(defaultTtsSpeed = speed) } },
                                label = { Text(speed.label) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            )
                        }
                    }

                    Text("AI Tutor Engine", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AiEnginePreference.entries.forEach { pref ->
                            FilterChip(
                                selected = state.preferences.aiEnginePreference == pref,
                                onClick = { viewModel.updatePreferences { it.copy(aiEnginePreference = pref) } },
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
                                onClick = { viewModel.updatePreferences { it.copy(sttEnginePreference = pref) } },
                                label = { Text(pref.label) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            )
                        }
                    }

                    ToggleRow(
                        label = "Dynamic Color (Android 12+)",
                        checked = state.preferences.useDynamicColor,
                        onCheckedChange = { checked -> viewModel.updatePreferences { it.copy(useDynamicColor = checked) } },
                    )
                    ToggleRow(
                        label = "Optional Hearts Mode",
                        checked = state.preferences.heartsEnabled,
                        onCheckedChange = { checked -> viewModel.updatePreferences { it.copy(heartsEnabled = checked) } },
                    )
                    ToggleRow(
                        label = "Haptic Feedback",
                        checked = state.preferences.hapticsEnabled,
                        onCheckedChange = { checked -> viewModel.updatePreferences { it.copy(hapticsEnabled = checked) } },
                    )
                    if (state.preferences.heartsEnabled && state.progress.heartsRemaining < 5) {
                        OutlinedButton(
                            onClick = viewModel::refillHearts,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text("Refill Hearts (${state.progress.heartsRemaining}/5)")
                        }
                    }
                }
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { exportLauncher.launch("deutschpath-backup.json") },
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 52.dp),
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Export JSON")
                }
                OutlinedButton(
                    onClick = {
                        importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
                    },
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

        item {
            TextButton(
                onClick = { showResetDialog = true },
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp),
            ) {
                Text("Reset All Progress")
            }
        }
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text("Reset all progress?") },
            text = { Text("This clears all completed lessons, stories, XP streaks, achievements, and SRS review cards on this device. Export a JSON backup first if you want to save them.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetDialog = false
                        viewModel.resetAllProgress()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Text("Reset")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text("Cancel")
                }
            },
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
