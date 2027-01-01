package com.deutschpath.app.ui.story

import android.util.Log
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.deutschpath.app.ui.common.CompleteButton
import com.deutschpath.app.ui.common.CompletedView
import com.deutschpath.app.ui.common.ContentNotFound
import com.deutschpath.app.ui.common.ErrorBar
import com.deutschpath.app.ui.common.KEY_EARNED_XP
import com.deutschpath.app.ui.common.QuizOptions
import com.deutschpath.app.ui.common.STORAGE_HINT
import com.deutschpath.core.domain.repository.CurriculumRepository
import com.deutschpath.core.domain.repository.FeedbackSound
import com.deutschpath.core.domain.repository.FeedbackSoundPlayer
import com.deutschpath.core.domain.repository.ProgressRepository
import com.deutschpath.core.domain.repository.SpeechSynthesizerEngine
import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.domain.repository.currentOrDefault
import com.deutschpath.core.model.StoryDialogue
import com.deutschpath.core.model.TtsState
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class StoryReaderUiState(
    val story: StoryDialogue? = null,
    val isMissing: Boolean = false,
    val isCompleted: Boolean = false,
    val audioError: String? = null,
    val saveError: String? = null,
    val earnedXp: Int? = null,
    val hapticsEnabled: Boolean = false,
)

@HiltViewModel
class StoryReaderViewModel @Inject constructor(
    private val curriculumRepository: CurriculumRepository,
    private val progressRepository: ProgressRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val ttsEngine: SpeechSynthesizerEngine,
    private val feedbackSoundPlayer: FeedbackSoundPlayer,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    private val _uiState = MutableStateFlow(StoryReaderUiState(earnedXp = savedState[KEY_EARNED_XP]))
    val uiState: StateFlow<StoryReaderUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    /** From the tap that completes the story, so that nothing talks over the result. */
    private var isCompleting = false
    private var soundsEnabled = false

    init {
        viewModelScope.launch {
            ttsEngine.state.collect { tts ->
                _uiState.update { it.copy(audioError = (tts as? TtsState.Error)?.message) }
            }
        }
    }

    fun load(storyId: String) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val preferences = preferencesRepository.currentOrDefault()
            soundsEnabled = preferences.soundEffectsEnabled
            _uiState.update { it.copy(hapticsEnabled = preferences.hapticsEnabled) }
            combine(
                curriculumRepository.observeStory(storyId),
                progressRepository.observeCompletedStoryIds(),
            ) { story, completedIds ->
                story to (storyId in completedIds)
            }.catch { e ->
                Log.w("DeutschPath", "Story $storyId failed to load", e)
                _uiState.update { it.copy(isMissing = it.story == null) }
            }.collect { (story, isDone) ->
                _uiState.update { it.copy(story = story, isMissing = story == null, isCompleted = isDone) }
            }
        }
    }

    fun speak(text: String) {
        if (isCompleting) return
        viewModelScope.launch {
            ttsEngine.speak(text, preferencesRepository.currentOrDefault().defaultTtsSpeed)
        }
    }

    fun stopAudio() {
        ttsEngine.stop()
    }

    fun playAnswerSound(isCorrect: Boolean) {
        if (soundsEnabled) feedbackSoundPlayer.play(if (isCorrect) FeedbackSound.CORRECT else FeedbackSound.INCORRECT)
    }

    fun completeStory() {
        val current = _uiState.value.story ?: return
        if (isCompleting) return
        isCompleting = true
        _uiState.update { it.copy(saveError = null) }
        stopAudio()
        viewModelScope.launch {
            try {
                // Leaving the screen must not throw away a story the learner has already finished.
                val earnedXp = withContext(NonCancellable) {
                    progressRepository.recordStoryCompletion(
                        storyId = current.id,
                        xpEarned = current.xpReward,
                        epochDay = LocalDate.now().toEpochDay(),
                    )
                }
                savedState[KEY_EARNED_XP] = earnedXp
                _uiState.update { it.copy(earnedXp = earnedXp) }
                // Not on the next screen, when the learner has left meanwhile.
                if (isActive && soundsEnabled) feedbackSoundPlayer.play(FeedbackSound.LESSON_COMPLETE)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w("DeutschPath", "Story completion was not saved", e)
                isCompleting = false
                _uiState.update { it.copy(saveError = "Could not save your story. $STORAGE_HINT") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoryReaderRoute(
    storyId: String,
    onBack: () -> Unit,
    viewModel: StoryReaderViewModel = hiltViewModel(),
) {
    LaunchedEffect(storyId) { viewModel.load(storyId) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) viewModel.stopAudio()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showTranslations by rememberSaveable(storyId) { mutableStateOf(true) }
    val pickedAnswers = rememberSaveable(
        storyId,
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

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(state.story?.titleGerman ?: "Story", modifier = Modifier.semantics { heading() }) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showTranslations = !showTranslations },
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Translate,
                            contentDescription = if (showTranslations) "Hide English translations" else "Show English translations",
                        )
                    }
                },
            )
        },
        bottomBar = { ErrorBar(state.audioError) },
    ) { padding ->
        val data = state.story
        if (data == null) {
            if (state.isMissing) {
                ContentNotFound("This story could not be opened.", onBack = onBack, modifier = Modifier.padding(padding))
            }
            return@Scaffold
        }
        state.earnedXp?.let {
            CompletedView(it, state.hapticsEnabled, onDone = onBack, modifier = Modifier.padding(padding))
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(data.titleEnglish, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    Text(data.setting, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(data.lines) { line ->
                Surface(
                    onClick = { viewModel.speak(line.german) },
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = line.speaker,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Icon(
                                Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = "Listen to ${line.speaker}",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Text(line.german, style = MaterialTheme.typography.bodyLarge)
                        if (showTranslations) {
                            Text(line.english, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        line.grammarNote?.let { note ->
                            Text(
                                text = "Grammar note: $note",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        }
                    }
                }
            }

            item {
                Text(
                    "Comprehension Check",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() },
                )
            }
            data.questions.forEachIndexed { qIdx, q ->
                item(key = "q_$qIdx") {
                    val optionOrder = remember(data.id, qIdx) {
                        q.options.indices.shuffled(Random("${data.id}_$qIdx".hashCode()))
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
                                onAnswer = viewModel::playAnswerSound,
                                order = optionOrder,
                            )
                        }
                    }
                }
            }

            item {
                val unanswered = data.questions.size - pickedAnswers.size
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (unanswered > 0) {
                        val questions = if (data.questions.size == 1) "question" else "questions"
                        Text(
                            "Answer the comprehension $questions to finish. $unanswered to go.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    CompleteButton(
                        label = if (state.isCompleted) {
                            "Re-read complete (+${ProgressRepository.REPLAY_STORY_XP} XP)"
                        } else {
                            "Complete Story (+${data.xpReward} XP)"
                        },
                        saveError = state.saveError,
                        onClick = viewModel::completeStory,
                        enabled = unanswered <= 0,
                    )
                }
            }
        }
    }
}
