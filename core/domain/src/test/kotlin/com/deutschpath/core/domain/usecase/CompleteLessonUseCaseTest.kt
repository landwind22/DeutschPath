package com.deutschpath.core.domain.usecase

import com.deutschpath.core.domain.repository.CurriculumRepository
import com.deutschpath.core.domain.repository.ProgressRepository
import com.deutschpath.core.domain.repository.RoadmapData
import com.deutschpath.core.domain.repository.SrsRepository
import com.deutschpath.core.model.Achievement
import com.deutschpath.core.model.AchievementId
import com.deutschpath.core.model.DailyActivity
import com.deutschpath.core.model.Exercise
import com.deutschpath.core.model.GrammarGuide
import com.deutschpath.core.model.GrammaticalGender
import com.deutschpath.core.model.LearningUnit
import com.deutschpath.core.model.Lesson
import com.deutschpath.core.model.LessonType
import com.deutschpath.core.model.RadioEpisode
import com.deutschpath.core.model.ReviewRating
import com.deutschpath.core.model.SrsCard
import com.deutschpath.core.model.StoryDialogue
import com.deutschpath.core.model.UserProgress
import com.deutschpath.core.model.VideoLesson
import com.deutschpath.core.model.VocabEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompleteLessonUseCaseTest {
    private val tea = vocab("v_tee")
    private val milk = vocab("v_milch")
    private val be = vocab("v_sein", unitId = "unit_1")
    private val water = vocab("v_wasser")

    private val progress = FakeProgress()
    private val srs = FakeSrs()

    @Test
    fun `only the words of the lesson become cards, due tomorrow, and missed ones are due today`() = runTest {
        complete(lesson("v_tee", "v_milch", "v_sein"), missed = setOf("v_milch"))

        assertEquals(mapOf("v_tee" to TODAY + 1, "v_sein" to TODAY + 1), srs.added)
        assertEquals(mapOf("v_milch" to TODAY), srs.missed)
    }

    @Test
    fun `a lesson without linked words falls back to the vocabulary of its unit`() = runTest {
        complete(lesson())

        assertEquals(setOf("v_tee", "v_milch", "v_wasser"), srs.added.keys)
    }

    @Test
    fun `the first completion pays the reward plus ten for ninety percent`() = runTest {
        assertEquals(30, complete(lesson("v_tee"), scorePercent = 90).xpEarned)
        assertEquals(20, complete(lesson("v_tee"), scorePercent = 89).xpEarned)
        assertEquals(listOf(30, 20), progress.recordedXp)
    }

    @Test
    fun `a replay pays the small replay xp and no bonus even for a perfect score`() = runTest {
        val completion = complete(lesson("v_tee").copy(isCompleted = true), scorePercent = 100)

        assertEquals(ProgressRepository.REPLAY_LESSON_XP, completion.xpEarned)
        assertEquals(listOf(ProgressRepository.REPLAY_LESSON_XP), progress.recordedXp)
    }

    @Test
    fun `the reward follows what the lesson was at its start, not a completion that was saved since`() = runTest {
        val savedMeanwhile = lesson("v_tee").copy(isCompleted = true)

        assertEquals(20, complete(savedMeanwhile, completedCountAtStart = 0).xpEarned)
        assertEquals(ProgressRepository.REPLAY_LESSON_XP, complete(savedMeanwhile, completedCountAtStart = 1).xpEarned)
    }

    @Test
    fun `an achievement that recording the lesson already unlocked is still reported as new`() = runTest {
        progress.unlockOnRecord = AchievementId.FIRST_LESSON

        assertTrue(AchievementId.FIRST_LESSON in complete(lesson("v_tee")).newlyUnlocked)
        assertTrue(complete(lesson("v_tee"), unlockedAtStart = setOf(AchievementId.FIRST_LESSON)).newlyUnlocked.isEmpty())
    }

    @Test
    fun `a streak day that a speaking drill in the lesson earned is still celebrated`() = runTest {
        progress.streakDays = 3

        assertTrue(complete(lesson("v_tee"), streakAtStart = 2).streakExtended)
        assertFalse(complete(lesson("v_tee"), streakAtStart = 3).streakExtended)
    }

    @Test
    fun `a saved lesson is not reported as failed when only the awards could not be stored`() = runTest {
        progress.failToUnlock = true

        val completion = complete(lesson("v_tee"))

        assertEquals(listOf(completion.xpEarned), progress.recordedXp)
        assertTrue(completion.newlyUnlocked.isEmpty())
    }

    private suspend fun complete(
        lesson: Lesson,
        scorePercent: Int = 80,
        missed: Set<String> = emptySet(),
        streakAtStart: Int = 0,
        unlockedAtStart: Set<AchievementId> = emptySet(),
        completedCountAtStart: Int? = null,
    ): LessonCompletion = CompleteLessonUseCase(
        FakeCurriculum(lesson, listOf(tea, milk, be, water)),
        progress,
        srs,
        EvaluateAchievementsUseCase(),
    )(
        unitId = "unit_3",
        lessonId = lesson.id,
        scorePercent = scorePercent,
        baseXp = 20,
        missedVocabIds = missed,
        todayEpochDay = TODAY,
        streakAtStart = streakAtStart,
        unlockedAtStart = unlockedAtStart,
        completedCountAtStart = completedCountAtStart,
    )

    private fun lesson(vararg vocabIds: String) = Lesson(
        id = "u3_l1",
        unitId = "unit_3",
        title = "Café",
        type = LessonType.VOCABULARY,
        orderIndex = 1,
        exercises = listOf(
            Exercise.MultipleChoice(
                id = "e1",
                lessonId = "u3_l1",
                prompt = "",
                grammarHint = "",
                relatedVocabIds = vocabIds.toList(),
                options = listOf("a", "b"),
                correctIndex = 0,
            ),
        ),
    )

    private fun vocab(id: String, unitId: String = "unit_3") =
        VocabEntry(id, unitId, id, GrammaticalGender.NONE, null, "", "", "noun", "", "")

    private class FakeCurriculum(private val lesson: Lesson, private val vocab: List<VocabEntry>) : CurriculumRepository {
        override fun observeRoadmap(): Flow<RoadmapData> = flowOf(RoadmapData(emptyList(), emptyList(), emptyList()))
        override fun observeUnit(unitId: String): Flow<LearningUnit?> = flowOf(null)
        override fun observeLesson(lessonId: String): Flow<Lesson?> = flowOf(lesson)
        override fun observeGrammarGuide(unitId: String): Flow<GrammarGuide?> = flowOf(null)
        override fun observeStory(storyId: String): Flow<StoryDialogue?> = flowOf(null)
        override fun observeStories(): Flow<List<StoryDialogue>> = flowOf(emptyList())
        override fun observeRadioEpisodes(): Flow<List<RadioEpisode>> = flowOf(emptyList())
        override fun observeRadioEpisode(episodeId: String): Flow<RadioEpisode?> = flowOf(null)
        override fun observeVideoLessons(): Flow<List<VideoLesson>> = flowOf(emptyList())
        override fun observeVideoLesson(videoId: String): Flow<VideoLesson?> = flowOf(null)
        override fun observeVocabForUnit(unitId: String): Flow<List<VocabEntry>> = flowOf(vocab.filter { it.unitId == unitId })
        override fun observeAllVocab(): Flow<List<VocabEntry>> = flowOf(vocab)
        override suspend fun ensureSeeded() = Unit
    }

    @Test
    fun `a review counts once the card is remembered and not for every repeat`() = runTest {
        val progress = FakeProgress()
        val submit = SubmitSrsReviewUseCase(FakeSrs(), progress)
        val card = SrsCard("srs_v1", "v1", "u1", "der Tee", "tea", "", GrammaticalGender.DER, "", nextReviewEpochDay = TODAY)

        submit(submit(submit(card, ReviewRating.AGAIN, TODAY), ReviewRating.AGAIN, TODAY), ReviewRating.GOOD, TODAY)

        assertEquals(listOf(5), progress.recordedXp)
    }

    private class FakeProgress : ProgressRepository {
        val recordedXp = mutableListOf<Int>()
        var unlockOnRecord: AchievementId? = null
        var streakDays = 0
        var failToUnlock = false
        private val unlocked = mutableSetOf<AchievementId>()

        override fun observeUserProgress(): Flow<UserProgress> =
            flowOf(UserProgress(lessonsCompletedCount = recordedXp.size, currentStreakDays = streakDays))
        override fun observeDailyActivities(): Flow<List<DailyActivity>> = flowOf(emptyList())
        override fun observeAchievements(): Flow<List<Achievement>> = flowOf(unlocked.map { Achievement(it, TODAY) })
        override fun observeCompletedStoryIds(): Flow<Set<String>> = flowOf(emptySet())
        override fun observeCompletedRadioIds(): Flow<Set<String>> = flowOf(emptySet())
        override fun observeCompletedVideoIds(): Flow<Set<String>> = flowOf(emptySet())
        override fun observeCompletedRoleplayIds(): Flow<Set<String>> = flowOf(emptySet())
        override fun observeClaimedQuestIds(epochDay: Long): Flow<Set<String>> = flowOf(emptySet())
        override fun observeAllClaimedQuestIds(): Flow<Set<String>> = flowOf(emptySet())
        override suspend fun lessonCompletedCount(lessonId: String): Int = recordedXp.size
        override suspend fun recordLessonCompletion(
            lessonId: String,
            unitId: String,
            scorePercent: Int,
            xpEarned: Int,
            epochDay: Long,
            completedCountAtStart: Int?,
        ) {
            recordedXp += xpEarned
            unlockOnRecord?.let { unlocked += it }
        }
        override suspend fun recordStoryCompletion(storyId: String, xpEarned: Int, epochDay: Long) = xpEarned
        override suspend fun recordRadioCompletion(episodeId: String, xpEarned: Int, epochDay: Long, usedBlindListening: Boolean) = xpEarned
        override suspend fun recordVideoCompletion(videoId: String, xpEarned: Int, epochDay: Long) = xpEarned
        override suspend fun recordMatchBlitzResult(matchedPairs: Int, xpEarned: Int, epochDay: Long) = Unit
        override suspend fun recordPractice(xpEarned: Int, epochDay: Long) = Unit
        override suspend fun roleplayCompletedCount(scenarioId: String): Int = 0
        override suspend fun recordRoleplayCompletion(
            scenarioId: String,
            xpEarned: Int,
            epochDay: Long,
            completedCountAtStart: Int?,
        ) = Unit
        override suspend fun claimDailyQuest(questId: String, rewardXp: Int, epochDay: Long): Boolean = true
        override suspend fun recordSrsReview(card: SrsCard, epochDay: Long, xpEarned: Int) {
            recordedXp += xpEarned
        }
        override suspend fun recordSpeakingAttempt(scorePercent: Int, epochDay: Long) = Unit
        override suspend fun decrementHeart(): Int = 5
        override suspend fun refillHearts() = Unit
        override suspend fun unlockAchievement(id: AchievementId, epochDay: Long) {
            check(!failToUnlock) { "no space left" }
            unlocked += id
        }
        override suspend fun resetAllProgress() = Unit
    }

    private class FakeSrs : SrsRepository {
        val added = mutableMapOf<String, Long>()
        val missed = mutableMapOf<String, Long>()

        override fun observeDueCards(todayEpochDay: Long): Flow<List<SrsCard>> = flowOf(emptyList())
        override fun observeAllCards(): Flow<List<SrsCard>> = flowOf(emptyList())
        override suspend fun upsertCardsForVocab(vocabEntries: List<VocabEntry>, firstDueEpochDay: Long) {
            vocabEntries.forEach { added[it.id] = firstDueEpochDay }
        }
        override suspend fun markMissed(vocabIds: Collection<String>, todayEpochDay: Long) {
            vocabIds.forEach { missed[it] = todayEpochDay }
        }
        override suspend fun insertCardIgnore(card: SrsCard) = Unit
        override suspend fun saveCard(card: SrsCard) = Unit
    }

    private companion object {
        const val TODAY = 20_000L
    }
}
