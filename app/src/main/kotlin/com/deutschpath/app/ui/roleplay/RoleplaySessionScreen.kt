package com.deutschpath.app.ui.roleplay

import android.Manifest
import android.content.pm.PackageManager
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.deutschpath.app.ui.common.germanKeyboardOptions
import com.deutschpath.app.ui.common.insertAtCursor
import com.deutschpath.app.ui.common.openAppPermissionSettings
import com.deutschpath.app.ui.practice.ScreenVoice
import com.deutschpath.core.domain.repository.LocalAiTutorEngine
import com.deutschpath.core.domain.repository.ProgressRepository
import com.deutschpath.core.domain.repository.SpeechRecognizerEngine
import com.deutschpath.core.domain.repository.SpeechSynthesizerEngine
import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.domain.repository.currentOrDefault
import com.deutschpath.core.model.RoleplayMessage
import com.deutschpath.core.model.RoleplayScenario
import com.deutschpath.core.model.SttState
import com.deutschpath.core.model.TtsSpeed
import com.deutschpath.core.ui.components.ExpressiveProgressBar
import com.deutschpath.core.ui.components.GermanUmlautToolbar
import com.deutschpath.core.ui.components.LiveWaveformMeter
import com.deutschpath.core.ui.theme.LocalReduceMotion
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * Below this page height the suggested replies and the umlaut keys scroll with the chat, because below it they would leave
 * it almost no room. Only a part of their height grows with the text.
 */
private fun pinnedControlsHeight(fontScale: Float) = 200.dp + 200.dp * fontScale

data class RoleplaySummary(
    val learnerTurns: Int,
    val grammarTips: Int,
    val xpEarned: Int,
)

data class RoleplayUiState(
    val scenario: RoleplayScenario? = null,
    val isFreeTutor: Boolean = false,
    val messages: List<RoleplayMessage> = emptyList(),
    val activeBackend: String = "Offline German Tutor",
    val isThinking: Boolean = false,
    /** The session is stored. Five replies alone do not say that. */
    val isFinished: Boolean = false,
    val summary: RoleplaySummary? = null,
    val hapticsEnabled: Boolean = false,
    val audioError: String? = null,
    val saveError: String? = null,
) {
    val learnerReplies: Int get() = messages.count { it.isUser }

    val replyError: String?
        get() = "Your message got no answer. Please send it again."
            .takeIf { messages.lastOrNull()?.id.orEmpty().startsWith(NO_ANSWER_ID) }

    companion object {
        const val NO_ANSWER_ID = "err_"
        const val REPLIES_TO_FINISH = 5
    }
}

@HiltViewModel
class RoleplayViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val aiTutorEngine: LocalAiTutorEngine,
    ttsEngine: SpeechSynthesizerEngine,
    private val sttEngine: SpeechRecognizerEngine,
    private val progressRepository: ProgressRepository,
    private val preferencesRepository: UserPreferencesRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(RoleplayUiState())
    val uiState: StateFlow<RoleplayUiState> = _uiState.asStateFlow()

    private val _transcriptInput = MutableStateFlow("")
    val transcriptInput: StateFlow<String> = _transcriptInput.asStateFlow()

    val sttState: StateFlow<SttState> = sttEngine.state

    private val voice = ScreenVoice(ttsEngine)
    private val messageSeq = AtomicLong(savedStateHandle[KEY_SEQ] ?: 0L)
    private var awaitingSttResult = false
    private var isRewarding = false
    private var practiceRewarded: Boolean
        get() = savedStateHandle[KEY_REWARDED] ?: false
        set(value) {
            savedStateHandle[KEY_REWARDED] = value
        }

    init {
        viewModelScope.launch {
            voice.error.collect { error -> _uiState.update { it.copy(audioError = error) } }
        }
        viewModelScope.launch {
            aiTutorEngine.capabilities.collect { caps ->
                _uiState.update { it.copy(activeBackend = caps.activeBackend.label) }
            }
        }
        viewModelScope.launch {
            sttEngine.state.collect { stt ->
                when (stt) {
                    is SttState.Result -> {
                        if (!awaitingSttResult) return@collect
                        awaitingSttResult = false
                        _transcriptInput.value = stt.transcript
                    }
                    is SttState.Error -> awaitingSttResult = false
                    else -> Unit
                }
            }
        }
        viewModelScope.launch {
            try {
                awaitCancellation()
            } finally {
                // The learner left, maybe before the answer to the last reply. The tutor can take seconds to stop.
                rewardFinishedPractice()
            }
        }
    }

    fun load(scenarioId: String) {
        if (_uiState.value.messages.isNotEmpty()) return
        val restored = restoredMessages()
        val opening = if (scenarioId == "free_tutor") {
            _uiState.update { it.copy(isFreeTutor = true, messages = restored) }
            RoleplayMessage(
                id = "welcome_tutor",
                isUser = false,
                text = "Schreibe einen deutschen Satz!",
                englishTranslation = "Type or speak a German sentence. I check for common mistakes: sein and haben, " +
                    "articles, cases, capital letters and word order. I can miss others.",
            )
        } else {
            val scenario = aiTutorEngine.roleplayScenarios().firstOrNull { it.id == scenarioId }
                ?: aiTutorEngine.roleplayScenarios().first()
            _uiState.update { it.copy(scenario = scenario, messages = restored, isFinished = practiceRewarded) }
            RoleplayMessage(
                id = "opening_${scenario.id}",
                isUser = false,
                text = scenario.openingGerman,
                englishTranslation = scenario.openingEnglish,
            )
        }
        when {
            restored.isEmpty() -> add(opening)
            // The process was killed before the reply came.
            restored.last().isUser -> addNoAnswer()
        }
        _uiState.value.scenario?.let(::openScenario)
    }

    private fun openScenario(scenario: RoleplayScenario) {
        viewModelScope.launch {
            try {
                completedCountAtStart(scenario)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w("DeutschPath", "The roleplay count was not read, the end of the session retries", e)
            }
            // A restored session can have all its replies, when the process was killed during the save or right after it.
            rewardFinishedPractice()
        }
    }

    /** Kept for the whole session: a higher count in the database later means that this session is already stored. */
    private suspend fun completedCountAtStart(scenario: RoleplayScenario): Int =
        savedStateHandle.get<Int>(KEY_COUNT_AT_START)
            ?: progressRepository.roleplayCompletedCount(scenario.id).also { savedStateHandle[KEY_COUNT_AT_START] = it }

    private fun restoredMessages(): List<RoleplayMessage> =
        savedStateHandle.get<ArrayList<String>>(KEY_MESSAGES).orEmpty()
            .mapNotNull { runCatching { Json.decodeFromString<RoleplayMessage>(it) }.getOrNull() }

    /** Android closes the app when it has to save more than about 500 KB, so a very long chat keeps its newest messages. */
    private fun add(message: RoleplayMessage) {
        _uiState.update { it.copy(messages = it.messages + message) }
        val saved = savedStateHandle.get<ArrayList<String>>(KEY_MESSAGES).orEmpty() + Json.encodeToString(message)
        var room = MAX_SAVED_CHARS
        savedStateHandle[KEY_MESSAGES] = ArrayList(
            saved.takeLastWhile {
                room -= it.length
                room >= 0
            },
        )
        savedStateHandle[KEY_SEQ] = messageSeq.get()
    }

    private fun addNoAnswer() = add(
        RoleplayMessage(
            id = "${RoleplayUiState.NO_ANSWER_ID}${messageSeq.incrementAndGet()}",
            isUser = false,
            text = "Entschuldigung, bitte versuche es noch einmal.",
            englishTranslation = "Sorry, please try again.",
        ),
    )

    fun consumeTranscript(): String {
        val current = _transcriptInput.value
        _transcriptInput.value = ""
        return current
    }

    fun sendMessage(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty() || _uiState.value.isThinking) return
        dropOpenMic()
        val userMsg = RoleplayMessage(
            id = "user_${messageSeq.incrementAndGet()}",
            isUser = true,
            text = text,
        )
        _uiState.update { it.copy(isThinking = true, summary = null) }
        add(userMsg)

        viewModelScope.launch {
            try {
                val state = _uiState.value
                val reply = if (state.isFreeTutor) {
                    val res = aiTutorEngine.correctSentence(text)
                    RoleplayMessage(
                        id = "tutor_${messageSeq.incrementAndGet()}",
                        isUser = false,
                        text = if (res.isCorrect) res.original else res.corrected,
                        englishTranslation = res.summary,
                        correction = res,
                        backendUsed = res.backendUsed,
                    )
                } else {
                    val scenario = state.scenario ?: return@launch
                    aiTutorEngine.replyToRoleplay(scenario, text, state.messages)
                        .copy(id = "ai_${messageSeq.incrementAndGet()}")
                }
                add(reply)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.e("DeutschPath", "The roleplay reply failed", e)
                addNoAnswer()
            } finally {
                _uiState.update { it.copy(isThinking = false) }
            }
            rewardFinishedPractice()
        }
    }

    private suspend fun rewardFinishedPractice() {
        val state = _uiState.value
        val learnerTurns = state.learnerReplies
        if (practiceRewarded || isRewarding || learnerTurns < RoleplayUiState.REPLIES_TO_FINISH) return
        isRewarding = true
        try {
            // Leaving the screen must not throw away a practice that the learner has already finished.
            withContext(NonCancellable) {
                val today = LocalDate.now().toEpochDay()
                if (state.scenario == null) {
                    progressRepository.recordPractice(xpEarned = PRACTICE_XP, epochDay = today)
                } else {
                    progressRepository.recordRoleplayCompletion(
                        scenarioId = state.scenario.id,
                        xpEarned = PRACTICE_XP,
                        epochDay = today,
                        completedCountAtStart = completedCountAtStart(state.scenario),
                    )
                }
                practiceRewarded = true
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w("DeutschPath", "Roleplay practice was not saved, the next reply retries", e)
            _uiState.update {
                it.copy(saveError = "Your XP was not saved. Check that the phone has free storage, then send another message.")
            }
            return
        } finally {
            isRewarding = false
        }
        val preferences = preferencesRepository.currentOrDefault()
        _uiState.update {
            it.copy(
                saveError = null,
                isFinished = true,
                hapticsEnabled = preferences.hapticsEnabled,
                summary = RoleplaySummary(
                    learnerTurns = learnerTurns,
                    grammarTips = state.messages.count { msg -> msg.correction?.issues?.isNotEmpty() == true },
                    xpEarned = PRACTICE_XP,
                ),
            )
        }
    }

    fun speak(text: String) {
        dropOpenMic()
        voice.speak(text, TtsSpeed.NORMAL)
    }

    fun startMic() {
        voice.stop()
        awaitingSttResult = true
        sttEngine.startListening()
    }

    /** An open mic would hear the app's own voice and send it as the learner's words. */
    private fun dropOpenMic() {
        if (!awaitingSttResult) return
        awaitingSttResult = false
        sttEngine.reset()
    }

    fun stopMic() {
        sttEngine.finishListening()
    }

    fun stopAudio() {
        awaitingSttResult = false
        voice.stop()
        sttEngine.reset()
    }

    private companion object {
        const val PRACTICE_XP = 15
        const val KEY_MESSAGES = "roleplay_messages"
        const val KEY_SEQ = "roleplay_message_seq"
        const val KEY_REWARDED = "roleplay_rewarded"
        const val KEY_COUNT_AT_START = "roleplay_count_at_start"

        /** Two bytes each in the saved state. */
        const val MAX_SAVED_CHARS = 150_000
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoleplaySessionRoute(
    scenarioId: String,
    onBack: () -> Unit,
    onStartVideoCall: ((String) -> Unit)? = null,
    viewModel: RoleplayViewModel = hiltViewModel(),
) {
    LaunchedEffect(scenarioId) { viewModel.load(scenarioId) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) viewModel.stopAudio()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val dictated by viewModel.transcriptInput.collectAsStateWithLifecycle()
    val sttState by viewModel.sttState.collectAsStateWithLifecycle()
    var input by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var isVoiceCallMode by rememberSaveable(scenarioId) { mutableStateOf(false) }
    var showCallTranslation by rememberSaveable(scenarioId) { mutableStateOf(true) }
    var lastSpokenReplyId by rememberSaveable(scenarioId) { mutableStateOf<String?>(null) }
    var micDeniedMessage by rememberSaveable { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val listState = rememberLazyListState()
    var pendingScrollToBottom by rememberSaveable { mutableStateOf(false) }
    val isNearBottom by remember {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && lastVisible >= total - 3
        }
    }
    val haptics = LocalHapticFeedback.current
    val focusManager = LocalFocusManager.current
    var hasFeltResult by rememberSaveable(scenarioId) { mutableStateOf(false) }
    LaunchedEffect(state.summary) {
        if (state.summary == null || hasFeltResult) return@LaunchedEffect
        hasFeltResult = true
        if (state.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        // The keyboard would cover a part of the result. A learner who is already typing the next reply keeps it.
        if (input.text.isEmpty()) focusManager.clearFocus()
    }

    val lastMessage = state.messages.lastOrNull()
    val sendUserMessage: (String) -> Unit = { raw ->
        if (raw.isNotBlank() && !state.isThinking) {
            pendingScrollToBottom = true
            viewModel.sendMessage(raw)
        }
    }
    val canSend = input.text.isNotBlank() && !state.isThinking
    val sendTyped = {
        if (canSend) {
            sendUserMessage(input.text)
            input = TextFieldValue()
        }
    }

    LaunchedEffect(lastMessage?.id, state.summary, isVoiceCallMode) {
        if (lastMessage != null) {
            if (isVoiceCallMode && !lastMessage.isUser && lastMessage.id != lastSpokenReplyId) {
                lastSpokenReplyId = lastMessage.id
                viewModel.speak(lastMessage.text)
            }
            if (!isVoiceCallMode && (pendingScrollToBottom || lastMessage.isUser || isNearBottom)) {
                // The result follows the last message. A message is shown from its start, whatever stands below it.
                listState.animateScrollToItem(state.messages.size - if (state.summary == null) 1 else 0)
                if (!lastMessage.isUser) {
                    pendingScrollToBottom = false
                }
            }
        }
    }

    LaunchedEffect(dictated, isVoiceCallMode, state.isThinking) {
        val mustWait = isVoiceCallMode && state.isThinking
        if (dictated.isNotBlank() && !mustWait) {
            val text = viewModel.consumeTranscript()
            if (isVoiceCallMode) {
                sendUserMessage(text)
            } else {
                input = TextFieldValue(text, TextRange(text.length))
            }
        }
    }

    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            micDeniedMessage = null
            viewModel.startMic()
        } else {
            micDeniedMessage = "Microphone permission denied. Type your message instead or enable it in App Settings."
        }
    }

    val triggerMic = {
        if (sttState is SttState.Listening) {
            viewModel.stopMic()
        } else {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                micDeniedMessage = null
                viewModel.startMic()
            } else {
                micLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    val sessionErrors: @Composable () -> Unit = {
        SessionErrors(
            messages = listOfNotNull(
                state.replyError,
                state.saveError,
                state.audioError,
                (sttState as? SttState.Error)?.message,
                micDeniedMessage,
            ),
            onOpenSettings = context::openAppPermissionSettings.takeIf { micDeniedMessage != null },
        )
    }

    val suggestedReplies: @Composable (Modifier) -> Unit = { modifier ->
        state.scenario?.suggestedReplies?.let { suggestions ->
            FlowRow(
                modifier = modifier,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                suggestions.forEach { reply ->
                    AssistChip(
                        onClick = { sendUserMessage(reply) },
                        enabled = !state.isThinking,
                        label = { Text(reply) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    )
                }
            }
        }
    }

    val umlautKeys: @Composable (Modifier) -> Unit = { modifier ->
        GermanUmlautToolbar(onInsertChar = { input = input.insertAtCursor(it) }, modifier = modifier)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            if (state.isFreeTutor) "Sentence Grammar Tutor" else state.scenario?.titleGerman ?: "Roleplay",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.semantics { heading() },
                        )
                        if (state.scenario != null) {
                            ReplyProgress(replies = state.learnerReplies, isFinished = state.isFinished)
                        } else {
                            Text(
                                state.activeBackend,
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
                    if (!state.isFreeTutor) {
                        IconButton(
                            onClick = {
                                viewModel.stopAudio()
                                isVoiceCallMode = !isVoiceCallMode
                            },
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Icon(
                                if (isVoiceCallMode) Icons.Rounded.ChatBubbleOutline else Icons.Rounded.Call,
                                contentDescription = if (isVoiceCallMode) "Switch to chat" else "Switch to voice call",
                            )
                        }
                    }
                },
            )
        },
        modifier = Modifier.imePadding(),
    ) { padding ->
        if (isVoiceCallMode && !state.isFreeTutor) {
            val latestPartnerMsg = state.messages.lastOrNull { !it.isUser }
            val currentStt = sttState
            val isListening = currentStt is SttState.Listening
            val rms = if (currentStt is SttState.Listening) {
                (currentStt.rmsDb / 10f).coerceIn(0f, 1f)
            } else {
                0f
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(64.dp),
                    ) {
                        androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(30.dp))
                        }
                    }
                    Text(
                        state.scenario?.titleGerman ?: "Voice Call",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        state.scenario?.setting.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )

                    latestPartnerMsg?.let { partner ->
                        val partnerTranslation = partner.englishTranslation?.takeIf { it.isNotBlank() }
                        Surface(
                            onClick = { viewModel.speak(partner.text) },
                            shape = MaterialTheme.shapes.extraLarge,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    partner.text,
                                    style = MaterialTheme.typography.titleLarge,
                                    textAlign = TextAlign.Center,
                                )
                                if (showCallTranslation && partnerTranslation != null) {
                                    Text(
                                        partnerTranslation,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    AssistChip(
                                        onClick = { viewModel.speak(partner.text) },
                                        label = { Text("Replay") },
                                        leadingIcon = {
                                            Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp))
                                        },
                                    )
                                    AssistChip(
                                        onClick = { showCallTranslation = !showCallTranslation },
                                        label = { Text(if (showCallTranslation) "Hide EN" else "Show EN") },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.Translate, contentDescription = null, modifier = Modifier.size(16.dp))
                                        },
                                    )
                                    if (onStartVideoCall != null) {
                                        AssistChip(
                                            onClick = {
                                                viewModel.stopAudio()
                                                onStartVideoCall("KLARA")
                                            },
                                            label = { Text("Video Call") },
                                            leadingIcon = {
                                                Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    state.summary?.let { RoleplaySummaryCard(it, onFinish = onBack) }

                    LiveWaveformMeter(rmsLevel = rms, isRecording = isListening)

                    FilledTonalIconButton(
                        onClick = triggerMic,
                        enabled = !state.isThinking,
                        modifier = Modifier.size(68.dp),
                    ) {
                        Icon(
                            if (isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                            contentDescription = if (isListening) "Stop listening" else "Speak reply",
                            modifier = Modifier.size(32.dp),
                        )
                    }
                    Text(
                        when {
                            state.isThinking -> "Partner is responding..."
                            isListening -> "Listening in German..."
                            else -> "Tap mic to speak or pick a reply below"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    state.scenario?.suggestedReplies?.let { suggestions ->
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            suggestions.forEach { reply ->
                                AssistChip(
                                    onClick = { sendUserMessage(reply) },
                                    enabled = !state.isThinking,
                                    label = { Text(reply) },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                sessionErrors()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            viewModel.stopAudio()
                            isVoiceCallMode = false
                        },
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp),
                    ) {
                        Icon(Icons.Rounded.ChatBubbleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Switch to Chat")
                    }
                    Button(
                        onClick = {
                            viewModel.stopAudio()
                            onBack()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp),
                    ) {
                        Icon(Icons.Rounded.CallEnd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("End Call")
                    }
                }
            }
            return@Scaffold
        }
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            val pinsControls = maxHeight >= pinnedControlsHeight(LocalDensity.current.fontScale)
            Column {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(state.messages, key = { it.id }) { msg ->
                        val align = if (msg.isUser) Alignment.End else Alignment.Start
                        Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = align) {
                            Surface(
                                onClick = { viewModel.speak(msg.text) },
                                shape = MaterialTheme.shapes.large,
                                color = if (msg.isUser) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                },
                                border = if (msg.isUser) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(msg.text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f, fill = false))
                                        Icon(
                                            Icons.AutoMirrored.Rounded.VolumeUp,
                                            contentDescription = "Hear message",
                                            modifier = Modifier.defaultMinSize(minWidth = 18.dp, minHeight = 18.dp),
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                    msg.englishTranslation?.let { tr ->
                                        Text(tr, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }

                            msg.correction?.takeIf { it.issues.isNotEmpty() }?.let { corr ->
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(top = 6.dp),
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text("Corrected: ${corr.corrected}", style = MaterialTheme.typography.labelLarge)
                                        corr.issues.forEach { issue ->
                                            Text("• ${issue.rule}: ${issue.explanation}", style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (state.isThinking) {
                        item(key = "typing") { TypingBubble() }
                    }
                    state.summary?.let { summary ->
                        item(key = "summary") { RoleplaySummaryCard(summary, onFinish = onBack) }
                    }
                    // One item in both cases, so that the end of the list is equally far from the last message.
                    item(key = "chat_bottom_anchor") {
                        if (pinsControls) {
                            Spacer(Modifier.height(1.dp))
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                suggestedReplies(Modifier)
                                umlautKeys(Modifier)
                            }
                        }
                    }
                }

                if (pinsControls) suggestedReplies(Modifier.padding(horizontal = 16.dp, vertical = 4.dp))

                sessionErrors()

                if (pinsControls) umlautKeys(Modifier.padding(horizontal = 16.dp, vertical = 6.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconButton(
                        onClick = triggerMic,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(
                            if (sttState is SttState.Listening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                            contentDescription = if (sttState is SttState.Listening) "Stop listening" else "Dictate German message",
                        )
                    }
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        placeholder = { Text("Write in German...") },
                        singleLine = true,
                        keyboardOptions = germanKeyboardOptions(ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { sendTyped() }),
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = sendTyped,
                        enabled = canSend,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send")
                    }
                }
            }
        }
    }
}

/** Not a live region: the partner speaks after every message. */
@Composable
private fun ReplyProgress(replies: Int, isFinished: Boolean) {
    val shown = replies.coerceAtMost(RoleplayUiState.REPLIES_TO_FINISH)
    // The bar stands after the count, so that it is the one that goes when there is no room for both.
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(if (isFinished) 4.dp else 8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
        maxLines = 1,
    ) {
        if (isFinished) {
            Icon(
                Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                // Grows with the word and is never higher, so that the title stays where it is.
                modifier = Modifier.size(with(LocalDensity.current) { 12.sp.toDp() }),
            )
        }
        Text(
            if (isFinished) "Done" else "$shown of ${RoleplayUiState.REPLIES_TO_FINISH} replies",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        if (!isFinished) {
            ExpressiveProgressBar(
                progress = shown.toFloat() / RoleplayUiState.REPLIES_TO_FINISH,
                // The words say it, so a screen reader needs no percentage beside them.
                modifier = Modifier
                    .width(80.dp)
                    .clearAndSetSemantics {},
            )
        }
    }
}

/** Always on the page, because a screen reader announces only changes in a region that it already knows. */
@Composable
private fun SessionErrors(messages: List<String>, onOpenSettings: (() -> Unit)?) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 1.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
    ) {
        messages.forEach { message ->
            Text(
                message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
            )
        }
    }
    onOpenSettings?.let {
        TextButton(onClick = it, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Open settings") }
    }
}

@Composable
private fun TypingBubble() {
    val reduceMotion = LocalReduceMotion.current
    val phase = rememberInfiniteTransition(label = "typing").animateFloat(
        initialValue = 0f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 900, easing = LinearEasing)),
        label = "typingDots",
    )
    val dotColor = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.semantics {
            contentDescription = "Partner is typing"
            liveRegion = LiveRegionMode.Polite
        },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            repeat(3) { index ->
                Box(
                    Modifier
                        .size(8.dp)
                        .graphicsLayer { alpha = if (reduceMotion || phase.value.toInt() == index) 1f else 0.35f }
                        .background(dotColor, CircleShape),
                )
            }
        }
    }
}

@Composable
private fun RoleplaySummaryCard(summary: RoleplaySummary, onFinish: () -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(Icons.Rounded.EmojiEvents, contentDescription = null, modifier = Modifier.size(32.dp))
            Text(
                "Gut gemacht! +${summary.xpEarned} XP",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                "You sent ${summary.learnerTurns} messages in German.",
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
            if (summary.grammarTips > 0) {
                Text(
                    "Grammar tips to look back on in the chat: ${summary.grammarTips}",
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )
            }
            Text(
                "Finish here, or just keep talking.",
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
            )
            Button(
                onClick = onFinish,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp),
            ) {
                Text("Finish")
            }
        }
    }
}
