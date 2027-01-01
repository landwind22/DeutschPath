package com.deutschpath.app

import androidx.lifecycle.SavedStateHandle
import com.deutschpath.app.LearningLoopViewModelTest.FakeAiTutorEngine
import com.deutschpath.app.LearningLoopViewModelTest.FakeCurriculumRepo
import com.deutschpath.app.LearningLoopViewModelTest.FakePrefsRepo
import com.deutschpath.app.LearningLoopViewModelTest.FakeProgressRepo
import com.deutschpath.app.LearningLoopViewModelTest.FakeSrsRepo
import com.deutschpath.app.LearningLoopViewModelTest.FakeSttEngine
import com.deutschpath.app.LearningLoopViewModelTest.FakeTtsEngine
import com.deutschpath.app.ui.lesson.LessonAnswer
import com.deutschpath.app.ui.lesson.LessonFeedback
import com.deutschpath.app.ui.lesson.LessonPlayerViewModel
import com.deutschpath.app.ui.lesson.LessonProblem
import com.deutschpath.core.domain.call.ExplainMyAnswerUseCase
import com.deutschpath.core.domain.lesson.StepOutcome
import com.deutschpath.core.domain.repository.FeedbackSound
import com.deutschpath.core.domain.repository.FeedbackSoundPlayer
import com.deutschpath.core.domain.repository.LocalAiTutorEngine
import com.deutschpath.core.domain.repository.ProgressRepository
import com.deutschpath.core.domain.usecase.CompleteLessonUseCase
import com.deutschpath.core.domain.usecase.EvaluateAchievementsUseCase
import com.deutschpath.core.domain.usecase.EvaluateExerciseAnswerUseCase
import com.deutschpath.core.domain.usecase.EvaluateSpeechAttemptUseCase
import com.deutschpath.core.model.AchievementId
import com.deutschpath.core.model.AnswerExplanation
import com.deutschpath.core.model.Exercise
import com.deutschpath.core.model.GrammaticalGender
import com.deutschpath.core.model.Lesson
import com.deutschpath.core.model.LessonType
import com.deutschpath.core.model.SttState
import com.deutschpath.core.model.TtsState
import com.deutschpath.core.model.UserPreferences
import com.deutschpath.core.model.VocabEntry
import com.deutschpath.core.model.WordPair
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class LessonPlayerViewModelTest {

    private val progress = FakeProgressRepo()
    private val srs = FakeSrsRepo()
    private val stt = FakeSttEngine()
    private val tts = FakeTtsEngine()
    private val sounds = mutableListOf<FeedbackSound>()

    @Before
    fun setup() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val greeting = Exercise.MultipleChoice(
        id = "mc",
        lessonId = "l1",
        prompt = "Good morning?",
        grammarHint = "Capitalize nouns.",
        relatedVocabIds = listOf("v1"),
        options = listOf("Guten Morgen", "Tschüss"),
        correctIndex = 0,
    )
    private val blank = Exercise.FillInTheBlank(
        id = "fill",
        lessonId = "l1",
        prompt = "Complete",
        grammarHint = "ich bin",
        sentenceTemplate = "Ich ___ Anna.",
        blankAnswer = "bin",
        translation = "I am Anna.",
    )
    private val drill = Exercise.SpeakingDrill(
        id = "say",
        lessonId = "l1",
        prompt = "Say it",
        grammarHint = "",
        targetGerman = "Hallo",
        englishMeaning = "Hello",
        ipaHint = "[haˈloː]",
        phoneticFocus = "clear h",
    )
    private val match = Exercise.WordMatch(
        id = "match",
        lessonId = "l1",
        prompt = "Match",
        grammarHint = "",
        pairs = listOf(WordPair("Hallo", "Hello"), WordPair("Danke", "Thank you")),
    )
    private val vocab = listOf(
        VocabEntry("v1", "unit_1", "hallo", GrammaticalGender.NONE, english = "hello", ipa = "[haˈloː]", partOfSpeech = "interjection", exampleGerman = "Hallo!", exampleEnglish = "Hello!"),
    )

    private fun viewModel(
        vararg exercises: Exercise,
        prefs: UserPreferences = UserPreferences(),
        progressRepository: ProgressRepository = progress,
        ai: LocalAiTutorEngine = FakeAiTutorEngine(),
        saved: SavedStateHandle = SavedStateHandle(),
    ): LessonPlayerViewModel {
        val lesson = Lesson("l1", "unit_1", "Hello", LessonType.VOCABULARY, 1, xpReward = 20, exercises = exercises.toList())
        val curriculum = FakeCurriculumRepo(lesson, vocab)
        return LessonPlayerViewModel(
            savedStateHandle = saved,
            curriculumRepository = curriculum,
            progressRepository = progressRepository,
            preferencesRepository = FakePrefsRepo(prefs),
            evaluateAnswerUseCase = EvaluateExerciseAnswerUseCase(),
            completeLessonUseCase = CompleteLessonUseCase(curriculum, progressRepository, srs, EvaluateAchievementsUseCase()),
            evaluateSpeechAttemptUseCase = EvaluateSpeechAttemptUseCase(progressRepository = progressRepository),
            ttsEngine = tts,
            sttEngine = stt,
            soundPlayer = object : FeedbackSoundPlayer {
                override fun play(sound: FeedbackSound) {
                    sounds += sound
                }
            },
            explainAnswerUseCase = ExplainMyAnswerUseCase(),
            aiTutorEngine = ai,
        )
    }

    private fun TestScope.loaded(vm: LessonPlayerViewModel) = vm.also {
        it.load("unit_1", "l1")
        advanceUntilIdle()
    }

    private fun TestScope.answer(vm: LessonPlayerViewModel, answer: LessonAnswer) {
        vm.submit(answer)
        advanceUntilIdle()
        vm.nextOrFinish()
        advanceUntilIdle()
    }

    @Test
    fun `a perfect lesson awards bonus XP, unlocks FIRST_LESSON and adds review cards`() = runTest {
        val vm = loaded(viewModel(greeting, blank))
        answer(vm, LessonAnswer.Option(0))
        answer(vm, LessonAnswer.Text("bin"))

        val summary = vm.uiState.value.summary!!
        assertEquals(30, summary.xpEarned)
        assertEquals(100, summary.accuracyPercent)
        assertEquals(2, summary.bestCombo)
        assertTrue(AchievementId.FIRST_LESSON in summary.newlyUnlocked)
        assertEquals(1, srs.cards.value.size)
        assertEquals(30, progress.progress.value.totalXp)
        assertEquals(listOf(FeedbackSound.CORRECT, FeedbackSound.CORRECT, FeedbackSound.LESSON_COMPLETE), sounds)
    }

    @Test
    fun `a missed exercise comes back at the end and still counts as a miss`() = runTest {
        val vm = loaded(viewModel(greeting, blank))
        vm.submit(LessonAnswer.Option(1))
        assertEquals("Guten Morgen", vm.uiState.value.feedback!!.solution)
        vm.nextOrFinish()
        answer(vm, LessonAnswer.Text("bin"))

        assertNull("the lesson is not over while a mistake is open", vm.uiState.value.summary)
        assertEquals(greeting, vm.uiState.value.currentExercise)
        assertTrue(vm.uiState.value.session.isRetry)

        answer(vm, LessonAnswer.Option(0))
        val summary = vm.uiState.value.summary!!
        assertEquals(50, summary.accuracyPercent)
        assertEquals(20, summary.xpEarned)
        assertEquals("the missed word is due for review", 1, summary.wordsToReview)
    }

    @Test
    fun `skipping a speaking drill does not touch accuracy`() = runTest {
        val vm = loaded(viewModel(greeting, drill))
        answer(vm, LessonAnswer.Option(0))
        vm.skipExercise()
        assertEquals(StepOutcome.SKIPPED, vm.uiState.value.feedback!!.outcome)
        vm.nextOrFinish()
        advanceUntilIdle()
        assertEquals(100, vm.uiState.value.summary!!.accuracyPercent)
    }

    @Test
    fun `a speaking drill allows three tries before it counts as a miss`() = runTest {
        val vm = loaded(viewModel(drill))
        repeat(2) {
            vm.startListening()
            stt.state.value = SttState.Result("Zeitung $it", engineName = "Fake STT")
            advanceUntilIdle()
            assertNull("a low score is not a verdict yet", vm.uiState.value.feedback)
            assertNotNull(vm.uiState.value.lastPronunciation)
        }
        vm.startListening()
        advanceUntilIdle()
        stt.state.value = SttState.Result("Zeitung", engineName = "Fake STT")
        advanceUntilIdle()
        assertEquals(StepOutcome.INCORRECT, vm.uiState.value.feedback!!.outcome)
    }

    @Test
    fun `stopping the microphone asks for the result and silences the example voice first`() = runTest {
        val vm = loaded(viewModel(drill))
        val stopsBefore = tts.stopCalls
        vm.startListening()
        assertEquals(stopsBefore + 1, tts.stopCalls)
        vm.finishListening()
        assertEquals(1, stt.finishCalls)
        stt.state.value = SttState.Result("Hallo", engineName = "Fake STT")
        advanceUntilIdle()
        assertEquals(StepOutcome.CORRECT, vm.uiState.value.feedback!!.outcome)
    }

    private fun TestScope.scoringATake(): LessonPlayerViewModel {
        val vm = loaded(viewModel(drill))
        vm.startListening()
        runCurrent()
        assertFalse(vm.uiState.value.isScoring)
        vm.finishListening()
        assertTrue("the tap is answered at once", vm.uiState.value.isScoring)
        runCurrent()
        assertTrue(vm.uiState.value.isScoring)
        return vm
    }

    @Test
    fun `scoring lasts until the take has a result`() = runTest {
        val vm = scoringATake()
        stt.state.value = SttState.Listening(partialText = "Zei")
        runCurrent()
        assertTrue("words still coming in are not a result", vm.uiState.value.isScoring)
        stt.state.value = SttState.Result("Zeitung", engineName = "Fake STT")
        runCurrent()
        assertFalse(vm.uiState.value.isScoring)
        assertNotNull(vm.uiState.value.lastPronunciation)
    }

    @Test
    fun `scoring never outlives an error, leaving, skipping or listening to the example`() = runTest {
        val endings = mapOf<String, (LessonPlayerViewModel) -> Unit>(
            "error" to { stt.state.value = SttState.Error("No speech detected.") },
            "end of listening" to { stt.state.value = SttState.Idle },
            "leaving" to { it.onPause() },
            "skipping" to { it.skipExercise() },
            "example" to { it.speak("Hallo") },
        )
        endings.forEach { (name, end) ->
            val vm = scoringATake()
            end(vm)
            runCurrent()
            assertFalse(name, vm.uiState.value.isScoring)
        }
    }

    @Test
    fun `a recognizer that never answers gives the button back and says so`() = runTest {
        val vm = scoringATake()
        advanceTimeBy(15_000)
        assertTrue("the local model may take 10 s", vm.uiState.value.isScoring)
        advanceTimeBy(15_000)
        assertFalse(vm.uiState.value.isScoring)
        assertEquals("Could not score that take. Try again.", vm.uiState.value.audioError)
        assertEquals("the microphone is off", SttState.Idle, stt.state.value)

        vm.startListening()
        runCurrent()
        assertNull(vm.uiState.value.audioError)
        assertTrue(vm.uiState.value.sttState is SttState.Listening)
    }

    @Test
    fun `a stale recognizer result does not score the drill`() = runTest {
        stt.state.value = SttState.Result("Hallo", engineName = "Fake STT")
        val vm = loaded(viewModel(drill))
        assertNull(vm.uiState.value.feedback)
        assertNull(vm.uiState.value.lastPronunciation)
    }

    @Test
    fun `matching pairs by guessing counts as a miss`() = runTest {
        val vm = loaded(viewModel(match))
        vm.submit(LessonAnswer.Pairs(mistakes = 2))
        assertEquals(StepOutcome.INCORRECT, vm.uiState.value.feedback!!.outcome)
    }

    @Test
    fun `each pair sounds right or wrong`() = runTest {
        val vm = loaded(viewModel(match))
        vm.onPairChecked(isRight = false)
        vm.onPairChecked(isRight = true)
        assertEquals(listOf(FeedbackSound.INCORRECT, FeedbackSound.CORRECT), sounds)

        sounds.clear()
        loaded(viewModel(match, prefs = UserPreferences(soundEffectsEnabled = false))).onPairChecked(isRight = true)
        assertTrue(sounds.isEmpty())
    }

    private fun TestScope.typed(answer: String, sentence: String, blankAnswer: String, accepted: List<String> = emptyList()): LessonFeedback {
        val exercise = blank.copy(sentenceTemplate = sentence, blankAnswer = blankAnswer, acceptedAnswers = accepted)
        val vm = loaded(viewModel(exercise))
        vm.submit(LessonAnswer.Text(answer))
        return vm.uiState.value.feedback!!
    }

    @Test
    fun `a missing umlaut is wrong and the learner reads that only the umlaut is missing`() = runTest {
        val feedbacks = listOf(
            typed("mussen", "Wir ___ heute arbeiten.", "müssen", listOf("muessen")),
            typed("schon", "Das Wetter ist ___.", "schön"),
            typed("grosste", "Berlin ist die ___ Stadt.", "größte"),
            typed("wahrend", "___ des Jahres reiste sie oft.", "Während", listOf("während")),
        )
        assertEquals(listOf("müssen", "schön", "größte", "Während"), feedbacks.map { it.solution })
        feedbacks.forEach {
            assertEquals(StepOutcome.INCORRECT, it.outcome)
            assertEquals("Only the umlaut is missing:", it.solutionLabel)
        }
        assertEquals("Only the umlauts are missing:", typed("uber funf", "Das kostet ___ Euro.", "über fünf").solutionLabel)
    }

    @Test
    fun `the umlaut is not blamed when something else is wrong`() = runTest {
        listOf(
            typed("schön", "Ich bin ___ fertig.", "schon"),
            typed("musen", "Wir ___ heute arbeiten.", "müssen"),
            typed("cafe", "Wir gehen ins ___.", "Café"),
            typed("schlussel", "Der ___ ist weg.", "Schlüssel"),
            typed("bist", "Ich ___ Anna.", "bin"),
        ).forEach {
            assertEquals(StepOutcome.INCORRECT, it.outcome)
            assertEquals("Correct answer:", it.solutionLabel)
        }
    }

    @Test
    fun `a noun in small letters is right and shows how it is written`() = runTest {
        val small = typed("koffer", "Mein ___ ist sehr schwer.", "Koffer", listOf("Koffer", "koffer"))
        assertEquals(StepOutcome.CORRECT, small.outcome)
        assertEquals("Nouns start with a capital letter:", small.solutionLabel)
        assertEquals("Koffer", small.solution)
        assertEquals("PIN", typed("pin", "Geben Sie Ihre ___ ein.", "Geheimzahl", listOf("geheimzahl", "PIN")).solution)
    }

    @Test
    fun `an answer without a missing noun capital shows nothing extra`() = runTest {
        listOf(
            typed("Koffer", "Mein ___ ist sehr schwer.", "Koffer", listOf("koffer")),
            typed("Strasse", "Die ___ ist lang.", "Straße"),
            typed("Trinkst", "___ du Kaffee?", "Trinkst"),
            typed("trinkst", "___ du Kaffee?", "Trinkst"),
            typed("trinkst", "Hallo Tom! ___ du Kaffee?", "Trinkst"),
            typed("Trinke", "Ich ___ Kaffee.", "trinke"),
            typed("sie", "Können ___ mir helfen?", "Sie"),
        ).forEach {
            assertEquals(StepOutcome.CORRECT, it.outcome)
            assertNull(it.toString(), it.solution)
        }
    }

    @Test
    fun `hearts run out on a miss and refill`() = runTest {
        progress.progress.value = progress.progress.value.copy(heartsRemaining = 1)
        val vm = loaded(viewModel(greeting, prefs = UserPreferences(heartsEnabled = true)))
        vm.submit(LessonAnswer.Option(1))
        advanceUntilIdle()
        assertEquals(0, vm.uiState.value.heartsRemaining)
        vm.refillHearts()
        advanceUntilIdle()
        assertEquals(5, vm.uiState.value.heartsRemaining)
    }

    @Test
    fun `double taps cannot take two hearts or award XP twice`() = runTest {
        val vm = loaded(viewModel(greeting, prefs = UserPreferences(heartsEnabled = true)))
        vm.submit(LessonAnswer.Option(1))
        vm.submit(LessonAnswer.Option(1))
        advanceUntilIdle()
        assertEquals(4, progress.progress.value.heartsRemaining)

        vm.nextOrFinish()
        vm.submit(LessonAnswer.Option(0))
        vm.nextOrFinish()
        vm.nextOrFinish()
        advanceUntilIdle()
        assertEquals(1, progress.progress.value.lessonsCompletedCount)
        assertEquals(20, progress.progress.value.totalXp)
    }

    @Test
    fun `the lesson resumes after process death without repeating answered steps`() = runTest {
        val saved = SavedStateHandle()
        val first = loaded(viewModel(greeting, blank, saved = saved))
        first.submit(LessonAnswer.Option(0))

        val restored = loaded(viewModel(greeting, blank, saved = saved))
        assertEquals(blank, restored.uiState.value.currentExercise)
        answer(restored, LessonAnswer.Text("bin"))
        assertEquals(100, restored.uiState.value.summary!!.accuracyPercent)

        loaded(viewModel(greeting, blank, saved = saved))
        assertEquals("reopening the summary must not pay XP again", 1, progress.progress.value.lessonsCompletedCount)
    }

    @Test
    fun `a lesson that was saved just before the process died counts once and shows the same result`() = runTest {
        val saved = SavedStateHandle()
        val vm = loaded(viewModel(greeting, blank, saved = saved))
        answer(vm, LessonAnswer.Option(0))
        answer(vm, LessonAnswer.Text("bin"))
        val summary = vm.uiState.value.summary!!

        val killed = SavedStateHandle((saved.keys() - "lesson_summary").associateWith { saved.get<Any>(it) })
        val restored = loaded(viewModel(greeting, blank, saved = killed))

        assertEquals(summary, restored.uiState.value.summary)
        assertEquals(1, progress.progress.value.lessonsCompletedCount)
        assertEquals(30, progress.progress.value.totalXp)
    }

    @Test
    fun `a lesson that an older version of the app started can be finished`() = runTest {
        val saved = SavedStateHandle(mapOf("lesson_start" to """{"streakDays":0,"unlocked":[]}"""))
        val vm = loaded(viewModel(greeting, saved = saved))
        answer(vm, LessonAnswer.Option(0))
        assertEquals(30, vm.uiState.value.summary!!.xpEarned)
        assertEquals(1, progress.progress.value.lessonsCompletedCount)
    }

    @Test
    fun `a failed save keeps the finished lesson and can be retried`() = runTest {
        var failing = true
        val flaky = object : ProgressRepository by progress {
            override suspend fun recordLessonCompletion(
                lessonId: String,
                unitId: String,
                scorePercent: Int,
                xpEarned: Int,
                epochDay: Long,
                completedCountAtStart: Int?,
            ) {
                if (failing) error("disk full")
                progress.recordLessonCompletion(lessonId, unitId, scorePercent, xpEarned, epochDay, completedCountAtStart)
            }
        }
        val vm = loaded(viewModel(greeting, progressRepository = flaky))
        answer(vm, LessonAnswer.Option(0))
        assertEquals(LessonProblem.SAVE_FAILED, vm.uiState.value.problem)

        failing = false
        vm.retry()
        advanceUntilIdle()
        assertNull(vm.uiState.value.problem)
        assertNotNull(vm.uiState.value.summary)
        assertEquals(1, progress.progress.value.lessonsCompletedCount)
    }

    @Test
    fun `the streak day that a speaking drill earned is celebrated at the end`() = runTest {
        val drillCountsAsActivity = object : ProgressRepository by progress {
            override suspend fun recordSpeakingAttempt(scorePercent: Int, epochDay: Long) {
                progress.progress.value = progress.progress.value.copy(currentStreakDays = 3)
            }
        }
        progress.progress.value = progress.progress.value.copy(currentStreakDays = 2)
        val vm = loaded(viewModel(drill, progressRepository = drillCountsAsActivity))
        vm.startListening()
        stt.state.value = SttState.Result("Hallo", engineName = "Fake STT")
        advanceUntilIdle()
        vm.nextOrFinish()
        advanceUntilIdle()

        val summary = vm.uiState.value.summary!!
        assertEquals(3, summary.streakDays)
        assertTrue(summary.streakExtended)
    }

    @Test
    fun `a voice that fails again with the same message says so again`() = runTest {
        val failure = TtsState.Error("The voice could not play this. Tap again to retry.")
        val vm = loaded(viewModel(drill))
        val stopsBefore = tts.stopCalls
        vm.speak("Hallo")
        assertEquals(stopsBefore, tts.stopCalls)
        tts.state.value = failure
        advanceUntilIdle()
        assertEquals(failure.message, vm.uiState.value.audioError)

        vm.speak("Hallo")
        advanceUntilIdle()
        assertNull(vm.uiState.value.audioError)
        tts.state.value = failure
        advanceUntilIdle()
        assertEquals(failure.message, vm.uiState.value.audioError)
    }

    @Test
    fun `leaving the lesson silences the voice and closes the microphone`() = runTest {
        val vm = loaded(viewModel(drill))
        vm.onResume()
        vm.startListening()
        stt.state.value = SttState.Listening()
        val stopsBefore = tts.stopCalls

        vm.onPause()

        assertEquals(stopsBefore + 1, tts.stopCalls)
        assertFalse(stt.state.value is SttState.Listening)
    }

    @Test
    fun `hearts that could not be refilled say so until it works`() = runTest {
        var failing = true
        val flaky = object : ProgressRepository by progress {
            override suspend fun refillHearts() {
                if (failing) error("disk full")
                progress.refillHearts()
            }
        }
        val vm = loaded(viewModel(greeting, progressRepository = flaky))
        vm.refillHearts()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.heartsSaveFailed)

        failing = false
        vm.refillHearts()
        advanceUntilIdle()
        assertFalse(vm.uiState.value.heartsSaveFailed)
    }

    @Test
    fun `a slow explanation never lands on the next exercise`() = runTest {
        val slow = CompletableDeferred<AnswerExplanation?>()
        val ai = object : LocalAiTutorEngine by FakeAiTutorEngine() {
            override suspend fun explainAnswer(exercise: Exercise, userAnswer: String, isCorrect: Boolean) = slow.await()
        }
        val vm = loaded(viewModel(greeting, blank, ai = ai))
        vm.submit(LessonAnswer.Option(1))
        vm.explainCurrentAnswer()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.isExplaining)

        vm.nextOrFinish()
        slow.complete(AnswerExplanation("h", "rule", "why", "example", "tip"))
        advanceUntilIdle()
        assertNull(vm.uiState.value.answerExplanation)
        assertEquals(false, vm.uiState.value.isExplaining)
    }

    @Test
    fun `sound effects stay silent when the learner turned them off`() = runTest {
        val vm = loaded(viewModel(greeting, prefs = UserPreferences(soundEffectsEnabled = false)))
        answer(vm, LessonAnswer.Option(0))
        assertTrue(sounds.isEmpty())
    }
}
