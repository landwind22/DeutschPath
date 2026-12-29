package com.deutschpath.core.domain.usecase

import com.deutschpath.core.model.AchievementId
import com.deutschpath.core.model.DailyActivity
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
            completedUnitIds = setOf("unit_1", "unit_2", "unit_3", "unit_4_home"),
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
    fun `evaluate achievements unlocks media, blitz, sections and polyglot packs`() {
        val uc = EvaluateAchievementsUseCase()
        val unlocked = uc.findNewlyUnlocked(
            alreadyUnlocked = emptySet(),
            lessonsCompleted = 10,
            currentStreakDays = 7,
            srsCardsCount = 60,
            bestSpeakingScore = 95,
            storiesCompleted = 4,
            completedUnitIds = setOf("unit_1", "unit_2", "unit_3", "unit_4_home"),
            installedOptionalPacks = 3,
            radioCompletedCount = 2,
            videoCompletedCount = 1,
            matchBlitzBestScore = 12,
            completedSectionIds = setOf("sec_1", "sec_2", "sec_3", "sec_4", "sec_5", "sec_6", "sec_7"),
        )
        assertTrue(AchievementId.FIRST_RADIO in unlocked)
        assertTrue(AchievementId.FIRST_VIDEO in unlocked)
        assertTrue(AchievementId.MATCH_BLITZ_ACE in unlocked)
        assertTrue(AchievementId.SECTION_2_COMPLETE in unlocked)
        assertTrue(AchievementId.SECTION_3_COMPLETE in unlocked)
        assertTrue(AchievementId.A2_NAVIGATOR in unlocked)
        assertTrue(AchievementId.B1_CHAMPION in unlocked)
        assertTrue(AchievementId.B2_VANGUARD in unlocked)
        assertTrue(AchievementId.C1_MASTER in unlocked)
        assertTrue(AchievementId.POLYGLOT_PACKS in unlocked)
    }

    @Test
    fun `compute daily quests reflects activity progress and claimed state`() {
        val uc = ComputeDailyQuestsUseCase()
        val quests = uc(
            epochDay = 20_000L,
            dailyActivity = DailyActivity(
                epochDay = 20_000L,
                xpEarned = 50,
                lessonsCompleted = 1,
                reviewsCompleted = 2,
                speakingAttempts = 1,
            ),
            dailyXpGoal = 50,
            claimedQuestIds = setOf("quest_20000_xp"),
        )
        assertEquals(3, quests.size)
        val xpQuest = quests.first { it.id == "quest_20000_xp" }
        assertTrue(xpQuest.isCompleted)
        assertTrue(xpQuest.isClaimed)
        val lessonQuest = quests.first { it.id == "quest_20000_lessons" }
        assertFalse(lessonQuest.isCompleted)
        val practiceQuest = quests.first { it.id == "quest_20000_practice" }
        assertTrue(practiceQuest.isCompleted)
        assertFalse(practiceQuest.isClaimed)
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
