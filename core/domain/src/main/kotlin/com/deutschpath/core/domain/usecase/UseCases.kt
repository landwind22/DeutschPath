package com.deutschpath.core.domain.usecase

import com.deutschpath.core.domain.ai.RuleBasedGermanTutor
import com.deutschpath.core.domain.progress.CefrEstimator
import com.deutschpath.core.domain.repository.CurriculumRepository
import com.deutschpath.core.domain.repository.ProgressBackupRepository
import com.deutschpath.core.domain.repository.ProgressRepository
import com.deutschpath.core.domain.repository.RoadmapData
import com.deutschpath.core.domain.repository.SrsRepository
import com.deutschpath.core.domain.speech.GermanPronunciationScorer
import com.deutschpath.core.domain.srs.Sm2Scheduler
import com.deutschpath.core.model.AchievementId
import com.deutschpath.core.model.CefrEstimate
import com.deutschpath.core.model.DailyActivity
import com.deutschpath.core.model.DailyQuest
import com.deutschpath.core.model.DeutschPathBackup
import com.deutschpath.core.model.Exercise
import com.deutschpath.core.model.GrammaticalGender
import com.deutschpath.core.model.PronunciationResult
import com.deutschpath.core.model.QuestKind
import com.deutschpath.core.model.ReviewRating
import com.deutschpath.core.model.SpokenWordTimestamp
import com.deutschpath.core.model.SrsCard
import com.deutschpath.core.model.VocabEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

class GetRoadmapUseCase(
    private val curriculumRepository: CurriculumRepository,
) {
    operator fun invoke(): Flow<RoadmapData> = curriculumRepository.observeRoadmap()
}

class EvaluateExerciseAnswerUseCase {
    fun evaluateText(exercise: Exercise.FillInTheBlank, userInput: String): Boolean {
        val normalized = normalizeInput(userInput)
        if (normalized.isBlank()) return false
        val accepted = (listOf(exercise.blankAnswer) + exercise.acceptedAnswers)
            .map(::normalizeInput)
            .toSet()
        return normalized in accepted
    }

    fun evaluateSentenceBuild(exercise: Exercise.SentenceBuild, assembledTokens: List<String>): Boolean {
        val assembled = normalizeInput(assembledTokens.joinToString(" "))
        val target = normalizeInput(exercise.targetGermanTokens.joinToString(" "))
        val accepted = (listOf(target) + exercise.acceptedSentences.map(::normalizeInput)).toSet()
        return assembled in accepted
    }

    private fun normalizeInput(value: String): String =
        value.trim()
            .lowercase()
            .replace(Regex("[.,!?;:\"'„“]"), "")
            .replace(Regex("\\s+"), " ")
}

class EvaluateAchievementsUseCase {
    fun findNewlyUnlocked(
        alreadyUnlocked: Set<AchievementId>,
        lessonsCompleted: Int,
        currentStreakDays: Int,
        srsCardsCount: Int,
        bestSpeakingScore: Int,
        storiesCompleted: Int,
        completedUnitIds: Set<String>,
        installedOptionalPacks: Int,
        radioCompletedCount: Int = 0,
        videoCompletedCount: Int = 0,
        matchBlitzBestScore: Int = 0,
        completedSectionIds: Set<String> = emptySet(),
        totalCallsCompleted: Int = 0,
        callStreakDays: Int = 0,
        blindCallsCompleted: Int = 0,
    ): List<AchievementId> {
        val candidates = mutableListOf<AchievementId>()
        if (lessonsCompleted >= 1) candidates += AchievementId.FIRST_LESSON
        if (currentStreakDays >= 3) candidates += AchievementId.STREAK_3
        if (currentStreakDays >= 7) candidates += AchievementId.STREAK_7
        if (srsCardsCount >= 25) candidates += AchievementId.VOCAB_25
        if (srsCardsCount >= 50) candidates += AchievementId.VOCAB_50
        if (bestSpeakingScore >= 90) candidates += AchievementId.FIRST_SPEAKING_90
        if (storiesCompleted >= 1) candidates += AchievementId.FIRST_STORY
        if (radioCompletedCount >= 1) candidates += AchievementId.FIRST_RADIO
        if (videoCompletedCount >= 1) candidates += AchievementId.FIRST_VIDEO
        if (matchBlitzBestScore >= 10) candidates += AchievementId.MATCH_BLITZ_ACE
        if (completedUnitIds.isNotEmpty()) candidates += AchievementId.UNIT_MASTER
        if ("sec_1" in completedSectionIds || (completedSectionIds.isEmpty() && setOf("unit_1", "unit_2", "unit_3", "unit_4_home").all { it in completedUnitIds })) {
            candidates += AchievementId.SECTION_1_COMPLETE
        }
        if ("sec_2" in completedSectionIds) candidates += AchievementId.SECTION_2_COMPLETE
        if ("sec_3" in completedSectionIds) candidates += AchievementId.SECTION_3_COMPLETE
        if ("sec_4" in completedSectionIds) candidates += AchievementId.A2_NAVIGATOR
        if ("sec_5" in completedSectionIds) candidates += AchievementId.B1_CHAMPION
        if ("sec_6" in completedSectionIds) candidates += AchievementId.B2_VANGUARD
        if ("sec_7" in completedSectionIds) candidates += AchievementId.C1_MASTER
        if (installedOptionalPacks >= 1) candidates += AchievementId.PACK_EXPLORER
        if (installedOptionalPacks >= 3) candidates += AchievementId.POLYGLOT_PACKS
        if (totalCallsCompleted >= 1) candidates += AchievementId.FIRST_VIDEO_CALL
        if (callStreakDays >= 3) candidates += AchievementId.CALL_STREAK_3
        if (callStreakDays >= 7) candidates += AchievementId.CALL_STREAK_7
        if (blindCallsCompleted >= 1) candidates += AchievementId.BLIND_LISTENER
        if (totalCallsCompleted >= 10) candidates += AchievementId.TEN_CALLS
        return candidates.filterNot { it in alreadyUnlocked }
    }
}

class CompleteLessonUseCase(
    private val curriculumRepository: CurriculumRepository,
    private val progressRepository: ProgressRepository,
    private val srsRepository: SrsRepository,
    private val evaluateAchievementsUseCase: EvaluateAchievementsUseCase,
) {
    suspend operator fun invoke(
        unitId: String,
        lessonId: String,
        scorePercent: Int,
        baseXp: Int,
        todayEpochDay: Long,
    ): List<AchievementId> {
        val bonusXp = if (scorePercent >= 90) 10 else 0
        progressRepository.recordLessonCompletion(
            lessonId = lessonId,
            unitId = unitId,
            scorePercent = scorePercent,
            xpEarned = baseXp + bonusXp,
            epochDay = todayEpochDay,
        )

        val unitVocab = curriculumRepository.observeVocabForUnit(unitId).first()
        if (unitVocab.isNotEmpty()) {
            srsRepository.upsertCardsForVocab(unitVocab, todayEpochDay)
        }

        val roadmap = curriculumRepository.observeRoadmap().first()
        val progress = progressRepository.observeUserProgress().first()
        val unlocked = progressRepository.observeAchievements().first()
            .filter { it.isUnlocked }
            .map { it.id }
            .toSet()
        val allCards = srsRepository.observeAllCards().first()
        val completedUnitIds = roadmap.units
            .filter { unit -> unit.lessons.isNotEmpty() && unit.lessons.all { it.isCompleted } }
            .map { it.id }
            .toSet()
        val completedSectionIds = roadmap.sections
            .filter { section ->
                val secUnits = roadmap.units.filter { it.sectionId == section.id }
                secUnits.isNotEmpty() && secUnits.all { it.id in completedUnitIds }
            }
            .map { it.id }
            .toSet()
        val optionalPacks = roadmap.packs.count { !it.isBundledCore && it.installState == com.deutschpath.core.model.PackInstallState.INSTALLED }

        val newlyUnlocked = evaluateAchievementsUseCase.findNewlyUnlocked(
            alreadyUnlocked = unlocked,
            lessonsCompleted = progress.lessonsCompletedCount,
            currentStreakDays = progress.currentStreakDays,
            srsCardsCount = allCards.size,
            bestSpeakingScore = progress.bestSpeakingScore,
            storiesCompleted = progress.storiesCompleted,
            completedUnitIds = completedUnitIds,
            installedOptionalPacks = optionalPacks,
            radioCompletedCount = progress.radioCompleted,
            videoCompletedCount = progress.videosCompleted,
            matchBlitzBestScore = progress.matchBlitzBestScore,
            completedSectionIds = completedSectionIds,
            totalCallsCompleted = progress.totalCallsCompleted,
            callStreakDays = progress.callStreakDays,
            blindCallsCompleted = progress.blindCallsCompleted,
        )
        newlyUnlocked.forEach { achievement ->
            progressRepository.unlockAchievement(achievement, todayEpochDay)
        }
        return newlyUnlocked
    }
}

class GetDueReviewCardsUseCase(
    private val srsRepository: SrsRepository,
) {
    operator fun invoke(todayEpochDay: Long): Flow<List<SrsCard>> =
        srsRepository.observeDueCards(todayEpochDay)
}

class SubmitSrsReviewUseCase(
    private val srsRepository: SrsRepository,
    private val progressRepository: ProgressRepository,
    private val scheduler: Sm2Scheduler = Sm2Scheduler(),
) {
    suspend operator fun invoke(
        card: SrsCard,
        rating: ReviewRating,
        todayEpochDay: Long,
    ): SrsCard {
        val updated = scheduler.schedule(card, rating, todayEpochDay)
        srsRepository.saveCard(updated)
        val xp = if (rating == ReviewRating.AGAIN) 2 else 5
        progressRepository.recordSrsReview(todayEpochDay, xp)
        return updated
    }
}

class EvaluateSpeechAttemptUseCase(
    private val scorer: GermanPronunciationScorer = GermanPronunciationScorer(),
    private val progressRepository: ProgressRepository,
) {
    suspend operator fun invoke(
        targetGerman: String,
        transcript: String,
        todayEpochDay: Long,
        wordTimestamps: List<SpokenWordTimestamp> = emptyList(),
    ): PronunciationResult {
        val result = scorer.score(targetGerman, transcript, wordTimestamps)
        progressRepository.recordSpeakingAttempt(result.score, todayEpochDay)
        return result
    }
}

class SearchDictionaryUseCase(
    private val curriculumRepository: CurriculumRepository,
) {
    operator fun invoke(
        query: String,
        genderFilter: GrammaticalGender? = null,
    ): Flow<List<VocabEntry>> = curriculumRepository.observeAllVocab().map { entries ->
        val trimmed = query.trim().lowercase()
        entries.filter { entry ->
            val genderMatches = genderFilter == null || entry.article == genderFilter
            val queryMatches = trimmed.isEmpty() ||
                entry.german.lowercase().contains(trimmed) ||
                entry.english.lowercase().contains(trimmed) ||
                entry.ipa.lowercase().contains(trimmed) ||
                entry.displayGerman.lowercase().contains(trimmed)
            genderMatches && queryMatches
        }
    }
}

class ComputeCefrEstimateUseCase(
    private val estimator: CefrEstimator = CefrEstimator(),
) {
    operator fun invoke(
        roadmap: RoadmapData,
        cards: List<SrsCard>,
        totalVocabCount: Int,
    ): CefrEstimate {
        val mastered = cards.count { it.intervalDays >= Sm2Scheduler.MASTERED_INTERVAL_DAYS }
        return estimator.estimate(roadmap.units, mastered, totalVocabCount)
    }
}

class ExportBackupUseCase(
    private val backupRepository: ProgressBackupRepository,
) {
    suspend operator fun invoke(): String = backupRepository.exportBackupJson()
}

class ImportBackupUseCase(
    private val backupRepository: ProgressBackupRepository,
) {
    suspend operator fun invoke(rawJson: String): Result<DeutschPathBackup> =
        backupRepository.importBackupJson(rawJson)
}

class GetReviewAdviceUseCase(
    private val tutor: RuleBasedGermanTutor = RuleBasedGermanTutor(),
) {
    operator fun invoke(dueCards: List<SrsCard>): String = tutor.suggestReviewAdvice(dueCards)
}

class ComputeDailyQuestsUseCase {
    operator fun invoke(
        epochDay: Long,
        dailyActivity: DailyActivity?,
        dailyXpGoal: Int,
        claimedQuestIds: Set<String>,
    ): List<DailyQuest> {
        val xp = dailyActivity?.xpEarned ?: 0
        val lessons = dailyActivity?.lessonsCompleted ?: 0
        val practice = (dailyActivity?.reviewsCompleted ?: 0) + (dailyActivity?.speakingAttempts ?: 0)
        val xpTarget = dailyXpGoal.coerceIn(10, 500)
        val xpQuestId = "quest_${epochDay}_xp"
        val lessonQuestId = "quest_${epochDay}_lessons"
        val practiceQuestId = "quest_${epochDay}_practice"
        return listOf(
            DailyQuest(
                id = xpQuestId,
                epochDay = epochDay,
                kind = QuestKind.EARN_XP,
                title = "Earn $xpTarget XP",
                subtitle = "Keep your daily German rhythm alive",
                current = xp,
                target = xpTarget,
                rewardXp = 15,
                isClaimed = xpQuestId in claimedQuestIds,
            ),
            DailyQuest(
                id = lessonQuestId,
                epochDay = epochDay,
                kind = QuestKind.COMPLETE_LESSONS,
                title = "Complete 2 lessons",
                subtitle = "Move two stepping stones down your path",
                current = lessons,
                target = 2,
                rewardXp = 20,
                isClaimed = lessonQuestId in claimedQuestIds,
            ),
            DailyQuest(
                id = practiceQuestId,
                epochDay = epochDay,
                kind = QuestKind.IMMERSION_ACTIVITY,
                title = "3 reviews or drills",
                subtitle = "Strengthen SRS memory, Radio, Video, or Speaking",
                current = practice,
                target = 3,
                rewardXp = 15,
                isClaimed = practiceQuestId in claimedQuestIds,
            ),
        )
    }
}
