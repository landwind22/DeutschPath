package com.deutschpath.app.ui.match

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import com.deutschpath.core.domain.repository.CurriculumRepository
import com.deutschpath.core.domain.repository.ProgressRepository
import com.deutschpath.core.domain.repository.SpeechSynthesizerEngine
import com.deutschpath.core.model.TtsSpeed
import com.deutschpath.core.model.VocabEntry
import com.deutschpath.core.ui.components.ExpressiveProgressBar
import com.deutschpath.core.ui.theme.LocalDeutschPathColors
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.util.Locale
import javax.inject.Inject
import kotlin.random.Random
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
    private val ttsEngine: SpeechSynthesizerEngine,
) : ViewModel() {

    private val _uiState = MutableStateFlow(MatchBlitzUiState())
    val uiState: StateFlow<MatchBlitzUiState> = _uiState.asStateFlow()

    private var vocabPool: List<MatchPairItem> = emptyList()
    private var timerJob: Job? = null
    private var roundRecorded = false
    private var isPaused = false
    private var loadedUnitId: String? = null
    private var hasLoaded = false
    private val rng = Random.Default

    fun start(unitId: String?) {
        if (hasLoaded && loadedUnitId == unitId) return
        loadedUnitId = unitId
        hasLoaded = true
        viewModelScope.launch {
            val allVocab = curriculumRepository.observeAllVocab().first()
            val filtered = if (unitId != null) allVocab.filter { it.unitId == unitId } else emptyList()
            val source = if (filtered.size >= MatchBlitzUiState.BOARD_SIZE + 1) filtered else allVocab
            val progress = progressRepository.observeUserProgress().first()
            vocabPool = deduplicateVocab(source)
            _uiState.update { it.copy(personalBest = progress.matchBlitzBestScore, isLoading = false) }
            if (vocabPool.isNotEmpty()) {
                startNewRound()
            }
        }
    }

    fun startNewRound() {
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
                boardPairs = board,
                leftOrder = board.shuffled(rng),
                rightOrder = board.shuffled(rng),
            )
        }
        startTimer()
    }

    private fun startTimer() {
        val current = _uiState.value
        if (isPaused || current.isFinished || current.boardPairs.isEmpty() || current.remainingSeconds <= 0) return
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
        ttsEngine.stop()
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
        if (current.isFinished || current.isPaused || pairId in current.matchedIds) return
        current.boardPairs.firstOrNull { it.id == pairId }?.let {
            ttsEngine.speak(it.german, TtsSpeed.NORMAL)
        }
        evaluateSelection(germanId = pairId, englishId = current.selectedEnglishId)
    }

    fun selectEnglish(pairId: String) {
        val current = _uiState.value
        if (current.isFinished || current.isPaused || pairId in current.matchedIds) return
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
        ttsEngine.stop()
        _uiState.update { it.copy(isFinished = true, isPaused = false) }
        recordRoundIfNeeded()
    }

    private fun recordRoundIfNeeded() {
        if (roundRecorded) return
        roundRecorded = true
        val current = _uiState.value
        val xp = (current.matchedPairs * 2 + current.bestCombo).coerceIn(0, 60)
        _uiState.update { it.copy(earnedXp = xp) }
        if (current.matchedPairs > 0) {
            viewModelScope.launch {
                withContext(NonCancellable) {
                    progressRepository.recordMatchBlitzResult(
                        matchedPairs = current.matchedPairs,
                        xpEarned = xp,
                        epochDay = LocalDate.now().toEpochDay(),
                    )
                }
            }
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

    override fun onCleared() {
        timerJob?.cancel()
        ttsEngine.stop()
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
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.onPause()
        }
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    MatchBlitzScreen(
        state = state,
        onBack = onBack,
        onSelectGerman = viewModel::selectGerman,
        onSelectEnglish = viewModel::selectEnglish,
        onPlayAgain = viewModel::startNewRound,
        onFinishEarly = viewModel::finishEarly,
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
) {
    val semantic = LocalDeutschPathColors.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Match Blitz", style = MaterialTheme.typography.titleMedium) },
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
                        "No vocabulary words loaded yet.",
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                    )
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatChip(
                    icon = Icons.Rounded.Timer,
                    label = "${state.remainingSeconds}s",
                    modifier = Modifier.weight(1f),
                )
                StatChip(
                    icon = Icons.Rounded.Bolt,
                    label = "${state.matchedPairs} matched",
                    modifier = Modifier.weight(1f),
                )
                StatChip(
                    icon = Icons.Rounded.EmojiEvents,
                    label = "Best ${state.personalBest}",
                    modifier = Modifier.weight(1f),
                )
            }

            ExpressiveProgressBar(
                progress = state.remainingSeconds.toFloat() / MatchBlitzUiState.MATCH_BLITZ_SECONDS.toFloat(),
                color = if (state.remainingSeconds <= 10) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                modifier = Modifier.fillMaxWidth(),
            )

            if (state.isFinished) {
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.Rounded.EmojiEvents, contentDescription = null, modifier = Modifier.size(40.dp))
                        Text("Zeit ist um!", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text(
                            "${state.matchedPairs} pairs matched · Best combo ${state.bestCombo}×",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            "+${state.earnedXp} XP earned · Personal best: ${state.personalBest}",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Spacer(Modifier.height(6.dp))
                        Button(
                            onClick = onPlayAgain,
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
                                isPaused = state.isPaused,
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
                                isPaused = state.isPaused,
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
    isPaused: Boolean,
    onClick: () -> Unit,
) {
    val semantic = LocalDeutschPathColors.current
    Surface(
        onClick = onClick,
        enabled = !isMatched && !isPaused,
        shape = MaterialTheme.shapes.medium,
        color = when {
            isMatched -> semantic.successContainer.copy(alpha = 0.55f)
            isSelected -> MaterialTheme.colorScheme.primaryContainer
            else -> MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = if (isSelected) 2.dp else 1.dp,
            color = when {
                isMatched -> semantic.success
                isSelected -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.outlineVariant
            },
        ),
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 64.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                color = if (isMatched) semantic.onSuccessContainer else MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
        }
    }
}
