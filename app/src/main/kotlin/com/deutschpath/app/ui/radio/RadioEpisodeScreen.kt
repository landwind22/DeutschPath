package com.deutschpath.app.ui.radio

import android.util.Log
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.deutschpath.app.ui.call.BlindGermanCaption
import com.deutschpath.app.ui.common.CompletedView
import com.deutschpath.app.ui.common.ContentNotFound
import com.deutschpath.app.ui.common.ErrorBar
import com.deutschpath.app.ui.common.FinishBar
import com.deutschpath.app.ui.common.GoalLine
import com.deutschpath.app.ui.common.KEY_EARNED_XP
import com.deutschpath.app.ui.common.KeepPlayingButton
import com.deutschpath.app.ui.common.PinnedBar
import com.deutschpath.app.ui.common.QuizOptions
import com.deutschpath.app.ui.common.STORAGE_HINT
import com.deutschpath.app.ui.common.WayThrough
import com.deutschpath.app.ui.common.count
import com.deutschpath.core.domain.repository.CurriculumRepository
import com.deutschpath.core.domain.repository.FeedbackSound
import com.deutschpath.core.domain.repository.FeedbackSoundPlayer
import com.deutschpath.core.domain.repository.ProgressRepository
import com.deutschpath.core.domain.repository.SpeechSynthesizerEngine
import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.domain.repository.currentOrDefault
import com.deutschpath.core.model.RadioEpisode
import com.deutschpath.core.model.TtsEvent
import com.deutschpath.core.model.TtsSpeed
import com.deutschpath.core.speech.AUDIO_TAKEN_MESSAGE
import com.deutschpath.core.ui.components.ExpressiveProgressBar
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class RadioEpisodeUiState(
    val episode: RadioEpisode? = null,
    val isMissing: Boolean = false,
    val isCompleted: Boolean = false,
    val activeLineIndex: Int = 0,
    val isAutoPlaying: Boolean = false,
    val speed: TtsSpeed = TtsSpeed.NORMAL,
    val showTranslations: Boolean = true,
    val hideGermanScript: Boolean = false,
    val peekedLineIndices: Set<Int> = emptySet(),
    val audioError: String? = null,
    val saveError: String? = null,
    val earnedXp: Int? = null,
    val hapticsEnabled: Boolean = false,
    /** Read to their end in this visit. */
    val heardLines: Set<Int> = emptySet(),
    /** From the first line of this visit that the voice could not read. An interruption by another app is not one. */
    val hasVoiceFailed: Boolean = false,
) {
    val firstMissingLine: Int? get() = episode?.lines?.indices?.firstOrNull { it !in heardLines }
    val hasHeardAll: Boolean get() = episode != null && firstMissingLine == null
}

@HiltViewModel
class RadioEpisodeViewModel @Inject constructor(
    private val curriculumRepository: CurriculumRepository,
    private val progressRepository: ProgressRepository,
    private val ttsEngine: SpeechSynthesizerEngine,
    private val preferencesRepository: UserPreferencesRepository,
    private val feedbackSoundPlayer: FeedbackSoundPlayer,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    private val _uiState = MutableStateFlow(RadioEpisodeUiState(earnedXp = savedState[KEY_EARNED_XP]))
    val uiState: StateFlow<RadioEpisodeUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var autoAdvanceJob: Job? = null
    private var loadedEpisodeId: String? = null
    private var activeTtsSessionId: Long = -1L
    private var expectingCompletion = false
    private var listenedWhileHidden = false
    private var heardToEnd = false
    /** From the tap that completes the episode, so that nothing talks over the result. */
    private var isCompleting = false
    private var soundsEnabled = false

    init {
        viewModelScope.launch {
            ttsEngine.events.collect { event ->
                when (event) {
                    is TtsEvent.Completed -> if (event.sessionId == activeTtsSessionId) {
                        val state = _uiState.value
                        keepHeard(state.heardLines + state.activeLineIndex)
                        heardToEnd = state.activeLineIndex == state.episode?.lines?.lastIndex
                        if (expectingCompletion && state.isAutoPlaying) {
                            expectingCompletion = false
                            activeTtsSessionId = -1L
                            scheduleNextAutoLine()
                        }
                    }
                    is TtsEvent.Failed -> if (event.sessionId == activeTtsSessionId) {
                        expectingCompletion = false
                        activeTtsSessionId = -1L
                        autoAdvanceJob?.cancel()
                        val hasFailed = event.message != AUDIO_TAKEN_MESSAGE
                        if (hasFailed) loadedEpisodeId?.let { savedState[voiceFailedKey(it)] = true }
                        _uiState.update {
                            it.copy(isAutoPlaying = false, audioError = event.message, hasVoiceFailed = it.hasVoiceFailed || hasFailed)
                        }
                    }
                }
            }
        }
    }

    fun load(episodeId: String) {
        if (loadedEpisodeId != episodeId) {
            loadedEpisodeId = episodeId
            listenedWhileHidden = false
            heardToEnd = false
            stopAudio()
            _uiState.update {
                it.copy(
                    activeLineIndex = 0,
                    hideGermanScript = false,
                    peekedLineIndices = emptySet(),
                    audioError = null,
                    // Back from the saved state, because this is also the first load after process death.
                    heardLines = savedState.get<IntArray>(heardLinesKey(episodeId))?.toSet().orEmpty(),
                    hasVoiceFailed = savedState[voiceFailedKey(episodeId)] ?: false,
                )
            }
        }
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val preferences = preferencesRepository.currentOrDefault()
            soundsEnabled = preferences.soundEffectsEnabled
            _uiState.update { it.copy(hapticsEnabled = preferences.hapticsEnabled) }
            combine(
                curriculumRepository.observeRadioEpisode(episodeId),
                progressRepository.observeCompletedRadioIds(),
            ) { ep, doneIds ->
                ep to (episodeId in doneIds)
            }.catch { e ->
                Log.w("DeutschPath", "Radio episode $episodeId failed to load", e)
                _uiState.update { it.copy(isMissing = it.episode == null) }
            }.collect { (ep, done) ->
                _uiState.update { it.copy(episode = ep, isMissing = ep == null, isCompleted = done) }
            }
        }
    }

    private fun keepHeard(lines: Set<Int>) {
        loadedEpisodeId?.let { savedState[heardLinesKey(it)] = lines.toIntArray() }
        _uiState.update { it.copy(heardLines = lines) }
    }

    private fun scheduleNextAutoLine() {
        autoAdvanceJob?.cancel()
        autoAdvanceJob = viewModelScope.launch {
            delay(350L)
            val state = _uiState.value
            val episode = state.episode ?: return@launch
            if (!state.isAutoPlaying) return@launch
            val nextIdx = state.activeLineIndex + 1
            if (nextIdx < episode.lines.size) {
                expectingCompletion = true
                if (state.hideGermanScript) listenedWhileHidden = true
                _uiState.update { it.copy(activeLineIndex = nextIdx, audioError = null) }
                activeTtsSessionId = ttsEngine.speakTracked(episode.lines[nextIdx].german, state.speed)
            } else {
                expectingCompletion = false
                activeTtsSessionId = -1L
                _uiState.update { it.copy(isAutoPlaying = false) }
            }
        }
    }

    fun toggleAutoPlay() {
        val state = _uiState.value
        val episode = state.episode ?: return
        if (state.isAutoPlaying) {
            stopAudio()
        } else {
            playShowFrom(if (!heardToEnd && state.activeLineIndex in episode.lines.indices) state.activeLineIndex else 0)
        }
    }

    private fun playShowFrom(index: Int) {
        val state = _uiState.value
        val episode = state.episode ?: return
        if (isCompleting) return
        autoAdvanceJob?.cancel()
        heardToEnd = false
        expectingCompletion = true
        if (state.hideGermanScript) listenedWhileHidden = true
        _uiState.update { it.copy(isAutoPlaying = true, activeLineIndex = index, audioError = null) }
        activeTtsSessionId = ttsEngine.speakTracked(episode.lines[index].german, state.speed)
    }

    fun keepListening() {
        val state = _uiState.value
        val missing = state.firstMissingLine ?: return
        val isBeingRead = activeTtsSessionId != -1L && state.activeLineIndex == missing
        if (isBeingRead) {
            // The show goes on after it, also when it was started as a single line.
            expectingCompletion = true
            _uiState.update { it.copy(isAutoPlaying = true) }
        } else {
            playShowFrom(missing)
        }
    }

    fun playLine(index: Int) {
        val state = _uiState.value
        val episode = state.episode ?: return
        if (isCompleting || index !in episode.lines.indices) return
        autoAdvanceJob?.cancel()
        expectingCompletion = false
        heardToEnd = false
        if (state.hideGermanScript) listenedWhileHidden = true
        _uiState.update { it.copy(activeLineIndex = index, isAutoPlaying = false, audioError = null) }
        activeTtsSessionId = ttsEngine.speakTracked(episode.lines[index].german, state.speed)
    }

    fun stepLine(delta: Int) {
        val state = _uiState.value
        val episode = state.episode ?: return
        if (episode.lines.isEmpty()) return
        val next = (state.activeLineIndex + delta).coerceIn(0, episode.lines.lastIndex)
        playLine(next)
    }

    fun setSpeed(speed: TtsSpeed) {
        _uiState.update { it.copy(speed = speed) }
    }

    fun toggleTranslations() {
        _uiState.update { it.copy(showTranslations = !it.showTranslations) }
    }

    fun toggleHideGermanScript() {
        _uiState.update { it.copy(hideGermanScript = !it.hideGermanScript, peekedLineIndices = emptySet()) }
    }

    fun togglePeekLine(index: Int) {
        _uiState.update { state ->
            val next = if (index in state.peekedLineIndices) {
                state.peekedLineIndices - index
            } else {
                state.peekedLineIndices + index
            }
            state.copy(peekedLineIndices = next)
        }
    }

    fun stopAudio() {
        autoAdvanceJob?.cancel()
        expectingCompletion = false
        activeTtsSessionId = -1L
        _uiState.update { it.copy(isAutoPlaying = false) }
        ttsEngine.stop()
    }

    fun playAnswerSound(isCorrect: Boolean) {
        if (soundsEnabled) feedbackSoundPlayer.play(if (isCorrect) FeedbackSound.CORRECT else FeedbackSound.INCORRECT)
    }

    fun completeEpisode() {
        val state = _uiState.value
        val current = state.episode ?: return
        // An award for listening is not for a show that was finished without sound.
        val usedBlindListening = state.hasHeardAll && state.hideGermanScript && listenedWhileHidden
        if (isCompleting) return
        isCompleting = true
        _uiState.update { it.copy(saveError = null) }
        stopAudio()
        viewModelScope.launch {
            try {
                // Leaving the screen must not throw away an episode the learner has already finished.
                val earnedXp = withContext(NonCancellable) {
                    progressRepository.recordRadioCompletion(
                        episodeId = current.id,
                        xpEarned = current.xpReward,
                        epochDay = LocalDate.now().toEpochDay(),
                        usedBlindListening = usedBlindListening,
                    )
                }
                savedState[KEY_EARNED_XP] = earnedXp
                _uiState.update { it.copy(earnedXp = earnedXp) }
                // Not on the next screen, when the learner has left meanwhile.
                if (isActive && soundsEnabled) feedbackSoundPlayer.play(FeedbackSound.LESSON_COMPLETE)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w("DeutschPath", "Radio completion was not saved", e)
                isCompleting = false
                _uiState.update { it.copy(saveError = "Could not save this episode. $STORAGE_HINT") }
            }
        }
    }

    private fun heardLinesKey(episodeId: String) = "heard_lines_$episodeId"

    private fun voiceFailedKey(episodeId: String) = "voice_failed_$episodeId"
}

@Composable
fun RadioEpisodeRoute(
    episodeId: String,
    onBack: () -> Unit,
    viewModel: RadioEpisodeViewModel = hiltViewModel(),
) {
    LaunchedEffect(episodeId) { viewModel.load(episodeId) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val activity = LocalActivity.current
    DisposableEffect(lifecycleOwner, activity) {
        val observer = LifecycleEventObserver { _, event ->
            // The show belongs to the ViewModel, so it plays on while a rotation replaces the activity.
            if (event == Lifecycle.Event.ON_PAUSE && activity?.isChangingConfigurations != true) viewModel.stopAudio()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    RadioEpisodeScreen(
        state = state,
        onBack = onBack,
        onTogglePlay = viewModel::toggleAutoPlay,
        onPrevLine = { viewModel.stepLine(-1) },
        onNextLine = { viewModel.stepLine(1) },
        onTapLine = viewModel::playLine,
        onSelectSpeed = viewModel::setSpeed,
        onToggleTranslations = viewModel::toggleTranslations,
        onToggleHideGerman = viewModel::toggleHideGermanScript,
        onTogglePeekLine = viewModel::togglePeekLine,
        onComplete = viewModel::completeEpisode,
        onAnswer = viewModel::playAnswerSound,
        onKeepListening = viewModel::keepListening,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RadioEpisodeScreen(
    state: RadioEpisodeUiState,
    onBack: () -> Unit,
    onTogglePlay: () -> Unit,
    onPrevLine: () -> Unit,
    onNextLine: () -> Unit,
    onTapLine: (Int) -> Unit,
    onSelectSpeed: (TtsSpeed) -> Unit,
    onToggleTranslations: () -> Unit,
    onComplete: () -> Unit,
    modifier: Modifier = Modifier,
    onToggleHideGerman: () -> Unit = {},
    onTogglePeekLine: (Int) -> Unit = {},
    onAnswer: (isCorrect: Boolean) -> Unit = {},
    onKeepListening: () -> Unit = {},
) {
    val episode = state.episode
    // Without the episode as a key: after process death it loads later, and a changed key drops the restored answers.
    val pickedAnswers = rememberSaveable(
        saver = listSaver<SnapshotStateMap<Int, Int>, Int>(
            save = { map -> map.entries.flatMap { (k, v) -> listOf(k, v) } },
            restore = { saved ->
                mutableStateMapOf<Int, Int>().apply {
                    saved.chunked(2).forEach { pair ->
                        if (pair.size == 2) put(pair[0], pair[1])
                    }
                }
            },
        ),
    ) { mutableStateMapOf() }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val isPlayButtonScrolledAway by remember { derivedStateOf { listState.firstVisibleItemIndex >= ITEMS_ABOVE_LINES } }

    // Follows the show only while the learner is near the active line. Scrolling away from it stops the following.
    // A page that Android builds again, such as after a rotation, still knows whether it followed the show. Its new
    // window can be too low to show that. Without a playing show it keeps its place.
    var followedLine by rememberSaveable { mutableIntStateOf(state.activeLineIndex) }
    var isNearActiveLine by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(state.activeLineIndex) {
        fun visibleLine(index: Int) = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == lineKey(index) }
        fun isNear() = (state.activeLineIndex - 1..state.activeLineIndex + 1).any { visibleLine(it) != null }

        val isNewLine = state.activeLineIndex != followedLine
        followedLine = state.activeLineIndex
        // A page that was just built has no lines yet.
        snapshotFlow { listState.layoutInfo.visibleItemsInfo }.first { it.isNotEmpty() }
        // The next line of a playing show can also start while the page is being built again.
        val follows = (state.isAutoPlaying && isNearActiveLine) || (isNewLine && isNear())
        val isFullyVisible = visibleLine(state.activeLineIndex)?.let {
            it.offset >= listState.layoutInfo.viewportStartOffset &&
                it.offset + it.size <= listState.layoutInfo.viewportEndOffset
        } ?: false
        if (follows && !isFullyVisible && !listState.isScrollInProgress) {
            launch { listState.animateScrollToItem(ITEMS_ABOVE_LINES + state.activeLineIndex) }
        }
        snapshotFlow { isNear() }.collect { isNearActiveLine = it }
    }

    val xp = if (state.isCompleted) ProgressRepository.REPLAY_MEDIA_XP else episode?.xpReward ?: 0

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            episode?.titleGerman ?: "DeutschRadio",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.semantics { heading() },
                        )
                        episode?.let {
                            Text(
                                "Host: ${it.hostName} · ${it.cefrLevel.code}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (isPlayButtonScrolledAway && state.earnedXp == null) {
                        IconButton(
                            onClick = onTogglePlay,
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Icon(
                                if (state.isAutoPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (state.isAutoPlaying) "Pause Show" else "Play Show",
                            )
                        }
                    }
                    IconButton(
                        onClick = onToggleTranslations,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Translate,
                            contentDescription = if (state.showTranslations) "Hide translations" else "Show translations",
                        )
                    }
                },
            )
        },
        bottomBar = {
            val isOpen = episode != null && state.earnedXp == null
            val needsWayThrough = isOpen && state.hasVoiceFailed && !state.hasHeardAll
            PinnedBar(hasAction = needsWayThrough || isOpen && state.hasHeardAll) {
                if (isOpen) {
                    FinishBar(
                        isReady = state.hasHeardAll,
                        announcement = "All lines heard. You can finish now.",
                        xp = xp,
                        saveError = state.saveError,
                        hapticsEnabled = state.hapticsEnabled,
                        onFinish = onComplete,
                    )
                }
                ErrorBar(state.audioError)
                if (needsWayThrough) {
                    WayThrough(
                        text = "Read the lines, then finish without sound.",
                        label = "Finish without sound",
                        saveError = state.saveError,
                        onFinish = onComplete,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
        },
        modifier = modifier,
    ) { padding ->
        if (state.isMissing) {
            ContentNotFound("This episode could not be opened.", onBack = onBack, modifier = Modifier.padding(padding))
            return@Scaffold
        }
        if (episode == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                Text("Loading DeutschRadio episode...", style = MaterialTheme.typography.bodyMedium)
            }
            return@Scaffold
        }
        state.earnedXp?.let {
            CompletedView(it, state.hapticsEnabled, onDone = onBack, modifier = Modifier.padding(padding))
            return@Scaffold
        }

        val totalLines = episode.lines.size
        val heardCount = episode.lines.indices.count { it in state.heardLines }
        val progress = heardCount.toFloat() / totalLines.coerceAtLeast(1)

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(Icons.Rounded.Radio, contentDescription = null, modifier = Modifier.size(28.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(episode.titleEnglish, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    "${episode.topic} · ~${episode.estimatedMinutes} min",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                        ExpressiveProgressBar(progress = progress, modifier = Modifier.fillMaxWidth())
                        GoalLine(
                            text = when {
                                state.hasHeardAll -> "All lines heard"
                                heardCount == 0 -> "Listen to every line to earn $xp XP"
                                else -> "$heardCount of ${count(totalLines, "line")} heard"
                            },
                            isReached = state.hasHeardAll,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(
                                onClick = onPrevLine,
                                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                            ) {
                                Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous line")
                            }
                            Spacer(Modifier.width(12.dp))
                            FilledTonalButton(
                                onClick = onTogglePlay,
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            ) {
                                Icon(if (state.isAutoPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(if (state.isAutoPlaying) "Pause Show" else "Play Show")
                            }
                            Spacer(Modifier.width(12.dp))
                            IconButton(
                                onClick = onNextLine,
                                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                            ) {
                                Icon(Icons.Rounded.SkipNext, contentDescription = "Next line")
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            TtsSpeed.entries.forEach { spd ->
                                FilterChip(
                                    selected = state.speed == spd,
                                    onClick = { onSelectSpeed(spd) },
                                    label = { Text(spd.label) },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                                )
                            }
                            FilterChip(
                                selected = state.hideGermanScript,
                                onClick = onToggleHideGerman,
                                label = { Text(if (state.hideGermanScript) "Show DE" else "Hide DE") },
                                leadingIcon = {
                                    Icon(
                                        if (state.hideGermanScript) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            )
                        }
                    }
                }
            }

            itemsIndexed(episode.lines, key = { idx, _ -> lineKey(idx) }) { idx, line ->
                val isActive = idx == state.activeLineIndex
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = when {
                        isActive -> MaterialTheme.colorScheme.secondaryContainer
                        line.isHost -> MaterialTheme.colorScheme.surfaceContainerHigh
                        else -> MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    border = BorderStroke(
                        width = if (isActive) 2.dp else 1.dp,
                        color = if (isActive) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onTapLine(idx) }
                        .semantics { if (isActive) stateDescription = "Current line" },
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (line.isHost) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                                contentColor = if (line.isHost) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            ) {
                                Text(
                                    if (line.isHost) "${line.speaker} (Host)" else line.speaker,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                            Icon(
                                Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = "Play ${line.speaker}",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        val weight = if (isActive) FontWeight.Bold else FontWeight.Normal
                        if (state.hideGermanScript) {
                            BlindGermanCaption(
                                text = line.german,
                                isHidden = idx !in state.peekedLineIndices,
                                textStyle = MaterialTheme.typography.bodyLarge,
                                fontWeight = weight,
                                onClick = { onTogglePeekLine(idx) },
                            )
                        } else {
                            Text(line.german, style = MaterialTheme.typography.bodyLarge, fontWeight = weight)
                        }
                        if (state.showTranslations) {
                            Text(line.english, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        line.focusNote?.let { note ->
                            Text("Focus: $note", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                        }
                    }
                }
            }

            if (episode.checkpoints.isNotEmpty()) {
                item {
                    Text(
                        "Listening Check",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.semantics { heading() },
                    )
                }
                episode.checkpoints.forEachIndexed { qIdx, q ->
                    item(key = "radio_q_$qIdx") {
                        val optionOrder = remember(episode.id, qIdx) {
                            q.options.indices.shuffled(Random("${episode.id}_$qIdx".hashCode()))
                        }
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(q.question, style = MaterialTheme.typography.titleSmall)
                                QuizOptions(
                                    options = q.options,
                                    correctIndex = q.correctIndex,
                                    explanation = q.explanation,
                                    pickedIndex = pickedAnswers[qIdx],
                                    hapticsEnabled = state.hapticsEnabled,
                                    onPick = { pickedAnswers[qIdx] = it },
                                    onAnswer = onAnswer,
                                    order = optionOrder,
                                )
                            }
                        }
                    }
                }
            }

            if (!state.hasHeardAll) {
                item {
                    KeepPlayingButton("Keep listening") {
                        scope.launch { listState.animateScrollToItem(0) }
                        onKeepListening()
                    }
                }
            }
        }
    }
}

/** The player card. */
private const val ITEMS_ABOVE_LINES = 1

private fun lineKey(index: Int): String = "line_$index"
