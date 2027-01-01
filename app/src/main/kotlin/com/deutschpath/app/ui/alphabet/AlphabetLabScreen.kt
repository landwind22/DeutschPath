package com.deutschpath.app.ui.alphabet

import android.util.Log
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material3.AssistChip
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.deutschpath.app.ui.common.ErrorBar
import com.deutschpath.app.ui.common.STORAGE_HINT
import com.deutschpath.app.ui.practice.ScreenVoice
import com.deutschpath.core.domain.phonics.AlphabetLetter
import com.deutschpath.core.domain.phonics.GermanAlphabetCurriculum
import com.deutschpath.core.domain.phonics.PhonicsAnchorWord
import com.deutschpath.core.domain.phonics.PhonicsRuleModule
import com.deutschpath.core.domain.repository.ProgressRepository
import com.deutschpath.core.domain.repository.SpeechSynthesizerEngine
import com.deutschpath.core.domain.repository.SrsRepository
import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.model.TtsSpeed
import com.deutschpath.core.model.TtsState
import com.deutschpath.core.ui.components.AudioControlsRow
import com.deutschpath.core.ui.components.ExpressiveProgressBar
import com.deutschpath.core.ui.components.GenderPill
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AlphabetLabUiState(
    val isSpeaking: Boolean = false,
    val audioError: String? = null,
    val srsVocabIds: Set<String> = emptySet(),
    val wordSaveError: String? = null,
    val selfTestSaveError: String? = null,
    val defaultSpeed: TtsSpeed = TtsSpeed.NORMAL,
)

@HiltViewModel
class AlphabetLabViewModel @Inject constructor(
    ttsEngine: SpeechSynthesizerEngine,
    private val srsRepository: SrsRepository,
    private val progressRepository: ProgressRepository,
    preferencesRepository: UserPreferencesRepository,
) : ViewModel() {

    private val voice = ScreenVoice(ttsEngine)
    private val wordSaveErrorFlow = MutableStateFlow<String?>(null)
    private val selfTestSaveErrorFlow = MutableStateFlow<String?>(null)
    private var recordedCurrentRun = false
    private var selfTestRun = 0

    val uiState: StateFlow<AlphabetLabUiState> = combine(
        ttsEngine.state,
        srsRepository.observeAllCards(),
        combine(voice.error, wordSaveErrorFlow, selfTestSaveErrorFlow, ::Triple),
        preferencesRepository.observePreferences(),
    ) { tts, cards, (audioError, wordSaveError, selfTestSaveError), prefs ->
        AlphabetLabUiState(
            isSpeaking = tts is TtsState.Speaking,
            audioError = audioError,
            srsVocabIds = cards.map { it.vocabId }.toSet(),
            wordSaveError = wordSaveError,
            selfTestSaveError = selfTestSaveError,
            defaultSpeed = prefs.defaultTtsSpeed,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AlphabetLabUiState())

    fun speak(text: String, speed: TtsSpeed = TtsSpeed.NORMAL) {
        voice.speak(text, speed)
    }

    fun stopAudio() {
        voice.stop()
    }

    fun addWordToSrs(word: PhonicsAnchorWord) = addToSrs(listOf(word), failure = "This word was not added.")

    fun addAllWordsToSrs() = addToSrs(GermanAlphabetCurriculum.anchorWords, failure = "These words were not added.")

    private fun addToSrs(words: List<PhonicsAnchorWord>, failure: String) = save(wordSaveErrorFlow, failure) {
        srsRepository.upsertCardsForVocab(words.map { it.toVocabEntry() }, LocalDate.now().toEpochDay())
    }

    fun recordSelfTestComplete(knownCount: Int, totalCount: Int) {
        if (recordedCurrentRun) return
        recordedCurrentRun = true
        val savedRun = selfTestRun
        val scorePercent = ((knownCount * 100) / totalCount.coerceAtLeast(1)).coerceIn(0, 100)
        save(
            errorFlow = selfTestSaveErrorFlow,
            failure = "This self-test was not saved.",
            isCurrent = { selfTestRun == savedRun },
            onFailure = { recordedCurrentRun = false },
        ) {
            progressRepository.recordPractice(
                xpEarned = if (scorePercent >= 70) 8 else 3,
                epochDay = LocalDate.now().toEpochDay(),
            )
        }
    }

    fun resetSelfTestRun() {
        selfTestRun++
        recordedCurrentRun = false
        selfTestSaveErrorFlow.value = null
    }

    private fun save(
        errorFlow: MutableStateFlow<String?>,
        failure: String,
        isCurrent: () -> Boolean = { true },
        onFailure: () -> Unit = {},
        write: suspend () -> Unit,
    ) {
        errorFlow.value = null
        viewModelScope.launch {
            try {
                withContext(NonCancellable) { write() }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.e("DeutschPath", failure, e)
                if (!isCurrent()) return@launch
                onFailure()
                errorFlow.value = "$failure $STORAGE_HINT"
            }
        }
    }
}

@Composable
fun AlphabetLabRoute(
    onBack: () -> Unit,
    viewModel: AlphabetLabViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { viewModel.stopAudio() }

    AlphabetLabScreen(
        state = state,
        onBack = onBack,
        onSpeak = viewModel::speak,
        onAddWordToSrs = viewModel::addWordToSrs,
        onAddAllToSrs = viewModel::addAllWordsToSrs,
        onSelfTestComplete = viewModel::recordSelfTestComplete,
        onResetSelfTestRun = viewModel::resetSelfTestRun,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlphabetLabScreen(
    state: AlphabetLabUiState,
    onBack: () -> Unit,
    onSpeak: (text: String, speed: TtsSpeed) -> Unit,
    onAddWordToSrs: (PhonicsAnchorWord) -> Unit,
    onAddAllToSrs: () -> Unit,
    onSelfTestComplete: (knownCount: Int, totalCount: Int) -> Unit,
    onResetSelfTestRun: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var activeTab by rememberSaveable { mutableIntStateOf(0) }
    var slowModeChoice by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val slowMode = slowModeChoice ?: (state.defaultSpeed == TtsSpeed.SLOW)
    val fullSpeed = if (state.defaultSpeed == TtsSpeed.SLOW) TtsSpeed.NORMAL else state.defaultSpeed
    val activeSpeed = if (slowMode) TtsSpeed.SLOW else fullSpeed
    val tabs = listOf("Letters", "Rules", "Test", "Words")

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text("Das Alphabet · Phonics Lab", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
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
                                    TtsSpeed.SLOW -> "Slow speed active, switch to ${fullSpeed.name.lowercase()}"
                                    TtsSpeed.NORMAL -> "Normal speed active, switch to slow"
                                    TtsSpeed.FAST -> "Fast speed active, switch to slow"
                                }
                            },
                    )
                },
            )
        },
        bottomBar = {
            val errors = listOfNotNull(state.wordSaveError, state.audioError)
            ErrorBar(errors.joinToString("\n").ifEmpty { null })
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

            val tabStateHolder = rememberSaveableStateHolder()
            tabStateHolder.SaveableStateProvider(key = "alphabet_tab_$activeTab") {
                when (activeTab) {
                    0 -> LettersTabContent(
                        isSpeaking = state.isSpeaking,
                        activeSpeed = activeSpeed,
                        onSpeak = onSpeak,
                    )
                    1 -> RulesTabContent(
                        activeSpeed = activeSpeed,
                        onSpeak = onSpeak,
                    )
                    2 -> SelfTestTabContent(
                        isSpeaking = state.isSpeaking,
                        activeSpeed = activeSpeed,
                        onSpeak = onSpeak,
                        saveError = state.selfTestSaveError,
                        onComplete = onSelfTestComplete,
                        onReset = onResetSelfTestRun,
                    )
                    else -> WordsTabContent(
                        srsVocabIds = state.srsVocabIds,
                        activeSpeed = activeSpeed,
                        onSpeak = onSpeak,
                        onAddWordToSrs = onAddWordToSrs,
                        onAddAllToSrs = onAddAllToSrs,
                    )
                }
            }
        }
    }
}

@Composable
private fun LettersTabContent(
    isSpeaking: Boolean,
    activeSpeed: TtsSpeed,
    onSpeak: (String, TtsSpeed) -> Unit,
) {
    val letters = GermanAlphabetCurriculum.letters
    val baseLetters = letters.filter { !it.isUmlaut && !it.isSpecial }
    val specialLetters = letters.filter { it.isUmlaut || it.isSpecial }
    var selectedSymbol by rememberSaveable { mutableStateOf(letters.first().symbol) }
    val selected = letters.firstOrNull { it.symbol == selectedSymbol } ?: letters.first()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "spotlight") {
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(64.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = selected.symbol,
                                    style = MaterialTheme.typography.headlineLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${selected.spokenName} ${selected.ipa}",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "Example: ${selected.exampleWord}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    Text(
                        text = selected.englishTip,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    AudioControlsRow(
                        onPlayNormal = { onSpeak(selected.ttsPrompt, activeSpeed) },
                        onPlaySlow = { onSpeak(selected.ttsPrompt, TtsSpeed.SLOW) },
                        isPlaying = isSpeaking,
                    )
                }
            }
        }

        item(key = "special_letters") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Die Umlaute & Eszett", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    specialLetters.forEach { letter ->
                        LetterTile(
                            letter = letter,
                            isSelected = letter.symbol == selected.symbol,
                            onClick = {
                                selectedSymbol = letter.symbol
                                onSpeak(letter.ttsPrompt, activeSpeed)
                            },
                        )
                    }
                }
            }
        }

        item(key = "base_letters") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("A–Z Letter Soundboard", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    baseLetters.forEach { letter ->
                        LetterTile(
                            letter = letter,
                            isSelected = letter.symbol == selected.symbol,
                            onClick = {
                                selectedSymbol = letter.symbol
                                onSpeak(letter.ttsPrompt, activeSpeed)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LetterTile(
    letter: AlphabetLetter,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        selected = isSelected,
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(
            width = if (isSelected) 2.dp else 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier
            .defaultMinSize(minWidth = 56.dp, minHeight = 56.dp)
            .semantics {
                contentDescription = "Letter ${letter.symbol}, ${letter.spokenName}, ${letter.ipa}"
            },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = letter.symbol,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = letter.ipa,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            if (isSelected) {
                Icon(
                    Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(3.dp)
                        .size(14.dp),
                )
            }
        }
    }
}

@Composable
private fun RulesTabContent(
    activeSpeed: TtsSpeed,
    onSpeak: (String, TtsSpeed) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(GermanAlphabetCurriculum.ruleModules, key = { it.id }) { module ->
            PhonicsRuleCard(
                module = module,
                onSpeakSyllable = { prompt -> onSpeak(prompt, activeSpeed) },
            )
        }
    }
}

@Composable
private fun PhonicsRuleCard(
    module: PhonicsRuleModule,
    onSpeakSyllable: (String) -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = module.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { heading() },
                )
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ) {
                    Text(
                        text = module.badge,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
            Text(text = module.summary, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = module.contrastTip,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                module.syllables.forEach { syl ->
                    AssistChip(
                        onClick = { onSpeakSyllable(syl.ttsPrompt) },
                        label = { Text("${syl.text} ${syl.ipa}") },
                        leadingIcon = {
                            Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SelfTestTabContent(
    isSpeaking: Boolean,
    activeSpeed: TtsSpeed,
    onSpeak: (String, TtsSpeed) -> Unit,
    saveError: String?,
    onComplete: (knownCount: Int, totalCount: Int) -> Unit,
    onReset: () -> Unit,
) {
    val items = GermanAlphabetCurriculum.selfTestItems
    var testIndex by rememberSaveable { mutableIntStateOf(0) }
    var revealed by rememberSaveable { mutableStateOf(false) }
    var knownCount by rememberSaveable { mutableIntStateOf(0) }
    var finished by rememberSaveable { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (finished) {
            item(key = "complete") {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(44.dp))
                        Text("Self-Test Complete!", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
                        Column(
                            modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text("$knownCount / ${items.size} mastered", style = MaterialTheme.typography.titleMedium)
                            saveError?.let { Text(it, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center) }
                        }
                        if (saveError != null) {
                            OutlinedButton(
                                onClick = { onComplete(knownCount, items.size) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            ) {
                                Text("Save again")
                            }
                        }
                        Button(
                            onClick = {
                                testIndex = 0
                                revealed = false
                                knownCount = 0
                                finished = false
                                onReset()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp),
                        ) {
                            Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Restart Self-Test")
                        }
                    }
                }
            }
        } else {
            val safeIdx = testIndex.coerceIn(0, items.lastIndex)
            val current = items[safeIdx]
            item(key = "progress") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Read-Aloud Syllable Test", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
                        Text("${safeIdx + 1} / ${items.size}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                    ExpressiveProgressBar(
                        progress = (safeIdx + 1).toFloat() / items.size.toFloat(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            item(key = "card") {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Text(
                            text = current.syllable,
                            style = MaterialTheme.typography.displayMedium,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        )
                        if (!revealed) {
                            Text(
                                text = "Say this syllable aloud, then check your pronunciation.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            Button(
                                onClick = {
                                    revealed = true
                                    onSpeak(current.ttsPrompt, activeSpeed)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp),
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Reveal & Listen")
                            }
                        } else {
                            Text(
                                text = current.ipa,
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = current.ruleHint,
                                style = MaterialTheme.typography.bodyMedium,
                                textAlign = TextAlign.Center,
                            )
                            AudioControlsRow(
                                onPlayNormal = { onSpeak(current.ttsPrompt, activeSpeed) },
                                onPlaySlow = { onSpeak(current.ttsPrompt, TtsSpeed.SLOW) },
                                isPlaying = isSpeaking,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        if (safeIdx == items.lastIndex) {
                                            finished = true
                                            onComplete(knownCount, items.size)
                                        } else {
                                            testIndex = safeIdx + 1
                                            revealed = false
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp),
                                ) {
                                    Text("Practice Again")
                                }
                                Button(
                                    onClick = {
                                        val nextKnown = knownCount + 1
                                        knownCount = nextKnown
                                        if (safeIdx == items.lastIndex) {
                                            finished = true
                                            onComplete(nextKnown, items.size)
                                        } else {
                                            testIndex = safeIdx + 1
                                            revealed = false
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp),
                                ) {
                                    Text("Got It")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WordsTabContent(
    srsVocabIds: Set<String>,
    activeSpeed: TtsSpeed,
    onSpeak: (String, TtsSpeed) -> Unit,
    onAddWordToSrs: (PhonicsAnchorWord) -> Unit,
    onAddAllToSrs: () -> Unit,
) {
    val words = GermanAlphabetCurriculum.anchorWords
    val addedCount = words.count { it.id in srsVocabIds }
    val allAdded = addedCount == words.size

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "words_header") {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "${words.size} A1.1 Anchor Words",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = "$addedCount / ${words.size} in review deck",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Button(
                        onClick = onAddAllToSrs,
                        enabled = !allAdded,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp),
                    ) {
                        Icon(
                            if (allAdded) Icons.Rounded.CheckCircle else Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(if (allAdded) "All ${words.size} in review" else "Add All ${words.size} to review")
                    }
                }
            }
        }

        items(words, key = { it.id }) { word ->
            val inSrs = word.id in srsVocabIds
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        GenderPill(gender = word.article)
                        Text(
                            text = word.german,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = { onSpeak(word.displayGerman, activeSpeed) },
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = "Hear ${word.displayGerman}")
                        }
                        IconButton(
                            onClick = { onSpeak(word.displayGerman, TtsSpeed.SLOW) },
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Icon(Icons.Rounded.SlowMotionVideo, contentDescription = "Hear ${word.displayGerman} slowly")
                        }
                        IconButton(
                            onClick = { if (!inSrs) onAddWordToSrs(word) },
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Icon(
                                imageVector = if (inSrs) Icons.Rounded.CheckCircle else Icons.Rounded.Add,
                                contentDescription = if (inSrs) "In review deck" else "Add ${word.german} to review",
                                tint = if (inSrs) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(word.ipa, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        Text("· ${word.english}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ) {
                        Text(
                            text = word.ruleSpotlight,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(word.exampleGerman, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                    Text(word.exampleEnglish, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
