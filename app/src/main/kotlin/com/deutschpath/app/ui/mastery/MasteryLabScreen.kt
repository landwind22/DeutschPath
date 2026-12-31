package com.deutschpath.app.ui.mastery

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.deutschpath.app.ui.practice.MicDeniedNotice
import com.deutschpath.app.ui.practice.SpeakingErrorText
import com.deutschpath.app.ui.practice.SpeakingScoreCard
import com.deutschpath.app.ui.practice.hasMicPermission
import com.deutschpath.core.domain.mastery.FalseFriendEntry
import com.deutschpath.core.domain.mastery.GermanMasteryCompendium
import com.deutschpath.core.domain.mastery.NativeExpressionEntry
import com.deutschpath.core.domain.mastery.SpeakingSprintPrompt
import com.deutschpath.core.domain.repository.SpeechRecognizerEngine
import com.deutschpath.core.domain.repository.SpeechSynthesizerEngine
import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.domain.usecase.EvaluateSpeechAttemptUseCase
import com.deutschpath.core.model.CefrLevel
import com.deutschpath.core.model.PronunciationResult
import com.deutschpath.core.model.SttState
import com.deutschpath.core.model.TtsSpeed
import com.deutschpath.core.model.TtsState
import com.deutschpath.core.ui.components.AudioControlsRow
import com.deutschpath.core.ui.components.GrammarParadigmTable
import com.deutschpath.core.ui.components.LiveWaveformMeter
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MasteryLabUiState(
    val isSpeaking: Boolean = false,
    val activeTtsEngine: String = "",
    val sttState: SttState = SttState.Idle,
    val activeSttEngine: String = "",
    val pronunciationResult: PronunciationResult? = null,
    val defaultSpeed: TtsSpeed = TtsSpeed.NORMAL,
)

@HiltViewModel
class MasteryLabViewModel @Inject constructor(
    private val ttsEngine: SpeechSynthesizerEngine,
    private val sttEngine: SpeechRecognizerEngine,
    private val evaluateSpeechAttempt: EvaluateSpeechAttemptUseCase,
    preferencesRepository: UserPreferencesRepository,
) : ViewModel() {

    private val pronunciationFlow = MutableStateFlow<PronunciationResult?>(null)
    private var currentPrompt: SpeakingSprintPrompt = GermanMasteryCompendium.speakingSprintPrompts.first()
    private var awaitingSttResult = false

    init {
        viewModelScope.launch {
            sttEngine.state.collect { stt ->
                when (stt) {
                    is SttState.Result -> {
                        if (!awaitingSttResult) return@collect
                        awaitingSttResult = false
                        pronunciationFlow.value = evaluateSpeechAttempt(
                            targetGerman = currentPrompt.germanTarget,
                            transcript = stt.transcript,
                            todayEpochDay = LocalDate.now().toEpochDay(),
                            wordTimestamps = stt.wordTimestamps,
                        )
                    }
                    is SttState.Error -> awaitingSttResult = false
                    else -> Unit
                }
            }
        }
    }

    val uiState: StateFlow<MasteryLabUiState> = combine(
        ttsEngine.state,
        ttsEngine.activeEngineName,
        sttEngine.state,
        sttEngine.activeEngineName,
        pronunciationFlow,
    ) { tts, ttsName, stt, sttName, result ->
        MasteryLabUiState(
            isSpeaking = tts is TtsState.Speaking,
            activeTtsEngine = ttsName,
            sttState = stt,
            activeSttEngine = sttName,
            pronunciationResult = result,
        )
    }.combine(preferencesRepository.observePreferences()) { state, prefs ->
        state.copy(defaultSpeed = prefs.defaultTtsSpeed)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MasteryLabUiState())

    fun selectPrompt(prompt: SpeakingSprintPrompt) {
        if (currentPrompt.id == prompt.id) return
        abandonListening()
        currentPrompt = prompt
        pronunciationFlow.value = null
    }

    private fun abandonListening() {
        if (awaitingSttResult || sttEngine.state.value is SttState.Listening) {
            awaitingSttResult = false
            sttEngine.reset()
        }
    }

    fun speak(text: String, speed: TtsSpeed = TtsSpeed.NORMAL) {
        abandonListening()
        ttsEngine.speak(text, speed)
    }

    fun toggleStt() {
        if (sttEngine.state.value is SttState.Listening) {
            sttEngine.finishListening()
        } else {
            ttsEngine.stop()
            awaitingSttResult = true
            sttEngine.startListening()
        }
    }

    fun stopAll() {
        awaitingSttResult = false
        ttsEngine.stop()
        sttEngine.reset()
    }
}

@Composable
fun MasteryLabRoute(
    onBack: () -> Unit,
    viewModel: MasteryLabViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { viewModel.stopAll() }

    MasteryLabScreen(
        state = state,
        onBack = onBack,
        onSpeak = viewModel::speak,
        onSelectPrompt = viewModel::selectPrompt,
        onToggleStt = viewModel::toggleStt,
        onStopAll = viewModel::stopAll,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MasteryLabScreen(
    state: MasteryLabUiState,
    onBack: () -> Unit,
    onSpeak: (text: String, speed: TtsSpeed) -> Unit,
    onSelectPrompt: (SpeakingSprintPrompt) -> Unit,
    onToggleStt: () -> Unit,
    modifier: Modifier = Modifier,
    onStopAll: () -> Unit = {},
) {
    var activeTab by rememberSaveable { mutableIntStateOf(0) }
    var slowModeChoice by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val slowMode = slowModeChoice ?: (state.defaultSpeed == TtsSpeed.SLOW)
    val activeSpeed = when {
        slowMode -> TtsSpeed.SLOW
        state.defaultSpeed == TtsSpeed.SLOW -> TtsSpeed.NORMAL
        else -> state.defaultSpeed
    }
    val tabs = listOf("Traps", "Idioms", "Charts", "90-Day")

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            "Mastery & Fluency Lab",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.semantics { heading() },
                        )
                        if (state.activeTtsEngine.isNotBlank()) {
                            Text(
                                "TTS: ${state.activeTtsEngine} · STT: ${state.activeSttEngine}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    FilterChip(
                        selected = slowMode,
                        onClick = { slowModeChoice = !slowMode },
                        label = { Text(activeSpeed.label) },
                        leadingIcon = {
                            Icon(Icons.Rounded.SlowMotionVideo, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .defaultMinSize(minHeight = 48.dp)
                            .semantics {
                                contentDescription = when (activeSpeed) {
                                    TtsSpeed.SLOW -> "Slow speed active"
                                    TtsSpeed.NORMAL -> "Normal speed active"
                                    TtsSpeed.FAST -> "Fast speed active"
                                }
                            },
                    )
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PrimaryTabRow(selectedTabIndex = activeTab) {
                tabs.forEachIndexed { idx, label ->
                    Tab(
                        selected = activeTab == idx,
                        onClick = { activeTab = idx },
                        text = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    )
                }
            }

            LaunchedEffect(activeTab) {
                if (activeTab != 3) {
                    onStopAll()
                }
            }

            val tabStateHolder = rememberSaveableStateHolder()
            tabStateHolder.SaveableStateProvider(key = "mastery_tab_$activeTab") {
                when (activeTab) {
                    0 -> TrapsTabContent(activeSpeed = activeSpeed, onSpeak = onSpeak)
                    1 -> IdiomsTabContent(activeSpeed = activeSpeed, onSpeak = onSpeak)
                    2 -> ChartsTabContent()
                    else -> SprintTabContent(
                        state = state,
                        activeSpeed = activeSpeed,
                        onSpeak = onSpeak,
                        onSelectPrompt = onSelectPrompt,
                        onToggleStt = onToggleStt,
                    )
                }
            }
        }
    }
}

@Composable
private fun TrapsTabContent(
    activeSpeed: TtsSpeed,
    onSpeak: (String, TtsSpeed) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(GermanMasteryCompendium.falseFriends, key = { it.id }) { entry ->
            FalseFriendCard(entry = entry, activeSpeed = activeSpeed, onSpeak = onSpeak)
        }
    }
}

@Composable
private fun FalseFriendCard(
    entry: FalseFriendEntry,
    activeSpeed: TtsSpeed,
    onSpeak: (String, TtsSpeed) -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                Text("${entry.germanTrap} ${entry.ipa}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                IconButton(
                    onClick = { onSpeak(entry.safeGermanAlternative, activeSpeed) },
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = "Hear safe phrase for ${entry.germanTrap}")
                }
                IconButton(
                    onClick = { onSpeak(entry.safeGermanAlternative, TtsSpeed.SLOW) },
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(Icons.Rounded.SlowMotionVideo, contentDescription = "Hear slowly ${entry.germanTrap}")
                }
            }
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            ) {
                Text(
                    "Not: ${entry.looksLike} → ${entry.actualMeaning}",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
            Text("Use: ${entry.safeGermanAlternative}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
            Text(entry.warningNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun IdiomsTabContent(
    activeSpeed: TtsSpeed,
    onSpeak: (String, TtsSpeed) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(GermanMasteryCompendium.nativeExpressions, key = { it.id }) { expr ->
            NativeExpressionCard(entry = expr, activeSpeed = activeSpeed, onSpeak = onSpeak)
        }
    }
}

@Composable
private fun NativeExpressionCard(
    entry: NativeExpressionEntry,
    activeSpeed: TtsSpeed,
    onSpeak: (String, TtsSpeed) -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(entry.german, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ) {
                    Text(entry.category, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                }
                IconButton(
                    onClick = { onSpeak(entry.exampleGerman, activeSpeed) },
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = "Hear ${entry.german}")
                }
            }
            Text("${entry.englishMeaning} · ${entry.ipa}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            Text(entry.literalOrNuance, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(entry.exampleGerman, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun ChartsTabContent() {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(GermanMasteryCompendium.grammarCheatSheets, key = { it.title }) { table ->
            GrammarParadigmTable(table = table)
        }
    }
}

@Composable
private fun SprintTabContent(
    state: MasteryLabUiState,
    activeSpeed: TtsSpeed,
    onSpeak: (String, TtsSpeed) -> Unit,
    onSelectPrompt: (SpeakingSprintPrompt) -> Unit,
    onToggleStt: () -> Unit,
) {
    val context = LocalContext.current
    var levelFilter by rememberSaveable { mutableStateOf<CefrLevel?>(null) }
    var promptIdx by rememberSaveable { mutableIntStateOf(0) }
    var englishFirst by rememberSaveable { mutableStateOf(true) }
    var revealed by rememberSaveable { mutableStateOf(false) }
    var micDeniedMessage by rememberSaveable { mutableStateOf<String?>(null) }

    val prompts = if (levelFilter == null) {
        GermanMasteryCompendium.speakingSprintPrompts
    } else {
        GermanMasteryCompendium.speakingSprintPrompts.filter { it.level == levelFilter }
    }
    val safeIdx = promptIdx.coerceIn(0, (prompts.size - 1).coerceAtLeast(0))
    val current = prompts[safeIdx]

    LaunchedEffect(current.id) {
        onSelectPrompt(current)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (context.hasMicPermission()) micDeniedMessage = null
    }

    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            micDeniedMessage = null
            onToggleStt()
        } else {
            micDeniedMessage = "Microphone permission denied. Enable it in App Settings to score your speech."
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "sprint_filters") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item(key = "all") {
                        FilterChip(
                            selected = levelFilter == null,
                            onClick = {
                                levelFilter = null
                                promptIdx = 0
                                revealed = false
                                onSelectPrompt(GermanMasteryCompendium.speakingSprintPrompts.first())
                            },
                            label = { Text("All (${GermanMasteryCompendium.speakingSprintPrompts.size})") },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        )
                    }
                    items(CefrLevel.entries, key = { it.name }) { level ->
                        FilterChip(
                            selected = levelFilter == level,
                            onClick = {
                                levelFilter = level
                                promptIdx = 0
                                revealed = false
                                GermanMasteryCompendium.speakingSprintPrompts.firstOrNull { it.level == level }?.let(onSelectPrompt)
                            },
                            label = { Text(level.code) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        )
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = englishFirst,
                        onClick = {
                            englishFirst = true
                            revealed = false
                        },
                        label = { Text("EN → DE Speak") },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    )
                    FilterChip(
                        selected = !englishFirst,
                        onClick = {
                            englishFirst = false
                            revealed = false
                        },
                        label = { Text("DE → EN Shadow") },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    )
                }
            }
        }

        item(key = "sprint_card") {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("${current.level.code} · ${current.grammarFocus}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        Text("${safeIdx + 1} / ${prompts.size}", style = MaterialTheme.typography.labelMedium)
                    }
                    Text(
                        text = if (englishFirst) current.englishPrompt else current.germanTarget,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    if (revealed || !englishFirst) {
                        Text(current.ipa, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (revealed) {
                        Text(
                            text = if (englishFirst) current.germanTarget else current.englishPrompt,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    } else {
                        Text(
                            if (englishFirst) {
                                "Speak the German sentence out loud before revealing."
                            } else {
                                "Repeat the German out loud and think of its meaning before revealing."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    AudioControlsRow(
                        onPlayNormal = { onSpeak(current.germanTarget, activeSpeed) },
                        onPlaySlow = { onSpeak(current.germanTarget, TtsSpeed.SLOW) },
                        isPlaying = state.isSpeaking,
                    )

                    val isListening = state.sttState is SttState.Listening
                    val rms = if (state.sttState is SttState.Listening) {
                        ((state.sttState).rmsDb / 10f).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    LiveWaveformMeter(rmsLevel = rms, isRecording = isListening)

                    if (state.sttState is SttState.Error) {
                        SpeakingErrorText(state.sttState.message)
                    }
                    micDeniedMessage?.let { MicDeniedNotice(it) }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = {
                                if (context.hasMicPermission()) {
                                    micDeniedMessage = null
                                    onSelectPrompt(current)
                                    onToggleStt()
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
                            onClick = { revealed = !revealed },
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text(if (revealed) "Hide Answer" else "Reveal Answer")
                        }
                    }

                    Spacer(Modifier.height(2.dp))
                    Button(
                        onClick = {
                            val nextIdx = (safeIdx + 1) % prompts.size
                            promptIdx = nextIdx
                            revealed = false
                            onSelectPrompt(prompts[nextIdx])
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp),
                    ) {
                        Text("Next Prompt")
                    }

                    state.pronunciationResult?.let { result ->
                        SpeakingScoreCard(result = result)
                    }
                }
            }
        }
    }
}
