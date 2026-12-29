package com.deutschpath.core.domain.usecase

import com.deutschpath.core.model.AchievementId
import com.deutschpath.core.model.Exercise
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UseCasesTest {
    @Test
    fun `evaluate achievements unlocks expected milestones without duplicates`() {
        val uc = EvaluateAchievementsUseCase()
        val unlocked = uc.findNewlyUnlocked(
            alreadyUnlocked = setOf(AchievementId.FIRST_LESSON),
            lessonsCompleted = 3,
            currentStreakDays = 3,
            srsCardsCount = 26,
            bestSpeakingScore = 92,
            storiesCompleted = 1,
            completedUnitIds = setOf("unit_1", "unit_2", "unit_3"),
            installedOptionalPacks = 1,
        )
        assertFalse(AchievementId.FIRST_LESSON in unlocked)
        assertTrue(AchievementId.STREAK_3 in unlocked)
        assertTrue(AchievementId.VOCAB_25 in unlocked)
        assertTrue(AchievementId.FIRST_SPEAKING_90 in unlocked)
        assertTrue(AchievementId.FIRST_STORY in unlocked)
        assertTrue(AchievementId.UNIT_MASTER in unlocked)
        assertTrue(AchievementId.SECTION_1_COMPLETE in unlocked)
        assertTrue(AchievementId.PACK_EXPLORER in unlocked)
    }

    @Test
    fun `fill in blank accepts umlaut and ignores punctuation`() {
        val uc = EvaluateExerciseAnswerUseCase()
        val ex = Exercise.FillInTheBlank(
            id = "e1",
            lessonId = "l1",
            prompt = "Complete",
            grammarHint = "",
            sentenceTemplate = "Ich ___ einen Kaffee.",
            blankAnswer = "möchte",
            acceptedAnswers = listOf("moechte"),
            translation = "I would like a coffee.",
        )
        assertTrue(uc.evaluateText(ex, "Möchte!"))
        assertTrue(uc.evaluateText(ex, "moechte"))
        assertFalse(uc.evaluateText(ex, "mache"))
    }

    @Test
    fun `sentence build checks normalized token order`() {
        val uc = EvaluateExerciseAnswerUseCase()
        val ex = Exercise.SentenceBuild(
            id = "e2",
            lessonId = "l1",
            prompt = "Build",
            grammarHint = "",
            englishPrompt = "I come from Germany.",
            targetGermanTokens = listOf("Ich", "komme", "aus", "Deutschland."),
            distractorTokens = listOf("bin", "in"),
        )
        assertTrue(uc.evaluateSentenceBuild(ex, listOf("Ich", "komme", "aus", "Deutschland.")))
        assertFalse(uc.evaluateSentenceBuild(ex, listOf("Ich", "aus", "komme", "Deutschland.")))
        assertEquals(false, uc.evaluateSentenceBuild(ex, emptyList()))
    }
}
