package com.deutschpath.app

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.WindowInsets
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import com.deutschpath.app.ui.lesson.LessonAnswer
import com.deutschpath.app.ui.lesson.LessonFeedback
import com.deutschpath.app.ui.lesson.LessonPlayerScreen
import com.deutschpath.app.ui.lesson.LessonPlayerUiState
import com.deutschpath.app.ui.lesson.LessonSummary
import com.deutschpath.core.domain.lesson.LessonSession
import com.deutschpath.core.domain.lesson.StepOutcome
import com.deutschpath.core.model.AnswerExplanation
import com.deutschpath.core.model.Exercise
import com.deutschpath.core.model.Lesson
import com.deutschpath.core.model.LessonType
import com.deutschpath.core.model.SttState
import com.deutschpath.core.model.WordPair
import com.deutschpath.core.ui.theme.DeutschPathTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w411dp-h891dp")
class LessonPlayerScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var state by mutableStateOf(LessonPlayerUiState())
    private val submitted = mutableListOf<LessonAnswer>()
    private val events = mutableListOf<String>()

    private val coffee = Exercise.MultipleChoice("e1", "l1", "Choose coffee", "Use einen", options = listOf("einen Kaffee", "ein Kaffee"), correctIndex = 0)
    private val missed = LessonFeedback(
        outcome = StepOutcome.INCORRECT,
        title = "Not quite",
        solutionLabel = "Correct answer:",
        solution = "einen Kaffee",
        note = "Kaffee is masculine, so ein becomes einen in the accusative.",
    )

    private fun lessonOf(vararg exercises: Exercise) =
        Lesson("l1", "unit_1", "Greetings", LessonType.VOCABULARY, 1, exercises = exercises.toList())

    private fun show(initial: LessonPlayerUiState, fontScale: Float = 1f) {
        state = initial
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                DeutschPathTheme {
                    LessonPlayerScreen(
                        state = state,
                        onSpeak = { text, _ -> events += "speak:$text" },
                        onStartListening = { events += "listen" },
                        onFinishListening = { events += "finish" },
                        onSubmit = { submitted += it },
                        onSkip = { events += "skip" },
                        onContinue = { events += "continue" },
                        onExit = { events += "exit" },
                        onRefillHearts = { events += "refill" },
                        onDisableHearts = { events += "noHearts" },
                        onExplainAnswer = { events += "explain" },
                    )
                }
            }
        }
    }

    private fun playing(exercise: Exercise, feedback: LessonFeedback? = null) = LessonPlayerUiState(
        isLoading = false,
        lesson = lessonOf(exercise),
        session = LessonSession(1).let { if (feedback != null) it.record(feedback.outcome) else it },
        feedback = feedback,
    )

    @Test
    fun `an option can be changed until Check is pressed`() {
        show(playing(coffee))
        composeRule.onNodeWithText("Check").assertIsNotEnabled()
        composeRule.onNodeWithText("ein Kaffee").performClick()
        composeRule.onNodeWithText("einen Kaffee").performClick()
        assertTrue("choosing must not submit", submitted.isEmpty())
        composeRule.onNodeWithText("Check").assertIsEnabled().performClick()
        assertEquals(listOf<LessonAnswer>(LessonAnswer.Option(0)), submitted)
    }

    @Test
    fun `the verdict shows the answer, the reason and one way forward`() {
        show(playing(coffee, missed))
        composeRule.onNodeWithText("Not quite", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText(missed.note).assertIsDisplayed()
        composeRule.onNodeWithText("Explain My Answer").performClick()
        composeRule.onNodeWithText("Continue").performClick()
        assertEquals(listOf("explain", "continue"), events)
    }

    @Test
    fun `the explanation card replaces the explain button`() {
        show(
            playing(coffee, missed).copy(
                answerExplanation = AnswerExplanation("h", "Accusative masculine", "Because.", "Ich möchte einen Kaffee.", "Say it aloud."),
            ),
        )
        composeRule.onNodeWithText("Accusative masculine").assertExists()
        composeRule.onNodeWithText("Example: Ich möchte einen Kaffee.").assertExists()
        composeRule.onNodeWithText("Explain My Answer").assertDoesNotExist()
    }

    @Test
    fun `Continue stays on screen with doubled text and a long explanation`() {
        show(
            playing(coffee, missed).copy(
                answerExplanation = AnswerExplanation("h", "Accusative masculine", "Because. ".repeat(60), "Ich möchte einen Kaffee.", "Say it aloud."),
            ),
            fontScale = 2f,
        )
        composeRule.onNodeWithText("Continue").assertIsDisplayed().performClick()
        assertEquals(listOf("continue"), events)
    }

    @Test
    @Config(qualifiers = "w740dp-h340dp-land")
    fun `a phone on its side can still reach Continue`() {
        show(playing(coffee, missed))
        composeRule.onNodeWithText("Continue").assertIsDisplayed().performClick()
        assertEquals(listOf("continue"), events)
    }

    @Test
    fun `leaving asks first once there is progress to lose`() {
        show(playing(coffee, missed))
        composeRule.onNodeWithContentDescription("Exit lesson").performClick()
        composeRule.onNodeWithText("Leave this lesson?").assertIsDisplayed()
        composeRule.onNodeWithText("Keep learning").performClick()
        assertFalse("exit" in events)

        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.onNodeWithText("Leave lesson").performClick()
        assertTrue("exit" in events)
    }

    @Test
    fun `leaving an untouched lesson does not ask`() {
        show(playing(coffee))
        composeRule.onNodeWithContentDescription("Exit lesson").performClick()
        assertEquals(listOf("exit"), events)
    }

    @Test
    fun `a wrong pair says so and matching everything submits the number of mistakes`() {
        val match = Exercise.WordMatch("wm", "l1", "Match pairs", "", pairs = listOf(WordPair("Hallo", "Hello"), WordPair("Danke", "Thank you")))
        show(playing(match))
        composeRule.onNodeWithText("Hallo").performClick()
        composeRule.onNodeWithText("Thank you").performClick()
        composeRule.onNodeWithText("Not a match — try another pair.").assertIsDisplayed()
        composeRule.onNodeWithText("Hallo").performClick()
        composeRule.onNodeWithText("Hello").performClick()
        composeRule.onNodeWithText("Thank you").performClick()
        composeRule.onNodeWithText("Danke").performClick()
        assertEquals(listOf<LessonAnswer>(LessonAnswer.Pairs(mistakes = 1)), submitted)
    }

    @Test
    fun `umlaut keys type at the cursor and the hint is not offered as an answer`() {
        val blank = Exercise.FillInTheBlank(
            "f", "l1", "Complete", "", sentenceTemplate = "Ich ___ Tee.", blankAnswer = "möchte",
            wordHints = listOf("polite wish"), translation = "I would like tea.",
        )
        show(playing(blank))
        composeRule.onNodeWithText("Hint: polite wish").assertIsDisplayed()
        composeRule.onNodeWithText("German word").performTextInput("m")
        composeRule.onNodeWithContentDescription("Insert German character ö").performClick()
        composeRule.onNodeWithText("Check").performClick()
        assertEquals(listOf<LessonAnswer>(LessonAnswer.Text("mö")), submitted)
    }

    @Test
    fun `the verdict fills the screen down to the edge and keeps its button above the gesture area`() {
        val gestureArea = 63
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, gestureArea))
            .build()
        composeRule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.WindowInsets(insets)) {
                DeutschPathTheme {
                    LessonPlayerScreen(playing(coffee, missed), { _, _ -> }, {}, {}, {}, {}, {}, {})
                }
            }
        }
        val screenBottom = composeRule.onAllNodes(isRoot()).onFirst().fetchSemanticsNode().boundsInRoot.bottom
        val sheet = composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle)).fetchSemanticsNode().boundsInRoot
        val button = composeRule.onNodeWithText("Continue").fetchSemanticsNode().boundsInRoot
        assertEquals(screenBottom, sheet.bottom, 1f)
        assertTrue(button.bottom <= screenBottom - gestureArea)
    }

    @Test
    fun `the answers stay where they are when the verdict shows`() {
        val spoiler = coffee.copy(germanAudioText = "einen Kaffee")
        show(playing(spoiler))
        val before = composeRule.onNodeWithText("ein Kaffee").fetchSemanticsNode().boundsInRoot
        state = playing(spoiler, missed)
        composeRule.waitForIdle()
        assertEquals(before, composeRule.onNodeWithText("ein Kaffee").fetchSemanticsNode().boundsInRoot)
    }

    @Test
    @Config(qualifiers = "w914dp-h380dp-land")
    fun `Check stays on the screen of a phone held sideways`() {
        val build = Exercise.SentenceBuild(
            "b", "l1", "Build: 'Excuse me, thank you very much!'", "", englishPrompt = "Excuse me, thank you very much!",
            targetGermanTokens = listOf("Entschuldigung,", "vielen", "Dank!"), distractorTokens = listOf("Hallo", "Morgen"),
        )
        show(playing(build))
        val screenBottom = composeRule.onRoot().fetchSemanticsNode().boundsInRoot.bottom
        assertTrue(composeRule.onNodeWithText("Check").fetchSemanticsNode().let { it.positionInRoot.y + it.size.height } <= screenBottom)
    }

    @Test
    fun `the listen button does not give the answer away before it is checked`() {
        val spoiler = coffee.copy(germanAudioText = "einen Kaffee")
        show(playing(spoiler))
        composeRule.onNodeWithText("Listen").assertDoesNotExist()
        state = playing(spoiler, missed)
        composeRule.onNodeWithContentDescription("Listen to answer").assertHasClickAction()
    }

    @Test
    fun `the microphone button scores while listening and a listening task can be skipped`() {
        val drill = Exercise.SpeakingDrill("s", "l1", "Say it", "", targetGerman = "Hallo", englishMeaning = "Hello", ipaHint = "", phoneticFocus = "")
        show(playing(drill).copy(sttState = SttState.Listening()))
        composeRule.onNodeWithContentDescription("Stop recording").performClick()
        assertEquals(listOf("finish"), events)

        state = playing(Exercise.ListeningComprehension("h", "l1", "Listen", "", audioGerman = "Hallo", englishQuestion = "What?", options = listOf("Hello", "Bye"), correctIndex = 0))
        composeRule.onNodeWithText("Can't listen now — skip").performClick()
        assertEquals("skip", events.last())
    }

    @Test
    fun `out of hearts waits until the correct answer has been read`() {
        val noHearts = playing(coffee, missed).copy(heartsEnabled = true, heartsRemaining = 0)
        show(noHearts)
        composeRule.onNodeWithText("Out of Hearts").assertDoesNotExist()
        state = playing(coffee).copy(heartsEnabled = true, heartsRemaining = 0)
        composeRule.onNodeWithText("Out of Hearts").assertIsDisplayed()
        composeRule.onNodeWithText("Refill Hearts (5)").performClick()
        composeRule.onNodeWithText("Continue without Hearts").performClick()
        assertEquals(listOf("refill", "noHearts"), events)
    }

    @Test
    fun `the celebration shows the result and always offers the way back`() {
        val summary = LessonSummary(
            xpEarned = 30, accuracyPercent = 100, activeSeconds = 95, bestCombo = 5, streakDays = 4,
            streakExtended = true, wordsToReview = 0, newlyUnlocked = emptyList(),
        )
        show(playing(coffee).copy(summary = summary), fontScale = 2f)
        composeRule.onNodeWithText("4-day streak!").assertExists()
        composeRule.onNodeWithContentDescription("XP earned: +30").assertExists()
        composeRule.onNodeWithContentDescription("Time: 1:35").assertExists()
        composeRule.onNodeWithText("Back to path").assertIsDisplayed().performClick()
        assertEquals(listOf("exit"), events)
    }
}
