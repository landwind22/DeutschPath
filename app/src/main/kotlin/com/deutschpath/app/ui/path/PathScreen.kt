package com.deutschpath.app.ui.path

import android.util.Log
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BusinessCenter
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.LocalHospital
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.ShoppingBasket
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Train
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.WavingHand
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.deutschpath.core.domain.progress.StreakCalculator
import com.deutschpath.core.domain.repository.CurriculumRepository
import com.deutschpath.core.domain.repository.ProgressRepository
import com.deutschpath.core.domain.repository.RoadmapData
import com.deutschpath.core.domain.repository.SrsRepository
import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.domain.usecase.ComputeCefrEstimateUseCase
import com.deutschpath.core.domain.usecase.ComputeDailyQuestsUseCase
import com.deutschpath.core.model.CallPersona
import com.deutschpath.core.model.CefrEstimate
import com.deutschpath.core.model.DailyActivity
import com.deutschpath.core.model.DailyQuest
import com.deutschpath.core.model.LearningUnit
import com.deutschpath.core.model.Lesson
import com.deutschpath.core.model.LessonType
import com.deutschpath.core.model.PackInstallState
import com.deutschpath.core.model.Section
import com.deutschpath.core.model.SrsCard
import com.deutschpath.core.model.UserPreferences
import com.deutschpath.core.model.UserProgress
import com.deutschpath.core.ui.components.ExpressiveLoadingSpinner
import com.deutschpath.core.ui.components.ExpressiveProgressBar
import com.deutschpath.core.ui.theme.LocalDeutschPathColors
import com.deutschpath.core.ui.theme.SectionPalette
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PathUiState(
    val isLoading: Boolean = true,
    val sections: List<Section> = emptyList(),
    val units: List<LearningUnit> = emptyList(),
    val progress: UserProgress = UserProgress(),
    val todayXp: Int = 0,
    val preferences: UserPreferences = UserPreferences(),
    val cefrEstimate: CefrEstimate? = null,
    val dailyQuests: List<DailyQuest> = emptyList(),
    val availableOptionalPackCount: Int = 0,
    val availableOptionalPackTitles: List<String> = emptyList(),
    val completedRadioIds: Set<String> = emptySet(),
    val completedVideoIds: Set<String> = emptySet(),
    val completedStoryIds: Set<String> = emptySet(),
    val seedError: String? = null,
)

@HiltViewModel
class PathViewModel @Inject constructor(
    private val curriculumRepository: CurriculumRepository,
    private val progressRepository: ProgressRepository,
    srsRepository: SrsRepository,
    preferencesRepository: UserPreferencesRepository,
    computeCefrEstimate: ComputeCefrEstimateUseCase,
    computeDailyQuests: ComputeDailyQuestsUseCase,
) : ViewModel() {

    private val seedErrorFlow = MutableStateFlow<String?>(null)

    init {
        retrySeed()
    }

    fun retrySeed() {
        viewModelScope.launch {
            seedErrorFlow.value = null
            try {
                curriculumRepository.ensureSeeded()
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.e("DeutschPath", "Curriculum seeding failed", e)
                seedErrorFlow.value = e.message ?: "Could not load offline curriculum."
            }
        }
    }

    fun claimQuest(quest: DailyQuest) {
        if (!quest.isCompleted || quest.isClaimed) return
        viewModelScope.launch {
            progressRepository.claimDailyQuest(
                questId = quest.id,
                rewardXp = quest.rewardXp,
                epochDay = quest.epochDay,
            )
        }
    }

    val uiState: StateFlow<PathUiState> = combine(
        combine(
            curriculumRepository.observeRoadmap(),
            progressRepository.observeUserProgress(),
            progressRepository.observeDailyActivities(),
            preferencesRepository.observePreferences(),
            srsRepository.observeAllCards(),
        ) { roadmap, progress, daily, prefs, cards ->
            PathCoreData(roadmap, progress, daily, prefs, cards)
        },
        combine(
            progressRepository.observeAllClaimedQuestIds(),
            progressRepository.observeCompletedStoryIds(),
            progressRepository.observeCompletedRadioIds(),
            progressRepository.observeCompletedVideoIds(),
            seedErrorFlow,
        ) { claimedQuests, stories, radio, videos, error ->
            PathExtrasData(claimedQuests, stories, radio, videos, error)
        },
    ) { core, extras ->
        val todayEpochDay = LocalDate.now().toEpochDay()
        val todayActivity = core.daily.firstOrNull { it.epochDay == todayEpochDay }
        val todayXp = todayActivity?.xpEarned ?: 0
        val estimate = computeCefrEstimate(core.roadmap, core.cards, core.progress.totalVocabCount)
        val availablePacks = core.roadmap.packs.filter {
            !it.isBundledCore && it.installState != PackInstallState.INSTALLED
        }
        val quests = computeDailyQuests(
            epochDay = todayEpochDay,
            dailyActivity = todayActivity,
            dailyXpGoal = core.prefs.dailyXpGoal,
            claimedQuestIds = extras.claimedQuestIds,
        )
        PathUiState(
            isLoading = false,
            sections = core.roadmap.sections,
            units = core.roadmap.units,
            progress = core.progress,
            todayXp = todayXp,
            preferences = core.prefs,
            cefrEstimate = estimate,
            dailyQuests = quests,
            availableOptionalPackCount = availablePacks.size,
            availableOptionalPackTitles = availablePacks.map { it.title },
            completedRadioIds = extras.completedRadioIds,
            completedVideoIds = extras.completedVideoIds,
            completedStoryIds = extras.completedStoryIds,
            seedError = extras.seedError,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PathUiState(),
    )

    private data class PathCoreData(
        val roadmap: RoadmapData,
        val progress: UserProgress,
        val daily: List<DailyActivity>,
        val prefs: UserPreferences,
        val cards: List<SrsCard>,
    )

    private data class PathExtrasData(
        val claimedQuestIds: Set<String>,
        val completedStoryIds: Set<String>,
        val completedRadioIds: Set<String>,
        val completedVideoIds: Set<String>,
        val seedError: String?,
    )
}

@Composable
fun PathRoute(
    onStartLesson: (unitId: String, lessonId: String) -> Unit,
    onOpenGuidebook: (unitId: String) -> Unit,
    onOpenStory: (storyId: String) -> Unit,
    onOpenProfile: () -> Unit,
    onOpenRoleplay: ((scenarioId: String) -> Unit)? = null,
    onOpenRadio: ((episodeId: String) -> Unit)? = null,
    onOpenVideo: ((videoId: String) -> Unit)? = null,
    onOpenAlphabetLab: (() -> Unit)? = null,
    onOpenMasteryLab: (() -> Unit)? = null,
    onStartCall: ((personaName: String, topicId: String?) -> Unit)? = null,
    viewModel: PathViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    PathScreen(
        state = state,
        onStartLesson = onStartLesson,
        onOpenGuidebook = onOpenGuidebook,
        onOpenStory = onOpenStory,
        onOpenProfile = onOpenProfile,
        onOpenRoleplay = onOpenRoleplay,
        onOpenRadio = onOpenRadio,
        onOpenVideo = onOpenVideo,
        onOpenAlphabetLab = onOpenAlphabetLab,
        onOpenMasteryLab = onOpenMasteryLab,
        onStartCall = onStartCall,
        onClaimQuest = viewModel::claimQuest,
        onRetrySeed = viewModel::retrySeed,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PathScreen(
    state: PathUiState,
    onStartLesson: (unitId: String, lessonId: String) -> Unit,
    onOpenGuidebook: (unitId: String) -> Unit,
    onOpenStory: (storyId: String) -> Unit,
    onOpenProfile: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenRoleplay: ((scenarioId: String) -> Unit)? = null,
    onOpenRadio: ((episodeId: String) -> Unit)? = null,
    onOpenVideo: ((videoId: String) -> Unit)? = null,
    onOpenAlphabetLab: (() -> Unit)? = null,
    onOpenMasteryLab: (() -> Unit)? = null,
    onStartCall: ((personaName: String, topicId: String?) -> Unit)? = null,
    onClaimQuest: (DailyQuest) -> Unit = {},
    onRetrySeed: () -> Unit = {},
) {
    var selectedUnitId by rememberSaveable { mutableStateOf<String?>(null) }
    var showSectionSheet by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val selectedUnit = state.units.firstOrNull { it.id == selectedUnitId }
        ?: state.units.firstOrNull { u -> u.isUnlocked && u.lessons.any { !it.isCompleted } }
        ?: state.units.firstOrNull()

    val hasLabsEntry = onOpenAlphabetLab != null || onOpenMasteryLab != null || onStartCall != null
    val sectionScrollIndices = remember(state.sections, state.units, state.progress.totalXp, state.dailyQuests, hasLabsEntry) {
        val unitsBySection = state.units.groupBy { it.sectionId }
        val firstUnit = state.units.firstOrNull()
        val hasFirstRun = state.progress.totalXp == 0 && firstUnit?.lessons?.isNotEmpty() == true
        var cursor = 1
        if (hasFirstRun) cursor += 1
        if (state.dailyQuests.isNotEmpty()) cursor += 1
        if (hasLabsEntry) cursor += 1
        buildMap {
            state.sections.forEach { section ->
                put(section.id, cursor)
                cursor += 1 + unitsBySection[section.id].orEmpty().size
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        val isWide = maxWidth >= 700.dp

        if (state.isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    ExpressiveLoadingSpinner()
                    Spacer(Modifier.height(12.dp))
                    Text("Preparing your German path...", style = MaterialTheme.typography.bodyMedium)
                }
            }
            return@BoxWithConstraints
        }

        if (state.units.isEmpty() && state.seedError != null) {
            Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text("Could not load offline curriculum", style = MaterialTheme.typography.titleMedium)
                        Text(state.seedError, style = MaterialTheme.typography.bodySmall)
                        Button(
                            onClick = onRetrySeed,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text("Retry")
                        }
                    }
                }
            }
            return@BoxWithConstraints
        }

        if (isWide) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                RoadmapColumn(
                    state = state,
                    listState = listState,
                    selectedUnitId = selectedUnit?.id,
                    onSelectUnit = { selectedUnitId = it.id },
                    onStartLesson = onStartLesson,
                    onOpenGuidebook = onOpenGuidebook,
                    onOpenStory = onOpenStory,
                    onOpenRoleplay = onOpenRoleplay,
                    onOpenRadio = onOpenRadio,
                    onOpenVideo = onOpenVideo,
                    onOpenAlphabetLab = onOpenAlphabetLab,
                    onOpenMasteryLab = onOpenMasteryLab,
                    onStartCall = onStartCall,
                    onOpenProfile = onOpenProfile,
                    onOpenSections = { showSectionSheet = true },
                    onClaimQuest = onClaimQuest,
                    showInlineLessons = false,
                    modifier = Modifier
                        .weight(1.1f)
                        .fillMaxHeight(),
                )
                selectedUnit?.let { unit ->
                    UnitDetailPane(
                        unit = unit,
                        palette = LocalDeutschPathColors.current.paletteFor(unit.sectionId),
                        onStartLesson = onStartLesson,
                        onOpenGuidebook = onOpenGuidebook,
                        onOpenStory = onOpenStory,
                        onOpenRoleplay = onOpenRoleplay,
                        onOpenRadio = onOpenRadio,
                        onOpenVideo = onOpenVideo,
                        modifier = Modifier
                            .weight(0.9f)
                            .fillMaxHeight()
                            .padding(vertical = 16.dp),
                    )
                }
            }
        } else {
            RoadmapColumn(
                state = state,
                listState = listState,
                selectedUnitId = selectedUnit?.id,
                onSelectUnit = { unit ->
                    selectedUnitId = if (selectedUnitId == unit.id) null else unit.id
                },
                onStartLesson = onStartLesson,
                onOpenGuidebook = onOpenGuidebook,
                onOpenStory = onOpenStory,
                onOpenRoleplay = onOpenRoleplay,
                onOpenRadio = onOpenRadio,
                onOpenVideo = onOpenVideo,
                onOpenAlphabetLab = onOpenAlphabetLab,
                onOpenMasteryLab = onOpenMasteryLab,
                onStartCall = onStartCall,
                onOpenProfile = onOpenProfile,
                onOpenSections = { showSectionSheet = true },
                onClaimQuest = onClaimQuest,
                showInlineLessons = true,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
            )
        }
    }

    if (showSectionSheet) {
        val sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
        ModalBottomSheet(
            onDismissRequest = { showSectionSheet = false },
            sheetState = sheetState,
        ) {
            SectionSwitcherSheetContent(
                sections = state.sections,
                units = state.units,
                availableOptionalPackCount = state.availableOptionalPackCount,
                onSelectSection = { sectionId ->
                    val idx = sectionScrollIndices[sectionId] ?: 0
                    scope.launch {
                        sheetState.hide()
                        showSectionSheet = false
                        listState.animateScrollToItem(idx)
                    }
                },
                onOpenPacks = {
                    scope.launch {
                        sheetState.hide()
                        showSectionSheet = false
                        onOpenProfile()
                    }
                },
            )
        }
    }
}

@Composable
private fun RoadmapColumn(
    state: PathUiState,
    listState: LazyListState,
    selectedUnitId: String?,
    onSelectUnit: (LearningUnit) -> Unit,
    onStartLesson: (unitId: String, lessonId: String) -> Unit,
    onOpenGuidebook: (unitId: String) -> Unit,
    onOpenStory: (storyId: String) -> Unit,
    onOpenRoleplay: ((scenarioId: String) -> Unit)?,
    onOpenRadio: ((episodeId: String) -> Unit)?,
    onOpenVideo: ((videoId: String) -> Unit)?,
    onOpenAlphabetLab: (() -> Unit)?,
    onOpenMasteryLab: (() -> Unit)?,
    onStartCall: ((personaName: String, topicId: String?) -> Unit)?,
    onOpenProfile: () -> Unit,
    onOpenSections: () -> Unit,
    onClaimQuest: (DailyQuest) -> Unit,
    showInlineLessons: Boolean,
    modifier: Modifier = Modifier,
) {
    val unitsBySection = state.units.groupBy { it.sectionId }
    val semantic = LocalDeutschPathColors.current

    LazyColumn(
        state = listState,
        modifier = modifier,
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "hud") {
            RoadmapHud(
                state = state,
                onOpenProfile = onOpenProfile,
                onOpenSections = onOpenSections,
            )
        }

        val firstUnit = state.units.firstOrNull()
        val firstLesson = firstUnit?.lessons?.firstOrNull()
        if (state.progress.totalXp == 0 && firstUnit != null && firstLesson != null) {
            item(key = "first_run_cta") {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Willkommen bei DeutschPath",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "Start with greetings, polite Sie vs. du, and German sounds in under 4 minutes — 100% offline.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Button(
                            onClick = { onStartLesson(firstUnit.id, firstLesson.id) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Start Lesson 1: ${firstLesson.title}")
                        }
                    }
                }
            }
        }

        if (state.dailyQuests.isNotEmpty()) {
            item(key = "daily_quests") {
                DailyQuestsCard(
                    quests = state.dailyQuests,
                    onClaim = onClaimQuest,
                )
            }
        }

        if (onOpenAlphabetLab != null || onOpenMasteryLab != null || onStartCall != null) {
            item(key = "foundations_mastery_strip") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (onStartCall != null) {
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "Live Video & Coach Calls",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f),
                                    )
                                    val freezeLabel = when {
                                        state.progress.streakFreezeProtected -> "Freeze Shielding"
                                        state.progress.streakFreezeAvailable -> "Freeze Ready"
                                        else -> "Freeze ${state.progress.streakFreezeRechargeDays}/${StreakCalculator.FREEZE_RECHARGE_ACTIVE_DAYS}d"
                                    }
                                    Text(
                                        text = "${state.progress.callStreakDays}d call streak · $freezeLabel",
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                                Text(
                                    text = "Klara starts audio-only (blur to peek). Bruno coaches with German text + hints.",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Button(
                                        onClick = { onStartCall(CallPersona.KLARA.name, null) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = 48.dp),
                                    ) {
                                        Icon(Icons.Rounded.Videocam, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Call Klara")
                                    }
                                    FilledTonalButton(
                                        onClick = { onStartCall(CallPersona.BRUNO.name, null) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = 48.dp),
                                    ) {
                                        Icon(Icons.Rounded.Headphones, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Call Bruno")
                                    }
                                }
                            }
                        }
                    }
                    if (onOpenAlphabetLab != null) {
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "A1.1 Das Alphabet · Phonics Lab",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = "30 letters, 6 phonics rules, 18-syllable test & 21 words",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                FilledTonalButton(
                                    onClick = onOpenAlphabetLab,
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                                ) {
                                    Text("Open Lab")
                                }
                            }
                        }
                    }
                    if (onOpenMasteryLab != null) {
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "Mastery Lab · B2–C1 & 90-Day Sprint",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = "24 traps, 24 idioms, 8 cheat sheets & 30 speaking prompts",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                FilledTonalButton(
                                    onClick = onOpenMasteryLab,
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                                ) {
                                    Text("Open Mastery")
                                }
                            }
                        }
                    }
                }
            }
        }

        state.sections.forEach { section ->
            val sectionUnits = unitsBySection[section.id].orEmpty()
            val palette = semantic.paletteFor(section.id)
            item(key = "section_${section.id}") {
                SectionBanner(
                    section = section,
                    units = sectionUnits,
                    palette = palette,
                    onSwitchSection = onOpenSections,
                )
            }
            itemsIndexed(
                items = sectionUnits,
                key = { _, unit -> unit.id },
            ) { _, unit ->
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    UnitPathNodeCard(
                        unit = unit,
                        palette = palette,
                        isSelected = unit.id == selectedUnitId,
                        onSelect = { onSelectUnit(unit) },
                        onOpenGuidebook = { onOpenGuidebook(unit.id) },
                        onOpenStory = { unit.storyId?.let(onOpenStory) },
                        onStartNextLesson = {
                            val nextLesson = unit.lessons.firstOrNull { !it.isCompleted }
                                ?: unit.lessons.firstOrNull()
                            if (nextLesson != null) {
                                onStartLesson(unit.id, nextLesson.id)
                            }
                        },
                        expandedLessons = showInlineLessons && unit.id == selectedUnitId,
                        onStartLesson = onStartLesson,
                    )
                    UnitSteppingStoneTrail(
                        unit = unit,
                        palette = palette,
                        storyDone = unit.storyId in state.completedStoryIds,
                        radioDone = unit.radioId in state.completedRadioIds,
                        videoDone = unit.videoId in state.completedVideoIds,
                        onStartLesson = { lessonId -> onStartLesson(unit.id, lessonId) },
                        onOpenStory = onOpenStory,
                        onOpenRoleplay = onOpenRoleplay,
                        onOpenRadio = onOpenRadio,
                        onOpenVideo = onOpenVideo,
                    )
                }
            }
        }

        if (state.availableOptionalPackCount > 0) {
            item(key = "expansion_prompt") {
                val packLabel = if (state.availableOptionalPackCount == 1) {
                    "1 more offline pack ready"
                } else {
                    "${state.availableOptionalPackCount} more offline packs ready"
                }
                val preview = state.availableOptionalPackTitles.take(3).joinToString(" · ")
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(text = packLabel, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "$preview — install offline from Profile.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        FilledTonalButton(
                            onClick = onOpenProfile,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text("Packs")
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoadmapHud(
    state: PathUiState,
    onOpenProfile: () -> Unit,
    onOpenSections: () -> Unit,
) {
    val semantic = LocalDeutschPathColors.current
    val goalFraction = (state.todayXp.toFloat() / state.preferences.dailyXpGoal.coerceAtLeast(1)).coerceIn(0f, 1f)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "DeutschPath",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    state.cefrEstimate?.let { est ->
                        Text(
                            text = "${est.subLevelCode} · ${est.completedUnits}/${est.totalUnits} units complete",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (state.sections.size > 1) {
                    FilledTonalButton(
                        onClick = onOpenSections,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Icon(Icons.Rounded.Layers, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Sections")
                    }
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                state.cefrEstimate?.let { est ->
                    MetricPill(
                        icon = Icons.Rounded.Speed,
                        value = "${est.duolingoStyleScore}",
                        contentDesc = "DeutschPath score ${est.duolingoStyleScore} out of 160",
                        tint = MaterialTheme.colorScheme.primary,
                        onClick = onOpenProfile,
                    )
                }
                MetricPill(
                    icon = Icons.Rounded.LocalFireDepartment,
                    value = "${state.progress.currentStreakDays}",
                    contentDesc = if (state.progress.streakFreezeProtected) {
                        "${state.progress.currentStreakDays} day streak, protected by streak freeze"
                    } else {
                        "${state.progress.currentStreakDays} day streak"
                    },
                    tint = semantic.streakTint,
                    onClick = onOpenProfile,
                )
                MetricPill(
                    icon = Icons.Rounded.Bolt,
                    value = "${state.progress.totalXp}",
                    contentDesc = "${state.progress.totalXp} total XP",
                    tint = MaterialTheme.colorScheme.primary,
                    onClick = onOpenProfile,
                )
                if (state.preferences.heartsEnabled) {
                    MetricPill(
                        icon = Icons.Rounded.Favorite,
                        value = "${state.progress.heartsRemaining}",
                        contentDesc = "${state.progress.heartsRemaining} hearts remaining",
                        tint = MaterialTheme.colorScheme.tertiary,
                        onClick = onOpenProfile,
                    )
                }
            }
        }

        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Daily goal",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "${state.todayXp} / ${state.preferences.dailyXpGoal} XP",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(6.dp))
                ExpressiveProgressBar(
                    progress = goalFraction,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun DailyQuestsCard(
    quests: List<DailyQuest>,
    onClaim: (DailyQuest) -> Unit,
) {
    val semantic = LocalDeutschPathColors.current
    val completedCount = quests.count { it.isCompleted }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Daily Quests",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "$completedCount / ${quests.size}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            quests.forEach { quest ->
                val fraction = (quest.current.toFloat() / quest.target.coerceAtLeast(1)).coerceIn(0f, 1f)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = quest.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = "${quest.current.coerceAtMost(quest.target)}/${quest.target}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        ExpressiveProgressBar(
                            progress = fraction,
                            color = if (quest.isCompleted) semantic.success else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    when {
                        quest.isClaimed -> Icon(
                            Icons.Rounded.CheckCircle,
                            contentDescription = "${quest.title} claimed",
                            tint = semantic.success,
                            modifier = Modifier.size(28.dp),
                        )
                        quest.isCompleted -> Button(
                            onClick = { onClaim(quest) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text("+${quest.rewardXp}")
                        }
                        else -> Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            Text(
                                text = "+${quest.rewardXp} XP",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricPill(
    icon: ImageVector,
    value: String,
    contentDesc: String,
    tint: Color,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .semantics { contentDescription = contentDesc },
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun SectionBanner(
    section: Section,
    units: List<LearningUnit>,
    palette: SectionPalette,
    onSwitchSection: () -> Unit,
) {
    val doneUnits = units.count { u -> u.lessons.isNotEmpty() && u.lessons.all { it.isCompleted } }
    Surface(
        onClick = onSwitchSection,
        shape = MaterialTheme.shapes.large,
        color = palette.container,
        contentColor = palette.onContainer,
        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.25f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = palette.accent,
                    contentColor = palette.onAccent,
                ) {
                    Text(
                        text = section.cefrLevel.code,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = section.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = section.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "$doneUnits/${units.size}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = palette.accent,
                )
                Text(
                    text = "units",
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}

private enum class StoneKind { LESSON, STORY, RADIO, VIDEO, ROLEPLAY, TROPHY }

private data class SteppingStone(
    val id: String,
    val label: String,
    val contentDesc: String,
    val kind: StoneKind,
    val icon: ImageVector,
    val isCompleted: Boolean,
    val isCurrent: Boolean,
    val isUnlocked: Boolean,
    val onClick: (() -> Unit)?,
)

@Composable
private fun UnitSteppingStoneTrail(
    unit: LearningUnit,
    palette: SectionPalette,
    storyDone: Boolean,
    radioDone: Boolean,
    videoDone: Boolean,
    onStartLesson: (lessonId: String) -> Unit,
    onOpenStory: (storyId: String) -> Unit,
    onOpenRoleplay: ((scenarioId: String) -> Unit)?,
    onOpenRadio: ((episodeId: String) -> Unit)?,
    onOpenVideo: ((videoId: String) -> Unit)?,
) {
    val firstIncompleteIdx = unit.lessons.indexOfFirst { !it.isCompleted }
    val allLessonsDone = unit.lessons.isNotEmpty() && firstIncompleteIdx == -1

    val stones = buildList {
        unit.lessons.forEachIndexed { idx, lesson ->
            val icon = when (lesson.type) {
                LessonType.VOCABULARY -> Icons.Rounded.Star
                LessonType.GRAMMAR -> Icons.AutoMirrored.Rounded.MenuBook
                LessonType.LISTENING_SPEAKING -> Icons.Rounded.Headphones
                LessonType.REVIEW -> Icons.Rounded.CheckCircle
            }
            val shortLabel = when (lesson.type) {
                LessonType.VOCABULARY -> "Vocab"
                LessonType.GRAMMAR -> "Grammar"
                LessonType.LISTENING_SPEAKING -> "Listen"
                LessonType.REVIEW -> "Review"
            }
            add(
                SteppingStone(
                    id = lesson.id,
                    label = shortLabel,
                    contentDesc = "${lesson.title}${if (lesson.isCompleted) ", completed" else ""}",
                    kind = StoneKind.LESSON,
                    icon = if (lesson.isCompleted) Icons.Rounded.CheckCircle else icon,
                    isCompleted = lesson.isCompleted,
                    isCurrent = unit.isUnlocked && idx == firstIncompleteIdx,
                    isUnlocked = unit.isUnlocked || lesson.isCompleted,
                    onClick = { onStartLesson(lesson.id) },
                ),
            )
        }
        unit.storyId?.let { sid ->
            add(
                SteppingStone(
                    id = "stone_story_$sid",
                    label = "Story",
                    contentDesc = "Unit ${unit.orderIndex} reading story${if (storyDone) ", completed" else ""}",
                    kind = StoneKind.STORY,
                    icon = if (storyDone) Icons.Rounded.CheckCircle else Icons.Rounded.AutoStories,
                    isCompleted = storyDone,
                    isCurrent = false,
                    isUnlocked = unit.isUnlocked,
                    onClick = { onOpenStory(sid) },
                ),
            )
        }
        val radioId = unit.radioId
        if (radioId != null && onOpenRadio != null) {
            add(
                SteppingStone(
                    id = "stone_radio_$radioId",
                    label = "Radio",
                    contentDesc = "Unit ${unit.orderIndex} DeutschRadio episode${if (radioDone) ", completed" else ""}",
                    kind = StoneKind.RADIO,
                    icon = if (radioDone) Icons.Rounded.CheckCircle else Icons.Rounded.Radio,
                    isCompleted = radioDone,
                    isCurrent = false,
                    isUnlocked = unit.isUnlocked,
                    onClick = { onOpenRadio(radioId) },
                ),
            )
        }
        val videoId = unit.videoId
        if (videoId != null && onOpenVideo != null) {
            add(
                SteppingStone(
                    id = "stone_video_$videoId",
                    label = "Video",
                    contentDesc = "Unit ${unit.orderIndex} video lesson${if (videoDone) ", completed" else ""}",
                    kind = StoneKind.VIDEO,
                    icon = if (videoDone) Icons.Rounded.CheckCircle else Icons.Rounded.Videocam,
                    isCompleted = videoDone,
                    isCurrent = false,
                    isUnlocked = unit.isUnlocked,
                    onClick = { onOpenVideo(videoId) },
                ),
            )
        }
        val roleplayId = unit.roleplayId
        if (roleplayId != null && onOpenRoleplay != null) {
            add(
                SteppingStone(
                    id = "stone_roleplay_$roleplayId",
                    label = "Roleplay",
                    contentDesc = "Unit ${unit.orderIndex} roleplay adventure",
                    kind = StoneKind.ROLEPLAY,
                    icon = Icons.Rounded.Forum,
                    isCompleted = false,
                    isCurrent = false,
                    isUnlocked = unit.isUnlocked,
                    onClick = { onOpenRoleplay(roleplayId) },
                ),
            )
        }
        add(
            SteppingStone(
                id = "stone_trophy_${unit.id}",
                label = if (allLessonsDone) "Mastered" else "Unit ${unit.orderIndex}",
                contentDesc = if (allLessonsDone) "Unit ${unit.orderIndex} mastered" else "Unit ${unit.orderIndex} trophy locked",
                kind = StoneKind.TROPHY,
                icon = Icons.Rounded.EmojiEvents,
                isCompleted = allLessonsDone,
                isCurrent = false,
                isUnlocked = allLessonsDone,
                onClick = null,
            ),
        )
    }

    val biasPattern = listOf(0f, -0.5f, -0.78f, 0f, 0.78f, 0.5f)
    val rowHeight = 82.dp
    val nodeSize = 56.dp
    val totalHeight = rowHeight * stones.size
    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(totalHeight),
    ) {
        val maxShiftDp = (maxWidth * 0.24f).coerceAtMost(84.dp)
        val centerXPx = with(density) { (maxWidth / 2).toPx() }
        val rowHeightPx = with(density) { rowHeight.toPx() }
        val maxShiftPx = with(density) { maxShiftDp.toPx() }
        val lineColor = if (unit.isUnlocked) palette.pathLine else MaterialTheme.colorScheme.outlineVariant

        Canvas(modifier = Modifier.fillMaxSize()) {
            val path = Path()
            stones.indices.forEach { i ->
                val x = centerXPx + biasPattern[i % biasPattern.size] * maxShiftPx
                val y = rowHeightPx * i + with(density) { (nodeSize / 2).toPx() }
                if (i == 0) {
                    path.moveTo(x, y)
                } else {
                    val prevX = centerXPx + biasPattern[(i - 1) % biasPattern.size] * maxShiftPx
                    val prevY = rowHeightPx * (i - 1) + with(density) { (nodeSize / 2).toPx() }
                    val midY = (prevY + y) / 2f
                    path.cubicTo(prevX, midY, x, midY, x, y)
                }
            }
            drawPath(
                path = path,
                color = lineColor,
                style = Stroke(width = with(density) { 4.dp.toPx() }, cap = StrokeCap.Round),
            )
        }

        Column(modifier = Modifier.fillMaxSize()) {
            stones.forEachIndexed { idx, stone ->
                val shiftDp = maxShiftDp * biasPattern[idx % biasPattern.size]
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(rowHeight),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Column(
                        modifier = Modifier
                            .offset(x = shiftDp)
                            .width(88.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        val containerColor = when {
                            stone.isCompleted -> palette.accent
                            stone.isCurrent -> palette.container
                            stone.isUnlocked -> MaterialTheme.colorScheme.surfaceContainerLow
                            else -> MaterialTheme.colorScheme.surfaceContainerHighest
                        }
                        val contentColor = when {
                            stone.isCompleted -> palette.onAccent
                            stone.isCurrent -> palette.onContainer
                            stone.isUnlocked -> palette.accent
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        val borderColor = when {
                            stone.isCurrent -> palette.accent
                            stone.isCompleted -> palette.accent
                            stone.isUnlocked -> palette.accent.copy(alpha = 0.45f)
                            else -> MaterialTheme.colorScheme.outlineVariant
                        }
                        val clickable = stone.isUnlocked && stone.onClick != null
                        Surface(
                            onClick = { stone.onClick?.invoke() },
                            enabled = clickable,
                            shape = CircleShape,
                            color = containerColor,
                            contentColor = contentColor,
                            border = BorderStroke(if (stone.isCurrent) 3.dp else 2.dp, borderColor),
                            shadowElevation = if (stone.isCurrent) 4.dp else 1.dp,
                            modifier = Modifier
                                .size(nodeSize)
                                .semantics { contentDescription = stone.contentDesc },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (!stone.isUnlocked && stone.kind == StoneKind.LESSON) {
                                        Icons.Rounded.Lock
                                    } else {
                                        stone.icon
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = stone.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (stone.isUnlocked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionSwitcherSheetContent(
    sections: List<Section>,
    units: List<LearningUnit>,
    availableOptionalPackCount: Int,
    onSelectSection: (String) -> Unit,
    onOpenPacks: () -> Unit,
) {
    val semantic = LocalDeutschPathColors.current
    val unitsBySection = units.groupBy { it.sectionId }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Jump to Section",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
        )
        sections.forEach { section ->
            val secUnits = unitsBySection[section.id].orEmpty()
            val done = secUnits.count { u -> u.lessons.isNotEmpty() && u.lessons.all { it.isCompleted } }
            val palette = semantic.paletteFor(section.id)
            Surface(
                onClick = { onSelectSection(section.id) },
                shape = MaterialTheme.shapes.medium,
                color = palette.container,
                contentColor = palette.onContainer,
                border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.3f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 56.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(section.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(section.subtitle, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(
                        text = "$done/${secUnits.size}",
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.accent,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
        if (availableOptionalPackCount > 0) {
            OutlinedButton(
                onClick = onOpenPacks,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp),
            ) {
                Text("Download $availableOptionalPackCount more offline packs")
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun UnitPathNodeCard(
    unit: LearningUnit,
    palette: SectionPalette,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onOpenGuidebook: () -> Unit,
    onOpenStory: () -> Unit,
    onStartNextLesson: () -> Unit,
    expandedLessons: Boolean,
    onStartLesson: (unitId: String, lessonId: String) -> Unit,
) {
    val semantic = LocalDeutschPathColors.current
    val completedCount = unit.lessons.count { it.isCompleted }
    val totalCount = unit.lessons.size.coerceAtLeast(1)
    val fraction = completedCount.toFloat() / totalCount.toFloat()
    val allDone = unit.lessons.isNotEmpty() && completedCount == unit.lessons.size

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect),
        shape = MaterialTheme.shapes.large,
        color = if (isSelected) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = if (isSelected) 2.dp else 1.dp,
            color = if (isSelected) palette.accent else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(56.dp)) {
                    CircularProgressIndicator(
                        progress = { if (unit.isUnlocked) fraction else 0f },
                        modifier = Modifier.size(56.dp),
                        color = if (allDone) semantic.success else palette.accent,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        strokeWidth = 5.dp,
                    )
                    Surface(
                        shape = CircleShape,
                        color = when {
                            allDone -> semantic.successContainer
                            unit.isUnlocked -> palette.container
                            else -> MaterialTheme.colorScheme.surfaceContainerHighest
                        },
                        modifier = Modifier.size(42.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = when {
                                    allDone -> Icons.Rounded.CheckCircle
                                    !unit.isUnlocked -> Icons.Rounded.Lock
                                    else -> unitIconFor(unit.iconKey)
                                },
                                contentDescription = null,
                                tint = when {
                                    allDone -> semantic.onSuccessContainer
                                    unit.isUnlocked -> palette.onContainer
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Unit ${unit.orderIndex} · ${unit.titleGerman}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = unit.title,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "$completedCount / ${unit.lessons.size} lessons complete",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.accent,
                    )
                }
            }

            if (expandedLessons) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    unit.lessons.forEach { lesson ->
                        LessonRowItem(
                            lesson = lesson,
                            accentColor = palette.accent,
                            enabled = unit.isUnlocked || lesson.isCompleted,
                            onClick = { onStartLesson(unit.id, lesson.id) },
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = onOpenGuidebook,
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Guidebook")
                        }
                        if (unit.storyId != null) {
                            OutlinedButton(
                                onClick = onOpenStory,
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp),
                            ) {
                                Icon(Icons.Rounded.AutoStories, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Story")
                            }
                        }
                    }
                }
            } else if (unit.isUnlocked) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onStartNextLesson,
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (allDone) "Review unit" else "Continue")
                    }
                    FilledTonalButton(
                        onClick = onOpenGuidebook,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.MenuBook,
                            contentDescription = "Open guidebook for ${unit.title}",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UnitDetailPane(
    unit: LearningUnit,
    palette: SectionPalette,
    onStartLesson: (unitId: String, lessonId: String) -> Unit,
    onOpenGuidebook: (unitId: String) -> Unit,
    onOpenStory: (storyId: String) -> Unit,
    onOpenRoleplay: ((scenarioId: String) -> Unit)?,
    onOpenRadio: ((episodeId: String) -> Unit)?,
    onOpenVideo: ((videoId: String) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = unit.cefrLevel.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.accent,
                    )
                    Text(
                        text = unit.titleGerman,
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = unit.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(text = "Objectives", style = MaterialTheme.typography.titleMedium)
                    unit.objectives.forEach { obj ->
                        Text(
                            text = "• $obj",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            item {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilledTonalButton(
                        onClick = { onOpenGuidebook(unit.id) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Guidebook")
                    }
                    unit.storyId?.let { storyId ->
                        OutlinedButton(
                            onClick = { onOpenStory(storyId) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) {
                            Icon(Icons.Rounded.AutoStories, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Read Story")
                        }
                    }
                    val detailRadioId = unit.radioId
                    if (detailRadioId != null && onOpenRadio != null) {
                        OutlinedButton(
                            onClick = { onOpenRadio(detailRadioId) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) {
                            Icon(Icons.Rounded.Radio, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Radio")
                        }
                    }
                    val detailVideoId = unit.videoId
                    if (detailVideoId != null && onOpenVideo != null) {
                        OutlinedButton(
                            onClick = { onOpenVideo(detailVideoId) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) {
                            Icon(Icons.Rounded.Videocam, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Video")
                        }
                    }
                    val detailRoleplayId = unit.roleplayId
                    if (detailRoleplayId != null && onOpenRoleplay != null) {
                        OutlinedButton(
                            onClick = { onOpenRoleplay(detailRoleplayId) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) {
                            Icon(Icons.Rounded.Forum, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Roleplay")
                        }
                    }
                }
            }
            itemsIndexed(unit.lessons, key = { _, l -> l.id }) { _, lesson ->
                LessonRowItem(
                    lesson = lesson,
                    accentColor = palette.accent,
                    enabled = unit.isUnlocked || lesson.isCompleted,
                    onClick = { onStartLesson(unit.id, lesson.id) },
                )
            }
        }
    }
}

@Composable
private fun LessonRowItem(
    lesson: Lesson,
    accentColor: Color,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val semantic = LocalDeutschPathColors.current
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp),
        shape = MaterialTheme.shapes.medium,
        color = if (lesson.isCompleted) {
            semantic.successContainer.copy(alpha = 0.65f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLowest
        },
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = if (lesson.isCompleted) Icons.Rounded.CheckCircle else Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = if (lesson.isCompleted) semantic.success else accentColor,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = lesson.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "${lesson.type.label} · ${lesson.estimatedMinutes} min · +${lesson.xpReward} XP",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (lesson.isCompleted) {
                Text(
                    text = "${lesson.bestScore}%",
                    style = MaterialTheme.typography.labelLarge,
                    color = semantic.success,
                )
            }
        }
    }
}

private fun unitIconFor(key: String): ImageVector = when (key) {
    "waving_hand" -> Icons.Rounded.WavingHand
    "group" -> Icons.Rounded.Group
    "coffee" -> Icons.Rounded.LocalCafe
    "home" -> Icons.Rounded.Home
    "shopping_basket" -> Icons.Rounded.ShoppingBasket
    "explore" -> Icons.Rounded.Explore
    "weather" -> Icons.Rounded.WbSunny
    "train" -> Icons.Rounded.Train
    "restaurant" -> Icons.Rounded.Restaurant
    "hospital" -> Icons.Rounded.LocalHospital
    "work" -> Icons.Rounded.BusinessCenter
    "book" -> Icons.AutoMirrored.Rounded.MenuBook
    "trophy" -> Icons.Rounded.EmojiEvents
    else -> Icons.Rounded.Star
}
