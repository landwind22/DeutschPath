package com.deutschpath.app.ui.lesson

import android.Manifest
import android.content.pm.PackageManager
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.deutschpath.core.domain.call.ExplainMyAnswerUseCase
import com.deutschpath.core.domain.repository.CurriculumRepository
import com.deutschpath.core.domain.repository.LocalAiTutorEngine
import com.deutschpath.core.domain.repository.ProgressRepository
import com.deutschpath.core.domain.repository.SpeechRecognizerEngine
import com.deutschpath.core.domain.repository.SpeechSynthesizerEngine
import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.domain.usecase.CompleteLessonUseCase
import com.deutschpath.core.domain.usecase.EvaluateExerciseAnswerUseCase
import com.deutschpath.core.domain.usecase.EvaluateSpeechAttemptUseCase
import com.deutschpath.core.model.AchievementId
import com.deutschpath.core.model.AnswerExplanation
import com.deutschpath.core.model.Exercise
import com.deutschpath.core.model.Lesson
import com.deutschpath.core.model.PronunciationResult
import com.deutschpath.core.model.SpokenWordTimestamp
import com.deutschpath.core.model.SttState
import com.deutschpath.core.model.TtsSpeed
import com.deutschpath.core.model.TtsState
import com.deutschpath.core.ui.components.AudioControlsRow
import com.deutschpath.core.ui.components.ExpressiveLoadingSpinner
import com.deutschpath.core.ui.components.ExpressiveProgressBar
import com.deutschpath.core.ui.components.GermanUmlautToolbar
import com.deutschpath.core.ui.components.LiveWaveformMeter
import com.deutschpath.core.ui.components.PronunciationFeedbackCard
import com.deutschpath.core.ui.theme.LocalDeutschPathColors
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LessonPlayerUiState(
    val isLoading: Boolean = true,
    val lesson: Lesson? = null,
    val currentIndex: Int = 0,
    val correctCount: Int = 0,
    val skippedCount: Int = 0,
    val answeredCorrectly: Boolean? = null,
    val isSkipped: Boolean = false,
    val feedbackMessage: String = "",
    val isComplete: Boolean = false,
    val xpAwarded: Int = 0,
    val newlyUnlocked: List<AchievementId> = emptyList(),
    val heartsEnabled: Boolean = false,
    val heartsRemaining: Int = 5,
    val defaultTtsSpeed: TtsSpeed = TtsSpeed.NORMAL,
    val hapticsEnabled: Boolean = true,
    val lastPronunciation: PronunciationResult? = null,
    val lastSubmittedAnswer: String = "",
    val answerExplanation: AnswerExplanation? = null,
    val isExplaining: Boolean = false,
    val isSpeaking: Boolean = false,
    val sttState: SttState = SttState.Idle,
) {
    val currentExercise: Exercise?
        get() = lesson?.exercises?.getOrNull(currentIndex)
}

@HiltViewModel
class LessonPlayerViewModel @Inject constructor(
    private val curriculumRepository: CurriculumRepository,
    private val progressRepository: ProgressRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val evaluateAnswerUseCase: EvaluateExerciseAnswerUseCase,
    private val completeLessonUseCase: CompleteLessonUseCase,
    private val evaluateSpeechAttemptUseCase: EvaluateSpeechAttemptUseCase,
    private val ttsEngine: SpeechSynthesizerEngine,
    private val sttEngine: SpeechRecognizerEngine,
    private val explainAnswerUseCase: ExplainMyAnswerUseCase,
    private val aiTutorEngine: LocalAiTutorEngine,
) : ViewModel() {

    private val _uiState = MutableStateFlow(LessonPlayerUiState())
    val uiState: StateFlow<LessonPlayerUiState> = _uiState.asStateFlow()

    private var loadedUnitId: String = ""
    private var loadedLessonId: String = ""
    private var awaitingSttResult: Boolean = false
    private var evaluationInFlight: Boolean = false
    private var completionInFlight: Boolean = false

    init {
        viewModelScope.launch {
            ttsEngine.state.collect { tts ->
                _uiState.update { it.copy(isSpeaking = tts is TtsState.Speaking) }
            }
        }
        viewModelScope.launch {
            sttEngine.state.collect { stt ->
                _uiState.update { it.copy(sttState = stt) }
                when (stt) {
                    is SttState.Result -> {
                        if (!awaitingSttResult) return@collect
                        awaitingSttResult = false
                        val current = _uiState.value
                        val ex = current.currentExercise
                        if (ex is Exercise.SpeakingDrill && current.answeredCorrectly == null && !current.isSkipped) {
                            scoreSpeakingAttempt(ex, stt.transcript, stt.wordTimestamps)
                        }
                    }
                    is SttState.Error -> awaitingSttResult = false
                    else -> Unit
                }
            }
        }
    }

    fun load(unitId: String, lessonId: String) {
        if (loadedLessonId == lessonId && _uiState.value.lesson != null) return
        loadedUnitId = unitId
        loadedLessonId = lessonId
        viewModelScope.launch {
            try {
                curriculumRepository.ensureSeeded()
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.e("DeutschPath", "Lesson seeding failed", e)
            }
            val prefs = preferencesRepository.observePreferences().first()
            val progress = progressRepository.observeUserProgress().first()
            val lesson = curriculumRepository.observeLesson(lessonId).first()
            _uiState.update {
                it.copy(
                    isLoading = false,
                    lesson = lesson,
                    heartsEnabled = prefs.heartsEnabled,
                    heartsRemaining = progress.heartsRemaining,
                    defaultTtsSpeed = prefs.defaultTtsSpeed,
                    hapticsEnabled = prefs.hapticsEnabled,
                )
            }
        }
    }

    fun speak(text: String, speed: TtsSpeed = _uiState.value.defaultTtsSpeed) {
        ttsEngine.speak(text, speed)
    }

    fun refillHearts() {
        viewModelScope.launch {
            progressRepository.refillHearts()
            _uiState.update { it.copy(heartsRemaining = 5) }
        }
    }

    fun disableHeartsAndContinue() {
        viewModelScope.launch {
            preferencesRepository.update { it.copy(heartsEnabled = false) }
            _uiState.update { it.copy(heartsEnabled = false) }
        }
    }

    fun startListening() {
        val state = _uiState.value
        if (state.answeredCorrectly != null || state.isSkipped) return
        awaitingSttResult = true
        sttEngine.startListening()
    }

    fun stopListening() {
        awaitingSttResult = false
        sttEngine.stopListening()
    }

    fun stopAudio() {
        awaitingSttResult = false
        ttsEngine.stop()
        sttEngine.reset()
    }

    fun submitMultipleChoice(selectedIndex: Int, correctIndex: Int, correctLabel: String, hint: String) {
        val correct = selectedIndex == correctIndex
        val ex = _uiState.value.currentExercise
        val pickedText = when (ex) {
            is Exercise.MultipleChoice -> ex.options.getOrElse(selectedIndex) { "" }
            is Exercise.ListeningComprehension -> ex.options.getOrElse(selectedIndex) { "" }
            else -> ""
        }
        recordEvaluation(
            correct = correct,
            message = if (correct) "Richtig! $hint" else "Correct answer: $correctLabel. $hint",
            submittedAnswer = pickedText,
        )
    }

    fun submitFillInBlank(exercise: Exercise.FillInTheBlank, input: String) {
        val correct = evaluateAnswerUseCase.evaluateText(exercise, input)
        recordEvaluation(
            correct = correct,
            message = if (correct) {
                "Richtig! ${exercise.grammarHint}"
            } else {
                "Expected '${exercise.blankAnswer}'. ${exercise.grammarHint}"
            },
            submittedAnswer = input.trim(),
        )
    }

    fun submitSentenceBuild(exercise: Exercise.SentenceBuild, tokens: List<String>) {
        val correct = evaluateAnswerUseCase.evaluateSentenceBuild(exercise, tokens)
        val expected = exercise.targetGermanTokens.joinToString(" ")
        recordEvaluation(
            correct = correct,
            message = if (correct) {
                "Richtig! $expected"
            } else {
                "Expected: $expected — ${exercise.grammarHint}"
            },
            submittedAnswer = tokens.joinToString(" "),
        )
    }

    fun submitWordMatchCompleted(hint: String) {
        recordEvaluation(correct = true, message = "All pairs matched! $hint", submittedAnswer = "")
    }

    fun explainCurrentAnswer() {
        val state = _uiState.value
        val exercise = state.currentExercise ?: return
        if (state.isExplaining || state.answerExplanation != null) return
        val isCorrect = state.answeredCorrectly ?: false
        _uiState.update { it.copy(isExplaining = true) }
        viewModelScope.launch {
            try {
                val explanation = aiTutorEngine.explainAnswer(exercise, state.lastSubmittedAnswer, isCorrect)
                    ?: explainAnswerUseCase(exercise, state.lastSubmittedAnswer, isCorrect)
                _uiState.update { it.copy(answerExplanation = explanation, isExplaining = false) }
            } catch (ce: CancellationException) {
                _uiState.update { it.copy(isExplaining = false) }
                throw ce
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        answerExplanation = explainAnswerUseCase(exercise, state.lastSubmittedAnswer, isCorrect),
                        isExplaining = false,
                    )
                }
            }
        }
    }

    fun skipSpeakingExercise() {
        val state = _uiState.value
        if (state.answeredCorrectly != null || state.isSkipped || evaluationInFlight) return
        stopAudio()
        _uiState.update {
            it.copy(
                skippedCount = it.skippedCount + 1,
                answeredCorrectly = null,
                isSkipped = true,
                feedbackMessage = "Skipped speaking drill for now. Practice anytime in the Practice tab!",
            )
        }
    }

    fun scoreSpeakingAttempt(
        exercise: Exercise.SpeakingDrill,
        transcript: String,
        wordTimestamps: List<SpokenWordTimestamp> = emptyList(),
    ) {
        val state = _uiState.value
        if (state.answeredCorrectly != null || state.isSkipped || evaluationInFlight) return
        evaluationInFlight = true
        viewModelScope.launch {
            try {
                val result = evaluateSpeechAttemptUseCase(
                    targetGerman = exercise.targetGerman,
                    transcript = transcript,
                    todayEpochDay = LocalDate.now().toEpochDay(),
                    wordTimestamps = wordTimestamps,
                )
                _uiState.update { it.copy(lastPronunciation = result) }
                recordEvaluationLocked(
                    correct = result.score >= 60,
                    message = result.tips.firstOrNull().orEmpty(),
                    submittedAnswer = transcript,
                )
            } catch (ce: CancellationException) {
                throw ce
            } finally {
                evaluationInFlight = false
            }
        }
    }

    fun nextOrFinish() {
        val state = _uiState.value
        val lesson = state.lesson ?: return
        if (state.isComplete || completionInFlight) return
        awaitingSttResult = false
        sttEngine.reset()
        if (state.currentIndex + 1 < lesson.exercises.size) {
            _uiState.update {
                it.copy(
                    currentIndex = it.currentIndex + 1,
                    answeredCorrectly = null,
                    isSkipped = false,
                    feedbackMessage = "",
                    lastPronunciation = null,
                    lastSubmittedAnswer = "",
                    answerExplanation = null,
                    isExplaining = false,
                )
            }
        } else {
            completionInFlight = true
            val gradedCount = (lesson.exercises.size - state.skippedCount).coerceAtLeast(1)
            val scorePercent = ((state.correctCount * 100) / gradedCount).coerceIn(0, 100)
            val xp = lesson.xpReward + if (scorePercent >= 90) 10 else 0
            viewModelScope.launch {
                try {
                    val newly = completeLessonUseCase(
                        unitId = loadedUnitId,
                        lessonId = loadedLessonId,
                        scorePercent = scorePercent,
                        baseXp = lesson.xpReward,
                        todayEpochDay = LocalDate.now().toEpochDay(),
                    )
                    _uiState.update {
                        it.copy(
                            isComplete = true,
                            xpAwarded = xp,
                            newlyUnlocked = newly,
                        )
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } finally {
                    completionInFlight = false
                }
            }
        }
    }

    private fun recordEvaluation(correct: Boolean, message: String, submittedAnswer: String = "") {
        val state = _uiState.value
        if (evaluationInFlight || state.answeredCorrectly != null || state.isSkipped) return
        evaluationInFlight = true
        viewModelScope.launch {
            try {
                recordEvaluationLocked(correct, message, submittedAnswer)
            } catch (ce: CancellationException) {
                throw ce
            } finally {
                evaluationInFlight = false
            }
        }
    }

    private suspend fun recordEvaluationLocked(correct: Boolean, message: String, submittedAnswer: String = "") {
        var remaining = _uiState.value.heartsRemaining
        if (!correct && _uiState.value.heartsEnabled) {
            remaining = progressRepository.decrementHeart()
        }
        _uiState.update {
            it.copy(
                correctCount = if (correct) it.correctCount + 1 else it.correctCount,
                answeredCorrectly = correct,
                feedbackMessage = message,
                lastSubmittedAnswer = submittedAnswer,
                heartsRemaining = remaining,
            )
        }
    }
}

@Composable
fun LessonPlayerRoute(
    unitId: String,
    lessonId: String,
    onExit: () -> Unit,
    viewModel: LessonPlayerViewModel = hiltViewModel(),
) {
    LaunchedEffect(unitId, lessonId) {
        viewModel.load(unitId, lessonId)
    }
    DisposableEffect(Unit) {
        onDispose { viewModel.stopAudio() }
    }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LessonPlayerScreen(
        state = state,
        onSpeak = viewModel::speak,
        onStartListening = viewModel::startListening,
        onStopListening = viewModel::stopListening,
        onSubmitMultipleChoice = viewModel::submitMultipleChoice,
        onSubmitFillInBlank = viewModel::submitFillInBlank,
        onSubmitSentenceBuild = viewModel::submitSentenceBuild,
        onSubmitWordMatch = viewModel::submitWordMatchCompleted,
        onSkipSpeaking = viewModel::skipSpeakingExercise,
        onRefillHearts = viewModel::refillHearts,
        onDisableHearts = viewModel::disableHeartsAndContinue,
        onExplainAnswer = viewModel::explainCurrentAnswer,
        onContinue = viewModel::nextOrFinish,
        onExit = onExit,
    )
}

@Composable
fun LessonPlayerScreen(
    state: LessonPlayerUiState,
    onSpeak: (String, TtsSpeed) -> Unit,
    onStartListening: () -> Unit,
    onStopListening: () -> Unit,
    onSubmitMultipleChoice: (Int, Int, String, String) -> Unit,
    onSubmitFillInBlank: (Exercise.FillInTheBlank, String) -> Unit,
    onSubmitSentenceBuild: (Exercise.SentenceBuild, List<String>) -> Unit,
    onSubmitWordMatch: (String) -> Unit,
    onSkipSpeaking: () -> Unit,
    onContinue: () -> Unit,
    onExit: () -> Unit,
    onRefillHearts: () -> Unit = {},
    onDisableHearts: () -> Unit = {},
    onExplainAnswer: () -> Unit = {},
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var micDeniedMessage by rememberSaveable { mutableStateOf<String?>(null) }
    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            micDeniedMessage = null
            onStartListening()
        } else {
            micDeniedMessage = "Microphone permission denied. You can skip this drill or enable it in App Settings."
        }
    }

    LaunchedEffect(state.answeredCorrectly) {
        if (state.hapticsEnabled && state.answeredCorrectly != null) {
            haptics.performHapticFeedback(
                if (state.answeredCorrectly) HapticFeedbackType.TextHandleMove else HapticFeedbackType.LongPress,
            )
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
        color = MaterialTheme.colorScheme.background,
    ) {
        when {
            state.isLoading -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    ExpressiveLoadingSpinner()
                }
            }
            state.lesson == null -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Lesson not found.")
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = onExit) { Text("Back to Path") }
                    }
                }
            }
            state.isComplete -> {
                LessonCompleteSummary(
                    lessonTitle = state.lesson.title,
                    correctCount = state.correctCount,
                    totalCount = (state.lesson.exercises.size - state.skippedCount).coerceAtLeast(1),
                    xpAwarded = state.xpAwarded,
                    newlyUnlocked = state.newlyUnlocked,
                    onDone = onExit,
                )
            }
            state.heartsEnabled && state.heartsRemaining == 0 -> {
                OutOfHeartsRecovery(
                    onRefill = onRefillHearts,
                    onDisableHearts = onDisableHearts,
                    onExit = onExit,
                )
            }
            else -> {
                val lesson = state.lesson
                val exercise = state.currentExercise
                if (exercise == null) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("No exercises available for this lesson.")
                            Spacer(Modifier.height(12.dp))
                            Button(onClick = onExit) { Text("Back to Path") }
                        }
                    }
                    return@Surface
                }
                val progress = (state.currentIndex + if (state.answeredCorrectly != null || state.isSkipped) 1 else 0).toFloat() /
                    lesson.exercises.size.coerceAtLeast(1).toFloat()

                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        IconButton(
                            onClick = onExit,
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Exit lesson")
                        }
                        ExpressiveProgressBar(
                            progress = progress,
                            modifier = Modifier.weight(1f),
                        )
                        if (state.heartsEnabled) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(end = 8.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.Favorite,
                                    contentDescription = "Hearts remaining",
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = "${state.heartsRemaining}",
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                        }
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text(
                            text = "${state.currentIndex + 1} of ${lesson.exercises.size} · ${lesson.title}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = exercise.prompt,
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground,
                        )

                        when (exercise) {
                            is Exercise.MultipleChoice -> MultipleChoiceExerciseView(
                                exercise = exercise,
                                answered = state.answeredCorrectly != null,
                                isSpeaking = state.isSpeaking,
                                onSpeak = onSpeak,
                                onSelect = { idx ->
                                    onSubmitMultipleChoice(
                                        idx,
                                        exercise.correctIndex,
                                        exercise.options[exercise.correctIndex],
                                        exercise.grammarHint,
                                    )
                                },
                            )
                            is Exercise.ListeningComprehension -> ListeningExerciseView(
                                exercise = exercise,
                                answered = state.answeredCorrectly != null,
                                isSpeaking = state.isSpeaking,
                                onSpeak = onSpeak,
                                onSelect = { idx ->
                                    onSubmitMultipleChoice(
                                        idx,
                                        exercise.correctIndex,
                                        exercise.options[exercise.correctIndex],
                                        exercise.grammarHint,
                                    )
                                },
                            )
                            is Exercise.FillInTheBlank -> FillInBlankExerciseView(
                                exercise = exercise,
                                answered = state.answeredCorrectly != null,
                                onSubmit = { onSubmitFillInBlank(exercise, it) },
                            )
                            is Exercise.SentenceBuild -> SentenceBuildExerciseView(
                                exercise = exercise,
                                answered = state.answeredCorrectly != null,
                                onSubmit = { onSubmitSentenceBuild(exercise, it) },
                            )
                            is Exercise.WordMatch -> WordMatchExerciseView(
                                exercise = exercise,
                                answered = state.answeredCorrectly != null,
                                onComplete = { onSubmitWordMatch(exercise.grammarHint) },
                            )
                            is Exercise.SpeakingDrill -> SpeakingExerciseView(
                                exercise = exercise,
                                answered = state.answeredCorrectly != null || state.isSkipped,
                                isSpeaking = state.isSpeaking,
                                sttState = state.sttState,
                                micDeniedMessage = micDeniedMessage,
                                pronunciationResult = state.lastPronunciation,
                                onSpeak = onSpeak,
                                onToggleRecord = {
                                    if (state.sttState is SttState.Listening) {
                                        onStopListening()
                                    } else {
                                        val granted = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.RECORD_AUDIO,
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (granted) {
                                            micDeniedMessage = null
                                            onStartListening()
                                        } else {
                                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        }
                                    }
                                },
                                onSkip = onSkipSpeaking,
                            )
                        }
                    }

                    if (state.answeredCorrectly != null || state.isSkipped) {
                        val answerAudio = exercise.audioAnswerText()
                        FeedbackFooter(
                            isCorrect = state.answeredCorrectly,
                            message = state.feedbackMessage,
                            isLast = state.currentIndex + 1 == lesson.exercises.size,
                            onListenAnswer = answerAudio?.let { audio -> { onSpeak(audio, state.defaultTtsSpeed) } },
                            explanation = state.answerExplanation,
                            isExplaining = state.isExplaining,
                            onExplain = if (!state.isSkipped) onExplainAnswer else null,
                            onContinue = onContinue,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MultipleChoiceExerciseView(
    exercise: Exercise.MultipleChoice,
    answered: Boolean,
    isSpeaking: Boolean,
    onSpeak: (String, TtsSpeed) -> Unit,
    onSelect: (Int) -> Unit,
) {
    var selected by rememberSaveable(exercise.id) { mutableIntStateOf(-1) }
    val optionOrder = remember(exercise.id) {
        exercise.options.indices.shuffled(Random(exercise.id.hashCode()))
    }
    exercise.germanAudioText?.let { audio ->
        AudioControlsRow(
            onPlayNormal = { onSpeak(audio, TtsSpeed.NORMAL) },
            onPlaySlow = { onSpeak(audio, TtsSpeed.SLOW) },
            isPlaying = isSpeaking,
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        optionOrder.forEach { idx ->
            val option = exercise.options[idx]
            val isPicked = selected == idx
            Surface(
                onClick = {
                    if (!answered) {
                        selected = idx
                        onSelect(idx)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 56.dp),
                shape = MaterialTheme.shapes.medium,
                color = if (isPicked) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
                border = BorderStroke(
                    width = if (isPicked) 2.dp else 1.dp,
                    color = if (isPicked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                ),
            ) {
                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Text(
                        text = option,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun ListeningExerciseView(
    exercise: Exercise.ListeningComprehension,
    answered: Boolean,
    isSpeaking: Boolean,
    onSpeak: (String, TtsSpeed) -> Unit,
    onSelect: (Int) -> Unit,
) {
    LaunchedEffect(exercise.id) {
        onSpeak(exercise.audioGerman, TtsSpeed.NORMAL)
    }
    var selected by rememberSaveable(exercise.id) { mutableIntStateOf(-1) }
    val optionOrder = remember(exercise.id) {
        exercise.options.indices.shuffled(Random(exercise.id.hashCode()))
    }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AudioControlsRow(
                onPlayNormal = { onSpeak(exercise.audioGerman, TtsSpeed.NORMAL) },
                onPlaySlow = { onSpeak(exercise.audioGerman, TtsSpeed.SLOW) },
                isPlaying = isSpeaking,
            )
            Text(
                text = exercise.englishQuestion,
                style = MaterialTheme.typography.titleMedium,
            )
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        optionOrder.forEach { idx ->
            val option = exercise.options[idx]
            val isPicked = selected == idx
            Surface(
                onClick = {
                    if (!answered) {
                        selected = idx
                        onSelect(idx)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 56.dp),
                shape = MaterialTheme.shapes.medium,
                color = if (isPicked) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
                border = BorderStroke(
                    width = if (isPicked) 2.dp else 1.dp,
                    color = if (isPicked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                ),
            ) {
                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Text(option, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

@Composable
private fun FillInBlankExerciseView(
    exercise: Exercise.FillInTheBlank,
    answered: Boolean,
    onSubmit: (String) -> Unit,
) {
    var text by rememberSaveable(exercise.id) { mutableStateOf("") }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = exercise.sentenceTemplate,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = exercise.translation,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (exercise.wordHints.isNotEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            exercise.wordHints.forEach { hint ->
                FilterChip(
                    selected = text.equals(hint, ignoreCase = true),
                    onClick = { if (!answered) text = hint },
                    label = { Text(hint) },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                )
            }
        }
    }
    OutlinedTextField(
        value = text,
        onValueChange = { if (!answered) text = it },
        label = { Text("German word") },
        singleLine = true,
        enabled = !answered,
        modifier = Modifier.fillMaxWidth(),
    )
    GermanUmlautToolbar(onInsertChar = { ch -> if (!answered) text += ch })
    if (!answered) {
        Button(
            onClick = { onSubmit(text) },
            enabled = text.isNotBlank(),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 52.dp),
        ) {
            Text("Check answer")
        }
    }
}

@Composable
private fun SentenceBuildExerciseView(
    exercise: Exercise.SentenceBuild,
    answered: Boolean,
    onSubmit: (List<String>) -> Unit,
) {
    val pool = remember(exercise.id) {
        (exercise.targetGermanTokens + exercise.distractorTokens).shuffled(Random(exercise.id.hashCode()))
    }
    val selectedIndices = remember(exercise.id) { mutableStateListOf<Int>() }

    Text(
        text = "\"${exercise.englishPrompt}\"",
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 84.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        FlowRow(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (selectedIndices.isEmpty()) {
                Text(
                    text = "Tap words below to build the German sentence",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(8.dp),
                )
            } else {
                selectedIndices.forEach { poolIdx ->
                    FilterChip(
                        selected = true,
                        onClick = { if (!answered) selectedIndices.remove(poolIdx) },
                        label = { Text(pool[poolIdx]) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    )
                }
            }
        }
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        pool.forEachIndexed { idx, token ->
            val used = idx in selectedIndices
            FilterChip(
                selected = false,
                enabled = !used && !answered,
                onClick = { selectedIndices += idx },
                label = { Text(token) },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            )
        }
    }
    if (!answered) {
        Button(
            onClick = { onSubmit(selectedIndices.map { pool[it] }) },
            enabled = selectedIndices.isNotEmpty(),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 52.dp),
        ) {
            Text("Check sentence")
        }
    }
}

@Composable
private fun WordMatchExerciseView(
    exercise: Exercise.WordMatch,
    answered: Boolean,
    onComplete: () -> Unit,
) {
    val germanWords = remember(exercise.id) {
        exercise.pairs.map { it.german }.shuffled(Random("${exercise.id}_de".hashCode()))
    }
    val englishWords = remember(exercise.id) {
        exercise.pairs.map { it.english }.shuffled(Random("${exercise.id}_en".hashCode()))
    }
    val pairMap = remember(exercise.id) { exercise.pairs.associate { it.german to it.english } }

    var pickedGerman by remember(exercise.id) { mutableStateOf<String?>(null) }
    var wrongPair by remember(exercise.id) { mutableStateOf<Pair<String, String>?>(null) }
    val matched = remember(exercise.id) { mutableStateMapOf<String, Boolean>() }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (wrongPair != null) {
            Text(
                text = "Not a match — try another pair.",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                germanWords.forEach { de ->
                    val isDone = matched[de] == true
                    val isSelected = pickedGerman == de
                    val isWrong = wrongPair?.first == de
                    Surface(
                        onClick = {
                            if (!isDone && !answered) {
                                pickedGerman = de
                                wrongPair = null
                            }
                        },
                        enabled = !isDone && !answered,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 56.dp),
                        shape = MaterialTheme.shapes.medium,
                        color = when {
                            isDone -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                            isWrong -> MaterialTheme.colorScheme.errorContainer
                            isSelected -> MaterialTheme.colorScheme.primaryContainer
                            else -> MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        border = BorderStroke(
                            width = if (isSelected || isWrong) 2.dp else 1.dp,
                            color = if (isWrong) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant,
                        ),
                    ) {
                        Box(Modifier.padding(12.dp), contentAlignment = Alignment.CenterStart) {
                            Text(de, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                englishWords.forEach { en ->
                    val isDone = exercise.pairs.any { it.english == en && matched[it.german] == true }
                    val isWrong = wrongPair?.second == en
                    Surface(
                        onClick = {
                            val de = pickedGerman ?: return@Surface
                            if (pairMap[de] == en) {
                                matched[de] = true
                                pickedGerman = null
                                wrongPair = null
                                if (matched.size == exercise.pairs.size && !answered) {
                                    onComplete()
                                }
                            } else {
                                wrongPair = de to en
                                pickedGerman = null
                            }
                        },
                        enabled = !isDone && !answered,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 56.dp),
                        shape = MaterialTheme.shapes.medium,
                        color = when {
                            isDone -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                            isWrong -> MaterialTheme.colorScheme.errorContainer
                            else -> MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        border = BorderStroke(
                            width = if (isWrong) 2.dp else 1.dp,
                            color = if (isWrong) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant,
                        ),
                    ) {
                        Box(Modifier.padding(12.dp), contentAlignment = Alignment.CenterStart) {
                            Text(en, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SpeakingExerciseView(
    exercise: Exercise.SpeakingDrill,
    answered: Boolean,
    isSpeaking: Boolean,
    sttState: SttState,
    micDeniedMessage: String?,
    pronunciationResult: PronunciationResult?,
    onSpeak: (String, TtsSpeed) -> Unit,
    onToggleRecord: () -> Unit,
    onSkip: () -> Unit,
) {
    val isListening = sttState is SttState.Listening
    val rms = if (sttState is SttState.Listening) (sttState.rmsDb / 10f).coerceIn(0f, 1f) else 0f

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(exercise.targetGerman, style = MaterialTheme.typography.headlineSmall)
            Text(exercise.ipaHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            Text(exercise.englishMeaning, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(exercise.phoneticFocus, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
            Spacer(Modifier.height(4.dp))
            AudioControlsRow(
                onPlayNormal = { onSpeak(exercise.targetGerman, TtsSpeed.NORMAL) },
                onPlaySlow = { onSpeak(exercise.targetGerman, TtsSpeed.SLOW) },
                isPlaying = isSpeaking,
            )
        }
    }

    LiveWaveformMeter(rmsLevel = rms, isRecording = isListening)

    if (sttState is SttState.Listening && sttState.partialText.isNotBlank()) {
        Text(
            text = "Hearing: \"${sttState.partialText}\"",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
        )
    }
    if (sttState is SttState.Error) {
        Text(
            text = sttState.message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
    micDeniedMessage?.let { msg ->
        Text(
            text = msg,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }

    Button(
        onClick = onToggleRecord,
        enabled = !answered,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .semantics {
                contentDescription = if (isListening) "Stop recording" else "Start speaking German phrase"
            },
    ) {
        Icon(if (isListening) Icons.Rounded.Stop else Icons.Rounded.Mic, contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text(if (isListening) "Stop & score" else "Tap mic to speak")
    }

    pronunciationResult?.let {
        PronunciationFeedbackCard(result = it)
    }

    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        TextButton(
            onClick = onSkip,
            enabled = !answered,
            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
        ) {
            Text("Can't speak now — skip")
        }
    }
}

@Composable
private fun FeedbackFooter(
    isCorrect: Boolean?,
    message: String,
    isLast: Boolean,
    onListenAnswer: (() -> Unit)?,
    onContinue: () -> Unit,
    explanation: AnswerExplanation? = null,
    isExplaining: Boolean = false,
    onExplain: (() -> Unit)? = null,
) {
    val semantic = LocalDeutschPathColors.current
    val (bg, fg, icon, title) = when (isCorrect) {
        true -> FeedbackStyle(semantic.successContainer, semantic.onSuccessContainer, Icons.Rounded.CheckCircle, "Well done!")
        false -> FeedbackStyle(MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer, Icons.Rounded.ErrorOutline, "Keep practicing")
        null -> FeedbackStyle(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurface, Icons.Rounded.Mic, "Drill skipped")
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = bg,
        contentColor = fg,
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(imageVector = icon, contentDescription = null)
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
                if (onListenAnswer != null) {
                    IconButton(
                        onClick = onListenAnswer,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = "Listen to answer",
                        )
                    }
                }
            }
            Text(text = message, style = MaterialTheme.typography.bodyMedium)
            if (explanation != null) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(explanation.ruleName, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        Text(explanation.whyRuleApplies, style = MaterialTheme.typography.bodySmall)
                        Text("Example: ${explanation.targetExample}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                        Text("Tip: ${explanation.memoryTip}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else if (onExplain != null) {
                OutlinedButton(
                    onClick = onExplain,
                    enabled = !isExplaining,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp),
                ) {
                    Icon(Icons.Rounded.Lightbulb, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isExplaining) "Analyzing grammar..." else "Explain My Answer")
                }
            }
            Button(
                onClick = onContinue,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 52.dp),
            ) {
                Text(if (isLast) "Finish lesson" else "Continue")
            }
        }
    }
}

@Composable
private fun OutOfHeartsRecovery(
    onRefill: () -> Unit,
    onDisableHearts: () -> Unit,
    onExit: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.Favorite,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.size(64.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text("Out of Hearts", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Refill your hearts to continue immediately, or turn off optional hearts mode for unlimited practice.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = onRefill,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 52.dp),
        ) {
            Text("Refill Hearts (5)")
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = onDisableHearts,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 52.dp),
        ) {
            Text("Continue without Hearts")
        }
        Spacer(Modifier.height(8.dp))
        TextButton(
            onClick = onExit,
            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
        ) {
            Text("Back to path")
        }
    }
}

private data class FeedbackStyle(
    val bg: androidx.compose.ui.graphics.Color,
    val fg: androidx.compose.ui.graphics.Color,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val title: String,
)

private fun Exercise.audioAnswerText(): String? = when (this) {
    is Exercise.MultipleChoice -> germanAudioText
    is Exercise.ListeningComprehension -> audioGerman
    is Exercise.FillInTheBlank -> sentenceTemplate.replace("___", blankAnswer)
    is Exercise.SentenceBuild -> targetGermanTokens.joinToString(" ")
    is Exercise.SpeakingDrill -> targetGerman
    is Exercise.WordMatch -> null
}

@Composable
private fun LessonCompleteSummary(
    lessonTitle: String,
    correctCount: Int,
    totalCount: Int,
    xpAwarded: Int,
    newlyUnlocked: List<AchievementId>,
    onDone: () -> Unit,
) {
    val accuracy = ((correctCount * 100) / totalCount.coerceAtLeast(1)).coerceIn(0, 100)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.EmojiEvents,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(72.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text("Lektion geschafft!", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(6.dp))
        Text(lessonTitle, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            SummaryStat("XP Earned", "+$xpAwarded")
            SummaryStat("Accuracy", "$accuracy%")
            SummaryStat("SRS Cards", "Updated")
        }
        if (newlyUnlocked.isNotEmpty()) {
            Spacer(Modifier.height(20.dp))
            newlyUnlocked.forEach { ach ->
                Text(
                    text = "Unlocked: ${ach.title}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        Spacer(Modifier.height(32.dp))
        Button(
            onClick = onDone,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 54.dp),
        ) {
            Text("Back to path")
        }
    }
}

@Composable
private fun SummaryStat(label: String, value: String) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
