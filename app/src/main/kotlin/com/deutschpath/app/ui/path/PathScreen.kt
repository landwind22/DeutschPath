package com.deutschpath.app.ui.path

import android.util.Log
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ShoppingBasket
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Train
import androidx.compose.material.icons.rounded.WavingHand
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.deutschpath.core.ui.components.ExpressiveLoadingSpinner
import com.deutschpath.core.ui.components.ExpressiveProgressBar
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.deutschpath.core.domain.repository.CurriculumRepository
import com.deutschpath.core.domain.repository.ProgressRepository
import com.deutschpath.core.domain.repository.RoadmapData
import com.deutschpath.core.domain.repository.SrsRepository
import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.domain.usecase.ComputeCefrEstimateUseCase
import com.deutschpath.core.model.CefrEstimate
import com.deutschpath.core.model.LearningUnit
import com.deutschpath.core.model.Lesson
import com.deutschpath.core.model.PackInstallState
import com.deutschpath.core.model.Section
import com.deutschpath.core.model.UserPreferences
import com.deutschpath.core.model.UserProgress
import com.deutschpath.core.ui.theme.LocalDeutschPathColors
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
    val bridgePackAvailable: Boolean = false,
    val seedError: String? = null,
)

@HiltViewModel
class PathViewModel @Inject constructor(
    private val curriculumRepository: CurriculumRepository,
    progressRepository: ProgressRepository,
    srsRepository: SrsRepository,
    preferencesRepository: UserPreferencesRepository,
    computeCefrEstimate: ComputeCefrEstimateUseCase,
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

    val uiState: StateFlow<PathUiState> = combine(
        combine(
            curriculumRepository.observeRoadmap(),
            progressRepository.observeUserProgress(),
            progressRepository.observeDailyActivities(),
            preferencesRepository.observePreferences(),
            srsRepository.observeAllCards(),
        ) { roadmap, progress, daily, prefs, cards ->
            val today = LocalDate.now().toEpochDay()
            val todayXp = daily.firstOrNull { it.epochDay == today }?.xpEarned ?: 0
            val estimate = computeCefrEstimate(roadmap, cards, progress.totalVocabCount)
            val bridgeAvailable = roadmap.packs.any {
                !it.isBundledCore && it.installState != PackInstallState.INSTALLED
            }
            PathUiState(
                isLoading = false,
                sections = roadmap.sections,
                units = roadmap.units,
                progress = progress,
                todayXp = todayXp,
                preferences = prefs,
                cefrEstimate = estimate,
                bridgePackAvailable = bridgeAvailable,
            )
        },
        seedErrorFlow,
    ) { state, error ->
        state.copy(seedError = error)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PathUiState(),
    )
}

@Composable
fun PathRoute(
    onStartLesson: (unitId: String, lessonId: String) -> Unit,
    onOpenGuidebook: (unitId: String) -> Unit,
    onOpenStory: (storyId: String) -> Unit,
    onOpenProfile: () -> Unit,
    viewModel: PathViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    PathScreen(
        state = state,
        onStartLesson = onStartLesson,
        onOpenGuidebook = onOpenGuidebook,
        onOpenStory = onOpenStory,
        onOpenProfile = onOpenProfile,
        onRetrySeed = viewModel::retrySeed,
    )
}

@Composable
fun PathScreen(
    state: PathUiState,
    onStartLesson: (unitId: String, lessonId: String) -> Unit,
    onOpenGuidebook: (unitId: String) -> Unit,
    onOpenStory: (storyId: String) -> Unit,
    onOpenProfile: () -> Unit,
    modifier: Modifier = Modifier,
    onRetrySeed: () -> Unit = {},
) {
    var selectedUnitId by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedUnit = state.units.firstOrNull { it.id == selectedUnitId }
        ?: state.units.firstOrNull { u -> u.isUnlocked && u.lessons.any { !it.isCompleted } }
        ?: state.units.firstOrNull()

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
                    selectedUnitId = selectedUnit?.id,
                    onSelectUnit = { selectedUnitId = it.id },
                    onStartLesson = onStartLesson,
                    onOpenGuidebook = onOpenGuidebook,
                    onOpenStory = onOpenStory,
                    onOpenProfile = onOpenProfile,
                    showInlineLessons = false,
                    modifier = Modifier
                        .weight(1.1f)
                        .fillMaxHeight(),
                )
                selectedUnit?.let { unit ->
                    UnitDetailPane(
                        unit = unit,
                        onStartLesson = onStartLesson,
                        onOpenGuidebook = onOpenGuidebook,
                        onOpenStory = onOpenStory,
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
                selectedUnitId = selectedUnit?.id,
                onSelectUnit = { unit ->
                    selectedUnitId = if (selectedUnitId == unit.id) null else unit.id
                },
                onStartLesson = onStartLesson,
                onOpenGuidebook = onOpenGuidebook,
                onOpenStory = onOpenStory,
                onOpenProfile = onOpenProfile,
                showInlineLessons = true,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
            )
        }
    }
}

@Composable
private fun RoadmapColumn(
    state: PathUiState,
    selectedUnitId: String?,
    onSelectUnit: (LearningUnit) -> Unit,
    onStartLesson: (unitId: String, lessonId: String) -> Unit,
    onOpenGuidebook: (unitId: String) -> Unit,
    onOpenStory: (storyId: String) -> Unit,
    onOpenProfile: () -> Unit,
    showInlineLessons: Boolean,
    modifier: Modifier = Modifier,
) {
    val unitsBySection = state.units.groupBy { it.sectionId }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "hud") {
            RoadmapHud(
                state = state,
                onOpenProfile = onOpenProfile,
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

        state.sections.forEach { section ->
            val sectionUnits = unitsBySection[section.id].orEmpty()
            item(key = "section_${section.id}") {
                SectionBanner(section = section)
            }
            itemsIndexed(
                items = sectionUnits,
                key = { _, unit -> unit.id },
            ) { index, unit ->
                val padding = when (index % 3) {
                    1 -> Modifier.padding(start = 28.dp)
                    2 -> Modifier.padding(end = 24.dp)
                    else -> Modifier
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(padding),
                ) {
                    UnitPathNodeCard(
                        unit = unit,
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
                }
            }
        }

        if (state.bridgePackAvailable) {
            item(key = "expansion_prompt") {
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
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Section 3: A1–A2 Bridge Ready",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = "Install Unit 6 offline (separable verbs, time & Perfekt) from Profile.",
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
) {
    val semantic = LocalDeutschPathColors.current
    val goalFraction = (state.todayXp.toFloat() / state.preferences.dailyXpGoal.coerceAtLeast(1)).coerceIn(0f, 1f)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column {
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
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MetricPill(
                    icon = Icons.Rounded.LocalFireDepartment,
                    value = "${state.progress.currentStreakDays}",
                    contentDesc = "${state.progress.currentStreakDays} day streak",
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
private fun MetricPill(
    icon: ImageVector,
    value: String,
    contentDesc: String,
    tint: androidx.compose.ui.graphics.Color,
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
private fun SectionBanner(section: Section) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
            Text(
                text = section.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = section.subtitle,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun UnitPathNodeCard(
    unit: LearningUnit,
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
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(58.dp)) {
                    CircularProgressIndicator(
                        progress = { if (unit.isUnlocked) fraction else 0f },
                        modifier = Modifier.size(58.dp),
                        color = if (allDone) semantic.success else MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        strokeWidth = 5.dp,
                    )
                    Surface(
                        shape = CircleShape,
                        color = when {
                            allDone -> semantic.successContainer
                            unit.isUnlocked -> MaterialTheme.colorScheme.primaryContainer
                            else -> MaterialTheme.colorScheme.surfaceContainerHighest
                        },
                        modifier = Modifier.size(44.dp),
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
                                    unit.isUnlocked -> MaterialTheme.colorScheme.onPrimaryContainer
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
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            if (expandedLessons) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    unit.lessons.forEach { lesson ->
                        LessonRowItem(
                            lesson = lesson,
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
    onStartLesson: (unitId: String, lessonId: String) -> Unit,
    onOpenGuidebook: (unitId: String) -> Unit,
    onOpenStory: (storyId: String) -> Unit,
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
                        color = MaterialTheme.colorScheme.primary,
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
                    Text(
                        text = "Objectives",
                        style = MaterialTheme.typography.titleMedium,
                    )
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
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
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
                }
            }
            itemsIndexed(unit.lessons, key = { _, l -> l.id }) { _, lesson ->
                LessonRowItem(
                    lesson = lesson,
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
                tint = if (lesson.isCompleted) semantic.success else MaterialTheme.colorScheme.primary,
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
    "shopping_basket" -> Icons.Rounded.ShoppingBasket
    "explore" -> Icons.Rounded.Explore
    "train" -> Icons.Rounded.Train
    else -> Icons.Rounded.Star
}
