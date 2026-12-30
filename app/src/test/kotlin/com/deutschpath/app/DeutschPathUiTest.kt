package com.deutschpath.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.deutschpath.app.ui.alphabet.AlphabetLabScreen
import com.deutschpath.app.ui.alphabet.AlphabetLabUiState
import com.deutschpath.app.ui.call.BlindGermanCaption
import com.deutschpath.app.ui.call.PostCallScorecardScreen
import com.deutschpath.app.ui.call.VoiceVideoCallScreen
import com.deutschpath.app.ui.call.VoiceVideoCallUiState
import com.deutschpath.app.ui.lesson.LessonPlayerScreen
import com.deutschpath.app.ui.lesson.LessonPlayerUiState
import com.deutschpath.app.ui.mastery.MasteryLabScreen
import com.deutschpath.app.ui.mastery.MasteryLabUiState
import com.deutschpath.app.ui.match.MatchBlitzScreen
import com.deutschpath.app.ui.match.MatchBlitzUiState
import com.deutschpath.app.ui.match.MatchPairItem
import com.deutschpath.app.ui.path.PathScreen
import com.deutschpath.app.ui.path.PathUiState
import com.deutschpath.app.ui.practice.LiveCallsHubCard
import com.deutschpath.app.ui.practice.PracticeScreen
import com.deutschpath.app.ui.practice.PracticeUiState
import com.deutschpath.app.ui.profile.LocalModelCatalogCard
import com.deutschpath.app.ui.profile.ProfileScreen
import com.deutschpath.app.ui.profile.ProfileUiState
import com.deutschpath.app.ui.profile.StudyActivityAnalyticsCard
import com.deutschpath.app.ui.radio.RadioEpisodeScreen
import com.deutschpath.app.ui.radio.RadioEpisodeUiState
import com.deutschpath.app.ui.review.ReviewScreen
import com.deutschpath.app.ui.review.ReviewUiState
import com.deutschpath.app.ui.video.VideoLessonScreen
import com.deutschpath.app.ui.video.VideoLessonUiState
import com.deutschpath.core.domain.progress.LearningAnalyticsCalculator
import com.deutschpath.core.model.AiBackendType
import com.deutschpath.core.model.AiModelKind
import com.deutschpath.core.model.AiModelSpec
import com.deutschpath.core.model.AnswerExplanation
import com.deutschpath.core.model.CallPersona
import com.deutschpath.core.model.CallSessionRecord
import com.deutschpath.core.model.CallTurn
import com.deutschpath.core.model.CaptionVisibilityMode
import com.deutschpath.core.model.CefrEstimate
import com.deutschpath.core.model.DailyActivity
import com.deutschpath.core.model.DeviceAiCapabilities
import com.deutschpath.core.model.GrammaticalGender
import com.deutschpath.core.model.LearnerMemoryFact
import com.deutschpath.core.model.CefrLevel
import com.deutschpath.core.model.ComprehensionQuestion
import com.deutschpath.core.model.DailyQuest
import com.deutschpath.core.model.Exercise
import com.deutschpath.core.model.LearningUnit
import com.deutschpath.core.model.Lesson
import com.deutschpath.core.model.LessonType
import com.deutschpath.core.model.ModelRamFit
import com.deutschpath.core.model.PronunciationResult
import com.deutschpath.core.model.QuestKind
import com.deutschpath.core.model.RadioEpisode
import com.deutschpath.core.model.RadioLine
import com.deutschpath.core.model.ReviewRating
import com.deutschpath.core.model.Section
import com.deutschpath.core.model.SpokenWordTimestamp
import com.deutschpath.core.model.SrsCard
import com.deutschpath.core.model.StoryDialogue
import com.deutschpath.core.model.ThemeMode
import com.deutschpath.core.model.TtsSpeed
import com.deutschpath.core.model.UserPreferences
import com.deutschpath.core.model.UserProgress
import com.deutschpath.core.model.VideoCheckpoint
import com.deutschpath.core.model.VideoCue
import com.deutschpath.core.model.VideoLesson
import com.deutschpath.core.model.VocabEntry
import com.deutschpath.core.model.WordMatchStatus
import com.deutschpath.core.model.WordPair
import com.deutschpath.core.model.WordPronunciationFeedback
import com.deutschpath.core.ui.components.GermanUmlautToolbar
import com.deutschpath.core.ui.components.PronunciationFeedbackCard
import com.deutschpath.core.ui.theme.DeutschPathTheme
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DeutschPathUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleUnit() = LearningUnit(
        id = "unit_1",
        sectionId = "sec_1",
        packId = "pack_a1_core",
        title = "Greetings & First Steps",
        titleGerman = "Hallo & Willkommen",
        description = "Greet politely",
        cefrLevel = CefrLevel.A1_INTRO,
        orderIndex = 1,
        iconKey = "waving_hand",
        objectives = listOf("Conjugate sein"),
        isUnlocked = true,
        lessons = listOf(
            Lesson("u1_l1", "unit_1", "Hello & Introductions", LessonType.VOCABULARY, 1),
        ),
    )

    @Test
    fun `path screen renders section header, unit title, and metrics`() {
        val state = PathUiState(
            isLoading = false,
            sections = listOf(
                Section("sec_1", "Section 1: Rookie", "Greetings & sein", CefrLevel.A1_INTRO, 1),
            ),
            units = listOf(sampleUnit()),
            progress = UserProgress(totalXp = 45, currentStreakDays = 3),
            todayXp = 20,
            cefrEstimate = CefrEstimate("Rookie · A1 Intro", "A1.1", 0.25f, 0, 5, 10, "Finish Unit 1"),
        )

        composeRule.setContent {
            DeutschPathTheme {
                PathScreen(
                    state = state,
                    onStartLesson = { _, _ -> },
                    onOpenGuidebook = {},
                    onOpenStory = {},
                    onOpenProfile = {},
                )
            }
        }

        composeRule.onNodeWithText("DeutschPath").assertIsDisplayed()
        composeRule.onNodeWithText("Section 1: Rookie").assertIsDisplayed()
        composeRule.onNodeWithText("Unit 1 · Hallo & Willkommen").assertIsDisplayed()
        composeRule.onNodeWithText("20 / 50 XP").assertIsDisplayed()
    }

    @Test
    fun `first run path screen shows quick start CTA in dark mode with 1_3x font scale`() {
        var started = false
        val state = PathUiState(
            isLoading = false,
            sections = listOf(
                Section("sec_1", "Section 1: Rookie", "Greetings & sein", CefrLevel.A1_INTRO, 1),
            ),
            units = listOf(sampleUnit()),
            progress = UserProgress(totalXp = 0, currentStreakDays = 0),
        )

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 1.3f)) {
                DeutschPathTheme(themeMode = ThemeMode.DARK) {
                    PathScreen(
                        state = state,
                        onStartLesson = { _, _ -> started = true },
                        onOpenGuidebook = {},
                        onOpenStory = {},
                        onOpenProfile = {},
                    )
                }
            }
        }

        composeRule.onNodeWithText("Start Lesson 1: Hello & Introductions").assertIsDisplayed().performClick()
        assertTrue(started)
    }

    @Test
    fun `german umlaut toolbar emits tapped special character`() {
        var inserted = ""
        composeRule.setContent {
            DeutschPathTheme {
                GermanUmlautToolbar(onInsertChar = { inserted += it })
            }
        }

        composeRule.onNodeWithContentDescription("Insert German character ö").performClick()
        composeRule.onNodeWithContentDescription("Insert German character ß").performClick()
        assertEquals("öß", inserted)
    }

    @Test
    fun `lesson player renders multiple choice options and grammar feedback`() {
        val lesson = Lesson(
            id = "u1_l1",
            unitId = "unit_1",
            title = "Hello & Introductions",
            type = LessonType.VOCABULARY,
            orderIndex = 1,
            exercises = listOf(
                Exercise.MultipleChoice(
                    id = "e1",
                    lessonId = "u1_l1",
                    prompt = "How do you say 'Good morning'?",
                    grammarHint = "German nouns are capitalized.",
                    options = listOf("Guten Morgen", "Tschüss"),
                    correctIndex = 0,
                ),
            ),
        )
        var picked = -1

        composeRule.setContent {
            DeutschPathTheme {
                LessonPlayerScreen(
                    state = LessonPlayerUiState(
                        isLoading = false,
                        lesson = lesson,
                        answeredCorrectly = null,
                    ),
                    onSpeak = { _, _ -> },
                    onStartListening = {},
                    onStopListening = {},
                    onSubmitMultipleChoice = { idx, _, _, _ -> picked = idx },
                    onSubmitFillInBlank = { _, _ -> },
                    onSubmitSentenceBuild = { _, _ -> },
                    onSubmitWordMatch = {},
                    onSkipSpeaking = {},
                    onContinue = {},
                    onExit = {},
                )
            }
        }

        composeRule.onNodeWithText("Guten Morgen").performClick()
        assertEquals(0, picked)
    }

    @Test
    fun `word match shows visible feedback on wrong pair`() {
        val lesson = Lesson(
            id = "u1_l1",
            unitId = "unit_1",
            title = "Match",
            type = LessonType.VOCABULARY,
            orderIndex = 1,
            exercises = listOf(
                Exercise.WordMatch(
                    id = "wm1",
                    lessonId = "u1_l1",
                    prompt = "Match pairs",
                    grammarHint = "",
                    pairs = listOf(
                        WordPair("Hallo", "Hello"),
                        WordPair("Danke", "Thank you"),
                    ),
                ),
            ),
        )

        composeRule.setContent {
            DeutschPathTheme {
                LessonPlayerScreen(
                    state = LessonPlayerUiState(isLoading = false, lesson = lesson),
                    onSpeak = { _, _ -> },
                    onStartListening = {},
                    onStopListening = {},
                    onSubmitMultipleChoice = { _, _, _, _ -> },
                    onSubmitFillInBlank = { _, _ -> },
                    onSubmitSentenceBuild = { _, _ -> },
                    onSubmitWordMatch = {},
                    onSkipSpeaking = {},
                    onContinue = {},
                    onExit = {},
                )
            }
        }

        composeRule.onNodeWithText("Hallo").performClick()
        composeRule.onNodeWithText("Thank you").performClick()
        composeRule.onNodeWithText("Not a match — try another pair.").assertIsDisplayed()
    }

    @Test
    fun `lesson player shows out of hearts recovery actions`() {
        var refilled = false
        var disabled = false
        val lesson = Lesson(
            id = "u1_l1",
            unitId = "unit_1",
            title = "Lesson",
            type = LessonType.VOCABULARY,
            orderIndex = 1,
            exercises = listOf(
                Exercise.MultipleChoice("e1", "u1_l1", "Q", "", options = listOf("A"), correctIndex = 0),
            ),
        )

        composeRule.setContent {
            DeutschPathTheme {
                LessonPlayerScreen(
                    state = LessonPlayerUiState(
                        isLoading = false,
                        lesson = lesson,
                        heartsEnabled = true,
                        heartsRemaining = 0,
                    ),
                    onSpeak = { _, _ -> },
                    onStartListening = {},
                    onStopListening = {},
                    onSubmitMultipleChoice = { _, _, _, _ -> },
                    onSubmitFillInBlank = { _, _ -> },
                    onSubmitSentenceBuild = { _, _ -> },
                    onSubmitWordMatch = {},
                    onSkipSpeaking = {},
                    onRefillHearts = { refilled = true },
                    onDisableHearts = { disabled = true },
                    onContinue = {},
                    onExit = {},
                )
            }
        }

        composeRule.onNodeWithText("Out of Hearts").assertIsDisplayed()
        composeRule.onNodeWithText("Refill Hearts (5)").performClick()
        composeRule.onNodeWithText("Continue without Hearts").performClick()
        assertTrue(refilled)
        assertTrue(disabled)
    }

    @Test
    fun `path screen shows score pill, daily quest claim button, and section switcher`() {
        var claimedId: String? = null
        val state = PathUiState(
            isLoading = false,
            sections = listOf(
                Section("sec_1", "Section 1: Rookie", "Greetings & sein", CefrLevel.A1_INTRO, 1),
                Section("sec_2", "Section 2: Explorer", "City & cases", CefrLevel.A1, 2),
            ),
            units = listOf(sampleUnit()),
            progress = UserProgress(totalXp = 60, currentStreakDays = 2),
            todayXp = 50,
            cefrEstimate = CefrEstimate(
                currentLabel = "Rookie · A1 Intro",
                subLevelCode = "A1.1",
                readinessFraction = 0.25f,
                completedUnits = 1,
                totalUnits = 24,
                masteredWords = 12,
                nextMilestone = "Finish Unit 2",
                duolingoStyleScore = 24,
            ),
            dailyQuests = listOf(
                DailyQuest(
                    id = "quest_1_xp",
                    epochDay = 1L,
                    kind = QuestKind.EARN_XP,
                    title = "Earn 50 XP",
                    subtitle = "Keep going",
                    current = 50,
                    target = 50,
                    rewardXp = 15,
                ),
            ),
        )

        composeRule.setContent {
            DeutschPathTheme {
                PathScreen(
                    state = state,
                    onStartLesson = { _, _ -> },
                    onOpenGuidebook = {},
                    onOpenStory = {},
                    onOpenProfile = {},
                    onClaimQuest = { claimedId = it.id },
                )
            }
        }

        composeRule.onNodeWithContentDescription("DeutschPath score 24 out of 160").assertIsDisplayed()
        composeRule.onNodeWithText("Daily Quests").assertIsDisplayed()
        composeRule.onNodeWithText("+15").assertIsDisplayed().performClick()
        assertEquals("quest_1_xp", claimedId)
        composeRule.onNodeWithText("Sections").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Jump to Section").assertIsDisplayed()
    }

    @Test
    fun `video lesson screen renders cues, speed toggle, checkpoint quiz, and completion`() {
        var speedSelected = 0f
        var completed = false
        var tappedCue: String? = null
        val video = VideoLesson(
            id = "video_test",
            unitId = "unit_1",
            titleGerman = "Hallo aus Berlin!",
            titleEnglish = "Hello from Berlin!",
            city = "Berlin",
            cefrLevel = CefrLevel.A1_INTRO,
            durationSeconds = 12,
            assetVideoFile = "vid_berlin_greetings.mp4",
            xpReward = 30,
            cues = listOf(
                VideoCue(0L, 4000L, "Lukas", "Guten Tag!", "Good day!", "[ˈɡuːtn̩ taːk]", "Greeting"),
            ),
            checkpoints = listOf(
                VideoCheckpoint(8000L, "What did Lukas say?", listOf("Good day!", "Good night!"), 0, "Guten Tag means Good day."),
            ),
        )

        composeRule.setContent {
            DeutschPathTheme {
                VideoLessonScreen(
                    state = VideoLessonUiState(
                        video = video,
                        positionMs = 1000L,
                        durationMs = 12000L,
                        activeCheckpointIndex = 0,
                    ),
                    videoSurface = {},
                    onBack = {},
                    onTogglePlay = {},
                    onRestart = {},
                    onSelectSpeed = { speedSelected = it },
                    onToggleNarration = {},
                    onToggleTranslations = {},
                    onTapCue = { _, german, _ -> tappedCue = german },
                    onAnswerCheckpoint = {},
                    onResumeAfterCheckpoint = {},
                    onComplete = { completed = true },
                )
            }
        }

        composeRule.onNodeWithText("Hallo aus Berlin!").assertIsDisplayed()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Checkpoint Quiz"))
        composeRule.onNodeWithText("Checkpoint Quiz").assertIsDisplayed()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("0.75x"))
        composeRule.onNodeWithText("0.75x").performClick()
        assertEquals(0.75f, speedSelected, 0.001f)
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Guten Tag!"))
        composeRule.onNodeWithText("Guten Tag!").performClick()
        assertEquals("Guten Tag!", tappedCue)
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Complete Video (+30 XP)"))
        composeRule.onNodeWithText("Complete Video (+30 XP)").performClick()
        assertTrue(completed)
    }

    @Test
    fun `radio episode screen renders host line, controls, and completion`() {
        var playClicked = false
        var completed = false
        val episode = RadioEpisode(
            id = "radio_test",
            unitId = "unit_1",
            titleGerman = "Hallo Berlin!",
            titleEnglish = "Hello Berlin!",
            hostName = "Anna",
            topic = "Greetings",
            cefrLevel = CefrLevel.A1_INTRO,
            xpReward = 25,
            lines = listOf(
                RadioLine("Anna", isHost = true, german = "Willkommen bei DeutschRadio!", english = "Welcome to DeutschRadio!"),
            ),
            checkpoints = listOf(
                ComprehensionQuestion("Who hosts?", listOf("Anna", "Lukas"), 0, "Anna is the host."),
            ),
        )

        composeRule.setContent {
            DeutschPathTheme {
                RadioEpisodeScreen(
                    state = RadioEpisodeUiState(episode = episode),
                    onBack = {},
                    onTogglePlay = { playClicked = true },
                    onPrevLine = {},
                    onNextLine = {},
                    onTapLine = {},
                    onSelectSpeed = {},
                    onToggleTranslations = {},
                    onComplete = { completed = true },
                )
            }
        }

        composeRule.onNodeWithText("Hallo Berlin!").assertIsDisplayed()
        composeRule.onNodeWithText("Anna (Host)").assertIsDisplayed()
        composeRule.onNodeWithText("Play Show").performClick()
        assertTrue(playClicked)
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Complete Episode (+25 XP)"))
        composeRule.onNodeWithText("Complete Episode (+25 XP)").performClick()
        assertTrue(completed)
    }

    @Test
    fun `match blitz screen renders timer, pairs, mismatch feedback, and finished summary`() {
        var pickedGerman = ""
        var pickedEnglish = ""
        var playAgain = false
        val pairs = listOf(
            MatchPairItem("p1", "der Kaffee", "coffee"),
            MatchPairItem("p2", "das Brot", "bread"),
        )

        composeRule.setContent {
            DeutschPathTheme {
                MatchBlitzScreen(
                    state = MatchBlitzUiState(
                        isLoading = false,
                        remainingSeconds = 45,
                        matchedPairs = 3,
                        personalBest = 5,
                        boardPairs = pairs,
                        leftOrder = pairs,
                        rightOrder = pairs.reversed(),
                        mismatchFeedback = true,
                    ),
                    onBack = {},
                    onSelectGerman = { pickedGerman = it },
                    onSelectEnglish = { pickedEnglish = it },
                    onPlayAgain = { playAgain = true },
                    onFinishEarly = {},
                )
            }
        }

        composeRule.onNodeWithText("45s").assertIsDisplayed()
        composeRule.onNodeWithText("3 matched").assertIsDisplayed()
        composeRule.onNodeWithText("Not a match — try another pair.").assertIsDisplayed()
        composeRule.onNodeWithText("der Kaffee").performClick()
        composeRule.onNodeWithText("coffee").performClick()
        assertEquals("p1", pickedGerman)
        assertEquals("p1", pickedEnglish)
        assertTrue(!playAgain)
    }

    @Test
    fun `match blitz finished state displays score and play again`() {
        var playAgain = false
        composeRule.setContent {
            DeutschPathTheme {
                MatchBlitzScreen(
                    state = MatchBlitzUiState(
                        isLoading = false,
                        isFinished = true,
                        remainingSeconds = 0,
                        matchedPairs = 8,
                        bestCombo = 4,
                        personalBest = 8,
                        earnedXp = 20,
                    ),
                    onBack = {},
                    onSelectGerman = {},
                    onSelectEnglish = {},
                    onPlayAgain = { playAgain = true },
                    onFinishEarly = {},
                )
            }
        }

        composeRule.onNodeWithText("Zeit ist um!").assertIsDisplayed()
        composeRule.onNodeWithText("Play Again").performClick()
        assertTrue(playAgain)
    }

    @Test
    fun `alphabet lab screen navigates all four tabs and handles audio and SRS actions`() {
        var lastSpoken = ""
        var lastSpeed: TtsSpeed? = null
        var addedAll = false

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 1.3f)) {
                DeutschPathTheme(themeMode = ThemeMode.DARK) {
                    AlphabetLabScreen(
                        state = AlphabetLabUiState(activeTtsEngine = "Offline Test"),
                        onBack = {},
                        onSpeak = { text, speed ->
                            lastSpoken = text
                            lastSpeed = speed
                        },
                        onAddWordToSrs = {},
                        onAddAllToSrs = { addedAll = true },
                        onSelfTestComplete = { _, _ -> },
                        onResetSelfTestRun = {},
                    )
                }
            }
        }

        composeRule.onNodeWithText("Das Alphabet · Phonics Lab").assertIsDisplayed()
        composeRule.onNodeWithText("Ä").performClick()
        assertEquals("Ä", lastSpoken)
        assertEquals(TtsSpeed.NORMAL, lastSpeed)

        composeRule.onNodeWithText("Rules").performClick()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Ich-Laut", substring = true))
        composeRule.onNodeWithText("Ich-Laut", substring = true).assertIsDisplayed()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("ß (Long) vs. ss (Short)", substring = true))
        composeRule.onNodeWithText("ß (Long) vs. ss (Short)", substring = true).assertIsDisplayed()

        composeRule.onNodeWithText("Test").performClick()
        composeRule.onNodeWithText("1 / 18").assertIsDisplayed()
        composeRule.onNodeWithText("er").assertIsDisplayed()
        composeRule.onNodeWithText("Reveal & Listen").performClick()
        composeRule.onNodeWithText("Got It").assertIsDisplayed()
        assertEquals("er", lastSpoken)

        composeRule.onNodeWithText("Words").performClick()
        composeRule.onNodeWithText("Add All 21 to SRS").performClick()
        assertTrue(addedAll)
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Finger"))
        composeRule.onNodeWithText("Finger").assertIsDisplayed()
    }

    @Test
    fun `path screen shows alphabet lab entry card and invokes callback`() {
        var openedLab = false
        val state = PathUiState(
            isLoading = false,
            sections = listOf(Section("sec_1", "Section 1: Rookie", "Greetings & sein", CefrLevel.A1_INTRO, 1)),
            units = listOf(sampleUnit()),
            progress = UserProgress(totalXp = 45, currentStreakDays = 2),
        )

        composeRule.setContent {
            DeutschPathTheme {
                PathScreen(
                    state = state,
                    onStartLesson = { _, _ -> },
                    onOpenGuidebook = {},
                    onOpenStory = {},
                    onOpenProfile = {},
                    onOpenAlphabetLab = { openedLab = true },
                )
            }
        }

        composeRule.onNodeWithText("A1.1 Das Alphabet · Phonics Lab").assertIsDisplayed()
        composeRule.onNodeWithText("Open Lab").performClick()
        assertTrue(openedLab)
    }

    @Test
    fun `mastery lab screen navigates all four tabs at 1_3x dark mode`() {
        var lastSpoken = ""
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 1.3f)) {
                DeutschPathTheme(themeMode = ThemeMode.DARK) {
                    MasteryLabScreen(
                        state = MasteryLabUiState(activeTtsEngine = "Offline Test", activeSttEngine = "Offline STT"),
                        onBack = {},
                        onSpeak = { text, _ -> lastSpoken = text },
                        onSelectPrompt = {},
                        onToggleStt = {},
                    )
                }
            }
        }

        composeRule.onNodeWithText("Mastery & Fluency Lab").assertIsDisplayed()
        composeRule.onNodeWithText("bekommen", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Idioms").performClick()
        composeRule.onNodeWithText("Alles klar!").assertIsDisplayed()
        composeRule.onNodeWithText("Charts").performClick()
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("1. Noun Gender Signals", substring = true))
        composeRule.onNodeWithText("1. Noun Gender Signals", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("90-Day").performClick()
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Reveal Answer"))
        composeRule.onNodeWithText("Reveal Answer").performClick()
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Listen"))
        composeRule.onNodeWithText("Listen").performClick()
        assertTrue(lastSpoken.isNotBlank())
    }

    @Test
    fun `path screen shows mastery lab entry card and invokes callback`() {
        var openedMastery = false
        val state = PathUiState(
            isLoading = false,
            sections = listOf(Section("sec_1", "Section 1: Rookie", "Greetings & sein", CefrLevel.A1_INTRO, 1)),
            units = listOf(sampleUnit()),
            progress = UserProgress(totalXp = 45, currentStreakDays = 2),
        )

        composeRule.setContent {
            DeutschPathTheme {
                PathScreen(
                    state = state,
                    onStartLesson = { _, _ -> },
                    onOpenGuidebook = {},
                    onOpenStory = {},
                    onOpenProfile = {},
                    onOpenMasteryLab = { openedMastery = true },
                )
            }
        }

        composeRule.onNodeWithText("Mastery Lab · B2–C1 & 90-Day Sprint").assertIsDisplayed()
        composeRule.onNodeWithText("Open Mastery").performClick()
        assertTrue(openedMastery)
    }

    @Test
    fun `klara video call starts blurred in dark mode 1_3x and handles peek and scorecard`() {
        var peekedId: String? = null
        var ended = false
        val state = VoiceVideoCallUiState(
            persona = CallPersona.KLARA,
            captionMode = CaptionVisibilityMode.BLURRED_GERMAN,
            turns = listOf(CallTurn("open_1", false, "Na, endlich gehst du ran.", "Well, you finally picked up.")),
            suggestions = listOf("Mir geht es gut!"),
            showHints = false,
            usedBlindListening = true,
        )
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 1.3f)) {
                DeutschPathTheme(themeMode = ThemeMode.DARK) {
                    VoiceVideoCallScreen(
                        state = state,
                        onBack = {},
                        onSetCaptionMode = {},
                        onTogglePeek = { peekedId = it },
                        onToggleHints = {},
                        onSetHandsFree = {},
                        onReplayLine = { _, _ -> },
                        onStartMic = {},
                        onStopMic = {},
                        onSendReply = {},
                        onSendFreeText = {},
                        onEndCall = { ended = true },
                    )
                }
            }
        }
        composeRule.onNodeWithText("German hidden — tap to peek").assertIsDisplayed()
        composeRule.onNodeWithText("German hidden — tap to peek").performClick()
        assertEquals("open_1", peekedId)
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Hint"))
        composeRule.onNodeWithText("Hint").assertIsDisplayed()
        composeRule.onNodeWithText("End Call").performClick()
        assertTrue(ended)
    }

    @Test
    fun `bruno guided call displays german text and chips directly and scorecard shows memory`() {
        val state = VoiceVideoCallUiState(
            persona = CallPersona.BRUNO,
            captionMode = CaptionVisibilityMode.GERMAN_ONLY,
            turns = listOf(CallTurn("open_b", false, "Servus! Wie geht es dir?", "Hi! How are you?")),
            suggestions = listOf("Mir geht es gut!"),
            showHints = true,
            usedBlindListening = false,
        )
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 1.3f)) {
                DeutschPathTheme(themeMode = ThemeMode.DARK) {
                    VoiceVideoCallScreen(
                        state = state,
                        onBack = {},
                        onSetCaptionMode = {},
                        onTogglePeek = {},
                        onToggleHints = {},
                        onSetHandsFree = {},
                        onReplayLine = { _, _ -> },
                        onStartMic = {},
                        onStopMic = {},
                        onSendReply = {},
                        onSendFreeText = {},
                        onEndCall = {},
                    )
                }
            }
        }
        composeRule.onNodeWithText("Servus! Wie geht es dir?").assertIsDisplayed()
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Mir geht es gut!"))
        composeRule.onNodeWithText("Mir geht es gut!").assertIsDisplayed()
    }

    @Test
    fun `post call scorecard renders streak, blind badge, and deletable facts`() {
        var deletedId: String? = null
        val state = VoiceVideoCallUiState(
            persona = CallPersona.KLARA,
            showScorecard = true,
            usedBlindListening = true,
            callStreakDays = 3,
            savedSession = CallSessionRecord("s1", CallPersona.KLARA, "free_catchup", CefrLevel.A1, 10L, 60, 2, 88, 1, true, 38, "ok"),
            learnedFactsThisCall = listOf(LearnerMemoryFact("mem_name", "profile", "name", "Maya", "Ich heiße Maya", 10L)),
            turns = listOf(
                CallTurn("t1", false, "Hallo!", "Hi!"),
                CallTurn("t2", true, "Ich heiße Maya", ""),
            ),
        )
        composeRule.setContent {
            DeutschPathTheme(themeMode = ThemeMode.DARK) {
                PostCallScorecardScreen(
                    state = state,
                    onReplayLine = {},
                    onDeleteFact = { deletedId = it },
                    onSaveCorrectionsToSrs = {},
                    onDone = {},
                )
            }
        }
        composeRule.onNodeWithText("Call Complete!").assertIsDisplayed()
        composeRule.onNodeWithText("3d Call Streak").assertIsDisplayed()
        composeRule.onNodeWithText("Blind Listening").assertIsDisplayed()
        composeRule.onNodeWithText("Name: Maya").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Delete fact name").performClick()
        assertEquals("mem_name", deletedId)
    }

    @Test
    fun `lesson player renders explain my answer structured card`() {
        var explainClicked = false
        val lesson = Lesson(
            id = "u1_l1",
            unitId = "unit_1",
            title = "Greetings",
            type = LessonType.VOCABULARY,
            orderIndex = 1,
            exercises = listOf(
                Exercise.MultipleChoice("e1", "u1_l1", "Choose coffee", "Use einen", options = listOf("einen Kaffee", "ein Kaffee"), correctIndex = 0),
            ),
        )
        composeRule.setContent {
            DeutschPathTheme(themeMode = ThemeMode.DARK) {
                LessonPlayerScreen(
                    state = LessonPlayerUiState(
                        isLoading = false,
                        lesson = lesson,
                        answeredCorrectly = false,
                        feedbackMessage = "Correct answer: einen Kaffee.",
                        answerExplanation = AnswerExplanation(
                            headline = "Why this answer needs a tweak",
                            ruleName = "Accusative masculine",
                            whyRuleApplies = "Kaffee is masculine, so ein becomes einen.",
                            targetExample = "Ich möchte einen Kaffee.",
                            memoryTip = "Say einen Kaffee aloud.",
                        ),
                    ),
                    onSpeak = { _, _ -> },
                    onStartListening = {},
                    onStopListening = {},
                    onSubmitMultipleChoice = { _, _, _, _ -> },
                    onSubmitFillInBlank = { _, _ -> },
                    onSubmitSentenceBuild = { _, _ -> },
                    onSubmitWordMatch = {},
                    onSkipSpeaking = {},
                    onContinue = {},
                    onExit = {},
                    onExplainAnswer = { explainClicked = true },
                )
            }
        }
        composeRule.onNodeWithText("Accusative masculine").assertIsDisplayed()
        composeRule.onNodeWithText("Example: Ich möchte einen Kaffee.").assertIsDisplayed()
        assertTrue(!explainClicked)
    }

    @Test
    fun `lesson player explain my answer button invokes callback`() {
        var explainClicked = false
        val lesson = Lesson(
            id = "u1_l1",
            unitId = "unit_1",
            title = "Greetings",
            type = LessonType.VOCABULARY,
            orderIndex = 1,
            exercises = listOf(
                Exercise.MultipleChoice("e1", "u1_l1", "Choose coffee", "Use einen", options = listOf("einen Kaffee", "ein Kaffee"), correctIndex = 0),
            ),
        )
        composeRule.setContent {
            DeutschPathTheme(themeMode = ThemeMode.DARK) {
                LessonPlayerScreen(
                    state = LessonPlayerUiState(
                        isLoading = false,
                        lesson = lesson,
                        answeredCorrectly = false,
                        feedbackMessage = "Correct answer: einen Kaffee.",
                    ),
                    onSpeak = { _, _ -> },
                    onStartListening = {},
                    onStopListening = {},
                    onSubmitMultipleChoice = { _, _, _, _ -> },
                    onSubmitFillInBlank = { _, _ -> },
                    onSubmitSentenceBuild = { _, _ -> },
                    onSubmitWordMatch = {},
                    onSkipSpeaking = {},
                    onContinue = {},
                    onExit = {},
                    onExplainAnswer = { explainClicked = true },
                )
            }
        }
        composeRule.onNodeWithText("Explain My Answer").performClick()
        assertTrue(explainClicked)
    }

    @Test
    fun `radio blind listening hides german text behind frosted scrim`() {
        var toggled = false
        val ep = RadioEpisode(
            id = "r1",
            unitId = "unit_1",
            titleGerman = "Im Café",
            titleEnglish = "At the Café",
            hostName = "Anna",
            topic = "Coffee",
            cefrLevel = CefrLevel.A1_INTRO,
            lines = listOf(RadioLine("Anna", true, "Guten Tag zusammen!", "Good day everyone!")),
            checkpoints = emptyList(),
        )
        composeRule.setContent {
            DeutschPathTheme(themeMode = ThemeMode.DARK) {
                RadioEpisodeScreen(
                    state = RadioEpisodeUiState(episode = ep, hideGermanScript = true),
                    onBack = {},
                    onTogglePlay = {},
                    onPrevLine = {},
                    onNextLine = {},
                    onTapLine = {},
                    onSelectSpeed = {},
                    onToggleTranslations = {},
                    onComplete = {},
                    onToggleHideGerman = { toggled = true },
                )
            }
        }
        composeRule.onNodeWithText("German hidden — tap to peek").assertIsDisplayed()
        composeRule.onNodeWithText("Show DE").performClick()
        assertTrue(toggled)
    }

    @Test
    fun `blind german caption avoids clipping short and multiline text at 1_3x dark mode`() {
        val longText = "Entschuldigung, könnten Sie das bitte noch einmal langsam und deutlich wiederholen, damit ich alles gut verstehe?"
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 1.3f)) {
                DeutschPathTheme(themeMode = ThemeMode.DARK) {
                    Column(modifier = Modifier.width(240.dp)) {
                        BlindGermanCaption(
                            text = "Hallo!",
                            isHidden = true,
                            textStyle = MaterialTheme.typography.titleLarge,
                            onClick = {},
                            modifier = Modifier.testTag("short_caption"),
                        )
                        BlindGermanCaption(
                            text = longText,
                            isHidden = true,
                            textStyle = MaterialTheme.typography.titleLarge,
                            onClick = {},
                            modifier = Modifier.testTag("long_caption"),
                        )
                    }
                }
            }
        }
        val labels = composeRule.onAllNodesWithText("German hidden — tap to peek")
        val shortContainer = composeRule.onNodeWithTag("short_caption").getUnclippedBoundsInRoot()
        val shortLabel = labels[0].getUnclippedBoundsInRoot()
        assertTrue("Short label top clipped: $shortLabel vs $shortContainer", shortLabel.top >= shortContainer.top)
        assertTrue("Short label bottom clipped: $shortLabel vs $shortContainer", shortLabel.bottom <= shortContainer.bottom)

        val longContainer = composeRule.onNodeWithTag("long_caption").getUnclippedBoundsInRoot()
        val longLabel = labels[1].getUnclippedBoundsInRoot()
        assertTrue("Long label top clipped: $longLabel vs $longContainer", longLabel.top >= longContainer.top)
        assertTrue("Long label bottom clipped: $longLabel vs $longContainer", longLabel.bottom <= longContainer.bottom)
        assertTrue(composeRule.onAllNodesWithText("Hallo!").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText(longText).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `practice calls hub topic chips honor klara and bruno persona switcher`() {
        val launched = mutableListOf<Pair<String, String?>>()
        composeRule.setContent {
            DeutschPathTheme {
                LiveCallsHubCard(
                    callStreakDays = 2,
                    totalCallsCompleted = 4,
                    onStartCall = { persona, topicId -> launched += persona to topicId },
                )
            }
        }
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Café Order (A1.1)"))
        composeRule.onNodeWithText("Café Order (A1.1)").performClick()
        assertEquals("KLARA" to "berlin_cafe", launched.last())

        composeRule.onNodeWithText("Topics: Bruno").performClick()
        composeRule.onNodeWithText("Café Order (A1.1)").performClick()
        assertEquals("BRUNO" to "berlin_cafe", launched.last())
    }

    private fun sampleReviewState() = ReviewUiState(
        dueCards = listOf(
            SrsCard(
                id = "c1",
                vocabId = "v1",
                unitId = "unit_1",
                frontGerman = "der Kaffee",
                backEnglish = "coffee",
                article = GrammaticalGender.DER,
                ipa = "[ˈkafe]",
                exampleGerman = "Ich trinke Kaffee.",
            ),
        ),
        advice = "Review daily to lock vocabulary into long-term memory.",
        dictionary = listOf(
            VocabEntry(
                id = "v2",
                unitId = "unit_1",
                german = "Brot",
                article = GrammaticalGender.DAS,
                plural = "die Brote",
                english = "bread",
                ipa = "[bʁoːt]",
                partOfSpeech = "noun",
                exampleGerman = "Das Brot ist frisch.",
                exampleEnglish = "The bread is fresh.",
            ),
        ),
    )

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
    fun `review screen compact phone uses segmented tabs and switches to dictionary`() {
        composeRule.setContent {
            DeutschPathTheme {
                ReviewScreen(
                    state = sampleReviewState(),
                    previewIntervals = { ReviewRating.entries.associateWith { 1 } },
                    onUpdateQuery = {},
                    onUpdateGenderFilter = {},
                    onRateCard = { _, _ -> },
                    onAddToSrs = {},
                    onSpeak = {},
                )
            }
        }

        composeRule.onNodeWithText("SRS (1)").assertIsDisplayed()
        composeRule.onNodeWithText("Dictionary (1)").assertIsDisplayed()
        composeRule.onNodeWithText("Show answer").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("Search German, English, or IPA").fetchSemanticsNodes().isEmpty())

        composeRule.onNodeWithText("Dictionary (1)").performClick()
        composeRule.onNodeWithText("Search German, English, or IPA").assertIsDisplayed()
        composeRule.onNodeWithText("Brot").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w900dp-h800dp-xhdpi")
    fun `review screen wide tablet displays SRS deck and dictionary side by side simultaneously`() {
        composeRule.setContent {
            DeutschPathTheme {
                ReviewScreen(
                    state = sampleReviewState(),
                    previewIntervals = { ReviewRating.entries.associateWith { 1 } },
                    onUpdateQuery = {},
                    onUpdateGenderFilter = {},
                    onRateCard = { _, _ -> },
                    onAddToSrs = {},
                    onSpeak = {},
                )
            }
        }

        composeRule.onNodeWithText("SRS Review (1)").assertIsDisplayed()
        composeRule.onNodeWithText("Offline Dictionary (1)").assertIsDisplayed()
        composeRule.onNodeWithText("der Kaffee").assertIsDisplayed()
        composeRule.onNodeWithText("Show answer").assertIsDisplayed()
        composeRule.onNodeWithText("Search German, English, or IPA").assertIsDisplayed()
        composeRule.onNodeWithText("Brot").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w900dp-h800dp-xhdpi")
    fun `practice screen wide tablet renders interactive labs and stories side by side`() {
        val state = PracticeUiState(
            stories = listOf(
                StoryDialogue(
                    id = "story_1",
                    unitId = "unit_1",
                    titleGerman = "Im Café",
                    titleEnglish = "At the Café",
                    setting = "Berlin Café",
                    lines = emptyList(),
                    questions = emptyList(),
                    xpReward = 20,
                ),
            ),
            activeAiBackend = "Offline German Tutor",
        )
        composeRule.setContent {
            DeutschPathTheme {
                PracticeScreen(
                    state = state,
                    micDeniedMessage = null,
                    onOpenStory = {},
                    onOpenRoleplay = {},
                    onOpenVideo = {},
                    onOpenRadio = {},
                    onOpenMatchBlitz = {},
                    onOpenAlphabetLab = {},
                    onOpenMasteryLab = {},
                    onStartCall = { _, _ -> },
                    onSelectPhrase = {},
                    onSpeak = { _, _ -> },
                    onRequestSttToggle = {},
                    onRequestShadowToggle = {},
                    onPlayShadowRecording = {},
                )
            }
        }

        composeRule.onNodeWithText("Match Blitz (60s)").assertIsDisplayed()
        composeRule.onNodeWithText("Interactive Roleplay Dialogues").assertIsDisplayed()
        composeRule.onNodeWithText("Reading Stories").assertIsDisplayed()
        composeRule.onNodeWithText("Im Café").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w700dp-h800dp-xhdpi")
    fun `practice screen 700dp boundary renders interactive labs and stories side by side at 1_3x dark mode`() {
        val state = PracticeUiState(
            stories = listOf(
                StoryDialogue(
                    id = "story_1",
                    unitId = "unit_1",
                    titleGerman = "Im Café",
                    titleEnglish = "At the Café",
                    setting = "Berlin Café",
                    lines = emptyList(),
                    questions = emptyList(),
                    xpReward = 20,
                ),
            ),
            activeAiBackend = "Offline German Tutor",
        )
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 1.3f)) {
                DeutschPathTheme(themeMode = ThemeMode.DARK) {
                    PracticeScreen(
                        state = state,
                        micDeniedMessage = null,
                        onOpenStory = {},
                        onOpenRoleplay = {},
                        onOpenVideo = {},
                        onOpenRadio = {},
                        onOpenMatchBlitz = {},
                        onOpenAlphabetLab = {},
                        onOpenMasteryLab = {},
                        onStartCall = { _, _ -> },
                        onSelectPhrase = {},
                        onSpeak = { _, _ -> },
                        onRequestSttToggle = {},
                        onRequestShadowToggle = {},
                        onPlayShadowRecording = {},
                    )
                }
            }
        }

        val leftBounds = composeRule.onNodeWithText("Play Match Blitz").assertIsDisplayed().getUnclippedBoundsInRoot()
        val rightBounds = composeRule.onNodeWithText("Reading Stories").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("Expected non-overlapping two-pane split ($leftBounds vs $rightBounds)", leftBounds.right <= rightBounds.left)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w900dp-h800dp-xhdpi")
    fun `profile screen wide tablet renders stats and on-device model catalog side by side`() {
        val state = ProfileUiState(
            progress = UserProgress(totalXp = 120, currentStreakDays = 4),
            cefrEstimate = CefrEstimate("Rookie · A1 Intro", "A1.1", 0.3f, 1, 24, 20, "Finish Unit 2"),
            memoryFacts = listOf(LearnerMemoryFact("m1", "profile", "name", "Maya", "Ich heiße Maya", 1L)),
            aiCapabilities = DeviceAiCapabilities(
                totalRamMb = 6144,
                availableRamMb = 3000,
                safeModelBudgetMb = 2048,
                isLowRamDevice = false,
                aiCoreAvailable = false,
                activeBackend = AiBackendType.OFFLINE_RULE_BASED,
            ),
            modelCatalog = listOf(
                AiModelSpec(
                    id = "llama32_1b_q4",
                    name = "Llama 3.2 1B Instruct",
                    kind = AiModelKind.LLM,
                    quantization = "Q4_K_M",
                    estimatedSizeMb = 760,
                    estimatedPeakRamMb = 1150,
                    minRecommendedDeviceRamMb = 4096,
                    notes = "Compact offline fallback.",
                    isDownloaded = false,
                    acceptedExtensions = listOf("gguf", "bin"),
                ),
            ),
            modelRamFitById = mapOf("llama32_1b_q4" to ModelRamFit(fits = true)),
        )
        composeRule.setContent {
            DeutschPathTheme {
                ProfileScreen(
                    state = state,
                    onClearMemoryFacts = {},
                    onDeleteMemoryFact = {},
                    onInstallPack = {},
                    onRemovePack = {},
                    onUnloadModel = {},
                    onLaunchModelImport = { _, _ -> },
                    onVerifyModel = {},
                    onRemoveModel = {},
                    onUpdatePreferences = {},
                    onRefillHearts = {},
                    onExportBackup = {},
                    onImportBackup = {},
                    onResetAllProgress = {},
                )
            }
        }

        val totalXpBounds = composeRule.onNodeWithText("Total XP").assertIsDisplayed().getUnclippedBoundsInRoot()
        composeRule.onNodeWithText("120").assertIsDisplayed()
        val catalogBounds = composeRule.onNodeWithText("On-Device Model Catalog").assertIsDisplayed().getUnclippedBoundsInRoot()
        composeRule.onNodeWithText("Import File").assertIsDisplayed()
        assertTrue(
            "Expected non-overlapping side-by-side panes ($totalXpBounds vs $catalogBounds)",
            totalXpBounds.right <= catalogBounds.left,
        )
    }

    @Test
    fun `local model catalog card renders not-installed tight-ram warning and installed verify-replace-remove actions at 1_3x dark mode`() {
        var imports = 0
        var verifies = 0
        var removes = 0
        val sha = "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789"
        val notInstalled = AiModelSpec(
            id = "gemma4_e2b_q4",
            name = "Gemma 4 E2B",
            kind = AiModelKind.LLM,
            quantization = "Q4_K_M",
            estimatedSizeMb = 1480,
            estimatedPeakRamMb = 1850,
            minRecommendedDeviceRamMb = 6144,
            notes = "Balanced offline LLM.",
            isDownloaded = false,
            acceptedExtensions = listOf("litertlm", "task", "bin"),
        )
        val installed = notInstalled.copy(
            id = "llama32_1b_q4",
            name = "Llama 3.2 1B",
            isDownloaded = true,
            installedSizeBytes = 2_048L,
            installedSha256 = sha,
            acceptedExtensions = listOf("gguf", "bin"),
        )

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 1.3f)) {
                DeutschPathTheme(themeMode = ThemeMode.DARK) {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        LocalModelCatalogCard(
                            spec = notInstalled,
                            ramFit = ModelRamFit(fits = false, reason = "Exceeds safe 1024 MB budget."),
                            isBusy = false,
                            anyModelBusy = false,
                            onImportClick = { imports++ },
                            onVerifyClick = {},
                            onRemoveClick = {},
                        )
                        LocalModelCatalogCard(
                            spec = installed,
                            ramFit = ModelRamFit(fits = true),
                            isBusy = false,
                            anyModelBusy = false,
                            onImportClick = { imports++ },
                            onVerifyClick = { verifies++ },
                            onRemoveClick = { removes++ },
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithText("Tight RAM").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Exceeds safe 1024 MB budget.").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Import File").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(1, imports)

        composeRule.onNodeWithText("Fits RAM").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("On disk: 2.0 KB · SHA-256: abcdef012345…").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Verify SHA-256").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Replace").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Remove").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(1, verifies)
        assertEquals(2, imports)
        assertEquals(1, removes)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w700dp-h800dp-xhdpi")
    fun `profile screen 700dp memory card keeps clear all readable and clickable at 1_3x dark mode`() {
        var cleared = false
        val state = ProfileUiState(
            progress = UserProgress(totalXp = 90, currentStreakDays = 2),
            memoryFacts = listOf(LearnerMemoryFact("m1", "profile", "city", "Berlin", "Ich wohne in Berlin", 1L)),
        )
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 1.3f)) {
                DeutschPathTheme(themeMode = ThemeMode.DARK) {
                    ProfileScreen(
                        state = state,
                        onClearMemoryFacts = { cleared = true },
                        onDeleteMemoryFact = {},
                        onInstallPack = {},
                        onRemovePack = {},
                        onUnloadModel = {},
                        onLaunchModelImport = { _, _ -> },
                        onVerifyModel = {},
                        onRemoveModel = {},
                        onUpdatePreferences = {},
                        onRefillHearts = {},
                        onExportBackup = {},
                        onImportBackup = {},
                        onResetAllProgress = {},
                    )
                }
            }
        }

        val headingBounds = composeRule.onNodeWithText("What Klara & Bruno Remember").assertIsDisplayed().getUnclippedBoundsInRoot()
        val clearBounds = composeRule.onNodeWithText("Clear All").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("Expected non-overlapping heading & Clear All ($headingBounds vs $clearBounds)", headingBounds.right <= clearBounds.left)
        composeRule.onNodeWithText("Clear All").performClick()
        assertTrue(cleared)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w700dp-h360dp-xhdpi")
    fun `review screen short 700dp window keeps dictionary results scrollable at 1_3x dark mode`() {
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 1.3f)) {
                DeutschPathTheme(themeMode = ThemeMode.DARK) {
                    ReviewScreen(
                        state = sampleReviewState(),
                        previewIntervals = { ReviewRating.entries.associateWith { 1 } },
                        onUpdateQuery = {},
                        onUpdateGenderFilter = {},
                        onRateCard = { _, _ -> },
                        onAddToSrs = {},
                        onSpeak = {},
                    )
                }
            }
        }

        composeRule.onNode(
            hasScrollAction() and androidx.compose.ui.test.hasAnyDescendant(hasText("Verbs/Other")),
        ).performScrollToNode(hasText("Brot"))
        composeRule.onNodeWithText("Brot").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h420dp-xhdpi")
    fun `srs deck resets scroll position to top when active card advances`() {
        val card1 = SrsCard(
            id = "c1",
            vocabId = "v1",
            unitId = "unit_1",
            frontGerman = "die Entschuldigung",
            backEnglish = "apology / excuse me",
            article = GrammaticalGender.DIE,
            ipa = "[ɛntˈʃʊldɪɡʊŋ]",
            exampleGerman = "Entschuldigung, könnten Sie mir bitte sagen, wo der Hauptbahnhof ist und wann der nächste Zug nach München abfährt? Ich bin heute zum ersten Mal hier in dieser großen Stadt.",
        )
        val card2 = SrsCard(
            id = "c2",
            vocabId = "v2",
            unitId = "unit_1",
            frontGerman = "das Wasser",
            backEnglish = "water",
            article = GrammaticalGender.DAS,
            ipa = "[ˈvasɐ]",
            exampleGerman = "Ein Glas Wasser, bitte.",
        )
        composeRule.setContent {
            var cards by remember { mutableStateOf(listOf(card1, card2)) }
            DeutschPathTheme {
                ReviewScreen(
                    state = ReviewUiState(
                        dueCards = cards,
                        advice = "Top banner must return on card advance.",
                    ),
                    previewIntervals = { ReviewRating.entries.associateWith { 1 } },
                    onUpdateQuery = {},
                    onUpdateGenderFilter = {},
                    onRateCard = { rated, _ -> cards = cards.filterNot { it.id == rated.id } },
                    onAddToSrs = {},
                    onSpeak = {},
                )
            }
        }

        composeRule.onNodeWithText("Show answer").performScrollTo().performClick()
        composeRule.onNodeWithText("Good").performScrollTo().performClick()
        composeRule.onNodeWithText("Top banner must return on card advance.").assertIsDisplayed()
        composeRule.onNodeWithText("das Wasser").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w700dp-h800dp-xhdpi")
    fun `study activity analytics card renders 14 day summary and accessible bars at 1_3x dark mode`() {
        val today = LocalDate.of(2026, 12, 30).toEpochDay()
        val analytics = LearningAnalyticsCalculator.compute(
            activities = listOf(
                DailyActivity(today, xpEarned = 60, lessonsCompleted = 2, reviewsCompleted = 4, speakingAttempts = 1),
                DailyActivity(today - 2L, xpEarned = 55, lessonsCompleted = 1, reviewsCompleted = 2, speakingAttempts = 0),
                DailyActivity(today - 3L, xpEarned = 25, lessonsCompleted = 1, reviewsCompleted = 0, speakingAttempts = 0),
            ),
            todayEpochDay = today,
            dailyGoalXp = 50,
            frozenEpochDays = setOf(today - 1L),
        )
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 1.3f)) {
                DeutschPathTheme(themeMode = ThemeMode.DARK) {
                    StudyActivityAnalyticsCard(analytics = analytics)
                }
            }
        }

        composeRule.onNodeWithText("14-Day Study Activity").assertIsDisplayed()
        composeRule.onNodeWithText("2/14 goals").assertIsDisplayed()
        composeRule.onNodeWithText("Today: 60 / 50 XP · Last 7d: 140 XP").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Wed, Dec 30: 60 of 50 XP, goal met").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Tue, Dec 29: 0 of 50 XP, streak freeze").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
    fun `study activity analytics card fits narrow 360dp phone at 1_3x dark mode`() {
        val today = LocalDate.of(2026, 12, 30).toEpochDay()
        val analytics = LearningAnalyticsCalculator.compute(
            activities = listOf(
                DailyActivity(today, xpEarned = 60, lessonsCompleted = 2, reviewsCompleted = 4, speakingAttempts = 1),
                DailyActivity(today - 3L, xpEarned = 25, lessonsCompleted = 1, reviewsCompleted = 0, speakingAttempts = 0),
            ),
            todayEpochDay = today,
            dailyGoalXp = 50,
            frozenEpochDays = setOf(today - 1L),
        )
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 1.3f)) {
                DeutschPathTheme(themeMode = ThemeMode.DARK) {
                    StudyActivityAnalyticsCard(
                        analytics = analytics,
                        modifier = Modifier.testTag("analytics_card"),
                    )
                }
            }
        }

        val cardBounds = composeRule.onNodeWithTag("analytics_card").assertIsDisplayed().getUnclippedBoundsInRoot()
        val todayBar = composeRule.onNodeWithContentDescription("Wed, Dec 30: 60 of 50 XP, goal met")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue("Expected bar inside card bounds ($todayBar vs $cardBounds)", todayBar.right <= cardBounds.right)
        composeRule.onNodeWithContentDescription("Tue, Dec 29: 0 of 50 XP, streak freeze").assertIsDisplayed()
    }

    @Test
    fun `profile screen daily offline reminder toggle and preset hour chips invoke callbacks at 1_3x dark mode`() {
        var toggledTo: Boolean? = null
        var selectedHour: Int? = null
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 1.3f)) {
                DeutschPathTheme(themeMode = ThemeMode.DARK) {
                    ProfileScreen(
                        state = ProfileUiState(
                            preferences = UserPreferences(dailyReminderEnabled = true, dailyReminderHour = 19),
                        ),
                        onClearMemoryFacts = {},
                        onDeleteMemoryFact = {},
                        onInstallPack = {},
                        onRemovePack = {},
                        onUnloadModel = {},
                        onLaunchModelImport = { _, _ -> },
                        onVerifyModel = {},
                        onRemoveModel = {},
                        onUpdatePreferences = {},
                        onToggleDailyReminder = { toggledTo = it },
                        onSelectReminderHour = { selectedHour = it },
                        onRefillHearts = {},
                        onExportBackup = {},
                        onImportBackup = {},
                        onResetAllProgress = {},
                    )
                }
            }
        }

        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Daily Offline Reminder"))
        composeRule.onNodeWithText("Daily Offline Reminder").performClick()
        assertEquals(false, toggledTo)

        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("21:00"))
        composeRule.onNodeWithText("08:00").performClick()
        assertEquals(8, selectedHour)
    }

    @Test
    fun `profile screen renders TinyASR STT chip and active engine subtitle at 1_3x dark mode`() {
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 1.3f)) {
                DeutschPathTheme(themeMode = ThemeMode.DARK) {
                    ProfileScreen(
                        state = ProfileUiState(activeSttEngine = "TinyASR Local (de-DE)"),
                        onClearMemoryFacts = {},
                        onDeleteMemoryFact = {},
                        onInstallPack = {},
                        onRemovePack = {},
                        onUnloadModel = {},
                        onLaunchModelImport = { _, _ -> },
                        onVerifyModel = {},
                        onRemoveModel = {},
                        onUpdatePreferences = {},
                        onRefillHearts = {},
                        onExportBackup = {},
                        onImportBackup = {},
                        onResetAllProgress = {},
                    )
                }
            }
        }

        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("TinyASR Local (Offline)"))
        composeRule.onNodeWithText("TinyASR Local (Offline)").assertIsDisplayed()
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Active STT: TinyASR Local (de-DE)"))
        composeRule.onNodeWithText("Active STT: TinyASR Local (de-DE)").assertIsDisplayed()
    }

    @Test
    fun `pronunciation feedback card renders word timing pills at 1_3x dark mode`() {
        val result = PronunciationResult(
            targetText = "Guten Tag",
            transcript = "Guten Tag",
            score = 100,
            wordFeedback = listOf(
                WordPronunciationFeedback("Guten", "guten", WordMatchStatus.MATCH, 1f),
                WordPronunciationFeedback("Tag", "tag", WordMatchStatus.MATCH, 1f),
            ),
            tips = listOf("Ausgezeichnet!"),
            wordTimestamps = listOf(
                SpokenWordTimestamp("Guten", 0.10, 0.45),
                SpokenWordTimestamp("Tag", 0.50, 0.90),
            ),
        )
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 1.3f)) {
                DeutschPathTheme(themeMode = ThemeMode.DARK) {
                    PronunciationFeedbackCard(result = result)
                }
            }
        }

        composeRule.onNodeWithText("2 timed words · 0.8s").assertIsDisplayed()
        composeRule.onNodeWithText("Guten 0.35s").assertIsDisplayed()
        composeRule.onNodeWithText("Tag 0.40s").assertIsDisplayed()
    }
}
