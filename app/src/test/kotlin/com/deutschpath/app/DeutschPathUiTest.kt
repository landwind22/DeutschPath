package com.deutschpath.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import com.deutschpath.app.ui.lesson.LessonPlayerScreen
import com.deutschpath.app.ui.lesson.LessonPlayerUiState
import com.deutschpath.app.ui.path.PathScreen
import com.deutschpath.app.ui.path.PathUiState
import com.deutschpath.core.model.CefrEstimate
import com.deutschpath.core.model.CefrLevel
import com.deutschpath.core.model.Exercise
import com.deutschpath.core.model.LearningUnit
import com.deutschpath.core.model.Lesson
import com.deutschpath.core.model.LessonType
import com.deutschpath.core.model.Section
import com.deutschpath.core.model.ThemeMode
import com.deutschpath.core.model.UserProgress
import com.deutschpath.core.model.WordPair
import com.deutschpath.core.ui.components.GermanUmlautToolbar
import com.deutschpath.core.ui.theme.DeutschPathTheme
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
}
