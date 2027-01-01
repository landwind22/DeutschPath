package com.deutschpath.core.domain.usecase

import com.deutschpath.core.domain.ai.RuleBasedGermanTutor
import com.deutschpath.core.domain.progress.ActivityAchievements
import com.deutschpath.core.domain.progress.CefrEstimator
import com.deutschpath.core.domain.repository.CurriculumRepository
import com.deutschpath.core.domain.repository.ProgressBackupRepository
import com.deutschpath.core.domain.repository.ProgressRepository
import com.deutschpath.core.domain.repository.RoadmapData
import com.deutschpath.core.domain.repository.SrsRepository
import com.deutschpath.core.domain.speech.GermanPronunciationScorer
import com.deutschpath.core.domain.srs.Sm2Scheduler
import com.deutschpath.core.model.AchievementId
import com.deutschpath.core.model.BackupImport
import com.deutschpath.core.model.BackupPreview
import com.deutschpath.core.model.CefrEstimate
import com.deutschpath.core.model.DailyActivity
import com.deutschpath.core.model.DailyQuest
import com.deutschpath.core.model.Exercise
import com.deutschpath.core.model.GermanText
import com.deutschpath.core.model.Lesson
import com.deutschpath.core.model.PronunciationResult
import com.deutschpath.core.model.QuestKind
import com.deutschpath.core.model.ReviewRating
import com.deutschpath.core.model.SpokenWordTimestamp
import com.deutschpath.core.model.SrsCard
import com.deutschpath.core.model.UserProgress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

class GetRoadmapUseCase(
    private val curriculumRepository: CurriculumRepository,
) {
    operator fun invoke(): Flow<RoadmapData> = curriculumRepository.observeRoadmap()
}

/** [TYPO] counts as correct, but the learner should see the right spelling. */
enum class AnswerGrade { CORRECT, TYPO, WRONG }

class EvaluateExerciseAnswerUseCase {
    fun gradeText(exercise: Exercise.FillInTheBlank, userInput: String): AnswerGrade {
        val given = GermanText.fold(userInput)
        return when {
            given.isBlank() -> AnswerGrade.WRONG
            given in exercise.acceptedForms -> AnswerGrade.CORRECT
            exercise.wordHints.any { GermanText.fold(it) == given } -> AnswerGrade.WRONG
            intendedAnswer(exercise, userInput) != null -> AnswerGrade.TYPO
            else -> AnswerGrade.WRONG
        }
    }

    /** The accepted answer that the learner misspelled, or null when the input is not a typo of any of them. */
    fun intendedAnswer(exercise: Exercise.FillInTheBlank, userInput: String): String? =
        (listOf(exercise.blankAnswer) + exercise.acceptedAnswers).firstOrNull { SpellingTolerance.isTypo(userInput, it) }

    fun evaluateSentenceBuild(exercise: Exercise.SentenceBuild, assembledTokens: List<String>): Boolean {
        val accepted = exercise.acceptedSentences + exercise.targetGermanTokens.joinToString(" ")
        val assembled = GermanText.fold(assembledTokens.joinToString(" "))
        return accepted.any { GermanText.fold(it) == assembled }
    }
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
        candidates += ActivityAchievements.reached(currentStreakDays, srsCardsCount)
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

/** [xpEarned] is the XP really added, which is less than the lesson's reward when the lesson is replayed. */
data class LessonCompletion(
    val xpEarned: Int,
    val newlyUnlocked: List<AchievementId>,
    val streakDays: Int,
    val streakExtended: Boolean,
)

class CompleteLessonUseCase(
    private val curriculumRepository: CurriculumRepository,
    private val progressRepository: ProgressRepository,
    private val srsRepository: SrsRepository,
    private val evaluateAchievementsUseCase: EvaluateAchievementsUseCase,
) {
    /**
     * [streakAtStart] and [unlockedAtStart] are from the moment the lesson was opened. A speaking drill inside the lesson
     * already counts as activity, so reading them at the end would hide the streak day and awards that the lesson earned.
     *
     * With [completedCountAtStart], from [ProgressRepository.lessonCompletedCount] at the same moment, the call is safe to
     * repeat: a lesson that was already recorded is not recorded again. The streak in the result is the one of the day
     * of the call.
     */
    suspend operator fun invoke(
        unitId: String,
        lessonId: String,
        scorePercent: Int,
        baseXp: Int,
        missedVocabIds: Set<String>,
        todayEpochDay: Long,
        streakAtStart: Int,
        unlockedAtStart: Set<AchievementId>,
        completedCountAtStart: Int? = null,
    ): LessonCompletion {
        val lesson = curriculumRepository.observeLesson(lessonId).first()
        val isReplay = if (completedCountAtStart != null) completedCountAtStart > 0 else lesson?.isCompleted == true
        val xpEarned = when {
            isReplay -> ProgressRepository.REPLAY_LESSON_XP
            scorePercent >= 90 -> baseXp + ACCURACY_BONUS_XP
            else -> baseXp
        }
        // Before the lesson is recorded, so that a retry after a failure still pays the full XP.
        scheduleReviews(lesson, unitId, missedVocabIds, todayEpochDay)
        progressRepository.recordLessonCompletion(
            lessonId = lessonId,
            unitId = unitId,
            scorePercent = scorePercent,
            xpEarned = xpEarned,
            epochDay = todayEpochDay,
            completedCountAtStart = completedCountAtStart,
        )

        return try {
            val progress = progressRepository.observeUserProgress().first()
            LessonCompletion(
                xpEarned = xpEarned,
                newlyUnlocked = unlockAchievements(progress, unlockedAtStart, todayEpochDay),
                streakDays = progress.currentStreakDays,
                streakExtended = progress.currentStreakDays > streakAtStart,
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            // The lesson is saved, and reporting a failure would make the learner record it twice.
            // The next lesson unlocks any achievement that is missing now.
            LessonCompletion(xpEarned, newlyUnlocked = emptyList(), streakDays = streakAtStart, streakExtended = false)
        }
    }

    private suspend fun unlockAchievements(
        progress: UserProgress,
        unlockedAtStart: Set<AchievementId>,
        todayEpochDay: Long,
    ): List<AchievementId> {
        val roadmap = curriculumRepository.observeRoadmap().first()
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
            alreadyUnlocked = unlockedAtStart,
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

    /** The words of this lesson come up tomorrow and the missed ones today. */
    private suspend fun scheduleReviews(
        lesson: Lesson?,
        unitId: String,
        missedVocabIds: Set<String>,
        todayEpochDay: Long,
    ) {
        val lessonVocabIds = lesson?.exercises.orEmpty().flatMap { it.relatedVocabIds }.toSet()
        val lessonWords = if (lessonVocabIds.isEmpty()) {
            curriculumRepository.observeVocabForUnit(unitId).first()
        } else {
            curriculumRepository.observeAllVocab().first().filter { it.id in lessonVocabIds }
        }
        srsRepository.upsertCardsForVocab(
            vocabEntries = lessonWords.filterNot { it.id in missedVocabIds },
            firstDueEpochDay = todayEpochDay + 1L,
        )
        srsRepository.markMissed(missedVocabIds, todayEpochDay)
    }

    private companion object {
        const val ACCURACY_BONUS_XP = 10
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
        if (rating == ReviewRating.AGAIN) {
            // The card stays in today's queue, so counting it would reward tapping it over and over.
            srsRepository.saveCard(updated)
        } else {
            progressRepository.recordSrsReview(updated, todayEpochDay, RECALL_XP)
        }
        return updated
    }

    private companion object {
        const val RECALL_XP = 5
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
    suspend fun preview(rawJson: String): Result<BackupPreview> = backupRepository.previewBackupJson(rawJson)

    suspend operator fun invoke(rawJson: String): Result<BackupImport> =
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
                subtitle = "Strengthen your memory, Radio, Video, or Speaking",
                current = practice,
                target = 3,
                rewardXp = 15,
                isClaimed = practiceQuestId in claimedQuestIds,
            ),
        )
    }
}
