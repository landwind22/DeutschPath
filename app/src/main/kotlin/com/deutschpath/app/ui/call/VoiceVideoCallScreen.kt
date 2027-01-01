package com.deutschpath.app.ui.call

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.deutschpath.app.ui.common.ConfirmDialog
import com.deutschpath.app.ui.common.STORAGE_HINT
import com.deutschpath.app.ui.common.count
import com.deutschpath.app.ui.common.label
import com.deutschpath.app.ui.common.openAppPermissionSettings
import com.deutschpath.app.ui.common.scrollIntoViewOn
import com.deutschpath.app.ui.common.sentence
import com.deutschpath.core.domain.call.CallTopic
import com.deutschpath.core.domain.call.CallTopicCatalog
import com.deutschpath.core.domain.call.VoiceCallDialogueEngine
import com.deutschpath.core.domain.repository.LocalAiTutorEngine
import com.deutschpath.core.domain.repository.ProgressRepository
import com.deutschpath.core.domain.repository.SpeechRecognizerEngine
import com.deutschpath.core.domain.repository.SpeechSynthesizerEngine
import com.deutschpath.core.domain.repository.SrsRepository
import com.deutschpath.core.domain.repository.VoiceCallRepository
import com.deutschpath.core.model.AchievementId
import com.deutschpath.core.model.AvatarMood
import com.deutschpath.core.model.CallPersona
import com.deutschpath.core.model.CallSessionRecord
import com.deutschpath.core.model.CallTurn
import com.deutschpath.core.model.CaptionVisibilityMode
import com.deutschpath.core.model.GrammarIssue
import com.deutschpath.core.model.GrammaticalGender
import com.deutschpath.core.model.LearnerMemoryFact
import com.deutschpath.core.model.SrsCard
import com.deutschpath.core.model.SttState
import com.deutschpath.core.model.TtsEvent
import com.deutschpath.core.model.TtsSpeed
import com.deutschpath.core.model.TtsState
import com.deutschpath.core.speech.AUDIO_TAKEN_MESSAGE
import com.deutschpath.core.ui.components.LiveWaveformMeter
import com.deutschpath.core.ui.theme.LocalDeutschPathColors
import dagger.hilt.android.lifecycle.HiltViewModel
import java.security.MessageDigest
import java.time.LocalDate
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class VoiceVideoCallUiState(
    val persona: CallPersona = CallPersona.KLARA,
    val topic: CallTopic = CallTopicCatalog.topics.first(),
    val turns: List<CallTurn> = emptyList(),
    val captionMode: CaptionVisibilityMode = CallPersona.KLARA.defaultCaptionMode,
    val peekedTurnId: String? = null,
    val mood: AvatarMood = AvatarMood.IDLE,
    val suggestions: List<String> = emptyList(),
    val showHints: Boolean = false,
    val handsFreeEnabled: Boolean = false,
    val isHandsFreePaused: Boolean = false,
    val isThinking: Boolean = false,
    val isSpeaking: Boolean = false,
    val isCloserReached: Boolean = false,
    val elapsedSeconds: Int = 0,
    val usedBlindListening: Boolean = true,
    val showScorecard: Boolean = false,
    val savedSession: CallSessionRecord? = null,
    val isSessionSaved: Boolean = false,
    val newlyUnlocked: List<AchievementId> = emptyList(),
    val callStreakDays: Int = 0,
    val learnedFactsThisCall: List<LearnerMemoryFact> = emptyList(),
    val storedMemoryCount: Int = 0,
    val correctionsSavedToSrs: Boolean = false,
    val sttState: SttState = SttState.Idle,
    val errorMessage: String? = null,
) {
    val userTurnCount: Int get() = turns.count { it.isUser }
    val correctionsCount: Int get() = turns.count { it.isUser && it.correction?.isCorrect == false }

    /** One review card per fix. The tutor knows only some mistakes, so the sentence around a fix may still be wrong. */
    val correctionCards: List<GrammarIssue>
        get() = turns.filter { it.isUser }
            .flatMap { it.correction?.issues.orEmpty() }
            .filter { it.makesCard }
            .distinctBy { it.suggestion.lowercase(Locale.ROOT) }
    val avgPronunciation: Int
        get() {
            val scores = turns.mapNotNull { it.pronunciationScore }
            return if (scores.isEmpty()) 0 else scores.average().roundToInt()
        }
}

/** Masculine nouns that add -n or -en after "den" and "dem". The tutor leaves it out: "mit dem Kollege". */
private val nounsWithCaseEnding = setOf("herr", "kollege", "kunde", "mensch", "nachbar", "name")
private const val CALL_NOT_SAVED = "This call was not saved. $STORAGE_HINT"
private val whitespace = Regex("\\s+")

/** True when the suggestion is right by itself and the learner's own words can ask for it. */
private val GrammarIssue.makesCard: Boolean
    get() {
        val said = span.lowercase(Locale.ROOT).split(whitespace)
        val suggested = suggestion.lowercase(Locale.ROOT).split(whitespace)
        return when {
            // Only moved or capitalized: the words themselves were not checked, and the question would show them.
            said.sorted() == suggested.sorted() -> false
            // Lessons find a word's card by a front like "der Zug", so this one would keep the word's own card away.
            suggested.first() in setOf("der", "die", "das") -> false
            else -> suggested.last() !in nounsWithCaseEnding
        }
    }

@HiltViewModel
class VoiceVideoCallViewModel @Inject constructor(
    private val voiceCallRepository: VoiceCallRepository,
    private val progressRepository: ProgressRepository,
    private val srsRepository: SrsRepository,
    private val aiTutorEngine: LocalAiTutorEngine,
    private val ttsEngine: SpeechSynthesizerEngine,
    private val sttEngine: SpeechRecognizerEngine,
) : ViewModel() {

    private val dialogueEngine = VoiceCallDialogueEngine()
    private val _uiState = MutableStateFlow(VoiceVideoCallUiState())
    val uiState: StateFlow<VoiceVideoCallUiState> = _uiState.asStateFlow()

    private val turnSeq = AtomicLong(0L)
    private var initializedKey: String? = null
    private var startJob: Job? = null
    private var turnJob: Job? = null
    private var timerJob: Job? = null
    private var autoListenJob: Job? = null
    private var isPaused = false
    private var hasMicPermission = false
    private var awaitingSttResult = false
    private var pendingMicStart = false
    private var relistensLeft = MAX_RELISTENS
    private var activeTtsSessionId: Long = -1L

    /** The partner line that the learner has not heard to its end. It is spoken again when the call resumes. */
    private var unfinishedLine: Pair<String, TtsSpeed>? = null
    private var hasSavedSession = false
    private var sessionPersisted = false
    private var savingCorrections = false
    private var memoryFacts: List<LearnerMemoryFact> = emptyList()
    private val extractedThisCall = linkedMapOf<String, LearnerMemoryFact>()

    init {
        viewModelScope.launch {
            ttsEngine.state.collect { tts ->
                val speaking = tts is TtsState.Speaking
                _uiState.update { state ->
                    val nextMood = when {
                        speaking -> AvatarMood.SPEAKING
                        state.sttState is SttState.Listening -> AvatarMood.LISTENING
                        state.isThinking -> AvatarMood.THINKING
                        state.mood == AvatarMood.SPEAKING -> AvatarMood.IDLE
                        else -> state.mood
                    }
                    state.copy(
                        isSpeaking = speaking,
                        mood = nextMood,
                        errorMessage = state.errorMessage.takeUnless { speaking && it == AUDIO_TAKEN_MESSAGE },
                    )
                }
            }
        }
        viewModelScope.launch {
            ttsEngine.events.collect { event ->
                when (event) {
                    is TtsEvent.Completed -> if (event.sessionId == activeTtsSessionId) {
                        activeTtsSessionId = -1L
                        unfinishedLine = null
                        maybeTriggerHandsFreeListen()
                    }
                    is TtsEvent.Failed -> if (event.sessionId == activeTtsSessionId) {
                        activeTtsSessionId = -1L
                        autoListenJob?.cancel()
                        _uiState.update { it.copy(mood = AvatarMood.IDLE, errorMessage = event.message) }
                        // Without a voice the call goes on. While another app has the audio, the mic would hear that app.
                        if (event.message == AUDIO_TAKEN_MESSAGE) relistensLeft = 0 else unfinishedLine = null
                        relistenOrPauseHandsFree()
                    }
                }
            }
        }
        viewModelScope.launch {
            sttEngine.state.collect { stt ->
                _uiState.update { state ->
                    val nextMood = when {
                        stt is SttState.Listening -> AvatarMood.LISTENING
                        state.mood == AvatarMood.LISTENING && !state.isThinking -> AvatarMood.IDLE
                        else -> state.mood
                    }
                    state.copy(sttState = stt, mood = nextMood)
                }
                when (stt) {
                    is SttState.Result -> {
                        if (!awaitingSttResult) return@collect
                        awaitingSttResult = false
                        val transcript = stt.transcript.trim()
                        if (transcript.isNotEmpty()) {
                            submitUserTurn(transcript)
                        } else {
                            relistenOrPauseHandsFree()
                        }
                    }
                    is SttState.Error -> {
                        if (!awaitingSttResult) return@collect
                        awaitingSttResult = false
                        relistenOrPauseHandsFree()
                    }
                    else -> Unit
                }
            }
        }
        viewModelScope.launch {
            progressRepository.observeUserProgress().collect { progress ->
                _uiState.update { it.copy(callStreakDays = progress.callStreakDays) }
            }
        }
    }

    fun startCall(personaName: String, topicId: String?) {
        val persona = CallPersona.entries.firstOrNull { it.name == personaName } ?: CallPersona.KLARA
        val key = "${persona.name}_${topicId.orEmpty()}"
        if (initializedKey == key) return
        initializedKey = key
        hasSavedSession = false
        sessionPersisted = false
        extractedThisCall.clear()
        turnJob?.cancel()
        _uiState.value = VoiceVideoCallUiState(callStreakDays = _uiState.value.callStreakDays)

        startJob?.cancel()
        startJob = viewModelScope.launch {
            var memoryError: String? = null
            val facts: List<LearnerMemoryFact> = try {
                voiceCallRepository.observeMemoryFacts().first()
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w("DeutschPath", "Call memory failed to load", e)
                memoryError = "Could not load what ${persona.displayName} remembers. Keep talking, or reopen the call to retry."
                emptyList()
            }
            memoryFacts = facts
            val topic = CallTopicCatalog.findOrDefault(topicId)
            val opening = dialogueEngine.buildOpeningTurn(persona, topic, facts)
            _uiState.value = VoiceVideoCallUiState(
                persona = persona,
                topic = topic,
                turns = listOf(opening),
                captionMode = persona.defaultCaptionMode,
                mood = if (isPaused) AvatarMood.IDLE else AvatarMood.SPEAKING,
                suggestions = topic.starterSuggestions,
                showHints = persona.isGuided,
                usedBlindListening = persona.defaultCaptionMode == CaptionVisibilityMode.BLURRED_GERMAN,
                storedMemoryCount = facts.size,
                callStreakDays = _uiState.value.callStreakDays,
                errorMessage = memoryError,
            )
            if (!isPaused) startTimer()
            speakPartnerLine(opening.german)
        }
    }

    fun setMicPermission(granted: Boolean) {
        hasMicPermission = granted
    }

    fun setCaptionMode(mode: CaptionVisibilityMode) {
        _uiState.update { state ->
            state.copy(
                captionMode = mode,
                peekedTurnId = null,
                usedBlindListening = if (mode != CaptionVisibilityMode.BLURRED_GERMAN) false else state.usedBlindListening,
            )
        }
    }

    fun togglePeekTurn(turnId: String) {
        _uiState.update { state ->
            state.copy(peekedTurnId = if (state.peekedTurnId == turnId) null else turnId)
        }
    }

    fun toggleHints() {
        _uiState.update { it.copy(showHints = !it.showHints) }
    }

    fun setHandsFree(enabled: Boolean) {
        relistensLeft = MAX_RELISTENS
        _uiState.update { it.copy(handsFreeEnabled = enabled, isHandsFreePaused = false) }
        if (enabled) {
            maybeTriggerHandsFreeListen()
        } else {
            autoListenJob?.cancel()
        }
    }

    fun replayLine(text: String, speed: TtsSpeed = TtsSpeed.NORMAL) {
        autoListenJob?.cancel()
        awaitingSttResult = false
        sttEngine.stopListening()
        unfinishedLine = text to speed
        activeTtsSessionId = ttsEngine.speakTracked(text, speed)
    }

    /** During a pause the line waits for [onResume]. */
    private fun speakPartnerLine(text: String, speed: TtsSpeed = TtsSpeed.NORMAL) {
        unfinishedLine = text to speed
        if (!isPaused) activeTtsSessionId = ttsEngine.speakTracked(text, speed)
    }

    private fun relistenOrPauseHandsFree() {
        if (!_uiState.value.handsFreeEnabled || _uiState.value.isCloserReached) return
        if (relistensLeft > 0) {
            relistensLeft -= 1
            maybeTriggerHandsFreeListen()
        } else {
            _uiState.update { it.copy(isHandsFreePaused = true) }
        }
    }

    /** Waits for the persona to finish: a line still being spoken triggers this again when it completes. */
    private fun maybeTriggerHandsFreeListen() {
        val state = _uiState.value
        if (activeTtsSessionId != -1L) return
        if (!state.handsFreeEnabled || state.isHandsFreePaused || !hasMicPermission) return
        if (isPaused || state.showScorecard || state.isCloserReached) return
        autoListenJob?.cancel()
        autoListenJob = viewModelScope.launch {
            delay(450L)
            val latest = _uiState.value
            if (
                latest.handsFreeEnabled &&
                hasMicPermission &&
                !isPaused &&
                activeTtsSessionId == -1L &&
                !latest.showScorecard &&
                !latest.isCloserReached &&
                !latest.isThinking &&
                !latest.isSpeaking &&
                latest.sttState !is SttState.Listening
            ) {
                listen()
            }
        }
    }

    fun startMic() {
        // The permission dialog reports back before the screen resumes.
        if (isPaused) {
            pendingMicStart = true
            return
        }
        relistensLeft = MAX_RELISTENS
        listen()
    }

    private fun listen() {
        val state = _uiState.value
        if (isPaused || state.showScorecard || state.isCloserReached || state.isThinking || state.sttState is SttState.Listening) return
        autoListenJob?.cancel()
        activeTtsSessionId = -1L
        unfinishedLine = null
        ttsEngine.stop()
        _uiState.update { it.copy(isHandsFreePaused = false) }
        awaitingSttResult = true
        sttEngine.startListening()
    }

    fun stopMic() {
        autoListenJob?.cancel()
        // The learner chose to stop, so silence must not open the mic again.
        relistensLeft = 0
        sttEngine.finishListening()
    }

    fun submitUserTurn(rawText: String, expectedTarget: String? = null) {
        val text = rawText.trim()
        val state = _uiState.value
        if (text.isEmpty() || state.isThinking || state.showScorecard) return
        autoListenJob?.cancel()
        awaitingSttResult = false
        relistensLeft = MAX_RELISTENS
        sttEngine.stopListening()
        activeTtsSessionId = -1L
        unfinishedLine = null
        ttsEngine.stop()

        val nextTurnNumber = state.userTurnCount + 1
        val epochDay = LocalDate.now().toEpochDay()
        _uiState.update { it.copy(isThinking = true, isHandsFreePaused = false, mood = AvatarMood.THINKING, errorMessage = null) }

        turnJob?.cancel()
        turnJob = viewModelScope.launch {
            try {
                val mergedFacts = (extractedThisCall.values + memoryFacts).distinctBy { it.factKey }
                val localResult = dialogueEngine.reply(
                    persona = state.persona,
                    topic = state.topic,
                    userText = text,
                    userTurnNumber = nextTurnNumber,
                    memoryFacts = mergedFacts,
                    epochDay = epochDay,
                    expectedTarget = expectedTarget,
                )
                val userTurn = CallTurn(
                    id = "call_user_${turnSeq.incrementAndGet()}",
                    isUser = true,
                    german = text,
                    english = "",
                    pronunciationScore = localResult.pronunciationScore,
                    correction = localResult.userCorrection,
                )
                val updatedFacts = (localResult.extractedFacts + extractedThisCall.values + memoryFacts).distinctBy { it.factKey }
                localResult.extractedFacts.forEach { fact ->
                    extractedThisCall[fact.factKey] = fact
                }
                // The answer can take seconds, and the call may end or be saved before it is there.
                _uiState.update { it.copy(turns = it.turns + userTurn, learnedFactsThisCall = extractedThisCall.values.toList()) }
                val aiTurn = try {
                    aiTutorEngine.generateCallReply(
                        persona = state.persona,
                        topicId = state.topic.id,
                        userMessage = text,
                        history = state.turns + userTurn,
                        memoryFacts = updatedFacts,
                    )
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Exception) {
                    null
                } ?: localResult.partnerTurn

                if (_uiState.value.showScorecard) {
                    _uiState.update { it.copy(isThinking = false, mood = AvatarMood.IDLE) }
                    return@launch
                }

                val finalPartnerTurn = aiTurn.copy(id = "call_partner_${turnSeq.incrementAndGet()}")
                _uiState.update { current ->
                    current.copy(
                        turns = current.turns + finalPartnerTurn,
                        mood = localResult.mood,
                        suggestions = localResult.suggestions,
                        isThinking = false,
                        isCloserReached = localResult.isCloser,
                        peekedTurnId = null,
                    )
                }
                speakPartnerLine(finalPartnerTurn.german)
                // The app may have gone to the background before this turn counted.
                if (isPaused) saveInBackground()
            } catch (ce: CancellationException) {
                _uiState.update { it.copy(isThinking = false, mood = AvatarMood.IDLE) }
                throw ce
            } catch (e: Exception) {
                Log.w("DeutschPath", "Call turn failed", e)
                _uiState.update {
                    it.copy(isThinking = false, mood = AvatarMood.IDLE, errorMessage = "That did not work. Please send your reply again.")
                }
            }
        }
    }

    fun finishCall(onExitIfEmpty: () -> Unit) {
        val state = _uiState.value
        pauseAudioAndTimer()
        turnJob?.cancel()
        _uiState.update { it.copy(isThinking = false, mood = AvatarMood.IDLE) }
        if (state.userTurnCount == 0 && !state.showScorecard) {
            onExitIfEmpty()
            return
        }
        if (sessionPersisted) {
            _uiState.update { it.copy(showScorecard = true, errorMessage = null) }
            return
        }
        if (hasSavedSession) {
            _uiState.update { it.copy(showScorecard = true) }
            return
        }
        hasSavedSession = true
        val record = recordOf(state)
        val newFacts = extractedThisCall.values.toList()
        _uiState.update {
            it.copy(
                showScorecard = true,
                savedSession = record,
                learnedFactsThisCall = newFacts,
                errorMessage = null,
            )
        }
        viewModelScope.launch {
            try {
                save(record, newFacts)
                sessionPersisted = true
                val updatedProgress = try {
                    progressRepository.observeUserProgress().first()
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Exception) {
                    null
                }
                _uiState.update {
                    it.copy(
                        isSessionSaved = true,
                        callStreakDays = updatedProgress?.callStreakDays ?: it.callStreakDays,
                        errorMessage = null,
                    )
                }
            } catch (ce: CancellationException) {
                if (!sessionPersisted) hasSavedSession = false
                throw ce
            } catch (e: Exception) {
                Log.w("DeutschPath", "Call was not saved", e)
                if (!sessionPersisted) hasSavedSession = false
                _uiState.update { it.copy(errorMessage = CALL_NOT_SAVED) }
            }
        }
    }

    /** Android may end the app once it is off the screen, so the call is saved as it stands and again when it ends. */
    fun saveInBackground() {
        val state = _uiState.value
        if (state.userTurnCount == 0 || hasSavedSession) return
        if (state.showScorecard) {
            finishCall {}
            return
        }
        val record = recordOf(state)
        val newFacts = extractedThisCall.values.toList()
        _uiState.update { it.copy(savedSession = record) }
        viewModelScope.launch {
            try {
                save(record, newFacts)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w("DeutschPath", "Call was not saved in the background", e)
            }
        }
    }

    /** Every save of a call has the same id and day, and never less XP than an earlier one. */
    private fun recordOf(state: VoiceVideoCallUiState): CallSessionRecord {
        val earlier = state.savedSession
        val xpEarned = 20 + (state.userTurnCount * 4) + if (state.usedBlindListening) 10 else 0
        return CallSessionRecord(
            id = earlier?.id ?: "call_${UUID.randomUUID()}",
            persona = state.persona,
            topicId = state.topic.id,
            cefrLevel = state.topic.cefrLevel,
            epochDay = earlier?.epochDay ?: LocalDate.now().toEpochDay(),
            durationSeconds = state.elapsedSeconds.coerceAtLeast(1),
            userTurns = state.userTurnCount,
            averagePronunciation = state.avgPronunciation,
            correctionsCount = state.correctionsCount,
            usedBlindListening = state.usedBlindListening,
            xpEarned = maxOf(xpEarned, earlier?.xpEarned ?: 0),
            summary = "${count(state.userTurnCount, "turn")} with ${state.persona.displayName} on ${state.topic.title}.",
        )
    }

    /** Goes on when the screen goes away. A save returns only what it unlocked itself, so the recap adds them up. */
    private suspend fun save(record: CallSessionRecord, newFacts: List<LearnerMemoryFact>) {
        val unlocked = withContext(NonCancellable) { voiceCallRepository.recordCallSession(record, newFacts) }
        _uiState.update {
            if (it.savedSession?.id == record.id) it.copy(newlyUnlocked = it.newlyUnlocked + unlocked) else it
        }
    }

    fun deleteFact(factId: String) {
        viewModelScope.launch {
            try {
                voiceCallRepository.deleteMemoryFact(factId)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w("DeutschPath", "Memory fact was not deleted", e)
                _uiState.update { it.copy(errorMessage = "Could not delete that fact. Please try again.") }
                return@launch
            }
            extractedThisCall.entries.removeAll { it.value.id == factId }
            _uiState.update { state ->
                state.copy(learnedFactsThisCall = state.learnedFactsThisCall.filterNot { it.id == factId })
            }
        }
    }

    fun saveCorrectionsToSrs() {
        val state = _uiState.value
        val corrections = state.correctionCards
        if (state.correctionsSavedToSrs || savingCorrections || corrections.isEmpty()) return
        savingCorrections = true
        val today = LocalDate.now().toEpochDay()
        viewModelScope.launch {
            try {
                corrections.forEach { issue ->
                    val vocabId = "call_corr_${stableIdHash(issue.suggestion.lowercase(Locale.ROOT).trim())}"
                    srsRepository.insertCardIgnore(
                        SrsCard(
                            id = "srs_$vocabId",
                            vocabId = vocabId,
                            unitId = "voice_call",
                            frontGerman = issue.suggestion,
                            // The rule's part in brackets can name the answer: "Negation (kein vs nicht)".
                            backEnglish = "${issue.rule.substringBefore(" (")}: not \"${issue.span}\"",
                            ipa = "",
                            article = GrammaticalGender.NONE,
                            exampleGerman = "",
                            nextReviewEpochDay = today,
                        ),
                    )
                }
                // A call that failed to save still needs its Retry.
                _uiState.update {
                    it.copy(correctionsSavedToSrs = true, errorMessage = CALL_NOT_SAVED.takeUnless { hasSavedSession })
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w("DeutschPath", "Call corrections were not saved", e)
                _uiState.update { it.copy(errorMessage = "These corrections were not saved. $STORAGE_HINT") }
            } finally {
                savingCorrections = false
            }
        }
    }

    private fun stableIdHash(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(Locale.ROOT, it) }
    }

    fun onResume() {
        isPaused = false
        val isInCall = !_uiState.value.showScorecard && _uiState.value.turns.isNotEmpty()
        if (isInCall) startTimer()
        val line = unfinishedLine
        if (pendingMicStart) {
            pendingMicStart = false
            startMic()
        } else if (isInCall && line != null && activeTtsSessionId == -1L) {
            speakPartnerLine(line.first, line.second)
        } else if (relistensLeft > 0) {
            maybeTriggerHandsFreeListen()
        } else {
            relistenOrPauseHandsFree()
        }
    }

    /** A reply that is still being prepared goes on, so a turn is not lost when the learner looks away or rotates. */
    fun pauseAudioAndTimer() {
        isPaused = true
        pendingMicStart = false
        startJob?.cancel()
        if (_uiState.value.turns.isEmpty()) {
            initializedKey = null
        }
        timerJob?.cancel()
        autoListenJob?.cancel()
        awaitingSttResult = false
        activeTtsSessionId = -1L
        ttsEngine.stop()
        sttEngine.reset()
        _uiState.update { it.copy(mood = if (it.mood == AvatarMood.LISTENING) AvatarMood.IDLE else it.mood) }
    }

    private fun startTimer() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (true) {
                delay(1_000L)
                _uiState.update { it.copy(elapsedSeconds = it.elapsedSeconds + 1) }
            }
        }
    }

    private companion object {
        const val MAX_RELISTENS = 2
    }
}

@Composable
fun VoiceVideoCallRoute(
    personaName: String,
    topicId: String?,
    onBack: () -> Unit,
    viewModel: VoiceVideoCallViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var factIdToDelete by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(personaName, topicId) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        viewModel.setMicPermission(granted)
        viewModel.startCall(personaName, topicId)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> viewModel.pauseAudioAndTimer()
                Lifecycle.Event.ON_STOP -> viewModel.saveInBackground()
                Lifecycle.Event.ON_RESUME -> {
                    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                    viewModel.setMicPermission(granted)
                    if (!viewModel.uiState.value.showScorecard && viewModel.uiState.value.turns.isEmpty()) {
                        viewModel.startCall(personaName, topicId)
                    }
                    viewModel.onResume()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    BackHandler(enabled = !state.showScorecard) { viewModel.finishCall(onExitIfEmpty = onBack) }

    // Done waits for the save, so that a failed one is seen.
    var isDone by remember { mutableStateOf(false) }
    LaunchedEffect(isDone, state.isSessionSaved, state.errorMessage) {
        when {
            !isDone -> Unit
            state.isSessionSaved -> onBack()
            state.errorMessage != null -> isDone = false
        }
    }

    if (state.showScorecard) {
        PostCallScorecardScreen(
            state = state,
            onReplayLine = { text -> viewModel.replayLine(text, TtsSpeed.NORMAL) },
            onDeleteFact = { factIdToDelete = it },
            onSaveCorrectionsToSrs = viewModel::saveCorrectionsToSrs,
            onRetrySave = { viewModel.finishCall(onExitIfEmpty = onBack) },
            onDone = { if (state.errorMessage == null) isDone = true else onBack() },
        )
        state.learnedFactsThisCall.firstOrNull { it.id == factIdToDelete }?.let { fact ->
            ConfirmDialog(
                title = "Delete this fact?",
                text = "Klara and Bruno forget “${fact.sentence}”. You cannot undo this.",
                confirmLabel = "Delete",
                onConfirm = {
                    factIdToDelete = null
                    viewModel.deleteFact(fact.id)
                },
                onDismiss = { factIdToDelete = null },
            )
        }
    } else {
        VoiceVideoCallScreen(
            state = state,
            onBack = { viewModel.finishCall(onExitIfEmpty = onBack) },
            onSetCaptionMode = viewModel::setCaptionMode,
            onTogglePeek = viewModel::togglePeekTurn,
            onToggleHints = viewModel::toggleHints,
            onSetHandsFree = { enabled ->
                val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                viewModel.setMicPermission(granted)
                viewModel.setHandsFree(enabled)
            },
            onReplayLine = viewModel::replayLine,
            onStartMic = {
                viewModel.setMicPermission(true)
                viewModel.startMic()
            },
            onStopMic = viewModel::stopMic,
            onSendReply = { text -> viewModel.submitUserTurn(text, expectedTarget = null) },
            onSendFreeText = { text -> viewModel.submitUserTurn(text, expectedTarget = null) },
            onEndCall = { viewModel.finishCall(onExitIfEmpty = onBack) },
        )
    }
}

/** Always present and never empty-sized, because a screen reader only announces changes in a region it already knows. */
private fun Modifier.announcesChanges(): Modifier = fillMaxWidth()
    .defaultMinSize(minHeight = 1.dp)
    .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceVideoCallScreen(
    state: VoiceVideoCallUiState,
    onBack: () -> Unit,
    onSetCaptionMode: (CaptionVisibilityMode) -> Unit,
    onTogglePeek: (String) -> Unit,
    onToggleHints: () -> Unit,
    onSetHandsFree: (Boolean) -> Unit,
    onReplayLine: (String, TtsSpeed) -> Unit,
    onStartMic: () -> Unit,
    onStopMic: () -> Unit,
    onSendReply: (String) -> Unit,
    onSendFreeText: (String) -> Unit,
    onEndCall: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var micDeniedMessage by rememberSaveable { mutableStateOf<String?>(null) }
    var typedInput by rememberSaveable { mutableStateOf("") }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            micDeniedMessage = null
            onStartMic()
        } else {
            onSetHandsFree(false)
            micDeniedMessage = "Microphone denied — pick a reply chip or type below."
        }
    }
    val triggerMic = {
        if (state.sttState is SttState.Listening) {
            onStopMic()
        } else {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                micDeniedMessage = null
                onStartMic()
            } else {
                micLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    val latestPartner = state.turns.lastOrNull { !it.isUser }
    val isListening = state.sttState is SttState.Listening
    val rmsLevel = if (state.sttState is SttState.Listening) (state.sttState.rmsDb / 10f).coerceIn(0f, 1f) else 0f
    val minutes = state.elapsedSeconds / 60
    val seconds = state.elapsedSeconds % 60
    val formattedTime = "%d:%02d".format(Locale.ROOT, minutes, seconds)
    val isBlurred = latestPartner != null &&
        state.captionMode == CaptionVisibilityMode.BLURRED_GERMAN &&
        state.peekedTurnId != latestPartner.id

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            "${state.persona.displayName} · ${state.topic.title}",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.semantics { heading() },
                        )
                        Text(
                            "Turn ${state.userTurnCount}/${state.persona.targetTurns} · $formattedTime · ${state.topic.cefrLevel.code}",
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
                actions = {
                    if (state.storedMemoryCount > 0) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(end = 10.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(Icons.Rounded.Psychology, contentDescription = null, modifier = Modifier.size(14.dp))
                                Text("${state.storedMemoryCount}", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                },
            )
        },
        modifier = modifier
            .imePadding()
            .keepScreenOn(),
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PersonaAvatarCanvas(
                    persona = state.persona,
                    mood = state.mood,
                    isSpeaking = state.isSpeaking,
                    rmsLevel = rmsLevel,
                    size = 164.dp,
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    CaptionVisibilityMode.entries.forEach { mode ->
                        FilterChip(
                            selected = state.captionMode == mode,
                            onClick = { onSetCaptionMode(mode) },
                            label = { Text(mode.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        )
                    }
                }

                latestPartner?.let { partner ->
                    Surface(
                        shape = MaterialTheme.shapes.extraLarge,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .scrollIntoViewOn(partner.id),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            BlindGermanCaption(
                                text = partner.german,
                                isHidden = isBlurred,
                                textStyle = MaterialTheme.typography.titleLarge,
                                textAlign = TextAlign.Center,
                                onClick = {
                                    if (state.captionMode == CaptionVisibilityMode.BLURRED_GERMAN) {
                                        onTogglePeek(partner.id)
                                    } else {
                                        onReplayLine(partner.german, TtsSpeed.NORMAL)
                                    }
                                },
                            )

                            if (state.captionMode == CaptionVisibilityMode.GERMAN_AND_ENGLISH) {
                                Text(
                                    text = partner.english,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                            }

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                AssistChip(
                                    onClick = { onReplayLine(partner.german, TtsSpeed.NORMAL) },
                                    label = { Text("1.0x") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                                )
                                AssistChip(
                                    onClick = { onReplayLine(partner.german, TtsSpeed.SLOW) },
                                    label = { Text("0.7x") },
                                    leadingIcon = { Icon(Icons.Rounded.SlowMotionVideo, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                                )
                                if (state.captionMode == CaptionVisibilityMode.BLURRED_GERMAN) {
                                    AssistChip(
                                        onClick = { onTogglePeek(partner.id) },
                                        label = { Text(if (isBlurred) "Peek DE" else "Hide DE") },
                                        leadingIcon = {
                                            Icon(
                                                if (isBlurred) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        },
                                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                if (state.correctionsCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    ) {
                        Text(
                            "${count(state.correctionsCount, "grammar tip")} saved for recap",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        )
                    }
                }

                LiveWaveformMeter(rmsLevel = rmsLevel, isRecording = isListening)

                if (state.sttState is SttState.Listening && state.sttState.partialText.isNotBlank()) {
                    Text(
                        "“${state.sttState.partialText}”",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center,
                    )
                }

                Column(
                    modifier = Modifier.announcesChanges(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val sttError = (state.sttState as? SttState.Error)?.message
                    listOfNotNull(sttError, micDeniedMessage, state.errorMessage).distinct().forEach { err ->
                        Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
                    }
                    if (state.handsFreeEnabled && state.isHandsFreePaused) {
                        Text(
                            "Hands-Free paused. Tap the mic to carry on.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                if (micDeniedMessage != null) {
                    TextButton(onClick = context::openAppPermissionSettings) { Text("Open settings") }
                }

                if (state.isCloserReached) {
                    Button(
                        onClick = onEndCall,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 52.dp),
                    ) {
                        Icon(Icons.Rounded.EmojiEvents, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("View Call Recap")
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        FilledTonalIconButton(
                            onClick = triggerMic,
                            enabled = !state.isThinking,
                            modifier = Modifier.size(64.dp),
                        ) {
                            Icon(
                                if (isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                contentDescription = if (isListening) "Stop listening" else "Speak reply",
                                modifier = Modifier.size(30.dp),
                            )
                        }
                        Row(
                            modifier = Modifier
                                .toggleable(value = state.handsFreeEnabled, role = Role.Switch) { enabled ->
                                    if (enabled && ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                                        micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                    onSetHandsFree(enabled)
                                }
                                .defaultMinSize(minHeight = 48.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text("Hands-Free", style = MaterialTheme.typography.labelMedium)
                            Switch(checked = state.handsFreeEnabled, onCheckedChange = null)
                        }
                    }
                }

                if (state.suggestions.isNotEmpty() && !state.isCloserReached) {
                    if (!state.persona.isGuided && !state.showHints) {
                        OutlinedButton(
                            onClick = onToggleHints,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) {
                            Icon(Icons.Rounded.Lightbulb, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Hint")
                        }
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            state.suggestions.forEach { reply ->
                                AssistChip(
                                    onClick = { onSendReply(reply) },
                                    enabled = !state.isThinking,
                                    label = { Text(reply) },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                                )
                            }
                        }
                    }
                }

                if (!state.isCloserReached) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = typedInput,
                            onValueChange = { typedInput = it },
                            placeholder = { Text("Or type in German...") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = {
                                if (typedInput.isNotBlank()) {
                                    onSendFreeText(typedInput)
                                    typedInput = ""
                                }
                            },
                            enabled = typedInput.isNotBlank() && !state.isThinking,
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send reply")
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Button(
                onClick = onEndCall,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .padding(bottom = 10.dp),
            ) {
                Icon(Icons.Rounded.CallEnd, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("End Call")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PostCallScorecardScreen(
    state: VoiceVideoCallUiState,
    onReplayLine: (String) -> Unit,
    onDeleteFact: (String) -> Unit,
    onSaveCorrectionsToSrs: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    onRetrySave: (() -> Unit)? = null,
) {
    val semantic = LocalDeutschPathColors.current
    val session = state.savedSession
    val xp = session?.xpEarned ?: 20

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Call Recap · ${state.persona.displayName}", modifier = Modifier.semantics { heading() }) },
                navigationIcon = {
                    IconButton(onClick = onDone, modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Done")
                    }
                },
            )
        },
        modifier = modifier,
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(40.dp))
                        Text(
                            "Call Complete!",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.semantics { heading() },
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            RecapBadge(Icons.Rounded.AutoAwesome, "+$xp XP")
                            RecapBadge(Icons.Rounded.LocalFireDepartment, "${state.callStreakDays}d Call Streak")
                            if (state.usedBlindListening) {
                                RecapBadge(Icons.Rounded.Hearing, "Blind Listening")
                            }
                            if (state.avgPronunciation > 0) {
                                RecapBadge(Icons.Rounded.Mic, "${state.avgPronunciation}% Pron.")
                            }
                        }
                        if (state.newlyUnlocked.isNotEmpty()) {
                            Text(
                                "Unlocked: ${state.newlyUnlocked.joinToString { it.title }}",
                                style = MaterialTheme.typography.labelLarge,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
                Column(modifier = Modifier.announcesChanges()) {
                    state.errorMessage?.let { err ->
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(err, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                if (onRetrySave != null && state.savedSession != null && !state.isSessionSaved) {
                                    OutlinedButton(
                                        onClick = onRetrySave,
                                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                                    ) {
                                        Text("Retry Save")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (state.learnedFactsThisCall.isNotEmpty()) {
                item {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "New Facts ${state.persona.displayName} Learned",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            state.learnedFactsThisCall.forEach { fact ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        fact.sentence,
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.weight(1f),
                                    )
                                    IconButton(
                                        onClick = { onDeleteFact(fact.id) },
                                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                                    ) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete fact: ${fact.label}")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (state.correctionCards.isNotEmpty()) {
                item {
                    FilledTonalButton(
                        onClick = onSaveCorrectionsToSrs,
                        enabled = !state.correctionsSavedToSrs,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp),
                    ) {
                        Icon(Icons.Rounded.Style, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (state.correctionsSavedToSrs) {
                                "Corrections saved to review"
                            } else {
                                "Save ${count(state.correctionCards.size, "correction")} to review"
                            },
                        )
                    }
                }
            }

            item {
                Text(
                    "Call Transcript",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.semantics { heading() },
                )
            }

            items(state.turns, key = { it.id }) { turn ->
                Surface(
                    onClick = { onReplayLine(turn.german) },
                    shape = MaterialTheme.shapes.large,
                    color = if (turn.isUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                    border = if (turn.isUser) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                if (turn.isUser) "You" else state.persona.displayName,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = "Replay line", modifier = Modifier.size(16.dp))
                        }
                        Text(turn.german, style = MaterialTheme.typography.bodyLarge)
                        if (turn.english.isNotBlank()) {
                            Text(turn.english, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        turn.correction?.takeIf { !it.isCorrect }?.let { corr ->
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = semantic.warningContainer,
                                contentColor = semantic.onWarningContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("Suggested fix: ${corr.corrected}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                    corr.issues.forEach { issue ->
                                        Text("${issue.rule}: ${issue.explanation}", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Button(
                    onClick = onDone,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 52.dp),
                ) {
                    Text("Done")
                }
            }
        }
    }
}

@Composable
fun BlindGermanCaption(
    text: String,
    isHidden: Boolean,
    textStyle: TextStyle,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight = FontWeight.Normal,
    textAlign: TextAlign = TextAlign.Start,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = text,
            style = textStyle,
            fontWeight = fontWeight,
            textAlign = textAlign,
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    when {
                        isHidden && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> Modifier.blur(10.dp).clearAndSetSemantics {}
                        isHidden -> Modifier.alpha(0f).clearAndSetSemantics {}
                        else -> Modifier
                    },
                ),
        )
        if (isHidden) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.matchParentSize(),
            ) {}
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.Center)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Rounded.VisibilityOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "German hidden — tap to peek",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun RecapBadge(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(14.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}
