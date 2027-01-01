package com.deutschpath.app.ui.guidebook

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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.deutschpath.app.ui.common.ErrorBar
import com.deutschpath.app.ui.practice.ScreenVoice
import com.deutschpath.core.domain.repository.CurriculumRepository
import com.deutschpath.core.domain.repository.SpeechSynthesizerEngine
import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.domain.repository.currentOrDefault
import com.deutschpath.core.model.GrammarGuide
import com.deutschpath.core.model.VocabEntry
import com.deutschpath.core.ui.components.GenderPill
import com.deutschpath.core.ui.components.GrammarParadigmTable
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

data class GuidebookUiState(
    val guide: GrammarGuide? = null,
    val vocab: List<VocabEntry> = emptyList(),
    val audioError: String? = null,
)

@HiltViewModel
class UnitGuidebookViewModel @Inject constructor(
    private val curriculumRepository: CurriculumRepository,
    private val preferencesRepository: UserPreferencesRepository,
    ttsEngine: SpeechSynthesizerEngine,
) : ViewModel() {

    private val voice = ScreenVoice(ttsEngine)

    private val _uiState = MutableStateFlow(GuidebookUiState())
    val uiState: StateFlow<GuidebookUiState> = _uiState.asStateFlow()
    private var loadJob: Job? = null

    fun load(unitId: String) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            combine(
                curriculumRepository.observeGrammarGuide(unitId),
                curriculumRepository.observeVocabForUnit(unitId),
                voice.error,
            ) { guide, vocab, audioError ->
                GuidebookUiState(guide = guide, vocab = vocab, audioError = audioError)
            }.collect { _uiState.value = it }
        }
    }

    fun speak(text: String) {
        viewModelScope.launch {
            voice.speak(text, preferencesRepository.currentOrDefault().defaultTtsSpeed)
        }
    }

    fun stopAudio() {
        voice.stop()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UnitGuidebookRoute(
    unitId: String,
    onBack: () -> Unit,
    viewModel: UnitGuidebookViewModel = hiltViewModel(),
) {
    LaunchedEffect(unitId) { viewModel.load(unitId) }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { viewModel.stopAudio() }
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(state.guide?.title ?: "Unit Guidebook", modifier = Modifier.semantics { heading() }) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        bottomBar = { ErrorBar(state.audioError) },
    ) { padding ->
        val guide = state.guide
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (guide != null) {
                item {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Learning Objectives", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                            guide.objectives.forEach { obj ->
                                Text("• $obj", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
                items(guide.explanationBlocks) { paragraph ->
                    Text(
                        text = paragraph,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
                items(guide.tables) { table ->
                    GrammarParadigmTable(table = table)
                }
                item {
                    Text("Key Examples", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                }
                items(guide.keyExamples) { ex ->
                    Surface(
                        onClick = { viewModel.speak(ex.german) },
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = "Hear ${ex.german}",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(ex.german, style = MaterialTheme.typography.titleSmall)
                                Text(ex.english, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                ex.note?.let { note ->
                                    Text(note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                                }
                            }
                        }
                    }
                }
            }

            if (state.vocab.isNotEmpty()) {
                item {
                    Text(
                        "Unit Vocabulary (${state.vocab.size})",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.semantics { heading() },
                    )
                }
                items(state.vocab, key = { it.id }) { word ->
                    Surface(
                        onClick = { viewModel.speak(word.displayGerman) },
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            GenderPill(word.article)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(word.german, style = MaterialTheme.typography.titleSmall)
                                Text("${word.english} · ${word.ipa}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                word.plural?.let { plural ->
                                    Text("Plural: $plural", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Icon(
                                Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = "Pronounce ${word.displayGerman}",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
    }
}
