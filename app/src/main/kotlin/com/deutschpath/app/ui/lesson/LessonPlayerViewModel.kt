package com.deutschpath.app.ui.lesson

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.deutschpath.core.domain.call.ExplainMyAnswerUseCase
import com.deutschpath.core.domain.lesson.LessonSession
import com.deutschpath.core.domain.lesson.StepOutcome
import com.deutschpath.core.domain.repository.CurriculumRepository
import com.deutschpath.core.domain.repository.FeedbackSound
import com.deutschpath.core.domain.repository.FeedbackSoundPlayer
import com.deutschpath.core.domain.repository.LocalAiTutorEngine
import com.deutschpath.core.domain.repository.ProgressRepository
import com.deutschpath.core.domain.repository.SpeechRecognizerEngine
import com.deutschpath.core.domain.repository.SpeechSynthesizerEngine
import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.domain.usecase.AnswerGrade
import com.deutschpath.core.domain.usecase.CompleteLessonUseCase
import com.deutschpath.core.domain.usecase.EvaluateExerciseAnswerUseCase
import com.deutschpath.core.domain.usecase.EvaluateSpeechAttemptUseCase
import com.deutschpath.core.model.AchievementId
import com.deutschpath.core.model.AnswerExplanation
import com.deutschpath.core.model.Exercise
import com.deutschpath.core.model.GermanText
import com.deutschpath.core.model.Lesson
import com.deutschpath.core.model.PronunciationResult
import com.deutschpath.core.model.SpokenWordTimestamp
import com.deutschpath.core.model.SttState
import com.deutschpath.core.model.TtsSpeed
import com.deutschpath.core.model.TtsState
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import javax.inject.Inject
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
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What the learner hands in for one exercise. */
sealed interface LessonAnswer {
    data class Option(val index: Int) : LessonAnswer
    data class Text(val value: String) : LessonAnswer
    data class Tokens(val tokens: List<String>) : LessonAnswer
    data class Pairs(val mistakes: Int) : LessonAnswer
}

data class LessonFeedback(
    val outcome: StepOutcome,
    val title: String,
    val solutionLabel: String = "",
    val solution: String? = null,
    val note: String = "",
    val submittedAnswer: String = "",
    val comboMilestone: Int? = null,
)

@Serializable
data class LessonSummary(
    val xpEarned: Int,
    val accuracyPercent: Int,
    val activeSeconds: Long,
    val bestCombo: Int,
    val streakDays: Int,
    val streakExtended: Boolean,
    val wordsToReview: Int,
    val newlyUnlocked: List<AchievementId>,
)

/**
 * What the learner had when the lesson was opened, so its end can show what the whole lesson earned.
 * State from an older version has no [completedCount].
 */
@Serializable
private data class LessonStart(val streakDays: Int, val unlocked: Set<AchievementId>, val completedCount: Int? = null)

enum class LessonProblem { LOAD_FAILED, SAVE_FAILED }

data class LessonPlayerUiState(
    val isLoading: Boolean = true,
    val lesson: Lesson? = null,
    val session: LessonSession = LessonSession(lesson?.exercises?.size ?: 0),
    val feedback: LessonFeedback? = null,
    val summary: LessonSummary? = null,
    val problem: LessonProblem? = null,
    val heartsEnabled: Boolean = false,
    val heartsRemaining: Int = 5,
    val heartsSaveFailed: Boolean = false,
    val defaultTtsSpeed: TtsSpeed = TtsSpeed.NORMAL,
    val hapticsEnabled: Boolean = true,
    val lastPronunciation: PronunciationResult? = null,
    val speakingTriesLeft: Int = MAX_SPEAKING_TRIES,
    val answerExplanation: AnswerExplanation? = null,
    val isExplaining: Boolean = false,
    val isSpeaking: Boolean = false,
    val audioError: String? = null,
    val sttState: SttState = SttState.Idle,
    val isScoring: Boolean = false,
) {
    val currentExercise: Exercise?
        get() = session.currentIndex?.let { lesson?.exercises?.getOrNull(it) }

    companion object {
        const val MAX_SPEAKING_TRIES = 3
    }
}

@HiltViewModel
class LessonPlayerViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val curriculumRepository: CurriculumRepository,
    private val progressRepository: ProgressRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val evaluateAnswerUseCase: EvaluateExerciseAnswerUseCase,
    private val completeLessonUseCase: CompleteLessonUseCase,
    private val evaluateSpeechAttemptUseCase: EvaluateSpeechAttemptUseCase,
    private val ttsEngine: SpeechSynthesizerEngine,
    private val sttEngine: SpeechRecognizerEngine,
    private val soundPlayer: FeedbackSoundPlayer,
    private val explainAnswerUseCase: ExplainMyAnswerUseCase,
    private val aiTutorEngine: LocalAiTutorEngine,
) : ViewModel() {

    private val _uiState = MutableStateFlow(LessonPlayerUiState())
    val uiState: StateFlow<LessonPlayerUiState> = _uiState.asStateFlow()

    private var unitId = ""
    private var lessonId = ""
    private var soundEffectsEnabled = true
    private var awaitingSttResult = false
    private var scoringSpeech = false
    private var savingCompletion = false
    private var loadJob: Job? = null
    private var explainJob: Job? = null
    private var scoringTimeout: Job? = null
    private var resumedAtNanos: Long? = null
    private var activeNanos = savedStateHandle.get<Long>(KEY_ACTIVE_NANOS) ?: 0L

    init {
        viewModelScope.launch {
            ttsEngine.state.collect { tts ->
                _uiState.update {
                    it.copy(
                        isSpeaking = tts is TtsState.Speaking,
                        audioError = when (tts) {
                            is TtsState.Error -> tts.message
                            is TtsState.Speaking -> null
                            TtsState.Idle -> it.audioError
                        },
                    )
                }
            }
        }
        viewModelScope.launch {
            sttEngine.state.collect { stt ->
                _uiState.update { it.copy(sttState = stt) }
                when (stt) {
                    is SttState.Result -> if (awaitingSttResult) {
                        awaitingSttResult = false
                        scoreSpeakingAttempt(stt.transcript, stt.wordTimestamps)
                    }
                    is SttState.Error -> {
                        awaitingSttResult = false
                        endScoring()
                    }
                    SttState.Idle -> endScoring()
                    is SttState.Listening -> Unit
                }
            }
        }
    }

    fun load(unitId: String, lessonId: String) {
        if (this.lessonId == lessonId && (loadJob?.isActive == true || _uiState.value.lesson != null)) return
        this.unitId = unitId
        this.lessonId = lessonId
        _uiState.update { it.copy(isLoading = true, problem = null) }
        loadJob = viewModelScope.launch {
            val seeded = trySeeding()
            try {
                val prefs = preferencesRepository.observePreferences().first()
                val progress = progressRepository.observeUserProgress().first()
                rememberStart(progress.currentStreakDays)
                val lesson = curriculumRepository.observeLesson(lessonId).first()
                soundEffectsEnabled = prefs.soundEffectsEnabled
                val session = lesson?.let { restoreSession(it) } ?: LessonSession(lesson?.exercises?.size ?: 0)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        problem = if (lesson == null && !seeded) LessonProblem.LOAD_FAILED else null,
                        lesson = lesson,
                        session = session,
                        summary = restoreSummary(),
                        heartsEnabled = prefs.heartsEnabled,
                        heartsRemaining = progress.heartsRemaining,
                        defaultTtsSpeed = prefs.defaultTtsSpeed,
                        hapticsEnabled = prefs.hapticsEnabled,
                    )
                }
                if (session.exerciseCount > 0 && session.isFinished && _uiState.value.summary == null) completeLesson()
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.e(TAG, "Lesson loading failed", e)
                _uiState.update { it.copy(isLoading = false, problem = LessonProblem.LOAD_FAILED) }
            }
        }
    }

    /** An installed lesson stays playable when a content refresh fails, so a failure here is not final. */
    private suspend fun trySeeding(): Boolean = try {
        curriculumRepository.ensureSeeded()
        true
    } catch (ce: CancellationException) {
        throw ce
    } catch (e: Exception) {
        Log.e(TAG, "Lesson seeding failed", e)
        false
    }

    /** A process death on the feedback sheet loses its text, so a restored run moves on to the next step. */
    private fun restoreSession(lesson: Lesson): LessonSession? =
        savedStateHandle.get<String>(KEY_SESSION)
            ?.let { runCatching { Json.decodeFromString<LessonSession>(it) }.getOrNull() }
            ?.takeIf { it.exerciseCount == lesson.exercises.size }
            ?.advance()

    private suspend fun rememberStart(streakDays: Int) {
        if (KEY_START in savedStateHandle) return
        val unlocked = progressRepository.observeAchievements().first().filter { it.isUnlocked }.map { it.id }.toSet()
        val completedCount = progressRepository.lessonCompletedCount(lessonId)
        savedStateHandle[KEY_START] = Json.encodeToString(LessonStart(streakDays, unlocked, completedCount))
    }

    private fun restoreSummary(): LessonSummary? =
        savedStateHandle.get<String>(KEY_SUMMARY)
            ?.let { runCatching { Json.decodeFromString<LessonSummary>(it) }.getOrNull() }

    fun retry() {
        when (_uiState.value.problem) {
            LessonProblem.LOAD_FAILED -> load(unitId, lessonId)
            LessonProblem.SAVE_FAILED -> completeLesson()
            null -> Unit
        }
    }

    fun onResume() {
        resumedAtNanos = System.nanoTime()
    }

    fun onPause() {
        activeNanos = activeNanosNow()
        resumedAtNanos = null
        savedStateHandle[KEY_ACTIVE_NANOS] = activeNanos
        stopAudio()
    }

    private fun activeNanosNow(): Long =
        activeNanos + (resumedAtNanos?.let { System.nanoTime() - it } ?: 0L)

    fun speak(text: String, speed: TtsSpeed = _uiState.value.defaultTtsSpeed) {
        if (_uiState.value.sttState is SttState.Listening) {
            awaitingSttResult = false
            endScoring()
            sttEngine.reset()
        }
        // The state flow drops an equal value, so an old error would hide a second failure with the same message.
        if (ttsEngine.state.value is TtsState.Error) ttsEngine.stop()
        _uiState.update { it.copy(audioError = null) }
        ttsEngine.speak(text, speed)
    }

    fun refillHearts() = launchGuarded("Refilling hearts", onFailure = ::showHeartsFailure) {
        progressRepository.refillHearts()
        _uiState.update { it.copy(heartsRemaining = 5, heartsSaveFailed = false) }
    }

    fun disableHeartsAndContinue() = launchGuarded("Turning hearts off", onFailure = ::showHeartsFailure) {
        preferencesRepository.update { it.copy(heartsEnabled = false) }
        _uiState.update { it.copy(heartsEnabled = false, heartsSaveFailed = false) }
    }

    private fun showHeartsFailure() = _uiState.update { it.copy(heartsSaveFailed = true) }

    fun startListening() {
        val state = _uiState.value
        if (state.feedback != null || state.isScoring || scoringSpeech) return
        ttsEngine.stop()
        _uiState.update { it.copy(audioError = null) }
        awaitingSttResult = true
        sttEngine.startListening()
    }

    /** The learner has finished talking: score what was heard. */
    fun finishListening() {
        if (!awaitingSttResult || _uiState.value.isScoring) return
        _uiState.update { it.copy(isScoring = true) }
        sttEngine.finishListening()
        // A recognizer ends its take within seconds. This is for one that never answers.
        scoringTimeout = viewModelScope.launch {
            delay(SCORING_TIMEOUT_MILLIS)
            _uiState.update { it.copy(audioError = "Could not score that take. Try again.") }
            stopAudio()
        }
    }

    private fun endScoring() {
        scoringTimeout?.cancel()
        _uiState.update { it.copy(isScoring = false) }
    }

    fun stopAudio() {
        awaitingSttResult = false
        endScoring()
        ttsEngine.stop()
        sttEngine.reset()
    }

    fun submit(answer: LessonAnswer) {
        val state = _uiState.value
        val exercise = state.currentExercise ?: return
        if (state.feedback != null) return
        val feedback = grade(exercise, answer) ?: return
        record(feedback)
    }

    private fun grade(exercise: Exercise, answer: LessonAnswer): LessonFeedback? = when {
        exercise is Exercise.MultipleChoice && answer is LessonAnswer.Option ->
            gradeOption(exercise.options, exercise.correctIndex, answer.index, exercise.grammarHint)
        exercise is Exercise.ListeningComprehension && answer is LessonAnswer.Option ->
            gradeOption(exercise.options, exercise.correctIndex, answer.index, exercise.grammarHint)
        exercise is Exercise.FillInTheBlank && answer is LessonAnswer.Text -> gradeBlank(exercise, answer.value.trim())
        exercise is Exercise.SentenceBuild && answer is LessonAnswer.Tokens -> {
            val submitted = answer.tokens.joinToString(" ")
            if (evaluateAnswerUseCase.evaluateSentenceBuild(exercise, answer.tokens)) {
                correct(note = exercise.grammarHint, submitted = submitted)
            } else {
                incorrect(exercise.targetGermanTokens.joinToString(" "), exercise.grammarHint, submitted)
            }
        }
        exercise is Exercise.WordMatch && answer is LessonAnswer.Pairs ->
            if (answer.mistakes <= ALLOWED_MATCH_MISTAKES) {
                correct(note = exercise.grammarHint)
            } else {
                LessonFeedback(
                    outcome = StepOutcome.INCORRECT,
                    title = "All matched, with ${answer.mistakes} mix-ups",
                    note = "These pairs come back once more at the end. ${exercise.grammarHint}".trim(),
                )
            }
        else -> null
    }

    private fun gradeBlank(exercise: Exercise.FillInTheBlank, submitted: String): LessonFeedback {
        val answers = listOf(exercise.blankAnswer) + exercise.acceptedAnswers
        return when (evaluateAnswerUseCase.gradeText(exercise, submitted)) {
            AnswerGrade.CORRECT -> {
                val noun = answers.firstOrNull {
                    GermanText.fold(it) == GermanText.fold(submitted) && exercise.isNounWithoutCapital(submitted, it)
                }
                val praise = correct(note = exercise.grammarHint, submitted = submitted)
                if (noun == null) praise else praise.copy(solutionLabel = "Nouns start with a capital letter:", solution = noun)
            }
            AnswerGrade.TYPO -> LessonFeedback(
                outcome = StepOutcome.CORRECT,
                title = "Almost perfect!",
                solutionLabel = "Watch the spelling:",
                solution = evaluateAnswerUseCase.intendedAnswer(exercise, submitted) ?: exercise.blankAnswer,
                note = exercise.grammarHint,
                submittedAnswer = submitted,
            )
            AnswerGrade.WRONG -> {
                val intended = answers.firstOrNull { missingUmlauts(submitted, it) > 0 && !exercise.isNounWithoutCapital(submitted, it) }
                    ?: return incorrect(exercise.blankAnswer, exercise.grammarHint, submitted)
                val isOne = missingUmlauts(submitted, intended) == 1
                incorrect(intended, exercise.grammarHint, submitted)
                    .copy(solutionLabel = if (isOne) "Only the umlaut is missing:" else "Only the umlauts are missing:")
            }
        }
    }

    private fun gradeOption(options: List<String>, correctIndex: Int, picked: Int, hint: String): LessonFeedback {
        val submitted = options.getOrElse(picked) { "" }
        return if (picked == correctIndex) correct(hint, submitted) else incorrect(options[correctIndex], hint, submitted)
    }

    private fun correct(note: String, submitted: String = "") = LessonFeedback(
        outcome = StepOutcome.CORRECT,
        title = PRAISE[_uiState.value.session.step % PRAISE.size],
        note = note,
        submittedAnswer = submitted,
    )

    private fun incorrect(solution: String, note: String, submitted: String) = LessonFeedback(
        outcome = StepOutcome.INCORRECT,
        title = "Not quite",
        solutionLabel = "Correct answer:",
        solution = solution,
        note = note,
        submittedAnswer = submitted,
    )

    /** Not for the last pair: it ends the exercise, and the verdict has its own sound. */
    fun onPairChecked(isRight: Boolean) = play(if (isRight) FeedbackSound.CORRECT else FeedbackSound.INCORRECT)

    fun skipExercise() {
        val state = _uiState.value
        if (state.feedback != null || scoringSpeech) return
        stopAudio()
        record(
            LessonFeedback(
                outcome = StepOutcome.SKIPPED,
                title = "Skipped for now",
                note = if (state.currentExercise is Exercise.SpeakingDrill) {
                    "This does not count against you. You can speak anytime in the Practice tab."
                } else {
                    "This does not count against you. Listen again when you have sound."
                },
            ),
        )
    }

    private fun scoreSpeakingAttempt(transcript: String, wordTimestamps: List<SpokenWordTimestamp>) {
        val state = _uiState.value
        val exercise = state.currentExercise as? Exercise.SpeakingDrill ?: return
        if (state.feedback != null || scoringSpeech) return
        scoringSpeech = true
        viewModelScope.launch {
            try {
                val result = evaluateSpeechAttemptUseCase(
                    targetGerman = exercise.targetGerman,
                    transcript = transcript,
                    todayEpochDay = LocalDate.now().toEpochDay(),
                    wordTimestamps = wordTimestamps,
                )
                val triesLeft = _uiState.value.speakingTriesLeft - 1
                _uiState.update { it.copy(lastPronunciation = result, speakingTriesLeft = triesLeft) }
                val tip = result.tips.firstOrNull().orEmpty()
                when {
                    result.score >= SPEAKING_PASS_SCORE -> record(correct(note = tip, submitted = transcript))
                    triesLeft <= 0 -> record(incorrect(exercise.targetGerman, tip, transcript))
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.e(TAG, "Scoring speech failed", e)
                _uiState.update { it.copy(sttState = SttState.Error("Could not score that take. Try again.")) }
            } finally {
                scoringSpeech = false
                endScoring()
            }
        }
    }

    private fun record(feedback: LessonFeedback) {
        val before = _uiState.value
        val session = before.session.record(feedback.outcome)
        val milestone = session.combo.takeIf {
            feedback.outcome == StepOutcome.CORRECT && LessonSession.isComboMilestone(it)
        }
        persist(session)
        _uiState.update { it.copy(session = session, feedback = feedback.copy(comboMilestone = milestone)) }
        when (feedback.outcome) {
            StepOutcome.CORRECT -> play(FeedbackSound.CORRECT)
            StepOutcome.INCORRECT -> {
                play(FeedbackSound.INCORRECT)
                if (before.heartsEnabled) {
                    launchGuarded("Taking a heart") {
                        val remaining = progressRepository.decrementHeart()
                        _uiState.update { it.copy(heartsRemaining = remaining) }
                    }
                }
            }
            StepOutcome.SKIPPED -> Unit
        }
    }

    fun explainCurrentAnswer() {
        val state = _uiState.value
        val exercise = state.currentExercise ?: return
        val feedback = state.feedback ?: return
        if (state.isExplaining || state.answerExplanation != null) return
        val isCorrect = feedback.outcome == StepOutcome.CORRECT
        _uiState.update { it.copy(isExplaining = true) }
        explainJob = viewModelScope.launch {
            val aiExplanation = try {
                aiTutorEngine.explainAnswer(exercise, feedback.submittedAnswer, isCorrect)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w(TAG, "On-device explanation failed, using the built-in rules", e)
                null
            }
            val explanation = aiExplanation ?: explainAnswerUseCase(exercise, feedback.submittedAnswer, isCorrect)
            _uiState.update { it.copy(answerExplanation = explanation, isExplaining = false) }
        }
    }

    fun nextOrFinish() {
        val state = _uiState.value
        if (state.feedback == null) return
        explainJob?.cancel()
        stopAudio()
        val session = state.session.advance()
        persist(session)
        _uiState.update {
            it.copy(
                session = session,
                feedback = null,
                lastPronunciation = null,
                speakingTriesLeft = LessonPlayerUiState.MAX_SPEAKING_TRIES,
                answerExplanation = null,
                isExplaining = false,
                audioError = null,
            )
        }
        if (session.isFinished) completeLesson()
    }

    private fun completeLesson() {
        val state = _uiState.value
        val lesson = state.lesson ?: return
        if (savingCompletion || state.summary != null) return
        savingCompletion = true
        _uiState.update { it.copy(problem = null) }
        val session = state.session
        val missedVocabIds = session.missed.flatMap { lesson.exercises[it].relatedVocabIds }.toSet()
        val activeSeconds = TimeUnit.NANOSECONDS.toSeconds(activeNanosNow())
        viewModelScope.launch {
            try {
                val start = Json.decodeFromString<LessonStart>(checkNotNull(savedStateHandle[KEY_START]))
                // Leaving the screen must not throw away a lesson the learner has already finished.
                val completion = withContext(NonCancellable) {
                    completeLessonUseCase(
                        unitId = unitId,
                        lessonId = lessonId,
                        scorePercent = session.scorePercent,
                        baseXp = lesson.xpReward,
                        missedVocabIds = missedVocabIds,
                        todayEpochDay = LocalDate.now().toEpochDay(),
                        streakAtStart = start.streakDays,
                        unlockedAtStart = start.unlocked,
                        completedCountAtStart = start.completedCount,
                    )
                }
                val summary = LessonSummary(
                    xpEarned = completion.xpEarned,
                    accuracyPercent = session.scorePercent,
                    activeSeconds = activeSeconds,
                    bestCombo = session.bestCombo,
                    streakDays = completion.streakDays,
                    streakExtended = completion.streakExtended,
                    wordsToReview = missedVocabIds.size,
                    newlyUnlocked = completion.newlyUnlocked,
                )
                savedStateHandle[KEY_SUMMARY] = Json.encodeToString(summary)
                _uiState.update { it.copy(summary = summary) }
                play(FeedbackSound.LESSON_COMPLETE)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.e(TAG, "Saving the finished lesson failed", e)
                _uiState.update { it.copy(problem = LessonProblem.SAVE_FAILED) }
            } finally {
                savingCompletion = false
            }
        }
    }

    private fun persist(session: LessonSession) {
        savedStateHandle[KEY_SESSION] = Json.encodeToString(session)
    }

    private fun play(sound: FeedbackSound) {
        if (soundEffectsEnabled) soundPlayer.play(sound)
    }

    private fun launchGuarded(what: String, onFailure: () -> Unit = {}, block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.e(TAG, "$what failed", e)
                onFailure()
            }
        }
    }

    private companion object {
        const val TAG = "DeutschPath"
        const val KEY_SESSION = "lesson_session"
        const val KEY_START = "lesson_start"
        const val KEY_SUMMARY = "lesson_summary"
        const val KEY_ACTIVE_NANOS = "lesson_active_nanos"
        const val SPEAKING_PASS_SCORE = 60
        const val ALLOWED_MATCH_MISTAKES = 1
        const val SCORING_TIMEOUT_MILLIS = 20_000L
        val PRAISE = listOf("Richtig!", "Sehr gut!", "Genau!", "Super!")
    }
}

private val PoliteForms = setOf("Sie", "Ihnen", "Ihr", "Ihre", "Ihrem", "Ihren", "Ihrer", "Ihres")

/** Every word has a capital at the start of a sentence, and the polite "Sie" always has one. Elsewhere it marks a noun. */
private fun Exercise.FillInTheBlank.isNounWithoutCapital(typed: String, answer: String): Boolean {
    val before = sentenceTemplate.substringBefore(GAP).trimEnd().lastOrNull() ?: return false
    return (before.isLetterOrDigit() || before == ',') &&
        answer.first().isUpperCase() && typed.first().isLowerCase() && answer !in PoliteForms
}

/** How many umlauts [typed] lacks when everything else is spelled like [answer], or 0 when something else differs. */
private fun missingUmlauts(typed: String, answer: String): Int {
    if (GermanText.withoutAccents(typed) != GermanText.withoutAccents(answer)) return 0
    fun letters(text: String) = text.lowercase().replace("ß", "ss").filter { it.isLetter() }
    val different = letters(typed).zip(letters(answer)).filter { (given, right) -> given != right }
    return if (different.all { (_, right) -> right in "äöü" }) different.size else 0
}
