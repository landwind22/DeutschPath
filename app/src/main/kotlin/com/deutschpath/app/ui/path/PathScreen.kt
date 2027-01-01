package com.deutschpath.app.ui.path

import android.util.Log
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BusinessCenter
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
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
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.ShoppingBasket
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.Train
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.WavingHand
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.deutschpath.app.ui.common.STORAGE_HINT
import com.deutschpath.core.domain.progress.StreakCalculator
import com.deutschpath.core.domain.progress.currentLesson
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
import com.deutschpath.core.model.PackInstallState
import com.deutschpath.core.model.Section
import com.deutschpath.core.model.SrsCard
import com.deutschpath.core.model.UserPreferences
import com.deutschpath.core.model.UserProgress
import com.deutschpath.core.ui.components.ExpressiveLoadingSpinner
import com.deutschpath.core.ui.components.ExpressiveProgressBar
import com.deutschpath.core.ui.components.TactileButton
import com.deutschpath.core.ui.theme.LocalDeutschPathColors
import com.deutschpath.core.ui.theme.SectionPalette
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.receiveAsFlow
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
    val completedRoleplayIds: Set<String> = emptySet(),
    val seedError: String? = null,
) {
    /**
     * The lesson at the learner's place, which follows the lesson last finished for the first time, so earlier units
     * may still be unfinished. Every "you are here" cue reads this one value.
     */
    val currentLesson: Lesson? = currentLesson(units, progress.lastNewLessonId)

    val isFirstRun: Boolean
        get() = progress.totalXp == 0 && units.firstOrNull()?.lessons?.isNotEmpty() == true

    val isStreakAtRisk: Boolean
        get() = progress.currentStreakDays > 0 && todayXp == 0

    fun unlockHint(unit: LearningUnit): String {
        val previous = units.getOrNull(units.indexOfFirst { it.id == unit.id } - 1) ?: unit
        return "Finish Unit ${previous.orderIndex} first"
    }
}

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
    private val notices = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = notices.receiveAsFlow()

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
                seedErrorFlow.value = STORAGE_HINT
            }
        }
    }

    fun claimQuest(quest: DailyQuest) {
        if (!quest.isCompleted || quest.isClaimed) return
        viewModelScope.launch {
            try {
                val claimed = progressRepository.claimDailyQuest(
                    questId = quest.id,
                    rewardXp = quest.rewardXp,
                    epochDay = quest.epochDay,
                )
                if (claimed) notices.send("${quest.rewardXp} XP claimed")
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.e("DeutschPath", "Claiming a quest failed", e)
                notices.send("Your reward was not saved. $STORAGE_HINT")
            }
        }
    }

    private val extrasFlow = combine(
        combine(
            progressRepository.observeAllClaimedQuestIds(),
            progressRepository.observeCompletedStoryIds(),
            progressRepository.observeCompletedRadioIds(),
            progressRepository.observeCompletedVideoIds(),
            seedErrorFlow,
        ) { claimedQuests, stories, radio, videos, error ->
            PathExtrasData(claimedQuests, stories, radio, videos, error)
        },
        progressRepository.observeCompletedRoleplayIds(),
    ) { extras, roleplays -> extras.copy(completedRoleplayIds = roleplays) }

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
        extrasFlow,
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
            // Room emits empty tables while the bundled curriculum is still being seeded.
            isLoading = core.roadmap.units.isEmpty() && extras.seedError == null,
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
            completedRoleplayIds = extras.completedRoleplayIds,
            seedError = extras.seedError,
        )
    }.flowOn(Dispatchers.Default).stateIn(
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
        val completedRoleplayIds: Set<String> = emptySet(),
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
    onOpenPacks: () -> Unit = onOpenProfile,
    onOpenReview: () -> Unit = {},
    viewModel: PathViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    PathScreen(
        state = state,
        onStartLesson = onStartLesson,
        onOpenGuidebook = onOpenGuidebook,
        onOpenStory = onOpenStory,
        onOpenProfile = onOpenProfile,
        onOpenPacks = onOpenPacks,
        onOpenReview = onOpenReview,
        onOpenRoleplay = onOpenRoleplay,
        onOpenRadio = onOpenRadio,
        onOpenVideo = onOpenVideo,
        onOpenAlphabetLab = onOpenAlphabetLab,
        onOpenMasteryLab = onOpenMasteryLab,
        onStartCall = onStartCall,
        onClaimQuest = viewModel::claimQuest,
        onRetrySeed = viewModel::retrySeed,
        messages = viewModel.messages,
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
    messages: Flow<String> = emptyFlow(),
    onOpenPacks: () -> Unit = onOpenProfile,
    onOpenReview: () -> Unit = {},
) {
    // A null unit follows the place. A choice counts only while the place is still the unit where it was made.
    var selectedUnitId by rememberSaveable { mutableStateOf<String?>(null) }
    var isSelectionCollapsed by rememberSaveable { mutableStateOf(false) }
    var choicePlaceUnitId by rememberSaveable { mutableStateOf<String?>(null) }
    var hasScrolledToCurrent by rememberSaveable { mutableStateOf(false) }
    var showSectionSheet by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val haptics = LocalHapticFeedback.current

    val currentUnitId = state.currentLesson?.unitId
    val isChoiceCurrent = choicePlaceUnitId == currentUnitId
    val chosenUnitId = selectedUnitId.takeIf { isChoiceCurrent }
    val isCollapsed = isChoiceCurrent && isSelectionCollapsed
    val selectedUnit = state.units.firstOrNull { it.id == (chosenUnitId ?: currentUnitId) }
        ?: state.units.firstOrNull { it.id == currentUnitId }
        ?: state.units.firstOrNull()

    val chooseUnit: (unit: LearningUnit, collapsed: Boolean) -> Unit = { unit, collapsed ->
        selectedUnitId = unit.id.takeUnless { it == currentUnitId }
        isSelectionCollapsed = collapsed
        choicePlaceUnitId = currentUnitId
    }
    // Forgets a choice that the place has left, so that it does not come back with the place. No unit means loading.
    LaunchedEffect(currentUnitId) {
        if (currentUnitId != null && currentUnitId != choicePlaceUnitId) {
            selectedUnitId = null
            isSelectionCollapsed = false
        }
    }

    val hasLabsEntry = onOpenAlphabetLab != null || onOpenMasteryLab != null || onStartCall != null
    val itemIndices = remember(state, hasLabsEntry) { roadmapItemIndices(state, hasLabsEntry) }
    val currentUnitIndex = currentUnitId?.let { itemIndices[it] }

    LaunchedEffect(currentUnitIndex != null) {
        if (currentUnitIndex == null || hasScrolledToCurrent) return@LaunchedEffect
        hasScrolledToCurrent = true
        if (currentUnitId != state.units.firstOrNull()?.id) listState.scrollToUnit(currentUnitIndex, animate = false)
    }

    val showMessage: (String) -> Unit = { message ->
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }
    LaunchedEffect(messages) { messages.collect(showMessage) }
    val onLockedTap: (LearningUnit) -> Unit = { unit -> showMessage(state.unlockHint(unit)) }
    val claimQuest: (DailyQuest) -> Unit = { quest ->
        if (state.preferences.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        onClaimQuest(quest)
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
                    onSelectUnit = { unit -> chooseUnit(unit, false) },
                    onLockedTap = onLockedTap,
                    onShowMessage = showMessage,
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
                    onOpenPacks = onOpenPacks,
                    onOpenReview = onOpenReview,
                    onOpenSections = { showSectionSheet = true },
                    onClaimQuest = claimQuest,
                    showInlineLessons = false,
                    modifier = Modifier
                        .weight(1.1f)
                        .fillMaxHeight(),
                )
                selectedUnit?.let { unit ->
                    UnitDetailPane(
                        unit = unit,
                        state = state,
                        palette = LocalDeutschPathColors.current.paletteFor(unit.sectionId),
                        onStartLesson = onStartLesson,
                        onOpenGuidebook = onOpenGuidebook,
                        onOpenStory = onOpenStory,
                        onOpenRoleplay = onOpenRoleplay,
                        onOpenRadio = onOpenRadio,
                        onOpenVideo = onOpenVideo,
                        onLockedTap = { onLockedTap(unit) },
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
                selectedUnitId = selectedUnit?.id?.takeUnless { isCollapsed },
                onSelectUnit = { unit -> chooseUnit(unit, unit.id == selectedUnit?.id && !isCollapsed) },
                onLockedTap = onLockedTap,
                onShowMessage = showMessage,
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
                onOpenPacks = onOpenPacks,
                onOpenReview = onOpenReview,
                onOpenSections = { showSectionSheet = true },
                onClaimQuest = claimQuest,
                showInlineLessons = true,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
            )
        }

        RoadmapOverlay(
            listState = listState,
            currentUnitIndex = currentUnitIndex,
            snackbarHostState = snackbarHostState,
            onJumpToCurrent = { index ->
                scope.launch { listState.scrollToUnit(index, animate = true) }
            },
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth(if (isWide) 0.55f else 1f)
                .padding(horizontal = 16.dp),
        )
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
                    val idx = itemIndices[sectionId] ?: 0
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
                        onOpenPacks()
                    }
                },
            )
        }
    }
}

private const val PRIMARY_ACTION_INDEX = 1
private const val SECTION_HEADER = "section_header"

/** List position of every section header and unit by id. Mirrors the item order in [RoadmapColumn]. */
private fun roadmapItemIndices(state: PathUiState, hasLabsEntry: Boolean): Map<String, Int> {
    val unitsBySection = state.units.groupBy { it.sectionId }
    var cursor = PRIMARY_ACTION_INDEX
    if (state.units.isNotEmpty()) cursor++
    if (state.dailyQuests.isNotEmpty()) cursor++
    if (hasLabsEntry) cursor++
    return buildMap {
        state.sections.forEach { section ->
            put(section.id, cursor++)
            unitsBySection[section.id].orEmpty().forEach { unit -> put(unit.id, cursor++) }
        }
    }
}

/** Puts a unit right below the pinned section header. The header has a size only once it is on screen, hence two passes. */
private suspend fun LazyListState.scrollToUnit(index: Int, animate: Boolean) {
    repeat(2) {
        val headerSize = layoutInfo.visibleItemsInfo.firstOrNull { it.contentType == SECTION_HEADER }?.size ?: 0
        if (animate) animateScrollToItem(index, -headerSize) else scrollToItem(index, -headerSize)
    }
}

/** Floats over the bottom of the list: the way back to the current unit, and short messages. */
@Composable
private fun RoadmapOverlay(
    listState: LazyListState,
    currentUnitIndex: Int?,
    snackbarHostState: SnackbarHostState,
    onJumpToCurrent: (index: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    // The main button at the top already leads to the current lesson, so the jump button waits until that has gone too.
    val showJumpButton by remember(listState, currentUnitIndex) {
        derivedStateOf {
            val visible = listState.layoutInfo.visibleItemsInfo
            currentUnitIndex != null &&
                visible.isNotEmpty() &&
                visible.none { it.index == PRIMARY_ACTION_INDEX || it.index == currentUnitIndex }
        }
    }
    Column(modifier = modifier) {
        AnimatedVisibility(
            visible = showJumpButton,
            enter = fadeIn() + scaleIn(),
            exit = fadeOut() + scaleOut(),
            modifier = Modifier
                .align(Alignment.End)
                .padding(bottom = 16.dp),
        ) {
            ExtendedFloatingActionButton(onClick = { currentUnitIndex?.let(onJumpToCurrent) }) {
                Icon(Icons.Rounded.MyLocation, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Jump to current")
            }
        }
        SnackbarHost(hostState = snackbarHostState)
    }
}

@Composable
private fun RoadmapColumn(
    state: PathUiState,
    listState: LazyListState,
    selectedUnitId: String?,
    onSelectUnit: (LearningUnit) -> Unit,
    onLockedTap: (LearningUnit) -> Unit,
    onShowMessage: (String) -> Unit,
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
    onOpenPacks: () -> Unit,
    onOpenReview: () -> Unit,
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
        contentPadding = PaddingValues(top = 12.dp, bottom = 88.dp),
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
        val currentLesson = state.currentLesson
        if (state.isFirstRun && firstUnit != null && firstLesson != null) {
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
                        TactileButton(
                            onClick = { onStartLesson(firstUnit.id, firstLesson.id) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                            Text("Start Lesson 1: ${firstLesson.title}")
                        }
                    }
                }
            }
        } else if (currentLesson != null) {
            item(key = "continue_cta") {
                val unit = state.units.first { currentLesson in it.lessons }
                TactileButton(
                    onClick = { onStartLesson(currentLesson.unitId, currentLesson.id) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                    Column {
                        Text(
                            text = "Continue: ${currentLesson.title}",
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "Unit ${unit.orderIndex} · Lesson ${unit.lessons.indexOf(currentLesson) + 1} of ${unit.lessons.size}",
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
        } else if (state.units.isNotEmpty()) {
            // Every installed lesson is done: the same slot still says what comes next.
            item(key = "continue_cta") {
                val hasNextPack = state.availableOptionalPackCount > 0
                TactileButton(
                    onClick = if (hasNextPack) onOpenPacks else onOpenReview,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        if (hasNextPack) Icons.Rounded.Download else Icons.Rounded.Style,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(if (hasNextPack) "Get the next pack" else "Review")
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
                                Column {
                                    Text(
                                        text = "Live Video & Coach Calls",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    val freezeLabel = when {
                                        state.progress.streakFreezeProtected -> "streak freeze in use"
                                        state.progress.streakFreezeAvailable -> "streak freeze ready"
                                        else -> "streak freeze ${state.progress.streakFreezeRechargeDays} of ${StreakCalculator.FREEZE_RECHARGE_ACTIVE_DAYS} days"
                                    }
                                    Text(
                                        text = "${state.progress.callStreakDays}-day call streak · $freezeLabel",
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                }
                                Text(
                                    text = "Klara lets you listen first and hides the text until you tap it. Bruno shows the German and gives hints.",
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
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            LabCardContent(
                                title = "A1.1 Das Alphabet · Phonics Lab",
                                detail = "30 letters, 6 phonics rules, 18-syllable test & 21 words",
                                buttonLabel = "Open Lab",
                                onOpen = onOpenAlphabetLab,
                            )
                        }
                    }
                    if (onOpenMasteryLab != null) {
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            LabCardContent(
                                title = "Mastery Lab · B2–C1 & 90-Day Sprint",
                                detail = "24 traps, 24 idioms, 8 cheat sheets & 30 speaking prompts",
                                buttonLabel = "Open Mastery",
                                onOpen = onOpenMasteryLab,
                            )
                        }
                    }
                }
            }
        }

        state.sections.forEach { section ->
            val sectionUnits = unitsBySection[section.id].orEmpty()
            val palette = semantic.paletteFor(section.id)
            stickyHeader(key = "section_${section.id}", contentType = SECTION_HEADER) {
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
                        currentLessonId = currentLesson?.id,
                        storyDone = unit.storyId in state.completedStoryIds,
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
                        showInlineLessons = showInlineLessons,
                        onStartLesson = onStartLesson,
                        onLockedTap = { onLockedTap(unit) },
                    )
                    UnitSteppingStoneTrail(
                        unit = unit,
                        palette = palette,
                        currentLessonId = currentLesson?.id,
                        storyDone = unit.storyId in state.completedStoryIds,
                        radioDone = unit.radioId in state.completedRadioIds,
                        videoDone = unit.videoId in state.completedVideoIds,
                        roleplayDone = unit.roleplayId in state.completedRoleplayIds,
                        onStartLesson = { lessonId -> onStartLesson(unit.id, lessonId) },
                        onOpenStory = onOpenStory,
                        onOpenRoleplay = onOpenRoleplay,
                        onOpenRadio = onOpenRadio,
                        onOpenVideo = onOpenVideo,
                        onLockedTap = { onLockedTap(unit) },
                        onShowMessage = onShowMessage,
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
                            onClick = onOpenPacks,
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

/** The narrowest the text of a lab card may get, in sp so that it grows with the learner's font size. */
private val LabTextMinWidth = 128.sp

/** Text beside its button, and the button below the text when the text would get too narrow, as at large font sizes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LabCardContent(title: String, detail: String, buttonLabel: String, onOpen: () -> Unit) {
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.CenterVertically)
                .weight(1f)
                .widthIn(min = with(LocalDensity.current) { LabTextMinWidth.toDp() }),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(text = title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(text = detail, style = MaterialTheme.typography.bodySmall)
        }
        Button(
            onClick = onOpen,
            modifier = Modifier
                .align(Alignment.CenterVertically)
                .defaultMinSize(minHeight = 48.dp),
        ) {
            Text(buttonLabel)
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
                        autoSize = TextAutoSize.StepBased(maxFontSize = MaterialTheme.typography.headlineMedium.fontSize),
                        maxLines = 1,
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
                    contentDesc = buildString {
                        append("${state.progress.currentStreakDays} day streak")
                        if (state.progress.streakFreezeProtected) append(", protected by streak freeze")
                        if (state.isStreakAtRisk) append(", not extended yet today")
                    },
                    tint = if (state.todayXp > 0) semantic.streakTint else MaterialTheme.colorScheme.onSurfaceVariant,
                    badge = Icons.Rounded.AcUnit.takeIf { state.progress.streakFreezeProtected },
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
                        contentDesc = if (state.progress.heartsRemaining == 1) {
                            "1 heart remaining"
                        } else {
                            "${state.progress.heartsRemaining} hearts remaining"
                        },
                        tint = MaterialTheme.colorScheme.tertiary,
                        onClick = onOpenProfile,
                    )
                }
            }
            if (state.isStreakAtRisk) {
                Text(
                    text = "Practice today to keep your ${state.progress.currentStreakDays}-day streak",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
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
                    modifier = Modifier.semantics { heading() },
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
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = quest.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f),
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
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .semantics { contentDescription = "Claim ${quest.rewardXp} XP" },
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
    badge: ImageVector? = null,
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
            badge?.let {
                Icon(
                    imageVector = it,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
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
        // The opaque strip hides the units that scroll past the rounded corners while the banner is pinned.
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(vertical = 6.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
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
                    Text(
                        text = section.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .semantics { heading() },
                    )
                }
                Text(
                    text = section.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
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
                    text = if (units.size == 1) "unit" else "units",
                    style = MaterialTheme.typography.labelSmall,
                )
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
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Jump to Section",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.semantics { heading() },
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
                Text(
                    if (availableOptionalPackCount == 1) {
                        "Download 1 more offline pack"
                    } else {
                        "Download $availableOptionalPackCount more offline packs"
                    },
                )
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun UnitPathNodeCard(
    unit: LearningUnit,
    palette: SectionPalette,
    currentLessonId: String?,
    storyDone: Boolean,
    isSelected: Boolean,
    showInlineLessons: Boolean,
    onSelect: () -> Unit,
    onOpenGuidebook: () -> Unit,
    onOpenStory: () -> Unit,
    onStartNextLesson: () -> Unit,
    onStartLesson: (unitId: String, lessonId: String) -> Unit,
    onLockedTap: () -> Unit,
) {
    val semantic = LocalDeutschPathColors.current
    val completedCount = unit.lessons.count { it.isCompleted }
    val totalCount = unit.lessons.size.coerceAtLeast(1)
    val fraction = completedCount.toFloat() / totalCount.toFloat()
    val allDone = unit.lessons.isNotEmpty() && completedCount == unit.lessons.size
    val selection = when {
        showInlineLessons -> if (isSelected) "Expanded" else "Collapsed"
        else -> if (isSelected) "Selected" else "Not selected"
    }

    Surface(
        onClick = onSelect,
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                role = Role.Button
                stateDescription = if (unit.isUnlocked) selection else "$selection, locked"
            },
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
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = unit.title,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "$completedCount / ${unit.lessons.size} ${if (unit.lessons.size == 1) "lesson" else "lessons"} complete",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.accent,
                    )
                }
            }

            if (showInlineLessons && isSelected) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    unit.lessons.forEach { lesson ->
                        LessonRowItem(
                            lesson = lesson,
                            accentColor = palette.accent,
                            state = unit.stepState(lesson.isCompleted, isCurrent = lesson.id == currentLessonId),
                            onOpen = { onStartLesson(unit.id, lesson.id) },
                            onLockedTap = onLockedTap,
                        )
                    }
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        OutlinedButton(
                            onClick = onOpenGuidebook,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Guidebook")
                        }
                        if (unit.storyId != null) {
                            UnitContentButton(
                                label = "Story",
                                icon = Icons.Rounded.AutoStories,
                                state = unit.stepState(storyDone),
                                onOpen = onOpenStory,
                                onLockedTap = onLockedTap,
                            )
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

/** Opens a unit's story, episode, video or roleplay, and says what is missing while the unit is locked. */
@Composable
private fun UnitContentButton(
    label: String,
    icon: ImageVector,
    state: StepState,
    onOpen: () -> Unit,
    onLockedTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isLocked = state == StepState.LOCKED
    OutlinedButton(
        onClick = if (isLocked) onLockedTap else onOpen,
        colors = if (isLocked) {
            ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            ButtonDefaults.outlinedButtonColors()
        },
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .semantics { stateDescription = state.label },
    ) {
        Icon(if (isLocked) Icons.Rounded.Lock else icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label)
    }
}

@Composable
private fun UnitDetailPane(
    unit: LearningUnit,
    state: PathUiState,
    palette: SectionPalette,
    onStartLesson: (unitId: String, lessonId: String) -> Unit,
    onOpenGuidebook: (unitId: String) -> Unit,
    onOpenStory: (storyId: String) -> Unit,
    onOpenRoleplay: ((scenarioId: String) -> Unit)?,
    onOpenRadio: ((episodeId: String) -> Unit)?,
    onOpenVideo: ((videoId: String) -> Unit)?,
    onLockedTap: () -> Unit,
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
                        modifier = Modifier.semantics { heading() },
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
                        UnitContentButton(
                            label = "Read Story",
                            icon = Icons.Rounded.AutoStories,
                            state = unit.stepState(storyId in state.completedStoryIds),
                            onOpen = { onOpenStory(storyId) },
                            onLockedTap = onLockedTap,
                        )
                    }
                    val radioId = unit.radioId
                    if (radioId != null && onOpenRadio != null) {
                        UnitContentButton(
                            label = "Radio",
                            icon = Icons.Rounded.Radio,
                            state = unit.stepState(radioId in state.completedRadioIds),
                            onOpen = { onOpenRadio(radioId) },
                            onLockedTap = onLockedTap,
                        )
                    }
                    val videoId = unit.videoId
                    if (videoId != null && onOpenVideo != null) {
                        UnitContentButton(
                            label = "Video",
                            icon = Icons.Rounded.Videocam,
                            state = unit.stepState(videoId in state.completedVideoIds),
                            onOpen = { onOpenVideo(videoId) },
                            onLockedTap = onLockedTap,
                        )
                    }
                    val roleplayId = unit.roleplayId
                    if (roleplayId != null && onOpenRoleplay != null) {
                        UnitContentButton(
                            label = "Roleplay",
                            icon = Icons.Rounded.Forum,
                            state = unit.roleplayState(roleplayId in state.completedRoleplayIds),
                            onOpen = { onOpenRoleplay(roleplayId) },
                            onLockedTap = onLockedTap,
                        )
                    }
                }
            }
            itemsIndexed(unit.lessons, key = { _, l -> l.id }) { _, lesson ->
                LessonRowItem(
                    lesson = lesson,
                    accentColor = palette.accent,
                    state = unit.stepState(lesson.isCompleted, isCurrent = lesson.id == state.currentLesson?.id),
                    onOpen = { onStartLesson(unit.id, lesson.id) },
                    onLockedTap = onLockedTap,
                )
            }
        }
    }
}

@Composable
private fun LessonRowItem(
    lesson: Lesson,
    accentColor: Color,
    state: StepState,
    onOpen: () -> Unit,
    onLockedTap: () -> Unit,
) {
    val semantic = LocalDeutschPathColors.current
    Surface(
        onClick = if (state == StepState.LOCKED) onLockedTap else onOpen,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .semantics {
                role = Role.Button
                stateDescription = state.label
            },
        shape = MaterialTheme.shapes.medium,
        color = when (state) {
            StepState.COMPLETED -> semantic.successContainer.copy(alpha = 0.65f)
            StepState.LOCKED -> MaterialTheme.colorScheme.surfaceContainerHigh
            StepState.CURRENT, StepState.AVAILABLE, StepState.OPEN -> MaterialTheme.colorScheme.surfaceContainerLowest
        },
        border = if (state == StepState.CURRENT) {
            BorderStroke(2.dp, accentColor)
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = when (state) {
                    StepState.COMPLETED -> Icons.Rounded.CheckCircle
                    StepState.LOCKED -> Icons.Rounded.Lock
                    StepState.CURRENT, StepState.AVAILABLE, StepState.OPEN -> Icons.Rounded.PlayArrow
                },
                contentDescription = null,
                tint = when (state) {
                    StepState.COMPLETED -> semantic.success
                    StepState.LOCKED -> MaterialTheme.colorScheme.onSurfaceVariant
                    StepState.CURRENT, StepState.AVAILABLE, StepState.OPEN -> accentColor
                },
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
