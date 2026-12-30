package com.deutschpath.app

import com.deutschpath.app.ui.lesson.LessonPlayerViewModel
import com.deutschpath.core.domain.call.ExplainMyAnswerUseCase
import com.deutschpath.core.domain.repository.CurriculumRepository
import com.deutschpath.core.domain.repository.LocalAiTutorEngine
import com.deutschpath.core.domain.repository.ProgressRepository
import com.deutschpath.core.domain.repository.RoadmapData
import com.deutschpath.core.domain.repository.SpeechRecognizerEngine
import com.deutschpath.core.domain.repository.SpeechSynthesizerEngine
import com.deutschpath.core.domain.repository.SrsRepository
import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.domain.usecase.CompleteLessonUseCase
import com.deutschpath.core.domain.usecase.EvaluateAchievementsUseCase
import com.deutschpath.core.domain.usecase.EvaluateExerciseAnswerUseCase
import com.deutschpath.core.domain.usecase.EvaluateSpeechAttemptUseCase
import com.deutschpath.core.model.Achievement
import com.deutschpath.core.model.AchievementId
import com.deutschpath.core.model.CefrLevel
import com.deutschpath.core.model.DailyActivity
import com.deutschpath.core.model.Exercise
import com.deutschpath.core.model.GrammarGuide
import com.deutschpath.core.model.GrammaticalGender
import com.deutschpath.core.model.LearningUnit
import com.deutschpath.core.model.Lesson
import com.deutschpath.core.model.LessonType
import com.deutschpath.core.model.RadioEpisode
import com.deutschpath.core.model.SrsCard
import com.deutschpath.core.model.StoryDialogue
import com.deutschpath.core.model.SttState
import com.deutschpath.core.model.TtsSpeed
import com.deutschpath.core.model.TtsState
import com.deutschpath.core.model.UserPreferences
import com.deutschpath.core.model.UserProgress
import com.deutschpath.core.model.VideoLesson
import com.deutschpath.core.model.VocabEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LearningLoopViewModelTest {
    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `completing a lesson awards XP, unlocks FIRST_LESSON, and seeds SRS cards`() = runTest {
        val sampleLesson = Lesson(
            id = "u1_l1",
            unitId = "unit_1",
            title = "Hello & Introductions",
            type = LessonType.VOCABULARY,
            orderIndex = 1,
            xpReward = 20,
            exercises = listOf(
                Exercise.MultipleChoice(
                    id = "e1",
                    lessonId = "u1_l1",
                    prompt = "Good morning?",
                    grammarHint = "Capitalize nouns.",
                    options = listOf("Guten Morgen", "Tschüss"),
                    correctIndex = 0,
                ),
                Exercise.FillInTheBlank(
                    id = "e2",
                    lessonId = "u1_l1",
                    prompt = "Complete",
                    grammarHint = "ich bin",
                    sentenceTemplate = "Ich ___ Anna.",
                    blankAnswer = "bin",
                    translation = "I am Anna.",
                ),
            ),
        )
        val vocab = listOf(
            VocabEntry("v1", "unit_1", "hallo", GrammaticalGender.NONE, english = "hello", ipa = "[haˈloː]", partOfSpeech = "interjection", exampleGerman = "Hallo!", exampleEnglish = "Hello!"),
        )
        val fakeCurriculum = FakeCurriculumRepo(sampleLesson, vocab)
        val fakeProgress = FakeProgressRepo()
        val fakeSrs = FakeSrsRepo()

        val vm = LessonPlayerViewModel(
            curriculumRepository = fakeCurriculum,
            progressRepository = fakeProgress,
            preferencesRepository = FakePrefsRepo(),
            evaluateAnswerUseCase = EvaluateExerciseAnswerUseCase(),
            completeLessonUseCase = CompleteLessonUseCase(
                fakeCurriculum,
                fakeProgress,
                fakeSrs,
                EvaluateAchievementsUseCase(),
            ),
            evaluateSpeechAttemptUseCase = EvaluateSpeechAttemptUseCase(progressRepository = fakeProgress),
            ttsEngine = FakeTtsEngine(),
            sttEngine = FakeSttEngine(),
            explainAnswerUseCase = ExplainMyAnswerUseCase(),
            aiTutorEngine = FakeAiTutorEngine(),
        )

        vm.load("unit_1", "u1_l1")
        advanceUntilIdle()

        vm.submitMultipleChoice(0, 0, "Guten Morgen", "Capitalize nouns.")
        advanceUntilIdle()
        vm.nextOrFinish()
        advanceUntilIdle()

        val fill = sampleLesson.exercises[1] as Exercise.FillInTheBlank
        vm.submitFillInBlank(fill, "bin")
        advanceUntilIdle()
        vm.nextOrFinish()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertTrue(state.isComplete)
        assertEquals(30, state.xpAwarded)
        assertTrue(AchievementId.FIRST_LESSON in state.newlyUnlocked)
        assertEquals(1, fakeSrs.cards.value.size)
        assertEquals(30, fakeProgress.progress.value.totalXp)
    }

    @Test
    fun `skipping speaking drill does not inflate accuracy or grant bonus XP`() = runTest {
        val sampleLesson = Lesson(
            id = "u1_l3",
            unitId = "unit_1",
            title = "Speaking",
            type = LessonType.LISTENING_SPEAKING,
            orderIndex = 3,
            xpReward = 20,
            exercises = listOf(
                Exercise.MultipleChoice(
                    id = "e1",
                    lessonId = "u1_l3",
                    prompt = "Pick one",
                    grammarHint = "",
                    options = listOf("A", "B"),
                    correctIndex = 0,
                ),
                Exercise.SpeakingDrill(
                    id = "e2",
                    lessonId = "u1_l3",
                    prompt = "Say it",
                    grammarHint = "",
                    targetGerman = "Hallo",
                    englishMeaning = "Hello",
                    ipaHint = "[haˈloː]",
                    phoneticFocus = "clear h",
                ),
            ),
        )
        val fakeCurriculum = FakeCurriculumRepo(sampleLesson, emptyList())
        val fakeProgress = FakeProgressRepo()
        val fakeSrs = FakeSrsRepo()

        val vm = LessonPlayerViewModel(
            curriculumRepository = fakeCurriculum,
            progressRepository = fakeProgress,
            preferencesRepository = FakePrefsRepo(),
            evaluateAnswerUseCase = EvaluateExerciseAnswerUseCase(),
            completeLessonUseCase = CompleteLessonUseCase(
                fakeCurriculum,
                fakeProgress,
                fakeSrs,
                EvaluateAchievementsUseCase(),
            ),
            evaluateSpeechAttemptUseCase = EvaluateSpeechAttemptUseCase(progressRepository = fakeProgress),
            ttsEngine = FakeTtsEngine(),
            sttEngine = FakeSttEngine(),
            explainAnswerUseCase = ExplainMyAnswerUseCase(),
            aiTutorEngine = FakeAiTutorEngine(),
        )

        vm.load("unit_1", "u1_l3")
        advanceUntilIdle()
        vm.submitMultipleChoice(1, 0, "A", "")
        advanceUntilIdle()
        vm.nextOrFinish()
        advanceUntilIdle()

        vm.skipSpeakingExercise()
        advanceUntilIdle()
        vm.nextOrFinish()
        advanceUntilIdle()

        assertEquals(0, vm.uiState.value.correctCount)
        assertEquals(1, vm.uiState.value.skippedCount)
        assertEquals(20, vm.uiState.value.xpAwarded)
    }

    @Test
    fun `hearts depletion and refill work when hearts mode is enabled`() = runTest {
        val sampleLesson = Lesson(
            id = "u1_l1",
            unitId = "unit_1",
            title = "Hearts Check",
            type = LessonType.VOCABULARY,
            orderIndex = 1,
            xpReward = 20,
            exercises = listOf(
                Exercise.MultipleChoice("e1", "u1_l1", "Q", "", options = listOf("A", "B"), correctIndex = 0),
            ),
        )
        val fakeCurriculum = FakeCurriculumRepo(sampleLesson, emptyList())
        val fakeProgress = FakeProgressRepo(initialHearts = 1)
        val fakePrefs = FakePrefsRepo(UserPreferences(heartsEnabled = true))

        val vm = LessonPlayerViewModel(
            curriculumRepository = fakeCurriculum,
            progressRepository = fakeProgress,
            preferencesRepository = fakePrefs,
            evaluateAnswerUseCase = EvaluateExerciseAnswerUseCase(),
            completeLessonUseCase = CompleteLessonUseCase(
                fakeCurriculum,
                fakeProgress,
                FakeSrsRepo(),
                EvaluateAchievementsUseCase(),
            ),
            evaluateSpeechAttemptUseCase = EvaluateSpeechAttemptUseCase(progressRepository = fakeProgress),
            ttsEngine = FakeTtsEngine(),
            sttEngine = FakeSttEngine(),
            explainAnswerUseCase = ExplainMyAnswerUseCase(),
            aiTutorEngine = FakeAiTutorEngine(),
        )

        vm.load("unit_1", "u1_l1")
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.heartsRemaining)

        vm.submitMultipleChoice(1, 0, "A", "")
        advanceUntilIdle()
        assertEquals(0, vm.uiState.value.heartsRemaining)

        vm.refillHearts()
        advanceUntilIdle()
        assertEquals(5, vm.uiState.value.heartsRemaining)
    }

    @Test
    fun `unsolicited stale STT result does not auto score speaking drill`() = runTest {
        val sampleLesson = Lesson(
            id = "u1_l3",
            unitId = "unit_1",
            title = "Speaking",
            type = LessonType.LISTENING_SPEAKING,
            orderIndex = 3,
            xpReward = 20,
            exercises = listOf(
                Exercise.SpeakingDrill(
                    id = "s1",
                    lessonId = "u1_l3",
                    prompt = "Say Hallo",
                    grammarHint = "",
                    targetGerman = "Hallo",
                    englishMeaning = "Hello",
                    ipaHint = "[haˈloː]",
                    phoneticFocus = "clear h",
                ),
            ),
        )
        val fakeStt = FakeSttEngine(initialState = SttState.Result("Hallo", engineName = "Fake STT"))
        val fakeProgress = FakeProgressRepo()
        val fakeCurriculum = FakeCurriculumRepo(sampleLesson, emptyList())
        val vm = LessonPlayerViewModel(
            curriculumRepository = fakeCurriculum,
            progressRepository = fakeProgress,
            preferencesRepository = FakePrefsRepo(),
            evaluateAnswerUseCase = EvaluateExerciseAnswerUseCase(),
            completeLessonUseCase = CompleteLessonUseCase(
                fakeCurriculum,
                fakeProgress,
                FakeSrsRepo(),
                EvaluateAchievementsUseCase(),
            ),
            evaluateSpeechAttemptUseCase = EvaluateSpeechAttemptUseCase(progressRepository = fakeProgress),
            ttsEngine = FakeTtsEngine(),
            sttEngine = fakeStt,
            explainAnswerUseCase = ExplainMyAnswerUseCase(),
            aiTutorEngine = FakeAiTutorEngine(),
        )

        vm.load("unit_1", "u1_l3")
        advanceUntilIdle()

        assertEquals(null, vm.uiState.value.answeredCorrectly)
        assertEquals(0, vm.uiState.value.correctCount)
        assertEquals(null, vm.uiState.value.lastPronunciation)
    }

    @Test
    fun `double submit and double finish do not double mutate hearts or XP`() = runTest {
        val sampleLesson = Lesson(
            id = "u1_l1",
            unitId = "unit_1",
            title = "Double Tap Guard",
            type = LessonType.VOCABULARY,
            orderIndex = 1,
            xpReward = 20,
            exercises = listOf(
                Exercise.MultipleChoice("e1", "u1_l1", "Q", "", options = listOf("A", "B"), correctIndex = 0),
            ),
        )
        val fakeProgress = FakeProgressRepo(initialHearts = 5)
        val fakeCurriculum = FakeCurriculumRepo(sampleLesson, emptyList())
        val vm = LessonPlayerViewModel(
            curriculumRepository = fakeCurriculum,
            progressRepository = fakeProgress,
            preferencesRepository = FakePrefsRepo(UserPreferences(heartsEnabled = true)),
            evaluateAnswerUseCase = EvaluateExerciseAnswerUseCase(),
            completeLessonUseCase = CompleteLessonUseCase(
                fakeCurriculum,
                fakeProgress,
                FakeSrsRepo(),
                EvaluateAchievementsUseCase(),
            ),
            evaluateSpeechAttemptUseCase = EvaluateSpeechAttemptUseCase(progressRepository = fakeProgress),
            ttsEngine = FakeTtsEngine(),
            sttEngine = FakeSttEngine(),
            explainAnswerUseCase = ExplainMyAnswerUseCase(),
            aiTutorEngine = FakeAiTutorEngine(),
        )

        vm.load("unit_1", "u1_l1")
        advanceUntilIdle()

        vm.submitMultipleChoice(1, 0, "A", "")
        vm.submitMultipleChoice(1, 0, "A", "")
        advanceUntilIdle()
        assertEquals(4, fakeProgress.progress.value.heartsRemaining)

        vm.nextOrFinish()
        vm.nextOrFinish()
        advanceUntilIdle()
        assertEquals(20, fakeProgress.progress.value.totalXp)
        assertEquals(1, fakeProgress.progress.value.lessonsCompletedCount)
    }

    private class FakeCurriculumRepo(
        private val lesson: Lesson,
        private val vocab: List<VocabEntry>,
    ) : CurriculumRepository {
        override fun observeRoadmap(): Flow<RoadmapData> = flowOf(
            RoadmapData(
                sections = emptyList(),
                units = listOf(
                    LearningUnit(
                        id = "unit_1",
                        sectionId = "sec_1",
                        packId = "pack_a1_core",
                        title = "Greetings",
                        titleGerman = "Hallo",
                        description = "",
                        cefrLevel = CefrLevel.A1_INTRO,
                        orderIndex = 1,
                        iconKey = "star",
                        objectives = emptyList(),
                        isUnlocked = true,
                        lessons = listOf(lesson),
                    ),
                ),
                packs = emptyList(),
            ),
        )
        override fun observeUnit(unitId: String): Flow<LearningUnit?> = flowOf(null)
        override fun observeLesson(lessonId: String): Flow<Lesson?> = flowOf(lesson)
        override fun observeGrammarGuide(unitId: String): Flow<GrammarGuide?> = flowOf(null)
        override fun observeStory(storyId: String): Flow<StoryDialogue?> = flowOf(null)
        override fun observeStories(): Flow<List<StoryDialogue>> = flowOf(emptyList())
        override fun observeRadioEpisodes(): Flow<List<RadioEpisode>> = flowOf(emptyList())
        override fun observeRadioEpisode(episodeId: String): Flow<RadioEpisode?> = flowOf(null)
        override fun observeVideoLessons(): Flow<List<VideoLesson>> = flowOf(emptyList())
        override fun observeVideoLesson(videoId: String): Flow<VideoLesson?> = flowOf(null)
        override fun observeVocabForUnit(unitId: String): Flow<List<VocabEntry>> = flowOf(vocab)
        override fun observeAllVocab(): Flow<List<VocabEntry>> = flowOf(vocab)
        override suspend fun ensureSeeded() = Unit
    }

    private class FakeProgressRepo(initialHearts: Int = 5) : ProgressRepository {
        val progress = MutableStateFlow(UserProgress(heartsRemaining = initialHearts))
        private val achievements = MutableStateFlow<List<Achievement>>(emptyList())
        private val stories = MutableStateFlow<Set<String>>(emptySet())
        override fun observeUserProgress(): Flow<UserProgress> = progress
        override fun observeDailyActivities(): Flow<List<DailyActivity>> = flowOf(emptyList())
        override fun observeAchievements(): Flow<List<Achievement>> = achievements
        override fun observeCompletedStoryIds(): Flow<Set<String>> = stories
        override fun observeCompletedRadioIds(): Flow<Set<String>> = flowOf(emptySet())
        override fun observeCompletedVideoIds(): Flow<Set<String>> = flowOf(emptySet())
        override fun observeClaimedQuestIds(epochDay: Long): Flow<Set<String>> = flowOf(emptySet())
        override fun observeAllClaimedQuestIds(): Flow<Set<String>> = flowOf(emptySet())
        override suspend fun recordLessonCompletion(lessonId: String, unitId: String, scorePercent: Int, xpEarned: Int, epochDay: Long) {
            progress.value = progress.value.copy(
                totalXp = progress.value.totalXp + xpEarned,
                lessonsCompletedCount = progress.value.lessonsCompletedCount + 1,
                currentStreakDays = 1,
            )
        }
        override suspend fun recordStoryCompletion(storyId: String, xpEarned: Int, epochDay: Long) {
            stories.value = stories.value + storyId
        }
        override suspend fun recordRadioCompletion(episodeId: String, xpEarned: Int, epochDay: Long) = Unit
        override suspend fun recordVideoCompletion(videoId: String, xpEarned: Int, epochDay: Long) = Unit
        override suspend fun recordMatchBlitzResult(matchedPairs: Int, xpEarned: Int, epochDay: Long) = Unit
        override suspend fun claimDailyQuest(questId: String, rewardXp: Int, epochDay: Long): Boolean = true
        override suspend fun recordSrsReview(epochDay: Long, xpEarned: Int) = Unit
        override suspend fun recordSpeakingAttempt(scorePercent: Int, epochDay: Long) {
            speakingScores.add(scorePercent)
        }
        val speakingScores = mutableListOf<Int>()
        override suspend fun decrementHeart(): Int {
            val next = (progress.value.heartsRemaining - 1).coerceAtLeast(0)
            progress.value = progress.value.copy(heartsRemaining = next)
            return next
        }
        override suspend fun refillHearts() {
            progress.value = progress.value.copy(heartsRemaining = 5)
        }
        override suspend fun unlockAchievement(id: AchievementId, epochDay: Long) {
            achievements.value = achievements.value + Achievement(id, epochDay)
        }
        override suspend fun resetAllProgress() {
            progress.value = UserProgress()
            achievements.value = emptyList()
            stories.value = emptySet()
        }
    }

    private class FakeSrsRepo : SrsRepository {
        val cards = MutableStateFlow<List<SrsCard>>(emptyList())
        override fun observeDueCards(todayEpochDay: Long): Flow<List<SrsCard>> = cards
        override fun observeAllCards(): Flow<List<SrsCard>> = cards
        override suspend fun upsertCardsForVocab(vocabEntries: List<VocabEntry>, todayEpochDay: Long) {
            val existingIds = cards.value.map { it.id }.toSet()
            val added = vocabEntries
                .filterNot { "srs_${it.id}" in existingIds }
                .map {
                    SrsCard("srs_${it.id}", it.id, it.unitId, it.displayGerman, it.english, it.ipa, it.article, it.exampleGerman)
                }
            cards.value = cards.value + added
        }
        override suspend fun insertCardIgnore(card: SrsCard) {
            if (cards.value.none { it.vocabId == card.vocabId }) {
                cards.value = cards.value + card
            }
        }

        override suspend fun saveCard(card: SrsCard) {
            cards.value = cards.value.filterNot { it.id == card.id } + card
        }
    }

    private class FakePrefsRepo(initial: UserPreferences = UserPreferences()) : UserPreferencesRepository {
        private val prefs = MutableStateFlow(initial)
        override fun observePreferences(): Flow<UserPreferences> = prefs
        override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
            prefs.value = transform(prefs.value)
        }
    }

    private class FakeTtsEngine : SpeechSynthesizerEngine {
        override val state: StateFlow<TtsState> = MutableStateFlow(TtsState.Idle)
        val eventFlow = kotlinx.coroutines.flow.MutableSharedFlow<com.deutschpath.core.model.TtsEvent>(extraBufferCapacity = 8)
        override val events: kotlinx.coroutines.flow.SharedFlow<com.deutschpath.core.model.TtsEvent> = eventFlow
        override val activeEngineName: StateFlow<String> = MutableStateFlow("Fake TTS")
        val spoken = mutableListOf<Pair<String, TtsSpeed>>()
        var stopCalls = 0
        private var sessionCounter = 0L
        override fun speak(text: String, speed: TtsSpeed) {
            speakTracked(text, speed)
        }
        override fun speakTracked(text: String, speed: TtsSpeed): Long {
            spoken.add(text to speed)
            sessionCounter += 1L
            return sessionCounter
        }
        override fun stop() {
            stopCalls += 1
        }
        override fun release() = Unit
    }

    private class FakeSttEngine(initialState: SttState = SttState.Idle) : SpeechRecognizerEngine {
        override val state: StateFlow<SttState> = MutableStateFlow(initialState)
        override val activeEngineName: StateFlow<String> = MutableStateFlow("Fake STT")
        override fun startListening() = Unit
        override fun stopListening() = Unit
        override fun reset() = Unit
        override fun release() = Unit
    }

    private class FakeAiTutorEngine : LocalAiTutorEngine {
        override val capabilities: StateFlow<com.deutschpath.core.model.DeviceAiCapabilities> =
            MutableStateFlow(
                com.deutschpath.core.model.DeviceAiCapabilities(
                    totalRamMb = 6144,
                    availableRamMb = 3072,
                    safeModelBudgetMb = 1536,
                    isLowRamDevice = false,
                    aiCoreAvailable = false,
                    activeBackend = com.deutschpath.core.model.AiBackendType.OFFLINE_RULE_BASED,
                ),
            )
        override val modelCatalog: StateFlow<List<com.deutschpath.core.model.AiModelSpec>> = MutableStateFlow(emptyList())
        override suspend fun correctSentence(input: String) =
            com.deutschpath.core.domain.ai.RuleBasedGermanTutor().correctSentence(input)
        override suspend fun generateExample(vocab: VocabEntry) = vocab.exampleGerman
        override suspend fun replyToRoleplay(
            scenario: com.deutschpath.core.model.RoleplayScenario,
            userMessage: String,
            history: List<com.deutschpath.core.model.RoleplayMessage>,
        ) = com.deutschpath.core.domain.ai.RuleBasedGermanTutor().replyToRoleplay(scenario, userMessage, history.count { it.isUser } + 1)
        override suspend fun generateCallReply(
            persona: com.deutschpath.core.model.CallPersona,
            topicId: String,
            userMessage: String,
            history: List<com.deutschpath.core.model.CallTurn>,
            memoryFacts: List<com.deutschpath.core.model.LearnerMemoryFact>,
        ): com.deutschpath.core.model.CallTurn? = null
        override suspend fun explainAnswer(
            exercise: Exercise,
            userAnswer: String,
            isCorrect: Boolean,
        ): com.deutschpath.core.model.AnswerExplanation? = null
        override fun roleplayScenarios() = emptyList<com.deutschpath.core.model.RoleplayScenario>()
        override suspend fun unloadActiveModel(reason: String) = Unit
        override suspend fun refreshCapabilities() = Unit
    }

    @Test
    fun `match blitz start guard prevents rotation from resetting active round`() = runTest(testDispatcher) {
        val vocab = (1..6).map { i ->
            VocabEntry("v$i", "unit_1", "Wort$i", GrammaticalGender.DER, null, "Word$i", "[v]", "noun", "ex", "en")
        }
        val lesson = Lesson("l1", "unit_1", "L1", LessonType.VOCABULARY, 1)
        val vm = com.deutschpath.app.ui.match.MatchBlitzViewModel(
            curriculumRepository = FakeCurriculumRepo(lesson, vocab),
            progressRepository = FakeProgressRepo(),
            ttsEngine = FakeTtsEngine(),
        )
        vm.start(null)
        testDispatcher.scheduler.runCurrent()
        val firstPair = vm.uiState.value.boardPairs.first()
        vm.selectGerman(firstPair.id)
        vm.selectEnglish(firstPair.id)
        assertEquals(1, vm.uiState.value.matchedPairs)

        vm.start(null)
        testDispatcher.scheduler.runCurrent()
        assertEquals(1, vm.uiState.value.matchedPairs)
        vm.finishEarly()
    }

    @Test
    fun `match blitz pause halts timer and stops tts until resume`() = runTest(testDispatcher) {
        val vocab = (1..6).map { i ->
            VocabEntry("v$i", "unit_1", "Wort$i", GrammaticalGender.DER, null, "Word$i", "[v]", "noun", "ex", "en")
        }
        val lesson = Lesson("l1", "unit_1", "L1", LessonType.VOCABULARY, 1)
        val tts = FakeTtsEngine()
        val vm = com.deutschpath.app.ui.match.MatchBlitzViewModel(
            curriculumRepository = FakeCurriculumRepo(lesson, vocab),
            progressRepository = FakeProgressRepo(),
            ttsEngine = tts,
        )
        vm.onPause()
        vm.start(null)
        testDispatcher.scheduler.runCurrent()
        testDispatcher.scheduler.advanceTimeBy(5_000L)
        testDispatcher.scheduler.runCurrent()
        assertEquals(60, vm.uiState.value.remainingSeconds)
        assertTrue(vm.uiState.value.isPaused)

        vm.onResume()
        testDispatcher.scheduler.advanceTimeBy(2_000L)
        testDispatcher.scheduler.runCurrent()
        assertEquals(58, vm.uiState.value.remainingSeconds)
        assertFalse(vm.uiState.value.isPaused)

        val stoppedBeforePause = tts.stopCalls
        val spokenBeforePause = tts.spoken.size
        vm.onPause()
        assertEquals(stoppedBeforePause + 1, tts.stopCalls)
        assertTrue(vm.uiState.value.isPaused)
        val firstPair = vm.uiState.value.boardPairs.first()
        vm.selectGerman(firstPair.id)
        vm.selectEnglish(firstPair.id)
        assertEquals(0, vm.uiState.value.matchedPairs)
        assertEquals(spokenBeforePause, tts.spoken.size)
        testDispatcher.scheduler.advanceTimeBy(5_000L)
        testDispatcher.scheduler.runCurrent()
        assertEquals(58, vm.uiState.value.remainingSeconds)

        vm.onResume()
        vm.selectGerman(firstPair.id)
        vm.selectEnglish(firstPair.id)
        assertEquals(1, vm.uiState.value.matchedPairs)
        testDispatcher.scheduler.advanceTimeBy(1_000L)
        testDispatcher.scheduler.runCurrent()
        assertEquals(57, vm.uiState.value.remainingSeconds)
        vm.finishEarly()
    }

    @Test
    fun `radio episode viewmodel advances on TtsEvent Completed and stops with error on Failed`() = runTest(testDispatcher) {
        val episode = RadioEpisode(
            id = "radio_1",
            unitId = "unit_1",
            titleGerman = "Test Radio",
            titleEnglish = "Test Radio",
            hostName = "Anna",
            topic = "Test",
            cefrLevel = CefrLevel.A1_INTRO,
            lines = listOf(
                com.deutschpath.core.model.RadioLine("Anna", true, "Eins", "One"),
                com.deutschpath.core.model.RadioLine("Lukas", false, "Zwei", "Two"),
            ),
            checkpoints = emptyList(),
        )
        val baseRepo = FakeCurriculumRepo(Lesson("l1", "unit_1", "L1", LessonType.VOCABULARY, 1), emptyList())
        val curriculumRepo = object : CurriculumRepository by baseRepo {
            override fun observeRadioEpisode(episodeId: String): Flow<RadioEpisode?> = flowOf(episode)
        }
        val tts = FakeTtsEngine()
        val vm = com.deutschpath.app.ui.radio.RadioEpisodeViewModel(
            curriculumRepository = curriculumRepo,
            progressRepository = FakeProgressRepo(),
            ttsEngine = tts,
        )
        vm.load("radio_1")
        advanceUntilIdle()
        vm.toggleAutoPlay()
        assertEquals(true, vm.uiState.value.isAutoPlaying)
        assertEquals(0, vm.uiState.value.activeLineIndex)

        tts.eventFlow.tryEmit(com.deutschpath.core.model.TtsEvent.Completed(1L))
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.activeLineIndex)

        tts.eventFlow.tryEmit(com.deutschpath.core.model.TtsEvent.Failed(2L, "TTS failed"))
        advanceUntilIdle()
        assertEquals(false, vm.uiState.value.isAutoPlaying)
        assertEquals("TTS failed", vm.uiState.value.audioError)
    }

    @Test
    fun `alphabet lab viewmodel speaks, adds SRS words, and guards duplicate self-test recording`() = runTest(testDispatcher) {
        val tts = FakeTtsEngine()
        val srs = FakeSrsRepo()
        val progress = FakeProgressRepo()
        val vm = com.deutschpath.app.ui.alphabet.AlphabetLabViewModel(
            ttsEngine = tts,
            srsRepository = srs,
            progressRepository = progress,
        )

        vm.speak("Eszett", TtsSpeed.SLOW)
        assertEquals(listOf("Eszett" to TtsSpeed.SLOW), tts.spoken)

        val finger = com.deutschpath.core.domain.phonics.GermanAlphabetCurriculum.anchorWords.first()
        vm.addWordToSrs(finger)
        advanceUntilIdle()
        assertEquals(1, srs.cards.value.size)

        vm.addAllWordsToSrs()
        advanceUntilIdle()
        assertEquals(21, srs.cards.value.size)

        vm.recordSelfTestComplete(knownCount = 15, totalCount = 18)
        vm.recordSelfTestComplete(knownCount = 18, totalCount = 18)
        advanceUntilIdle()
        assertEquals(listOf(83), progress.speakingScores)

        vm.resetSelfTestRun()
        vm.recordSelfTestComplete(knownCount = 18, totalCount = 18)
        advanceUntilIdle()
        assertEquals(listOf(83, 100), progress.speakingScores)
    }
}
