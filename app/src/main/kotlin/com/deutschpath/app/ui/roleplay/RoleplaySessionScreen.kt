package com.deutschpath.app.ui.roleplay

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.deutschpath.core.domain.repository.LocalAiTutorEngine
import com.deutschpath.core.domain.repository.SpeechRecognizerEngine
import com.deutschpath.core.domain.repository.SpeechSynthesizerEngine
import com.deutschpath.core.model.RoleplayMessage
import com.deutschpath.core.model.RoleplayScenario
import com.deutschpath.core.model.SttState
import com.deutschpath.core.model.TtsSpeed
import com.deutschpath.core.ui.components.GermanUmlautToolbar
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class RoleplayUiState(
    val scenario: RoleplayScenario? = null,
    val isFreeTutor: Boolean = false,
    val messages: List<RoleplayMessage> = emptyList(),
    val activeBackend: String = "Offline German Tutor",
    val isThinking: Boolean = false,
)

@HiltViewModel
class RoleplayViewModel @Inject constructor(
    private val aiTutorEngine: LocalAiTutorEngine,
    private val ttsEngine: SpeechSynthesizerEngine,
    private val sttEngine: SpeechRecognizerEngine,
) : ViewModel() {

    private val _uiState = MutableStateFlow(RoleplayUiState())
    val uiState: StateFlow<RoleplayUiState> = _uiState.asStateFlow()

    private val _transcriptInput = MutableStateFlow("")
    val transcriptInput: StateFlow<String> = _transcriptInput.asStateFlow()

    private val messageSeq = AtomicLong(0L)
    private var awaitingSttResult = false

    init {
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
    }

    fun load(scenarioId: String) {
        if (_uiState.value.messages.isNotEmpty()) return
        if (scenarioId == "free_tutor") {
            _uiState.update {
                it.copy(
                    isFreeTutor = true,
                    messages = listOf(
                        RoleplayMessage(
                            id = "welcome_tutor",
                            isUser = false,
                            text = "Schreibe einen deutschen Satz!",
                            englishTranslation = "Type or speak any German sentence and I'll check conjugation, gender, accusative case, capitalization, and V2 word order offline.",
                        ),
                    ),
                )
            }
        } else {
            val scenario = aiTutorEngine.roleplayScenarios().firstOrNull { it.id == scenarioId }
                ?: aiTutorEngine.roleplayScenarios().first()
            _uiState.update {
                it.copy(
                    scenario = scenario,
                    messages = listOf(
                        RoleplayMessage(
                            id = "opening_${scenario.id}",
                            isUser = false,
                            text = scenario.openingGerman,
                            englishTranslation = scenario.openingEnglish,
                        ),
                    ),
                )
            }
        }
    }

    fun consumeTranscript(): String {
        val current = _transcriptInput.value
        _transcriptInput.value = ""
        return current
    }

    fun sendMessage(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty() || _uiState.value.isThinking) return
        val userMsg = RoleplayMessage(
            id = "user_${messageSeq.incrementAndGet()}",
            isUser = true,
            text = text,
        )
        _uiState.update { it.copy(messages = it.messages + userMsg, isThinking = true) }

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
                _uiState.update {
                    it.copy(messages = it.messages + reply)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        messages = it.messages + RoleplayMessage(
                            id = "err_${messageSeq.incrementAndGet()}",
                            isUser = false,
                            text = "Entschuldigung, bitte versuche es noch einmal.",
                            englishTranslation = e.message ?: "Offline tutor encountered an error.",
                        ),
                    )
                }
            } finally {
                _uiState.update { it.copy(isThinking = false) }
            }
        }
    }

    fun speak(text: String) {
        ttsEngine.speak(text, TtsSpeed.NORMAL)
    }

    fun startMic() {
        awaitingSttResult = true
        sttEngine.startListening()
    }

    fun stopAudio() {
        awaitingSttResult = false
        ttsEngine.stop()
        sttEngine.reset()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoleplaySessionRoute(
    scenarioId: String,
    onBack: () -> Unit,
    viewModel: RoleplayViewModel = hiltViewModel(),
) {
    LaunchedEffect(scenarioId) { viewModel.load(scenarioId) }
    DisposableEffect(Unit) {
        onDispose { viewModel.stopAudio() }
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val dictated by viewModel.transcriptInput.collectAsStateWithLifecycle()
    var input by rememberSaveable { mutableStateOf("") }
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
    val lastMessage = state.messages.lastOrNull()
    val sendUserMessage: (String) -> Unit = { raw ->
        if (raw.isNotBlank() && !state.isThinking) {
            pendingScrollToBottom = true
            viewModel.sendMessage(raw)
        }
    }

    LaunchedEffect(lastMessage?.id) {
        if (lastMessage != null && (pendingScrollToBottom || lastMessage.isUser || isNearBottom)) {
            listState.animateScrollToItem(state.messages.size)
            if (!lastMessage.isUser) {
                pendingScrollToBottom = false
            }
        }
    }

    LaunchedEffect(dictated) {
        if (dictated.isNotBlank()) {
            input = viewModel.consumeTranscript()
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

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            if (state.isFreeTutor) "Sentence Grammar Tutor" else state.scenario?.titleGerman ?: "Roleplay",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            state.activeBackend,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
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
            )
        },
        modifier = Modifier.imePadding(),
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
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
                item(key = "chat_bottom_anchor") {
                    Spacer(Modifier.height(1.dp))
                }
            }

            state.scenario?.suggestedReplies?.let { suggestions ->
                FlowRow(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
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

            micDeniedMessage?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                )
            }

            GermanUmlautToolbar(
                onInsertChar = { input += it },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IconButton(
                    onClick = {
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
                    },
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(Icons.Rounded.Mic, contentDescription = "Dictate German message")
                }
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    placeholder = { Text("Write in German...") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = {
                        sendUserMessage(input)
                        input = ""
                    },
                    enabled = input.isNotBlank() && !state.isThinking,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send")
                }
            }
        }
    }
}
