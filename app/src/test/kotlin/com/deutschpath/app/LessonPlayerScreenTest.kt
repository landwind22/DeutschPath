package com.deutschpath.app

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.WindowInsets
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import com.deutschpath.app.ui.lesson.LessonAnswer
import com.deutschpath.app.ui.lesson.LessonFeedback
import com.deutschpath.app.ui.lesson.LessonPlayerScreen
import com.deutschpath.app.ui.lesson.LessonPlayerUiState
import com.deutschpath.app.ui.lesson.LessonSummary
import com.deutschpath.core.domain.call.ExplainMyAnswerUseCase
import com.deutschpath.core.domain.lesson.LessonSession
import com.deutschpath.core.domain.lesson.StepOutcome
import com.deutschpath.core.model.AnswerExplanation
import com.deutschpath.core.model.CefrEstimate
import com.deutschpath.core.model.Exercise
import com.deutschpath.core.model.Lesson
import com.deutschpath.core.model.LessonType
import com.deutschpath.core.model.PronunciationResult
import com.deutschpath.core.model.SpokenWordTimestamp
import com.deutschpath.core.model.SttState
import com.deutschpath.core.model.WordPair
import com.deutschpath.core.ui.components.CefrReadinessCard
import com.deutschpath.core.ui.components.PronunciationFeedbackCard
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
    private var fontScale by mutableStateOf(1f)
    private val submitted = mutableListOf<LessonAnswer>()
    private val events = mutableListOf<String>()
    private val felt = mutableListOf<HapticFeedbackType>()
    private val haptics = object : HapticFeedback {
        override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
            felt += hapticFeedbackType
        }
    }

    private val coffee = Exercise.MultipleChoice("e1", "l1", "Choose coffee", "Use einen", options = listOf("einen Kaffee", "ein Kaffee"), correctIndex = 0)
    private val missed = LessonFeedback(
        outcome = StepOutcome.INCORRECT,
        title = "Not quite",
        solutionLabel = "Correct answer:",
        solution = "einen Kaffee",
        note = "Kaffee is masculine, so ein becomes einen in the accusative.",
    )

    private val onSheet = hasAnyAncestor(SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle))
    private val isChoice = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)

    private fun lessonOf(vararg exercises: Exercise) =
        Lesson("l1", "unit_1", "Greetings", LessonType.VOCABULARY, 1, exercises = exercises.toList())

    private fun show(initial: LessonPlayerUiState, fontScale: Float = 1f) {
        state = initial
        this.fontScale = fontScale
        composeRule.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(LocalDensity.current.density, this.fontScale),
                LocalHapticFeedback provides haptics,
            ) {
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
                        onPairChecked = { events += if (it) "pair" else "mixUp" },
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
    @Config(qualifiers = "w800dp-h360dp-land")
    fun `a phone on its side can still read the whole verdict`() {
        show(playing(coffee, missed))
        for (scale in listOf(1f, 2f)) {
            fontScale = scale
            listOf(missed.title, missed.solutionLabel, missed.solution!!, missed.note, "Explain My Answer", "Continue").forEach { words ->
                val node = composeRule.onNode(hasText(words) and onSheet, useUnmergedTree = true)
                    .performScrollTo().assertIsDisplayed().fetchSemanticsNode()
                assertEquals("\"$words\" at text size $scale is cut off", node.size.height.toFloat(), node.boundsInRoot.height, 1f)
            }
        }
    }

    @Test
    fun `after the check the learner's own pick is the selected one, right or wrong`() {
        show(playing(coffee))
        mapOf("einen Kaffee" to StepOutcome.CORRECT, "ein Kaffee" to StepOutcome.INCORRECT).forEach { (pick, outcome) ->
            state = playing(coffee)
            composeRule.onNodeWithText(pick).performClick()
            state = playing(coffee, LessonFeedback(outcome, "Verdict"))
            composeRule.onAllNodes(isChoice and isSelected()).assertCountEquals(1)
            composeRule.onNode(isChoice and hasText(pick)).assertIsSelected()
            val spoken = composeRule.onNode(isChoice and hasText(pick)).fetchSemanticsNode().config[SemanticsProperties.StateDescription]
            assertTrue(spoken, spoken.startsWith("Your answer"))
        }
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
    fun `matching has no Check button and answers every pair, and the verdict answers the last one`() {
        val match = Exercise.WordMatch("wm", "l1", "Match pairs", "", pairs = listOf(WordPair("Hallo", "Hello"), WordPair("Danke", "Thank you")))
        show(playing(match))
        composeRule.onNodeWithText("Check").assertDoesNotExist()
        listOf("Hallo", "Thank you", "Hallo", "Hello").forEach { composeRule.onNodeWithText(it).performClick() }
        assertEquals(listOf("mixUp", "pair"), events)
        assertEquals(listOf(HapticFeedbackType.Reject, HapticFeedbackType.Confirm), felt)

        listOf("Danke", "Thank you").forEach { composeRule.onNodeWithText(it).performClick() }
        assertEquals(1, submitted.size)
        assertEquals("the last pair is left to the verdict", 2, events.size)
        assertEquals(2, felt.size)
    }

    @Test
    fun `pairs are not felt when the learner turned haptics off`() {
        val match = Exercise.WordMatch("wm", "l1", "Match pairs", "", pairs = listOf(WordPair("Hallo", "Hello"), WordPair("Danke", "Thank you")))
        show(playing(match).copy(hapticsEnabled = false))
        listOf("Hallo", "Thank you", "Hallo", "Hello").forEach { composeRule.onNodeWithText(it).performClick() }
        assertEquals(listOf("mixUp", "pair"), events)
        assertTrue(felt.isEmpty())
    }

    @Test
    fun `the options of a question are one group of choices`() {
        val blank = Exercise.FillInTheBlank(
            "f", "l1", "Complete", "", sentenceTemplate = "Ich ___ Tee.", blankAnswer = "möchte",
            wordHints = listOf("möchte", "möchten"), translation = "I would like tea.",
        )
        val listening = Exercise.ListeningComprehension("h", "l1", "Listen", "", audioGerman = "Hallo", englishQuestion = "What?", options = listOf("Hello", "Bye"), correctIndex = 0)
        val group = SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup)
        show(playing(coffee))
        listOf(coffee, listening, blank).forEach {
            state = playing(it)
            composeRule.onAllNodes(isChoice and hasAnyAncestor(group)).assertCountEquals(2)
        }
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

    /** The mark for right or wrong stands beside the text, so an option that nearly fills its line shows whether it takes room. */
    @Test
    fun `an option that fills its line stays where it is when the verdict shows`() {
        val text = "Ich möchte heute gern einen großen Kaffee mit etwas Milch, bitte."
        show(playing(coffee))
        fun options() = composeRule.onAllNodes(isChoice).fetchSemanticsNodes().map { it.positionInRoot to it.size }
        for (scale in listOf(1f, 2f)) {
            fontScale = scale
            for (length in 12..text.length step 2) {
                val long = coffee.copy(options = listOf(text.take(length), "ein Kaffee"))
                state = playing(long)
                val before = options()
                state = playing(long, LessonFeedback(StepOutcome.INCORRECT, "Not quite"))
                assertEquals("text size $scale, \"${text.take(length)}\"", before, options())
            }
        }
    }

    @Test
    fun `the progress bar rests while nothing changes and glides to a new value`() {
        val lesson = lessonOf(coffee, coffee.copy(id = "e2"), coffee.copy(id = "e3"))
        val halfway = LessonSession(3).record(StepOutcome.CORRECT).advance()
        composeRule.mainClock.autoAdvance = false
        show(LessonPlayerUiState(isLoading = false, lesson = lesson, session = halfway))
        composeRule.mainClock.advanceTimeBy(5_000)
        val atRest = screenshot()
        composeRule.mainClock.advanceTimeBy(370)
        assertTrue("nothing changed, so nothing moves", atRest.sameAs(screenshot()))

        fun shown() = composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
            .fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
        assertEquals(1 / 3f, shown(), 0.01f)
        state = state.copy(session = halfway.record(StepOutcome.CORRECT))
        val glide = List(60) {
            composeRule.mainClock.advanceTimeByFrame()
            shown()
        }
        assertTrue("it does not jump: $glide", glide.count { it > 0.35f && it < 0.65f } > 2)
        composeRule.mainClock.advanceTimeBy(5_000)
        assertEquals(2 / 3f, shown(), 0.01f)
    }

    private fun screenshot(): Bitmap {
        composeRule.waitForIdle()
        return composeRule.runOnUiThread {
            val view = composeRule.activity.window.decorView
            Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
        }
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
        composeRule.onNodeWithText("Stop & score").performClick()
        assertEquals(listOf("finish"), events)

        state = playing(Exercise.ListeningComprehension("h", "l1", "Listen", "", audioGerman = "Hallo", englishQuestion = "What?", options = listOf("Hello", "Bye"), correctIndex = 0))
        composeRule.onNodeWithText("Can't listen now — skip").performClick()
        assertEquals("skip", events.last())
    }

    @Test
    fun `a stopped take shows that it is being scored and can still be skipped`() {
        val drill = Exercise.SpeakingDrill("s", "l1", "Say it", "", targetGerman = "Hallo", englishMeaning = "Hello", ipaHint = "", phoneticFocus = "")
        show(playing(drill).copy(sttState = SttState.Listening(), isScoring = true))
        composeRule.onNodeWithText("Scoring…").assertIsDisplayed().assertIsNotEnabled()
        composeRule.onNodeWithText("Listening", substring = true).assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Recording audio level meter active").assertDoesNotExist()
        composeRule.onNodeWithText("Can't speak now — skip").performClick()
        assertEquals(listOf("skip"), events)
    }

    @Test
    fun `voice control finds the speaking button by the words on it`() {
        val drill = Exercise.SpeakingDrill("s", "l1", "Say it", "", targetGerman = "Hallo", englishMeaning = "Hello", ipaHint = "", phoneticFocus = "")
        val tried = PronunciationResult("Hallo", "Ha", 20, emptyList(), emptyList())
        val ready = playing(drill)
        show(ready)
        mapOf(
            "Tap mic to speak" to ready,
            "Stop & score" to ready.copy(sttState = SttState.Listening()),
            "Scoring…" to ready.copy(sttState = SttState.Listening(), isScoring = true),
            "Try again" to ready.copy(lastPronunciation = tried),
        ).forEach { (words, shown) ->
            state = shown
            val button = composeRule.onNode(hasText(words) and hasClickAction()).fetchSemanticsNode()
            val spoken = button.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString() ?: words
            assertTrue("\"$words\" is spoken as \"$spoken\"", spoken.startsWith(words))
        }
    }

    /** What the sheet shows for a wrong answer after a tap on Explain My Answer. */
    private fun explained(exercise: Exercise, pick: String, solution: String?, note: String = exercise.grammarHint) = playing(
        exercise,
        LessonFeedback(StepOutcome.INCORRECT, "Not quite", "Correct answer:", solution, note, pick),
    ).copy(answerExplanation = ExplainMyAnswerUseCase()(exercise, pick, isCorrect = false))

    private fun timesOnSheet(text: String) = composeRule
        .onAllNodes(hasText(text, substring = true) and onSheet)
        .fetchSemanticsNodes().size

    @Test
    fun `an open explanation says each thing once`() {
        val choice = coffee.copy(grammarHint = "It is masculine.", germanAudioText = "einen Kaffee")
        val clip = Exercise.ListeningComprehension("h", "l1", "Listen", "Catch the greeting.", audioGerman = "Guten Tag!", englishQuestion = "What?", options = listOf("Good day", "Bye"), correctIndex = 0)
        val blank = Exercise.FillInTheBlank("f", "l1", "Complete", "Plural verb.", sentenceTemplate = "Wir ___ heute arbeiten.", blankAnswer = "müssen", translation = "We must work today.")
        val build = Exercise.SentenceBuild("b", "l1", "Build", "The verb is second.", englishPrompt = "I drink tea.", targetGermanTokens = listOf("Ich", "trinke", "Tee."), distractorTokens = emptyList())
        val match = Exercise.WordMatch("wm", "l1", "Match pairs", "Greetings.", pairs = listOf(WordPair("Hallo", "Hello"), WordPair("Danke", "Thank you")))
        val drill = Exercise.SpeakingDrill("s", "l1", "Say it", "Soft ch.", targetGerman = "Ich bin hier.", englishMeaning = "I am here.", ipaHint = "[ɪç]", phoneticFocus = "Ich-Laut")

        show(explained(choice, "ein Kaffee", "einen Kaffee"))
        listOf("It is masculine.", "einen Kaffee").forEach { assertEquals(it, 1, timesOnSheet(it)) }
        state = explained(clip, "Bye", "Good day")
        listOf("Catch the greeting.", "Guten Tag!", "Good day").forEach { assertEquals(it, 1, timesOnSheet(it)) }
        state = explained(blank, "muss", "müssen")
        listOf("Plural verb.", "Wir müssen heute arbeiten.").forEach { assertEquals(it, 1, timesOnSheet(it)) }
        assertEquals("the answer, and the sentence around it", 2, timesOnSheet("müssen"))
        state = explained(build, "Ich Tee trinke.", "Ich trinke Tee.")
        listOf("The verb is second.", "Ich trinke Tee.").forEach { assertEquals(it, 1, timesOnSheet(it)) }
        state = explained(match, "", null, note = "These pairs come back once more at the end. Greetings.")
        listOf("Greetings.", "These pairs come back once more at the end.").forEach { assertEquals(it, 1, timesOnSheet(it)) }
        state = explained(drill, "Zeitung", "Ich bin hier.", note = "Open your mouth for 'i'.")
        listOf("Soft ch.", "Ich bin hier.", "Open your mouth for 'i'.").forEach { assertEquals(it, 1, timesOnSheet(it)) }
    }

    @Test
    fun `a reason that the explanation leaves out stays on the sheet`() {
        show(explained(coffee, "ein Kaffee", "einen Kaffee").let { it.copy(answerExplanation = it.answerExplanation!!.copy(whyRuleApplies = "Written by the model.")) })
        assertEquals(1, timesOnSheet("Use einen"))
        assertEquals(1, timesOnSheet("Written by the model."))
    }

    @Test
    fun `one timed word and one mastered word are not plural`() {
        composeRule.setContent {
            DeutschPathTheme {
                Column {
                    PronunciationFeedbackCard(PronunciationResult("Hallo", "Hallo", 90, emptyList(), emptyList(), listOf(SpokenWordTimestamp("Hallo", 0.0, 0.5))))
                    CefrReadinessCard(CefrEstimate("Beginner", "A1.1", 0.1f, completedUnits = 1, totalUnits = 24, masteredWords = 1, nextMilestone = "A1.2"))
                }
            }
        }
        composeRule.onNodeWithText("1 timed word · 0.5s").assertExists()
        composeRule.onNodeWithText("1/24 units · 1 mastered word").assertExists()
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
