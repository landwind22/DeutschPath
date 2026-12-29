package com.deutschpath.app.ui.story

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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Translate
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.deutschpath.core.domain.repository.CurriculumRepository
import com.deutschpath.core.domain.repository.ProgressRepository
import com.deutschpath.core.domain.repository.SpeechSynthesizerEngine
import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.domain.repository.currentOrDefault
import com.deutschpath.core.model.StoryDialogue
import com.deutschpath.core.ui.theme.LocalDeutschPathColors
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

@HiltViewModel
class StoryReaderViewModel @Inject constructor(
    private val curriculumRepository: CurriculumRepository,
    private val progressRepository: ProgressRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val ttsEngine: SpeechSynthesizerEngine,
) : ViewModel() {

    private val _story = MutableStateFlow<StoryDialogue?>(null)
    val story: StateFlow<StoryDialogue?> = _story.asStateFlow()

    private val _completed = MutableStateFlow(false)
    val completed: StateFlow<Boolean> = _completed.asStateFlow()

    private var loadJob: Job? = null
    private var isCompleting = false

    fun load(storyId: String) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            combine(
                curriculumRepository.observeStory(storyId),
                progressRepository.observeCompletedStoryIds(),
            ) { story, completedIds ->
                story to (storyId in completedIds)
            }.collect { (story, isDone) ->
                _story.value = story
                _completed.value = isDone
            }
        }
    }

    fun speak(text: String) {
        viewModelScope.launch {
            ttsEngine.speak(text, preferencesRepository.currentOrDefault().defaultTtsSpeed)
        }
    }

    fun stopAudio() {
        ttsEngine.stop()
    }

    fun completeStory(onDone: () -> Unit) {
        val current = _story.value ?: return
        if (isCompleting) return
        isCompleting = true
        viewModelScope.launch {
            try {
                progressRepository.recordStoryCompletion(
                    storyId = current.id,
                    xpEarned = current.xpReward,
                    epochDay = LocalDate.now().toEpochDay(),
                )
                onDone()
            } catch (ce: CancellationException) {
                throw ce
            } finally {
                isCompleting = false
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
    DisposableEffect(Unit) {
        onDispose { viewModel.stopAudio() }
    }
    val story by viewModel.story.collectAsStateWithLifecycle()
    val completed by viewModel.completed.collectAsStateWithLifecycle()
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
    val semantic = LocalDeutschPathColors.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(story?.titleGerman ?: "Story") },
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
    ) { padding ->
        val data = story
        if (data == null) return@Scaffold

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
                Text("Comprehension Check", style = MaterialTheme.typography.titleLarge)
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
                            optionOrder.forEach { optIdx ->
                                val opt = q.options[optIdx]
                                val picked = pickedAnswers[qIdx]
                                val isSelected = picked == optIdx
                                OutlinedButton(
                                    onClick = { pickedAnswers[qIdx] = optIdx },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp),
                                ) {
                                    Text(
                                        text = opt,
                                        color = when {
                                            isSelected && optIdx == q.correctIndex -> semantic.success
                                            isSelected -> MaterialTheme.colorScheme.error
                                            else -> MaterialTheme.colorScheme.onSurface
                                        },
                                    )
                                }
                            }
                            if (pickedAnswers[qIdx] != null) {
                                Text(q.explanation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            item {
                Button(
                    onClick = { viewModel.completeStory(onBack) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 52.dp),
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null)
                    Text(
                        if (completed) {
                            " Re-read complete (+${ProgressRepository.REPLAY_STORY_XP} XP)"
                        } else {
                            " Complete Story (+${data.xpReward} XP)"
                        },
                    )
                }
            }
        }
    }
}
