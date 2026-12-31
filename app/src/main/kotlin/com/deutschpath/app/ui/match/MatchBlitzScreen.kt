package com.deutschpath.app.ui.match

import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.deutschpath.app.ui.common.ErrorBar
import com.deutschpath.app.ui.practice.ScreenVoice
import com.deutschpath.core.domain.repository.CurriculumRepository
import com.deutschpath.core.domain.repository.FeedbackSound
import com.deutschpath.core.domain.repository.FeedbackSoundPlayer
import com.deutschpath.core.domain.repository.ProgressRepository
import com.deutschpath.core.domain.repository.SpeechSynthesizerEngine
import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.domain.repository.currentOrDefault
import com.deutschpath.core.model.TtsSpeed
import com.deutschpath.core.model.VocabEntry
import com.deutschpath.core.ui.components.AnswerOptionState
import com.deutschpath.core.ui.components.ExpressiveProgressBar
import com.deutschpath.core.ui.components.TactileTile
import com.deutschpath.core.ui.theme.LocalDeutschPathColors
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.util.Locale
import javax.inject.Inject
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class MatchPairItem(
    val id: String,
    val german: String,
    val english: String,
)

data class MatchBlitzUiState(
    val isLoading: Boolean = true,
    val isFinished: Boolean = false,
    val isPaused: Boolean = false,
    /** The round is being saved: it takes no more matches, and no new round replaces it. */
    val isSaving: Boolean = false,
    val remainingSeconds: Int = MATCH_BLITZ_SECONDS,
    val matchedPairs: Int = 0,
    val combo: Int = 0,
    val bestCombo: Int = 0,
    val personalBest: Int = 0,
    val boardPairs: List<MatchPairItem> = emptyList(),
    val leftOrder: List<MatchPairItem> = emptyList(),
    val rightOrder: List<MatchPairItem> = emptyList(),
    val matchedIds: Set<String> = emptySet(),
    val selectedGermanId: String? = null,
    val selectedEnglishId: String? = null,
    val mismatchFeedback: Boolean = false,
    val earnedXp: Int = 0,
    val hapticsEnabled: Boolean = false,
    val loadFailed: Boolean = false,
    val audioError: String? = null,
    val saveError: String? = null,
) {
    companion object {
        const val MATCH_BLITZ_SECONDS = 60
        const val BOARD_SIZE = 5
    }
}

@HiltViewModel
class MatchBlitzViewModel @Inject constructor(
    private val curriculumRepository: CurriculumRepository,
    private val progressRepository: ProgressRepository,
    ttsEngine: SpeechSynthesizerEngine,
    private val preferencesRepository: UserPreferencesRepository,
    private val feedbackSoundPlayer: FeedbackSoundPlayer,
) : ViewModel() {

    private val _uiState = MutableStateFlow(MatchBlitzUiState())
    val uiState: StateFlow<MatchBlitzUiState> = _uiState.asStateFlow()

    private val voice = ScreenVoice(ttsEngine)
    private var vocabPool: List<MatchPairItem> = emptyList()
    private var timerJob: Job? = null
    private var roundRecorded = false
    private var isPaused = false
    private var loadedUnitId: String? = null
    private var hasLoaded = false
    private var soundsEnabled = false
    private val rng = Random.Default

    init {
        viewModelScope.launch {
            voice.error.collect { error -> _uiState.update { it.copy(audioError = error) } }
        }
    }

    fun start(unitId: String?) {
        if (hasLoaded && loadedUnitId == unitId) return
        loadedUnitId = unitId
        hasLoaded = true
        _uiState.update { it.copy(isLoading = true, loadFailed = false) }
        viewModelScope.launch {
            val preferences = preferencesRepository.currentOrDefault()
            soundsEnabled = preferences.soundEffectsEnabled
            try {
                val allVocab = curriculumRepository.observeAllVocab().first()
                val filtered = if (unitId != null) allVocab.filter { it.unitId == unitId } else emptyList()
                val source = if (filtered.size >= MatchBlitzUiState.BOARD_SIZE + 1) filtered else allVocab
                val progress = progressRepository.observeUserProgress().first()
                vocabPool = deduplicateVocab(source)
                _uiState.update {
                    it.copy(
                        personalBest = progress.matchBlitzBestScore,
                        hapticsEnabled = preferences.hapticsEnabled,
                        isLoading = false,
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w("DeutschPath", "Match Blitz words failed to load", e)
                hasLoaded = false
                _uiState.update { it.copy(isLoading = false, loadFailed = true) }
                return@launch
            }
            if (vocabPool.isNotEmpty()) {
                startNewRound()
            }
        }
    }

    fun startNewRound() {
        if (_uiState.value.isSaving) return
        timerJob?.cancel()
        timerJob = null
        if (vocabPool.isEmpty()) {
            _uiState.update { it.copy(isLoading = false, isFinished = false, isPaused = false, boardPairs = emptyList()) }
            return
        }
        roundRecorded = false
        val board = pickBoard(vocabPool)
        _uiState.update {
            MatchBlitzUiState(
                isLoading = false,
                isFinished = false,
                isPaused = isPaused,
                remainingSeconds = MatchBlitzUiState.MATCH_BLITZ_SECONDS,
                matchedPairs = 0,
                combo = 0,
                bestCombo = 0,
                personalBest = it.personalBest,
                hapticsEnabled = it.hapticsEnabled,
                boardPairs = board,
                leftOrder = board.shuffled(rng),
                rightOrder = board.shuffled(rng),
            )
        }
        startTimer()
    }

    private fun startTimer() {
        val current = _uiState.value
        if (isPaused || current.isSaving || current.isFinished || current.boardPairs.isEmpty() || current.remainingSeconds <= 0) return
        timerJob = viewModelScope.launch {
            while (isActive) {
                delay(1_000L)
                var ended = false
                _uiState.update { state ->
                    if (state.isFinished) {
                        ended = true
                        state
                    } else {
                        val nextSec = (state.remainingSeconds - 1).coerceAtLeast(0)
                        if (nextSec == 0) {
                            ended = true
                            state.copy(remainingSeconds = 0, isFinished = true, isPaused = false)
                        } else {
                            state.copy(remainingSeconds = nextSec)
                        }
                    }
                }
                if (ended) {
                    recordRoundIfNeeded()
                    break
                }
            }
        }
    }

    fun onPause() {
        isPaused = true
        timerJob?.cancel()
        timerJob = null
        voice.stop()
        _uiState.update { if (it.isFinished || it.isLoading) it else it.copy(isPaused = true) }
    }

    fun onResume() {
        isPaused = false
        _uiState.update { if (it.isPaused) it.copy(isPaused = false) else it }
        if (timerJob?.isActive != true) {
            startTimer()
        }
    }

    fun selectGerman(pairId: String) {
        val current = _uiState.value
        if (current.isFinished || current.isPaused || current.isSaving || pairId in current.matchedIds) return
        current.boardPairs.firstOrNull { it.id == pairId }?.let {
            voice.speak(it.german, TtsSpeed.NORMAL)
        }
        evaluateSelection(germanId = pairId, englishId = current.selectedEnglishId)
    }

    fun selectEnglish(pairId: String) {
        val current = _uiState.value
        if (current.isFinished || current.isPaused || current.isSaving || pairId in current.matchedIds) return
        evaluateSelection(germanId = current.selectedGermanId, englishId = pairId)
    }

    private fun evaluateSelection(germanId: String?, englishId: String?) {
        if (germanId == null || englishId == null) {
            _uiState.update {
                it.copy(
                    selectedGermanId = germanId,
                    selectedEnglishId = englishId,
                    mismatchFeedback = false,
                )
            }
            return
        }
        if (soundsEnabled) {
            feedbackSoundPlayer.play(if (germanId == englishId) FeedbackSound.CORRECT else FeedbackSound.INCORRECT)
        }
        if (germanId == englishId) {
            var dealNextBoard = false
            _uiState.update { current ->
                val newMatched = current.matchedIds + germanId
                val newPairs = current.matchedPairs + 1
                val newCombo = current.combo + 1
                dealNextBoard = newMatched.size >= current.boardPairs.size && current.boardPairs.isNotEmpty()
                current.copy(
                    matchedIds = newMatched,
                    matchedPairs = newPairs,
                    combo = newCombo,
                    bestCombo = maxOf(current.bestCombo, newCombo),
                    personalBest = maxOf(current.personalBest, newPairs),
                    selectedGermanId = null,
                    selectedEnglishId = null,
                    mismatchFeedback = false,
                )
            }
            if (dealNextBoard && !_uiState.value.isFinished) {
                val nextBoard = pickBoard(vocabPool)
                _uiState.update {
                    it.copy(
                        boardPairs = nextBoard,
                        leftOrder = nextBoard.shuffled(rng),
                        rightOrder = nextBoard.shuffled(rng),
                        matchedIds = emptySet(),
                    )
                }
            }
        } else {
            _uiState.update {
                it.copy(
                    combo = 0,
                    selectedGermanId = null,
                    selectedEnglishId = null,
                    mismatchFeedback = true,
                )
            }
        }
    }

    fun finishEarly() {
        timerJob?.cancel()
        timerJob = null
        voice.stop()
        _uiState.update { it.copy(isFinished = true, isPaused = false) }
        recordRoundIfNeeded()
    }

    /** Leaving mid-round keeps the score. A failed save stays on the screen, so the learner can retry. */
    fun leave(onLeft: () -> Unit) {
        val current = _uiState.value
        if (current.isFinished || current.matchedPairs == 0) {
            onLeft()
            return
        }
        timerJob?.cancel()
        timerJob = null
        recordRoundIfNeeded(onSaved = onLeft)
    }

    fun retrySave() = recordRoundIfNeeded()

    private fun recordRoundIfNeeded(onSaved: () -> Unit = {}) {
        if (roundRecorded) return
        roundRecorded = true
        val current = _uiState.value
        val xp = (current.matchedPairs * 2 + current.bestCombo).coerceIn(0, 60)
        _uiState.update { it.copy(earnedXp = xp, saveError = null, isSaving = current.matchedPairs > 0) }
        if (current.matchedPairs == 0) return
        viewModelScope.launch {
            try {
                withContext(NonCancellable) {
                    progressRepository.recordMatchBlitzResult(
                        matchedPairs = current.matchedPairs,
                        xpEarned = xp,
                        epochDay = LocalDate.now().toEpochDay(),
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w("DeutschPath", "Match Blitz round was not saved", e)
                roundRecorded = false
                _uiState.update { it.copy(isFinished = true, isSaving = false, saveError = "Could not save this round.") }
                return@launch
            }
            // A round that the learner left stays closed until the screen is gone.
            _uiState.update { if (it.isFinished) it.copy(isSaving = false) else it }
            onSaved()
        }
    }

    private fun deduplicateVocab(entries: List<VocabEntry>): List<MatchPairItem> {
        val seenDe = mutableSetOf<String>()
        val seenEn = mutableSetOf<String>()
        return entries.mapNotNull { entry ->
            val deKey = entry.displayGerman.trim().lowercase(Locale.ROOT)
            val enKey = entry.english.trim().lowercase(Locale.ROOT)
            if (deKey.isEmpty() || enKey.isEmpty()) return@mapNotNull null
            if (!seenDe.add(deKey) || !seenEn.add(enKey)) return@mapNotNull null
            MatchPairItem(
                id = entry.id,
                german = entry.displayGerman,
                english = entry.english,
            )
        }
    }

    private fun pickBoard(pool: List<MatchPairItem>): List<MatchPairItem> {
        if (pool.isEmpty()) return emptyList()
        return pool.shuffled(rng).take(MatchBlitzUiState.BOARD_SIZE.coerceAtMost(pool.size))
    }
}

@Composable
fun MatchBlitzRoute(
    unitId: String?,
    onBack: () -> Unit,
    viewModel: MatchBlitzViewModel = hiltViewModel(),
) {
    LaunchedEffect(unitId) { viewModel.start(unitId) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> viewModel.onPause()
                Lifecycle.Event.ON_RESUME -> viewModel.onResume()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val leave = { viewModel.leave(onLeft = onBack) }
    BackHandler(enabled = !state.isFinished && state.matchedPairs > 0, onBack = leave)
    MatchBlitzScreen(
        state = state,
        onBack = leave,
        onSelectGerman = viewModel::selectGerman,
        onSelectEnglish = viewModel::selectEnglish,
        onPlayAgain = viewModel::startNewRound,
        onFinishEarly = viewModel::finishEarly,
        onRetryLoad = { viewModel.start(unitId) },
        onRetrySave = viewModel::retrySave,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MatchBlitzScreen(
    state: MatchBlitzUiState,
    onBack: () -> Unit,
    onSelectGerman: (String) -> Unit,
    onSelectEnglish: (String) -> Unit,
    onPlayAgain: () -> Unit,
    onFinishEarly: () -> Unit,
    modifier: Modifier = Modifier,
    onRetryLoad: () -> Unit = {},
    onRetrySave: () -> Unit = {},
) {
    val semantic = LocalDeutschPathColors.current
    val haptics = LocalHapticFeedback.current

    LaunchedEffect(state.matchedPairs) {
        if (state.hapticsEnabled && state.matchedPairs > 0) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
    LaunchedEffect(state.mismatchFeedback) {
        if (state.hapticsEnabled && state.mismatchFeedback) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        "Match Blitz",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { heading() },
                    )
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
                    if (!state.isFinished && !state.isLoading) {
                        OutlinedButton(
                            onClick = onFinishEarly,
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text("Finish")
                        }
                    }
                },
            )
        },
        bottomBar = { state.audioError?.let { ErrorBar(it) } },
        modifier = modifier,
    ) { padding ->
        if (state.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                Text("Shuffling German pairs...", style = MaterialTheme.typography.bodyMedium)
            }
            return@Scaffold
        }

        if (!state.isFinished && state.boardPairs.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        if (state.loadFailed) "Could not load your words." else "No vocabulary words loaded yet.",
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                    )
                    if (state.loadFailed) {
                        OutlinedButton(
                            onClick = onRetryLoad,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text("Try again")
                        }
                    }
                    Button(
                        onClick = onBack,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    ) {
                        Text("Back to Practice")
                    }
                }
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatChip(
                    icon = Icons.Rounded.Timer,
                    label = "${state.remainingSeconds}s",
                )
                StatChip(
                    icon = Icons.Rounded.Bolt,
                    label = "${state.matchedPairs} matched",
                )
                StatChip(
                    icon = Icons.Rounded.EmojiEvents,
                    label = "Best ${state.personalBest}",
                )
            }

            ExpressiveProgressBar(
                progress = state.remainingSeconds.toFloat() / MatchBlitzUiState.MATCH_BLITZ_SECONDS.toFloat(),
                color = if (state.remainingSeconds <= 10) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                modifier = Modifier.fillMaxWidth(),
            )

            if (state.isFinished) {
                val pairs = if (state.matchedPairs == 1) "1 pair matched" else "${state.matchedPairs} pairs matched"
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { paneTitle = "Round over. $pairs." },
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.Rounded.EmojiEvents, contentDescription = null, modifier = Modifier.size(40.dp))
                        Text(
                            if (state.remainingSeconds == 0) "Zeit ist um!" else "Runde beendet!",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.semantics { heading() },
                        )
                        Text(
                            "$pairs · Best combo ${state.bestCombo}×",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            "+${state.earnedXp} XP earned · Personal best: ${state.personalBest}",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        state.saveError?.let { err ->
                            Text(
                                err,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            )
                            OutlinedButton(
                                onClick = onRetrySave,
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            ) {
                                Text("Save again")
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Button(
                            onClick = onPlayAgain,
                            enabled = !state.isSaving,
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 52.dp),
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Play Again")
                        }
                        OutlinedButton(
                            onClick = onBack,
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text("Back to Practice")
                        }
                    }
                }
            } else {
                if (state.combo >= 2) {
                    Text(
                        "${state.combo}× combo!",
                        style = MaterialTheme.typography.labelLarge,
                        color = semantic.success,
                        fontWeight = FontWeight.Bold,
                    )
                }
                if (state.isPaused) {
                    Text(
                        "Paused — resume to continue the timer.",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                } else if (state.mismatchFeedback) {
                    Text(
                        "Not a match — try another pair.",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                } else {
                    Text(
                        "Tap matching German and English words as fast as you can!",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        state.leftOrder.forEach { pair ->
                            MatchWordTile(
                                text = pair.german,
                                isSelected = state.selectedGermanId == pair.id,
                                isMatched = pair.id in state.matchedIds,
                                isClosed = state.isPaused || state.isSaving,
                                onClick = { onSelectGerman(pair.id) },
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        state.rightOrder.forEach { pair ->
                            MatchWordTile(
                                text = pair.english,
                                isSelected = state.selectedEnglishId == pair.id,
                                isMatched = pair.id in state.matchedIds,
                                isClosed = state.isPaused || state.isSaving,
                                onClick = { onSelectEnglish(pair.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(4.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun MatchWordTile(
    text: String,
    isSelected: Boolean,
    isMatched: Boolean,
    isClosed: Boolean,
    onClick: () -> Unit,
) {
    TactileTile(
        text = text,
        state = when {
            isMatched -> AnswerOptionState.CORRECT
            isSelected -> AnswerOptionState.SELECTED
            else -> AnswerOptionState.IDLE
        },
        enabled = !isMatched && !isClosed,
        stateLabel = "Matched".takeIf { isMatched },
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 64.dp),
    )
}
