package com.deutschpath.app.ui.practice

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Spellcheck
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.deutschpath.core.domain.repository.CurriculumRepository
import com.deutschpath.core.domain.repository.LocalAiTutorEngine
import com.deutschpath.core.domain.repository.LocalAudioShadowRecorder
import com.deutschpath.core.domain.repository.ProgressRepository
import com.deutschpath.core.domain.repository.SpeechRecognizerEngine
import com.deutschpath.core.domain.repository.SpeechSynthesizerEngine
import com.deutschpath.core.domain.usecase.EvaluateSpeechAttemptUseCase
import com.deutschpath.core.model.PronunciationResult
import com.deutschpath.core.model.RoleplayScenario
import com.deutschpath.core.model.StoryDialogue
import com.deutschpath.core.model.SttState
import com.deutschpath.core.model.TtsSpeed
import com.deutschpath.core.model.TtsState
import com.deutschpath.core.ui.components.AudioControlsRow
import com.deutschpath.core.ui.components.LiveWaveformMeter
import com.deutschpath.core.ui.components.PronunciationFeedbackCard
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ShadowPhrase(
    val id: String,
    val german: String,
    val english: String,
    val ipa: String,
    val focus: String,
)

private val shadowDrills = listOf(
    ShadowPhrase("s1", "Ich möchte einen Kaffee, bitte.", "I would like a coffee, please.", "[ɪç ˈmœçtə ˈaɪ̯nən ˈkafe ˈbɪtə]", "Soft 'ch' & rounded 'ö'"),
    ShadowPhrase("s2", "Vielen Dank und tschüss!", "Many thanks and bye!", "[ˈfiːlən daŋk ʊnt tʃʏs]", "v='f' & rounded 'ü'"),
    ShadowPhrase("s3", "Entschuldigung, wo ist der Bahnhof?", "Excuse me, where is the station?", "[ɛntˈʃʊldɪɡʊŋ voː ɪst deːɐ̯ ˈbaːnhoːf]", "sch='sh' & w='v'"),
    ShadowPhrase("s4", "Wir haben zwei Kinder und zwölf Bücher.", "We have two children and twelve books.", "[viːɐ̯ ˈhaːbn̩ tsvaɪ̯ ˈkɪndɐ ʊnt tsvœlf ˈbyːçɐ]", "z='ts', 'ei', 'ö', 'ü'"),
    ShadowPhrase("s5", "Heute scheint die Sonne sehr schön.", "Today the sun is shining very nicely.", "[ˈhɔɪ̯tə ʃaɪ̯nt diː ˈzɔnə zeːɐ̯ ʃøːn]", "V2 word order & 'eu'/'ö'"),
)

data class PracticeUiState(
    val stories: List<StoryDialogue> = emptyList(),
    val completedStoryIds: Set<String> = emptySet(),
    val scenarios: List<RoleplayScenario> = emptyList(),
    val ttsSpeaking: Boolean = false,
    val sttState: SttState = SttState.Idle,
    val activeTtsEngine: String = "",
    val activeSttEngine: String = "",
    val activeAiBackend: String = "",
    val isShadowRecording: Boolean = false,
    val shadowRms: Float = 0f,
    val hasShadowRecording: Boolean = false,
    val pronunciationResult: PronunciationResult? = null,
)

@HiltViewModel
class PracticeViewModel @Inject constructor(
    curriculumRepository: CurriculumRepository,
    progressRepository: ProgressRepository,
    private val aiTutorEngine: LocalAiTutorEngine,
    private val ttsEngine: SpeechSynthesizerEngine,
    private val sttEngine: SpeechRecognizerEngine,
    private val shadowRecorder: LocalAudioShadowRecorder,
    private val evaluateSpeechAttempt: EvaluateSpeechAttemptUseCase,
) : ViewModel() {

    private val pronunciationFlow = MutableStateFlow<PronunciationResult?>(null)
    private var currentPhrase: ShadowPhrase = shadowDrills.first()
    private var awaitingSttResult = false

    init {
        viewModelScope.launch {
            sttEngine.state.collect { stt ->
                when (stt) {
                    is SttState.Result -> {
                        if (!awaitingSttResult) return@collect
                        awaitingSttResult = false
                        pronunciationFlow.value = evaluateSpeechAttempt(
                            targetGerman = currentPhrase.german,
                            transcript = stt.transcript,
                            todayEpochDay = LocalDate.now().toEpochDay(),
                        )
                    }
                    is SttState.Error -> awaitingSttResult = false
                    else -> Unit
                }
            }
        }
    }

    val uiState: StateFlow<PracticeUiState> = combine(
        combine(
            curriculumRepository.observeStories(),
            progressRepository.observeCompletedStoryIds(),
        ) { stories, completed -> stories to completed },
        ttsEngine.state,
        sttEngine.state,
        combine(
            shadowRecorder.isRecording,
            shadowRecorder.rmsLevel,
            shadowRecorder.hasRecording,
        ) { rec, rms, has -> Triple(rec, rms, has) },
        combine(
            pronunciationFlow,
            aiTutorEngine.capabilities,
            ttsEngine.activeEngineName,
            sttEngine.activeEngineName,
        ) { result, caps, ttsName, sttName ->
            PracticeMeta(
                pronunciationResult = result,
                activeAiBackend = caps.activeBackend.label,
                activeTtsEngine = ttsName,
                activeSttEngine = sttName,
            )
        },
    ) { storyPair, tts, stt, shadow, meta ->
        PracticeUiState(
            stories = storyPair.first,
            completedStoryIds = storyPair.second,
            scenarios = aiTutorEngine.roleplayScenarios(),
            ttsSpeaking = tts is TtsState.Speaking,
            sttState = stt,
            isShadowRecording = shadow.first,
            shadowRms = shadow.second,
            hasShadowRecording = shadow.third,
            pronunciationResult = meta.pronunciationResult,
            activeAiBackend = meta.activeAiBackend,
            activeTtsEngine = meta.activeTtsEngine,
            activeSttEngine = meta.activeSttEngine,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PracticeUiState())

    private data class PracticeMeta(
        val pronunciationResult: PronunciationResult?,
        val activeAiBackend: String,
        val activeTtsEngine: String,
        val activeSttEngine: String,
    )

    fun selectPhrase(phrase: ShadowPhrase) {
        if (currentPhrase.id == phrase.id) return
        if (awaitingSttResult || uiState.value.sttState is SttState.Listening) {
            awaitingSttResult = false
            sttEngine.reset()
        }
        currentPhrase = phrase
        pronunciationFlow.value = null
    }

    fun speak(text: String, speed: TtsSpeed) {
        ttsEngine.speak(text, speed)
    }

    fun toggleStt() {
        if (uiState.value.sttState is SttState.Listening) {
            awaitingSttResult = false
            sttEngine.stopListening()
        } else {
            shadowRecorder.stopRecording()
            awaitingSttResult = true
            sttEngine.startListening()
        }
    }

    fun toggleShadowRecord() {
        if (shadowRecorder.isRecording.value) {
            shadowRecorder.stopRecording()
        } else {
            awaitingSttResult = false
            sttEngine.stopListening()
            shadowRecorder.startRecording()
        }
    }

    fun playShadowRecording() {
        shadowRecorder.playLastRecording()
    }

    fun stopAll() {
        awaitingSttResult = false
        ttsEngine.stop()
        sttEngine.reset()
        shadowRecorder.stopRecording()
        shadowRecorder.stopPlayback()
    }
}

@Composable
fun PracticeRoute(
    onOpenStory: (storyId: String) -> Unit,
    onOpenRoleplay: (scenarioId: String) -> Unit,
    viewModel: PracticeViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var selectedIdx by rememberSaveable { mutableIntStateOf(0) }
    var micDeniedMessage by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedPhrase = shadowDrills[selectedIdx]

    LaunchedEffect(selectedIdx) {
        viewModel.selectPhrase(shadowDrills[selectedIdx])
    }

    DisposableEffect(Unit) {
        onDispose { viewModel.stopAll() }
    }

    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            micDeniedMessage = null
            viewModel.toggleStt()
        } else {
            micDeniedMessage = "Microphone permission denied. Enable it in App Settings to score your speech."
        }
    }

    val shadowMicLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            micDeniedMessage = null
            viewModel.toggleShadowRecord()
        } else {
            micDeniedMessage = "Microphone permission denied. Enable it in App Settings to record shadowing audio."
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
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Practice Hub", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Speaking lab, stories & offline AI tutor (${state.activeAiBackend})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Speaking & Shadowing Lab", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "TTS: ${state.activeTtsEngine} · STT: ${state.activeSttEngine}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(shadowDrills.size) { idx ->
                            FilterChip(
                                selected = selectedIdx == idx,
                                onClick = {
                                    selectedIdx = idx
                                    viewModel.selectPhrase(shadowDrills[idx])
                                },
                                label = { Text("Drill ${idx + 1}") },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            )
                        }
                    }

                    Text(selectedPhrase.german, style = MaterialTheme.typography.titleLarge)
                    Text(selectedPhrase.ipa, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    Text("${selectedPhrase.english} · Focus: ${selectedPhrase.focus}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                    AudioControlsRow(
                        onPlayNormal = { viewModel.speak(selectedPhrase.german, TtsSpeed.NORMAL) },
                        onPlaySlow = { viewModel.speak(selectedPhrase.german, TtsSpeed.SLOW) },
                        isPlaying = state.ttsSpeaking,
                    )

                    val isListening = state.sttState is SttState.Listening
                    val activeRms = when {
                        state.isShadowRecording -> state.shadowRms
                        state.sttState is SttState.Listening -> ((state.sttState as SttState.Listening).rmsDb / 10f).coerceIn(0f, 1f)
                        else -> 0f
                    }
                    LiveWaveformMeter(
                        rmsLevel = activeRms,
                        isRecording = isListening || state.isShadowRecording,
                    )

                    if (state.sttState is SttState.Error) {
                        Text(
                            (state.sttState as SttState.Error).message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    micDeniedMessage?.let { msg ->
                        Text(
                            msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO,
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    micDeniedMessage = null
                                    viewModel.toggleStt()
                                } else {
                                    micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp),
                        ) {
                            Icon(if (isListening) Icons.Rounded.Stop else Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isListening) "Stop" else "Score Speech")
                        }
                        OutlinedButton(
                            onClick = {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO,
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    micDeniedMessage = null
                                    viewModel.toggleShadowRecord()
                                } else {
                                    shadowMicLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp),
                        ) {
                            Icon(if (state.isShadowRecording) Icons.Rounded.Stop else Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (state.isShadowRecording) "Stop rec" else "Shadow Rec")
                        }
                    }

                    if (state.hasShadowRecording) {
                        OutlinedButton(
                            onClick = viewModel::playShadowRecording,
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Replay your recording")
                        }
                    }

                    state.pronunciationResult?.let { result ->
                        PronunciationFeedbackCard(result = result)
                    }
                }
            }
        }

        item {
            Surface(
                onClick = { onOpenRoleplay("free_tutor") },
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(Icons.Rounded.Spellcheck, contentDescription = null, modifier = Modifier.size(28.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Sentence Grammar Checker", style = MaterialTheme.typography.titleMedium)
                        Text("Check noun gender, accusative case, sein/haben & V2 word order offline.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        item {
            Text("Interactive Roleplay Dialogues", style = MaterialTheme.typography.titleLarge)
        }
        items(state.scenarios, key = { it.id }) { scenario ->
            Surface(
                onClick = { onOpenRoleplay(scenario.id) },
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
                    Icon(Icons.Rounded.Forum, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(scenario.titleGerman, style = MaterialTheme.typography.titleSmall)
                        Text("${scenario.title} · ${scenario.cefrLevel.code}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(4.dp))
            Text("Reading Stories", style = MaterialTheme.typography.titleLarge)
        }
        items(state.stories, key = { it.id }) { story ->
            val isCompleted = story.id in state.completedStoryIds
            Surface(
                onClick = { onOpenStory(story.id) },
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
                    Icon(Icons.Rounded.AutoStories, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(story.titleGerman, style = MaterialTheme.typography.titleSmall)
                        Text("${story.titleEnglish} · +${story.xpReward} XP", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (isCompleted) {
                        Icon(
                            Icons.Rounded.CheckCircle,
                            contentDescription = "Story completed",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}
