package com.deutschpath.core.data.repository

import android.util.Log
import androidx.room.withTransaction
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.deutschpath.core.data.db.AchievementEntity
import com.deutschpath.core.data.db.CallDayTotals
import com.deutschpath.core.data.db.CallMemoryDao
import com.deutschpath.core.data.db.CallSessionEntity
import com.deutschpath.core.data.db.ContentPackEntity
import com.deutschpath.core.data.db.CurriculumDao
import com.deutschpath.core.data.db.DailyActivityEntity
import com.deutschpath.core.data.db.DeutschPathDatabase
import com.deutschpath.core.data.db.LearnerMemoryFactEntity
import com.deutschpath.core.data.db.LessonCompletionEntity
import com.deutschpath.core.data.db.PackDao
import com.deutschpath.core.data.db.ProgressDao
import com.deutschpath.core.data.db.QuestClaimEntity
import com.deutschpath.core.data.db.RadioCompletionEntity
import com.deutschpath.core.data.db.RoleplayCompletionEntity
import com.deutschpath.core.data.db.SrsCardEntity
import com.deutschpath.core.data.db.SrsCardSchedule
import com.deutschpath.core.data.db.SrsDao
import com.deutschpath.core.data.db.StoryCompletionEntity
import com.deutschpath.core.data.db.UserStatsEntity
import com.deutschpath.core.data.db.VideoCompletionEntity
import com.deutschpath.core.data.db.VocabDao
import com.deutschpath.core.data.db.VocabEntity
import com.deutschpath.core.data.di.DefaultDispatcher
import com.deutschpath.core.data.packs.ContentPackIngestor
import com.deutschpath.core.data.packs.DatabaseSeeder
import com.deutschpath.core.data.workers.ContentPackInstallWorker
import com.deutschpath.core.domain.progress.ActivityAchievements
import com.deutschpath.core.domain.progress.StreakCalculator
import com.deutschpath.core.domain.repository.ContentPackRepository
import com.deutschpath.core.domain.repository.CurriculumRepository
import com.deutschpath.core.domain.repository.ProgressBackupRepository
import com.deutschpath.core.domain.repository.ProgressRepository
import com.deutschpath.core.domain.repository.RoadmapData
import com.deutschpath.core.domain.repository.SrsRepository
import com.deutschpath.core.domain.repository.StudyReminderScheduler
import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.domain.repository.VoiceCallRepository
import com.deutschpath.core.domain.srs.Sm2Scheduler
import com.deutschpath.core.model.Achievement
import com.deutschpath.core.model.AchievementId
import com.deutschpath.core.model.BackupImport
import com.deutschpath.core.model.BackupPreview
import com.deutschpath.core.model.CallPersona
import com.deutschpath.core.model.CallSessionRecord
import com.deutschpath.core.model.CefrLevel
import com.deutschpath.core.model.CompletionRecord
import com.deutschpath.core.model.ContentPack
import com.deutschpath.core.model.DailyActivity
import com.deutschpath.core.model.DeutschPathBackup
import com.deutschpath.core.model.Exercise
import com.deutschpath.core.model.GrammarGuide
import com.deutschpath.core.model.GrammaticalGender
import com.deutschpath.core.model.LearnerMemoryFact
import com.deutschpath.core.model.LearningUnit
import com.deutschpath.core.model.Lesson
import com.deutschpath.core.model.LessonType
import com.deutschpath.core.model.PackInstallState
import com.deutschpath.core.model.RadioEpisode
import com.deutschpath.core.model.Section
import com.deutschpath.core.model.SrsCard
import com.deutschpath.core.model.StoryDialogue
import com.deutschpath.core.model.UserProgress
import com.deutschpath.core.model.VideoLesson
import com.deutschpath.core.model.VocabEntry
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement

private val progressMutationMutex = Mutex()

@Singleton
class CurriculumRepositoryImpl @Inject constructor(
    private val curriculumDao: CurriculumDao,
    private val vocabDao: VocabDao,
    private val progressDao: ProgressDao,
    private val packDao: PackDao,
    private val seeder: DatabaseSeeder,
    private val json: Json,
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : CurriculumRepository {

    override fun observeRoadmap(): Flow<RoadmapData> = combine(
        curriculumDao.observeSections(),
        curriculumDao.observeUnits(),
        curriculumDao.observeAllLessons(),
        progressDao.observeCompletions(),
        packDao.observePacks(),
    ) { sections, units, lessons, completions, packs ->
        val completionMap = completions.associateBy { it.lessonId }
        val lessonsByUnit = lessons.groupBy { it.unitId }

        val mappedUnits = units.mapIndexed { idx, unitEntity ->
            val unitLessons = lessonsByUnit[unitEntity.id].orEmpty().map { lesson ->
                val done = completionMap[lesson.id]
                Lesson(
                    id = lesson.id,
                    unitId = lesson.unitId,
                    title = lesson.title,
                    type = LessonType.valueOf(lesson.type),
                    orderIndex = lesson.orderIndex,
                    xpReward = lesson.xpReward,
                    estimatedMinutes = lesson.estimatedMinutes,
                    isCompleted = done != null,
                    bestScore = done?.bestScore ?: 0,
                )
            }
            val prevCompleted = if (idx == 0) {
                true
            } else {
                val prevId = units[idx - 1].id
                val prevLessons = lessonsByUnit[prevId].orEmpty()
                prevLessons.isNotEmpty() && prevLessons.all { it.id in completionMap }
            }
            val isFirstInSection = units.firstOrNull { it.sectionId == unitEntity.sectionId }?.id == unitEntity.id
            val objectives = runCatching {
                json.decodeFromString<List<String>>(unitEntity.objectivesJson)
            }.getOrDefault(emptyList())

            LearningUnit(
                id = unitEntity.id,
                sectionId = unitEntity.sectionId,
                packId = unitEntity.packId,
                title = unitEntity.title,
                titleGerman = unitEntity.titleGerman,
                description = unitEntity.description,
                cefrLevel = CefrLevel.valueOf(unitEntity.cefrLevel),
                orderIndex = unitEntity.orderIndex,
                iconKey = unitEntity.iconKey,
                objectives = objectives,
                isUnlocked = prevCompleted || isFirstInSection || unitLessons.any { it.isCompleted } || unitEntity.orderIndex == 1,
                lessons = unitLessons,
                hasGuidebook = unitEntity.hasGuidebook,
                storyId = unitEntity.storyId,
                radioId = unitEntity.radioId,
                videoId = unitEntity.videoId,
                roleplayId = unitEntity.roleplayId,
            )
        }

        RoadmapData(
            sections = sections.map {
                Section(
                    id = it.id,
                    title = it.title,
                    subtitle = it.subtitle,
                    cefrLevel = CefrLevel.valueOf(it.cefrLevel),
                    orderIndex = it.orderIndex,
                )
            },
            units = mappedUnits,
            packs = packs.map { it.toDomain() },
        )
    }.flowOn(defaultDispatcher)

    override fun observeUnit(unitId: String): Flow<LearningUnit?> =
        observeRoadmap().map { data -> data.units.firstOrNull { it.id == unitId } }.flowOn(defaultDispatcher)

    override fun observeLesson(lessonId: String): Flow<Lesson?> = combine(
        curriculumDao.observeLesson(lessonId),
        curriculumDao.observeExercisesForLesson(lessonId),
        progressDao.observeCompletions(),
    ) { entity, exerciseEntities, completions ->
        entity ?: return@combine null
        val done = completions.firstOrNull { it.lessonId == lessonId }
        val exercises = exerciseEntities.mapNotNull { ex ->
            runCatching { json.decodeFromString<Exercise>(ex.payloadJson) }.getOrNull()
        }
        Lesson(
            id = entity.id,
            unitId = entity.unitId,
            title = entity.title,
            type = LessonType.valueOf(entity.type),
            orderIndex = entity.orderIndex,
            xpReward = entity.xpReward,
            estimatedMinutes = entity.estimatedMinutes,
            isCompleted = done != null,
            bestScore = done?.bestScore ?: 0,
            exercises = exercises,
        )
    }.flowOn(defaultDispatcher)

    override fun observeGrammarGuide(unitId: String): Flow<GrammarGuide?> =
        curriculumDao.observeGrammarGuide(unitId).map { entity ->
            entity?.let {
                runCatching { json.decodeFromString<GrammarGuide>(it.payloadJson) }.getOrNull()
            }
        }.flowOn(defaultDispatcher)

    override fun observeStory(storyId: String): Flow<StoryDialogue?> =
        curriculumDao.observeStory(storyId).map { entity ->
            entity?.let {
                runCatching { json.decodeFromString<StoryDialogue>(it.payloadJson) }.getOrNull()
            }
        }.flowOn(defaultDispatcher)

    override fun observeStories(): Flow<List<StoryDialogue>> =
        curriculumDao.observeStories().map { list ->
            list.mapNotNull { entity ->
                runCatching { json.decodeFromString<StoryDialogue>(entity.payloadJson) }.getOrNull()
            }
        }.flowOn(defaultDispatcher)

    override fun observeRadioEpisodes(): Flow<List<RadioEpisode>> =
        curriculumDao.observeRadioEpisodes().map { list ->
            list.mapNotNull { entity ->
                runCatching { json.decodeFromString<RadioEpisode>(entity.payloadJson) }.getOrNull()
            }
        }.flowOn(defaultDispatcher)

    override fun observeRadioEpisode(episodeId: String): Flow<RadioEpisode?> =
        curriculumDao.observeRadioEpisode(episodeId).map { entity ->
            entity?.let {
                runCatching { json.decodeFromString<RadioEpisode>(it.payloadJson) }.getOrNull()
            }
        }.flowOn(defaultDispatcher)

    override fun observeVideoLessons(): Flow<List<VideoLesson>> =
        curriculumDao.observeVideoLessons().map { list ->
            list.mapNotNull { entity ->
                runCatching { json.decodeFromString<VideoLesson>(entity.payloadJson) }.getOrNull()
            }
        }.flowOn(defaultDispatcher)

    override fun observeVideoLesson(videoId: String): Flow<VideoLesson?> =
        curriculumDao.observeVideoLesson(videoId).map { entity ->
            entity?.let {
                runCatching { json.decodeFromString<VideoLesson>(it.payloadJson) }.getOrNull()
            }
        }.flowOn(defaultDispatcher)

    override fun observeVocabForUnit(unitId: String): Flow<List<VocabEntry>> =
        vocabDao.observeForUnit(unitId).map { list -> list.map { it.toDomain() } }.flowOn(defaultDispatcher)

    override fun observeAllVocab(): Flow<List<VocabEntry>> =
        vocabDao.observeAll().map { list -> list.map { it.toDomain() } }.flowOn(defaultDispatcher)

    override suspend fun ensureSeeded() = seeder.ensureSeeded()
}

@Singleton
class ProgressRepositoryImpl @Inject constructor(
    private val database: DeutschPathDatabase,
    private val progressDao: ProgressDao,
    private val srsDao: SrsDao,
    private val vocabDao: VocabDao,
    private val callMemoryDao: CallMemoryDao,
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ProgressRepository {

    override fun observeUserProgress(): Flow<UserProgress> = combine(
        progressDao.observeDailyActivities(),
        progressDao.observeCompletions(),
        srsDao.observeCountWithInterval(Sm2Scheduler.MASTERED_INTERVAL_DAYS),
        vocabDao.observeCount(),
        combine(
            progressDao.observeUserStats(),
            progressDao.observeCompletedStoryIds(),
            progressDao.observeCompletedRadioIds(),
            progressDao.observeCompletedVideoIds(),
            callMemoryDao.observeCallDayTotals(),
        ) { stats, storyIds, radioIds, videoIds, callDays ->
            MediaStats(stats, storyIds.size, radioIds.size, videoIds.size, callDays)
        },
    ) { activities, completions, masteredCount, vocabCount, mediaStats ->
        val stats = mediaStats.stats ?: UserStatsEntity()
        val uniqueStories = mediaStats.storyCount
        val totalXp = activities.sumOf { it.xpEarned.toLong() }.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        val activeDays = activities.filter { it.xpEarned > 0 }.map { it.epochDay }.toSortedSet(compareByDescending { it })
        val today = LocalDate.now().toEpochDay()
        val frozenDays = StreakCalculator.parseFrozenDaysCsv(stats.streakFreezeUsedEpochDaysCsv)
        val streak = StreakCalculator.compute(
            activeDays = activeDays,
            today = today,
            freezeAvailable = stats.streakFreezeAvailable,
            frozenDays = frozenDays,
        )
        val callStreak = StreakCalculator.compute(
            activeDays = mediaStats.callDays.map { it.epochDay }.toSet(),
            today = today,
            freezeAvailable = false,
            frozenDays = emptySet(),
        )

        UserProgress(
            totalXp = totalXp,
            currentStreakDays = streak.currentStreakDays,
            longestStreakDays = streak.longestStreakDays,
            lastStudyEpochDay = activeDays.firstOrNull(),
            heartsRemaining = stats.heartsRemaining,
            maxHearts = 5,
            bestSpeakingScore = stats.bestSpeakingScore,
            storiesCompleted = maxOf(uniqueStories, stats.storiesCompleted),
            radioCompleted = mediaStats.radioCount,
            videosCompleted = mediaStats.videoCount,
            matchBlitzBestScore = stats.matchBlitzBestScore,
            lessonsCompletedCount = completions.size,
            masteredVocabCount = masteredCount,
            totalVocabCount = vocabCount,
            callStreakDays = callStreak.currentStreakDays,
            longestCallStreakDays = callStreak.longestStreakDays,
            totalCallsCompleted = mediaStats.callDays.sumOf { it.callCount },
            blindCallsCompleted = mediaStats.callDays.sumOf { it.blindCallCount },
            totalCallMinutes = (mediaStats.callDays.sumOf { it.durationSeconds } / 60L).toInt(),
            streakFreezeAvailable = stats.streakFreezeAvailable,
            streakFreezeProtected = streak.isFreezeProtectingGap,
            streakFreezeRechargeDays = streak.rechargeProgressDays,
            streakFreezeUsedEpochDays = frozenDays.sortedDescending(),
            lastNewLessonId = stats.lastNewLessonId,
        )
    }.flowOn(defaultDispatcher)

    private data class MediaStats(
        val stats: UserStatsEntity?,
        val storyCount: Int,
        val radioCount: Int,
        val videoCount: Int,
        val callDays: List<CallDayTotals>,
    )

    override fun observeCompletedStoryIds(): Flow<Set<String>> =
        progressDao.observeCompletedStoryIds().map { it.toSet() }.flowOn(defaultDispatcher)

    override fun observeCompletedRadioIds(): Flow<Set<String>> =
        progressDao.observeCompletedRadioIds().map { it.toSet() }.flowOn(defaultDispatcher)

    override fun observeCompletedVideoIds(): Flow<Set<String>> =
        progressDao.observeCompletedVideoIds().map { it.toSet() }.flowOn(defaultDispatcher)

    override fun observeCompletedRoleplayIds(): Flow<Set<String>> =
        progressDao.observeCompletedRoleplayIds().map { it.toSet() }.flowOn(defaultDispatcher)

    override fun observeClaimedQuestIds(epochDay: Long): Flow<Set<String>> =
        progressDao.observeClaimedQuestIds(epochDay).map { it.toSet() }.flowOn(defaultDispatcher)

    override fun observeAllClaimedQuestIds(): Flow<Set<String>> =
        progressDao.observeAllClaimedQuestIds().map { it.toSet() }.flowOn(defaultDispatcher)

    override fun observeDailyActivities(): Flow<List<DailyActivity>> =
        progressDao.observeDailyActivities().map { list ->
            list.map {
                DailyActivity(
                    epochDay = it.epochDay,
                    xpEarned = it.xpEarned,
                    lessonsCompleted = it.lessonsCompleted,
                    reviewsCompleted = it.reviewsCompleted,
                    speakingAttempts = it.speakingAttempts,
                )
            }
        }.flowOn(defaultDispatcher)

    override fun observeAchievements(): Flow<List<Achievement>> =
        progressDao.observeAchievements().map { unlockedEntities ->
            val unlockedMap = unlockedEntities.associate { it.id to it.unlockedAtEpochDay }
            AchievementId.entries.map { id ->
                Achievement(id = id, unlockedAtEpochDay = unlockedMap[id.name])
            }
        }.flowOn(defaultDispatcher)

    override suspend fun lessonCompletedCount(lessonId: String): Int =
        progressDao.getCompletion(lessonId)?.completedCount ?: 0

    override suspend fun recordLessonCompletion(
        lessonId: String,
        unitId: String,
        scorePercent: Int,
        xpEarned: Int,
        epochDay: Long,
        completedCountAtStart: Int?,
    ) {
        database.withTransaction {
            val existing = progressDao.getCompletion(lessonId)
            val completedCount = existing?.completedCount ?: 0
            if (completedCountAtStart != null && completedCount > completedCountAtStart) return@withTransaction
            progressDao.upsertCompletion(
                LessonCompletionEntity(
                    lessonId = lessonId,
                    unitId = unitId,
                    bestScore = maxOf(existing?.bestScore ?: 0, scorePercent),
                    completedCount = completedCount + 1,
                    lastCompletedEpochDay = epochDay,
                ),
            )
            if (existing == null) {
                val current = progressDao.getUserStatsOnce() ?: UserStatsEntity()
                progressDao.upsertUserStats(current.copy(lastNewLessonId = lessonId))
            }
            addDailyActivity(epochDay, xpDelta = xpEarned, lessonsDelta = 1)
        }
    }

    override suspend fun recordStoryCompletion(storyId: String, xpEarned: Int, epochDay: Long): Int =
        database.withTransaction {
            val existing = progressDao.getStoryCompletion(storyId)
            val isFirstCompletion = existing == null
            progressDao.upsertStoryCompletion(
                StoryCompletionEntity(
                    storyId = storyId,
                    completedCount = (existing?.completedCount ?: 0) + 1,
                    lastCompletedEpochDay = epochDay,
                ),
            )
            if (isFirstCompletion) {
                val current = progressDao.getUserStatsOnce() ?: UserStatsEntity()
                val uniqueCount = progressDao.getStoryCompletionsOnce().size
                progressDao.upsertUserStats(current.copy(storiesCompleted = uniqueCount))
            }
            val awardedXp = if (isFirstCompletion) xpEarned else ProgressRepository.REPLAY_STORY_XP
            addDailyActivity(epochDay, xpDelta = awardedXp)
            unlockAchievement(AchievementId.FIRST_STORY, epochDay)
            awardedXp
        }

    override suspend fun recordRadioCompletion(
        episodeId: String,
        xpEarned: Int,
        epochDay: Long,
        usedBlindListening: Boolean,
    ): Int =
        database.withTransaction {
            val existing = progressDao.getRadioCompletion(episodeId)
            val isFirst = existing == null
            progressDao.upsertRadioCompletion(
                RadioCompletionEntity(
                    episodeId = episodeId,
                    completedCount = (existing?.completedCount ?: 0) + 1,
                    lastCompletedEpochDay = epochDay,
                ),
            )
            val awardedXp = if (isFirst) xpEarned else ProgressRepository.REPLAY_MEDIA_XP
            addDailyActivity(epochDay, xpDelta = awardedXp, speakingDelta = 1)
            unlockAchievement(AchievementId.FIRST_RADIO, epochDay)
            if (usedBlindListening) unlockAchievement(AchievementId.BLIND_LISTENER, epochDay)
            awardedXp
        }

    override suspend fun recordVideoCompletion(videoId: String, xpEarned: Int, epochDay: Long): Int =
        database.withTransaction {
            val existing = progressDao.getVideoCompletion(videoId)
            val isFirst = existing == null
            progressDao.upsertVideoCompletion(
                VideoCompletionEntity(
                    videoId = videoId,
                    completedCount = (existing?.completedCount ?: 0) + 1,
                    lastCompletedEpochDay = epochDay,
                ),
            )
            val awardedXp = if (isFirst) xpEarned else ProgressRepository.REPLAY_MEDIA_XP
            addDailyActivity(epochDay, xpDelta = awardedXp, speakingDelta = 1)
            unlockAchievement(AchievementId.FIRST_VIDEO, epochDay)
            awardedXp
        }

    override suspend fun recordMatchBlitzResult(matchedPairs: Int, xpEarned: Int, epochDay: Long) {
        database.withTransaction {
            val current = progressDao.getUserStatsOnce() ?: UserStatsEntity()
            if (matchedPairs > current.matchBlitzBestScore) {
                progressDao.upsertUserStats(current.copy(matchBlitzBestScore = matchedPairs))
            }
            addDailyActivity(epochDay, xpDelta = xpEarned, reviewsDelta = 1)
            if (matchedPairs >= 10) {
                unlockAchievement(AchievementId.MATCH_BLITZ_ACE, epochDay)
            }
        }
    }

    override suspend fun recordPractice(xpEarned: Int, epochDay: Long) {
        database.withTransaction {
            addDailyActivity(epochDay, xpDelta = xpEarned, reviewsDelta = 1)
        }
    }

    override suspend fun roleplayCompletedCount(scenarioId: String): Int =
        progressDao.getRoleplayCompletion(scenarioId)?.completedCount ?: 0

    override suspend fun recordRoleplayCompletion(
        scenarioId: String,
        xpEarned: Int,
        epochDay: Long,
        completedCountAtStart: Int?,
    ) {
        database.withTransaction {
            val completedCount = roleplayCompletedCount(scenarioId)
            if (completedCountAtStart != null && completedCount > completedCountAtStart) return@withTransaction
            progressDao.upsertRoleplayCompletion(
                RoleplayCompletionEntity(
                    scenarioId = scenarioId,
                    completedCount = completedCount + 1,
                    lastCompletedEpochDay = epochDay,
                ),
            )
            addDailyActivity(epochDay, xpDelta = xpEarned, reviewsDelta = 1)
        }
    }

    override suspend fun claimDailyQuest(questId: String, rewardXp: Int, epochDay: Long): Boolean =
        database.withTransaction {
            val rowId = progressDao.insertQuestClaimIgnore(
                QuestClaimEntity(
                    questId = questId,
                    epochDay = epochDay,
                    rewardXp = rewardXp,
                ),
            )
            if (rowId == -1L) return@withTransaction false
            addDailyActivity(epochDay, xpDelta = rewardXp)
            true
        }

    override suspend fun recordSrsReview(card: SrsCard, epochDay: Long, xpEarned: Int) {
        database.withTransaction {
            srsDao.updateSchedule(card.toSchedule())
            addDailyActivity(epochDay, xpDelta = xpEarned, reviewsDelta = 1)
        }
    }

    override suspend fun recordSpeakingAttempt(scorePercent: Int, epochDay: Long) {
        database.withTransaction {
            val current = progressDao.getUserStatsOnce() ?: UserStatsEntity()
            if (scorePercent > current.bestSpeakingScore) {
                progressDao.upsertUserStats(current.copy(bestSpeakingScore = scorePercent))
            }
            addDailyActivity(epochDay, xpDelta = speakingAttemptXp(scorePercent), speakingDelta = 1)
            if (scorePercent >= 90) {
                unlockAchievement(AchievementId.FIRST_SPEAKING_90, epochDay)
            }
        }
    }

    override suspend fun decrementHeart(): Int = database.withTransaction {
        val current = progressDao.getUserStatsOnce() ?: UserStatsEntity()
        val updated = (current.heartsRemaining - 1).coerceAtLeast(0)
        progressDao.upsertUserStats(current.copy(heartsRemaining = updated))
        updated
    }

    override suspend fun refillHearts() {
        database.withTransaction {
            val current = progressDao.getUserStatsOnce() ?: UserStatsEntity()
            progressDao.upsertUserStats(current.copy(heartsRemaining = 5))
        }
    }

    override suspend fun unlockAchievement(id: AchievementId, epochDay: Long) {
        progressDao.insertAchievement(AchievementEntity(id = id.name, unlockedAtEpochDay = epochDay))
    }

    override suspend fun resetAllProgress() {
        progressMutationMutex.withLock {
            database.withTransaction {
                progressDao.clearCompletions()
                progressDao.clearStoryCompletions()
                progressDao.clearRadioCompletions()
                progressDao.clearVideoCompletions()
                progressDao.clearRoleplayCompletions()
                progressDao.clearQuestClaims()
                progressDao.clearDailyActivities()
                progressDao.clearAchievements()
                callMemoryDao.clearCallSessions()
                callMemoryDao.clearMemoryFacts()
                srsDao.clearAll()
                progressDao.upsertUserStats(UserStatsEntity())
            }
        }
    }

    private suspend fun addDailyActivity(
        epochDay: Long,
        xpDelta: Int = 0,
        lessonsDelta: Int = 0,
        reviewsDelta: Int = 0,
        speakingDelta: Int = 0,
    ) {
        val existing = progressDao.getDailyActivity(epochDay)
        progressDao.upsertDailyActivity(
            DailyActivityEntity(
                epochDay = epochDay,
                xpEarned = (existing?.xpEarned ?: 0) + xpDelta,
                lessonsCompleted = (existing?.lessonsCompleted ?: 0) + lessonsDelta,
                reviewsCompleted = (existing?.reviewsCompleted ?: 0) + reviewsDelta,
                speakingAttempts = (existing?.speakingAttempts ?: 0) + speakingDelta,
            ),
        )
        if (xpDelta > 0) {
            reconcileStreakFreezeInTx(progressDao, epochDay)
            unlockActivityAchievementsInTx(progressDao, srsDao, epochDay)
        }
    }
}

/** Silence or background noise still gets a score of a few percent, and that is not practice. */
internal fun speakingAttemptXp(scorePercent: Int): Int = when {
    scorePercent >= 70 -> 8
    scorePercent >= 20 -> 3
    else -> 0
}

private suspend fun reconcileStreakFreezeInTx(
    progressDao: ProgressDao,
    activityEpochDay: Long,
) {
    val activeDays = progressDao.getDailyActivitiesOnce()
        .asSequence()
        .filter { it.xpEarned > 0 }
        .map { it.epochDay }
        .toSet()
    val currentStats = progressDao.getUserStatsOnce() ?: UserStatsEntity()
    val reconciled = StreakCalculator.reconcileAfterActivity(
        activeDays = activeDays,
        activityEpochDay = activityEpochDay,
        freezeAvailable = currentStats.streakFreezeAvailable,
        frozenDays = StreakCalculator.parseFrozenDaysCsv(currentStats.streakFreezeUsedEpochDaysCsv),
    )
    val nextCsv = StreakCalculator.formatFrozenDaysCsv(reconciled.frozenDaysSortedDesc)
    if (
        reconciled.freezeAvailable != currentStats.streakFreezeAvailable ||
        nextCsv != currentStats.streakFreezeUsedEpochDaysCsv
    ) {
        progressDao.upsertUserStats(
            currentStats.copy(
                streakFreezeAvailable = reconciled.freezeAvailable,
                streakFreezeUsedEpochDaysCsv = nextCsv,
            ),
        )
    }
}

/** Unlocks the streak and vocabulary achievements that the learner has reached and returns the new ones. */
private suspend fun unlockActivityAchievementsInTx(
    progressDao: ProgressDao,
    srsDao: SrsDao,
    activityEpochDay: Long,
): List<AchievementId> {
    val stats = progressDao.getUserStatsOnce() ?: UserStatsEntity()
    val streak = StreakCalculator.compute(
        activeDays = progressDao.getDailyActivitiesOnce().filter { it.xpEarned > 0 }.map { it.epochDay }.toSet(),
        today = activityEpochDay,
        freezeAvailable = stats.streakFreezeAvailable,
        frozenDays = StreakCalculator.parseFrozenDaysCsv(stats.streakFreezeUsedEpochDaysCsv),
    )
    val alreadyUnlocked = progressDao.getAchievementsOnce().map { it.id }.toSet()
    val newlyUnlocked = ActivityAchievements.reached(streak.currentStreakDays, srsDao.countCards())
        .filter { it.name !in alreadyUnlocked }
    newlyUnlocked.forEach { achievement ->
        progressDao.insertAchievement(AchievementEntity(id = achievement.name, unlockedAtEpochDay = activityEpochDay))
    }
    return newlyUnlocked
}

@Singleton
class VoiceCallRepositoryImpl @Inject constructor(
    private val database: DeutschPathDatabase,
    private val callMemoryDao: CallMemoryDao,
    private val progressDao: ProgressDao,
    private val srsDao: SrsDao,
) : VoiceCallRepository {
    override fun observeCallSessions(): Flow<List<CallSessionRecord>> =
        callMemoryDao.observeCallSessions().map { list -> list.map { it.toDomain() } }

    override fun observeMemoryFacts(): Flow<List<LearnerMemoryFact>> =
        callMemoryDao.observeMemoryFacts().map { list -> list.map { it.toDomain() } }

    override suspend fun recordCallSession(
        session: CallSessionRecord,
        newFacts: List<LearnerMemoryFact>,
    ): List<AchievementId> = database.withTransaction {
        val stored = callMemoryDao.getCallSession(session.id)
        val call = session.toEntity().savedAfter(stored)
        val xpDelta = call.xpEarned - (stored?.xpEarned ?: 0)
        callMemoryDao.upsertCallSession(call)
        if (newFacts.isNotEmpty()) {
            callMemoryDao.upsertMemoryFacts(newFacts.map { it.toEntity() })
            callMemoryDao.trimMemoryFacts(MAX_MEMORY_FACTS)
        }
        val existingDay = progressDao.getDailyActivity(call.epochDay)
        progressDao.upsertDailyActivity(
            DailyActivityEntity(
                epochDay = call.epochDay,
                xpEarned = (existingDay?.xpEarned ?: 0) + xpDelta,
                lessonsCompleted = existingDay?.lessonsCompleted ?: 0,
                reviewsCompleted = existingDay?.reviewsCompleted ?: 0,
                speakingAttempts = (existingDay?.speakingAttempts ?: 0) + call.speakingAttempts() - (stored?.speakingAttempts() ?: 0),
            ),
        )
        val stats = progressDao.getUserStatsOnce() ?: UserStatsEntity()
        if (call.averagePronunciation > stats.bestSpeakingScore) {
            progressDao.upsertUserStats(stats.copy(bestSpeakingScore = call.averagePronunciation))
        }
        val activityAchievements = if (xpDelta > 0) {
            reconcileStreakFreezeInTx(progressDao, call.epochDay)
            unlockActivityAchievementsInTx(progressDao, srsDao, call.epochDay)
        } else {
            emptyList()
        }
        val allSessions = callMemoryDao.getCallSessionsOnce()
        val callDays = allSessions.map { it.epochDay }.toSet()
        val callStreak = StreakCalculator.compute(
            activeDays = callDays,
            today = call.epochDay,
            freezeAvailable = false,
            frozenDays = emptySet(),
        ).currentStreakDays
        val existingUnlocked = progressDao.getAchievementsOnce().map { it.id }.toSet()
        val candidates = buildList {
            add(AchievementId.FIRST_VIDEO_CALL)
            if (callStreak >= 3) add(AchievementId.CALL_STREAK_3)
            if (callStreak >= 7) add(AchievementId.CALL_STREAK_7)
            if (call.usedBlindListening) add(AchievementId.BLIND_LISTENER)
            if (allSessions.size >= 10) add(AchievementId.TEN_CALLS)
            if (call.averagePronunciation >= 90) add(AchievementId.FIRST_SPEAKING_90)
        }
        val newlyUnlocked = candidates.filter { it.name !in existingUnlocked }
        newlyUnlocked.forEach { ach ->
            progressDao.insertAchievement(AchievementEntity(id = ach.name, unlockedAtEpochDay = call.epochDay))
        }
        newlyUnlocked + activityAchievements
    }

    override suspend fun deleteMemoryFact(factId: String) {
        callMemoryDao.deleteMemoryFact(factId)
    }

    override suspend fun clearMemoryFacts() {
        callMemoryDao.clearMemoryFacts()
    }

    companion object {
        const val MAX_MEMORY_FACTS = 30
    }
}

@Singleton
class SrsRepositoryImpl @Inject constructor(
    private val database: DeutschPathDatabase,
    private val srsDao: SrsDao,
    private val vocabDao: VocabDao,
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : SrsRepository {
    override fun observeDueCards(todayEpochDay: Long): Flow<List<SrsCard>> =
        srsDao.observeDueCards(todayEpochDay).map { list -> list.map { it.toDomain() } }.flowOn(defaultDispatcher)

    override fun observeAllCards(): Flow<List<SrsCard>> =
        srsDao.observeAllCards().map { list -> list.map { it.toDomain() } }.flowOn(defaultDispatcher)

    override suspend fun upsertCardsForVocab(vocabEntries: List<VocabEntry>, firstDueEpochDay: Long) {
        if (vocabEntries.isEmpty()) return
        database.withTransaction {
            val existing = srsDao.getAllCardsOnce().map { it.toDomain() }
            srsDao.insertIgnoreAll(SrsCardPlanner.newCards(vocabEntries, existing, firstDueEpochDay).map { it.toEntity() })
        }
    }

    override suspend fun markMissed(vocabIds: Collection<String>, todayEpochDay: Long) {
        if (vocabIds.isEmpty()) return
        database.withTransaction {
            val words = vocabDao.getByIds(vocabIds.distinct()).map { it.toDomain() }
            val existing = srsDao.getAllCardsOnce().map { it.toDomain() }
            srsDao.upsertAll(SrsCardPlanner.missedCards(vocabIds, words, existing, todayEpochDay).map { it.toEntity() })
        }
    }

    override suspend fun insertCardIgnore(card: SrsCard) {
        srsDao.insertIgnore(card.toEntity())
    }

    override suspend fun saveCard(card: SrsCard) {
        srsDao.updateSchedule(card.toSchedule())
    }
}

@Singleton
class ContentPackRepositoryImpl @Inject constructor(
    private val packDao: PackDao,
    private val ingestor: ContentPackIngestor,
    private val workManager: WorkManager,
) : ContentPackRepository {
    override fun observePacks(): Flow<List<ContentPack>> =
        packDao.observePacks().map { list -> list.map { it.toDomain() } }

    override suspend fun installPack(packId: String) {
        val pack = packDao.getPack(packId) ?: return
        val request = OneTimeWorkRequestBuilder<ContentPackInstallWorker>()
            .setInputData(
                workDataOf(
                    ContentPackInstallWorker.KEY_PACK_ID to pack.id,
                    ContentPackInstallWorker.KEY_ASSET_FILE to pack.assetFileName,
                ),
            )
            .build()
        workManager.enqueueUniqueWork(
            "install_pack_$packId",
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    override suspend fun removePack(packId: String) {
        val pack = packDao.getPack(packId) ?: return
        if (pack.isBundledCore) return
        workManager.cancelUniqueWork("install_pack_$packId")
        ingestor.removePack(packId)
    }
}

internal object BackupSanitizer {
    const val MAX_BACKUP_BYTES = ProgressBackupRepository.MAX_BACKUP_BYTES
    private const val MAX_EPOCH_DAY = 100_000L

    /** A backup needs about 4 levels. Reading a few hundred overflows the stack on a phone. */
    private const val MAX_NESTING = 32
    private val QUEST_ID_REGEX = Regex("^quest_(\\d+)_(xp|lessons|practice)$")

    fun parseQuestEpochDay(questId: String): Long? {
        val match = QUEST_ID_REGEX.matchEntire(questId) ?: return null
        return match.groupValues[1].toLongOrNull()?.takeIf { it in 0L..MAX_EPOCH_DAY }
    }

    fun sanitize(
        rawJson: String,
        json: Json,
        validPackIds: Set<String>,
    ): DeutschPathBackup {
        require(utf8ByteLength(rawJson) <= MAX_BACKUP_BYTES) {
            "Backup file exceeds maximum allowed size of 5 MB."
        }
        if (isNestedTooDeep(rawJson)) throw SerializationException("The file is nested deeper than any backup.")
        val raw = json.decodeFromJsonElement<DeutschPathBackup>(withoutUnknownEntries(json.parseToJsonElement(rawJson)))
        require(raw.schemaVersion in 1..DeutschPathBackup.CURRENT_SCHEMA_VERSION) {
            "Unsupported backup schema version ${raw.schemaVersion}."
        }
        val sanitizedPrefs = raw.preferences.copy(
            dailyXpGoal = raw.preferences.dailyXpGoal.coerceIn(10, 500),
            streakFreezeUsedEpochDays = raw.preferences.streakFreezeUsedEpochDays
                .filter { it in 0L..MAX_EPOCH_DAY }
                .distinct()
                .sortedDescending()
                .take(StreakCalculator.MAX_STORED_FROZEN_DAYS),
            dailyReminderHour = raw.preferences.dailyReminderHour.coerceIn(0, 23),
        )
        val sanitizedCards = raw.srsCards
            .distinctBy { it.vocabId }
            .map { card ->
                card.copy(
                    repetitions = card.repetitions.coerceIn(0, 10_000),
                    intervalDays = card.intervalDays.coerceIn(0, 36_500),
                    easeFactor = card.easeFactor
                        .takeIf { it.isFinite() }
                        ?.coerceIn(Sm2Scheduler.MIN_EASE_FACTOR, 5.0)
                        ?: 2.5,
                    totalReviews = card.totalReviews.coerceIn(0, 100_000),
                    lapses = card.lapses.coerceIn(0, 100_000),
                    nextReviewEpochDay = card.nextReviewEpochDay.coerceIn(0L, MAX_EPOCH_DAY),
                )
            }
        val sanitizedDaily = raw.dailyActivities
            .map { day ->
                day.copy(
                    epochDay = day.epochDay.coerceIn(0L, MAX_EPOCH_DAY),
                    xpEarned = day.xpEarned.coerceIn(0, 100_000),
                    lessonsCompleted = day.lessonsCompleted.coerceIn(0, 10_000),
                    reviewsCompleted = day.reviewsCompleted.coerceIn(0, 10_000),
                    speakingAttempts = day.speakingAttempts.coerceIn(0, 10_000),
                )
            }
            .distinctBy { it.epochDay }
        val sanitizedAchievements = raw.unlockedAchievements
            .map { ach ->
                ach.copy(unlockedAtEpochDay = ach.unlockedAtEpochDay?.coerceIn(0L, MAX_EPOCH_DAY))
            }
            .distinctBy { it.id }
        val sanitizedQuestIds = raw.claimedQuestIds
            .filter { parseQuestEpochDay(it) != null }
            .distinct()
        val sanitizedCalls = raw.callSessions
            .filter { it.id.isNotBlank() }
            .map { call ->
                call.copy(
                    id = call.id.take(64),
                    topicId = call.topicId.take(64),
                    epochDay = call.epochDay.coerceIn(0L, MAX_EPOCH_DAY),
                    durationSeconds = call.durationSeconds.coerceIn(0, 7_200),
                    userTurns = call.userTurns.coerceIn(0, 200),
                    averagePronunciation = call.averagePronunciation.coerceIn(0, 100),
                    correctionsCount = call.correctionsCount.coerceIn(0, 200),
                    xpEarned = call.xpEarned.coerceIn(0, 500),
                    summary = call.summary.take(240),
                )
            }
            .sortedByDescending { it.epochDay }
            .distinctBy { it.id }
            .take(500)
        val sanitizedFacts = raw.learnerMemoryFacts
            .filter { it.factKey.isNotBlank() && it.factValue.isNotBlank() }
            .map { fact ->
                val truncatedKey = fact.factKey.take(32)
                fact.copy(
                    id = fact.id.ifBlank { "mem_$truncatedKey" }.take(64),
                    category = fact.category.take(32),
                    factKey = truncatedKey,
                    factValue = fact.factValue.take(60),
                    sourceQuote = fact.sourceQuote.take(90),
                    updatedAtEpochDay = fact.updatedAtEpochDay.coerceIn(0L, MAX_EPOCH_DAY),
                )
            }
            .sortedByDescending { it.updatedAtEpochDay }
            .distinctBy { it.factKey }
            .distinctBy { it.id }
            .take(VoiceCallRepositoryImpl.MAX_MEMORY_FACTS)
        val sanitizedPacks = raw.installedPackIds.filter { it in validPackIds }.distinct()
        return raw.copy(
            completedLessonIds = raw.completedLessonIds.distinct(),
            completedStoryIds = raw.completedStoryIds.distinct(),
            completedRadioIds = raw.completedRadioIds.distinct(),
            completedVideoIds = raw.completedVideoIds.distinct(),
            completedRoleplayIds = raw.completedRoleplayIds.distinct(),
            lessonCompletions = sanitizeCompletions(raw.lessonCompletions, raw.completedLessonIds),
            storyCompletions = sanitizeCompletions(raw.storyCompletions, raw.completedStoryIds),
            radioCompletions = sanitizeCompletions(raw.radioCompletions, raw.completedRadioIds),
            videoCompletions = sanitizeCompletions(raw.videoCompletions, raw.completedVideoIds),
            roleplayCompletions = sanitizeCompletions(raw.roleplayCompletions, raw.completedRoleplayIds),
            lastNewLessonId = raw.lastNewLessonId?.takeIf { it in raw.completedLessonIds },
            claimedQuestIds = sanitizedQuestIds,
            lessonBestScores = raw.lessonBestScores.mapValues { (_, score) -> score.coerceIn(0, 100) },
            dailyActivities = sanitizedDaily,
            srsCards = sanitizedCards,
            unlockedAchievements = sanitizedAchievements,
            installedPackIds = sanitizedPacks,
            preferences = sanitizedPrefs,
            bestSpeakingScore = raw.bestSpeakingScore.coerceIn(0, 100),
            storiesCompleted = raw.storiesCompleted.coerceIn(0, 10_000),
            matchBlitzBestScore = raw.matchBlitzBestScore.coerceIn(0, 10_000),
            heartsRemaining = raw.heartsRemaining.coerceIn(0, 5),
            callSessions = sanitizedCalls,
            learnerMemoryFacts = sanitizedFacts,
        )
    }

    fun preview(backup: DeutschPathBackup): BackupPreview {
        val activeDays = backup.dailyActivities.filter { it.xpEarned > 0 }.map { it.epochDay }.toSet()
        val streak = StreakCalculator.compute(
            activeDays = activeDays,
            today = activeDays.maxOrNull() ?: 0L,
            freezeAvailable = false,
            frozenDays = backup.preferences.streakFreezeUsedEpochDays.toSet(),
        )
        return BackupPreview(
            totalXp = backup.dailyActivities.sumOf { it.xpEarned.toLong() }.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
            lessonsCompleted = backup.completedLessonIds.size,
            longestStreakDays = streak.longestStreakDays,
            srsCardCount = backup.srsCards.size,
            exportedAtEpochMs = backup.exportedAtEpochMs.takeIf { it > 0L },
        )
    }

    private fun sanitizeCompletions(records: List<CompletionRecord>, completedIds: List<String>): List<CompletionRecord> {
        val validIds = completedIds.toSet()
        return records
            .filter { it.id in validIds }
            .distinctBy { it.id }
            .map {
                it.copy(
                    completedCount = it.completedCount.coerceIn(1, 10_000),
                    lastCompletedEpochDay = it.lastCompletedEpochDay.coerceIn(0L, MAX_EPOCH_DAY),
                )
            }
    }

    /**
     * Drops achievements and calls with a name that only a newer app version knows, so the rest can still be imported.
     * Unknown values of single settings fall back to their defaults through coerceInputValues.
     */
    private fun withoutUnknownEntries(backup: JsonElement): JsonElement {
        if (backup !is JsonObject) return backup
        val achievements = AchievementId.entries.map { it.name }.toSet()
        val personas = CallPersona.entries.map { it.name }.toSet()
        val levels = CefrLevel.entries.map { it.name }.toSet()
        fun knownEntries(key: String, isKnown: (JsonObject) -> Boolean): Map<String, JsonElement> {
            val list = backup[key] as? JsonArray ?: return emptyMap()
            return mapOf(key to JsonArray(list.filter { it is JsonObject && isKnown(it) }))
        }
        return JsonObject(
            backup +
                knownEntries("unlockedAchievements") { it.text("id") in achievements } +
                knownEntries("callSessions") { it.text("persona") in personas && it.text("cefrLevel") in levels },
        )
    }

    private fun JsonObject.text(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull

    private fun isNestedTooDeep(text: String): Boolean {
        var depth = 0
        var inString = false
        var escaped = false
        for (char in text) {
            when {
                escaped -> escaped = false
                inString && char == '\\' -> escaped = true
                char == '"' -> inString = !inString
                inString -> Unit
                char == '[' || char == '{' -> if (++depth > MAX_NESTING) return true
                char == ']' || char == '}' -> depth--
            }
        }
        return false
    }

    private fun utf8ByteLength(text: String): Long {
        var bytes = 0L
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            when {
                ch.code <= 0x7F -> bytes += 1L
                ch.code <= 0x7FF -> bytes += 2L
                Character.isHighSurrogate(ch) && i + 1 < text.length && Character.isLowSurrogate(text[i + 1]) -> {
                    bytes += 4L
                    i++
                }
                else -> bytes += 3L
            }
            i++
        }
        return bytes
    }
}

/**
 * The learner's place for a backup from before it was stored, by the rule of MIGRATION_4_5: the lesson of the latest day,
 * and of that day the one furthest along the path. Optional packs continue the path, so a lesson whose pack is still
 * missing counts as further along than the installed ones, and of several the one that the backup lists last.
 */
private fun latestLessonId(completions: List<LessonCompletionEntity>, lessonIdsInPathOrder: List<String>): String? {
    val positions = lessonIdsInPathOrder.withIndex().associate { (index, lessonId) -> lessonId to index }
    return completions
        .sortedWith(compareBy({ it.lastCompletedEpochDay }, { positions[it.lessonId] ?: Int.MAX_VALUE }))
        .lastOrNull()
        ?.lessonId
}

@Singleton
class JsonProgressBackupRepositoryImpl @Inject constructor(
    private val database: DeutschPathDatabase,
    private val curriculumDao: CurriculumDao,
    private val progressDao: ProgressDao,
    private val srsDao: SrsDao,
    private val packDao: PackDao,
    private val callMemoryDao: CallMemoryDao,
    private val preferencesRepository: UserPreferencesRepository,
    private val contentPackRepository: ContentPackRepository,
    private val studyReminderScheduler: StudyReminderScheduler,
    private val json: Json,
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ProgressBackupRepository {

    override suspend fun exportBackup(): DeutschPathBackup = progressMutationMutex.withLock {
        val dbBackup = database.withTransaction {
            val completions = progressDao.getCompletionsOnce()
            val storyCompletions = progressDao.getStoryCompletionsOnce()
            val radioCompletions = progressDao.getRadioCompletionsOnce()
            val videoCompletions = progressDao.getVideoCompletionsOnce()
            val roleplayCompletions = progressDao.getRoleplayCompletionsOnce()
            val questClaims = progressDao.getQuestClaimsOnce()
            val daily = progressDao.getDailyActivitiesOnce().map {
                DailyActivity(
                    epochDay = it.epochDay,
                    xpEarned = it.xpEarned,
                    lessonsCompleted = it.lessonsCompleted,
                    reviewsCompleted = it.reviewsCompleted,
                    speakingAttempts = it.speakingAttempts,
                )
            }
            val cards = srsDao.getAllCardsOnce().map { it.toDomain() }
            val achievements = progressDao.getAchievementsOnce().mapNotNull { entity ->
                runCatching { AchievementId.valueOf(entity.id) }.getOrNull()?.let {
                    Achievement(it, entity.unlockedAtEpochDay)
                }
            }
            val packs = packDao.getAllPacksOnce()
                .filter { it.installState == PackInstallState.INSTALLED.name }
                .map { it.id }
            val stats = progressDao.getUserStatsOnce() ?: UserStatsEntity()
            val callSessions = callMemoryDao.getCallSessionsOnce().map { it.toDomain() }
            val memoryFacts = callMemoryDao.getMemoryFactsOnce().map { it.toDomain() }
            DeutschPathBackup(
                schemaVersion = DeutschPathBackup.CURRENT_SCHEMA_VERSION,
                exportedAtEpochMs = System.currentTimeMillis(),
                completedLessonIds = completions.map { it.lessonId },
                completedStoryIds = storyCompletions.map { it.storyId },
                completedRadioIds = radioCompletions.map { it.episodeId },
                completedVideoIds = videoCompletions.map { it.videoId },
                completedRoleplayIds = roleplayCompletions.map { it.scenarioId },
                claimedQuestIds = questClaims.map { it.questId },
                lessonBestScores = completions.associate { it.lessonId to it.bestScore },
                dailyActivities = daily,
                srsCards = cards,
                unlockedAchievements = achievements,
                installedPackIds = packs,
                preferences = com.deutschpath.core.model.UserPreferences(
                    streakFreezeAvailable = stats.streakFreezeAvailable,
                    streakFreezeUsedEpochDays = StreakCalculator.parseFrozenDaysCsv(
                        stats.streakFreezeUsedEpochDaysCsv,
                    ).toList(),
                ),
                bestSpeakingScore = stats.bestSpeakingScore,
                storiesCompleted = maxOf(storyCompletions.size, stats.storiesCompleted),
                matchBlitzBestScore = stats.matchBlitzBestScore,
                heartsRemaining = stats.heartsRemaining,
                callSessions = callSessions,
                learnerMemoryFacts = memoryFacts,
                lessonCompletions = completions.map {
                    CompletionRecord(it.lessonId, it.completedCount, it.lastCompletedEpochDay)
                },
                storyCompletions = storyCompletions.map {
                    CompletionRecord(it.storyId, it.completedCount, it.lastCompletedEpochDay)
                },
                radioCompletions = radioCompletions.map {
                    CompletionRecord(it.episodeId, it.completedCount, it.lastCompletedEpochDay)
                },
                videoCompletions = videoCompletions.map {
                    CompletionRecord(it.videoId, it.completedCount, it.lastCompletedEpochDay)
                },
                roleplayCompletions = roleplayCompletions.map {
                    CompletionRecord(it.scenarioId, it.completedCount, it.lastCompletedEpochDay)
                },
                lastNewLessonId = stats.lastNewLessonId,
            )
        }
        val prefs = preferencesRepository.savedPreferences()
        dbBackup.copy(
            preferences = prefs.copy(
                streakFreezeAvailable = dbBackup.preferences.streakFreezeAvailable,
                streakFreezeUsedEpochDays = dbBackup.preferences.streakFreezeUsedEpochDays,
            ),
        )
    }

    override suspend fun exportBackupJson(): String = json.encodeToString(exportBackup())

    override suspend fun previewBackupJson(rawJson: String): Result<BackupPreview> = try {
        Result.success(BackupSanitizer.preview(readBackup(rawJson)))
    } catch (ce: CancellationException) {
        throw ce
    } catch (e: Exception) {
        Result.failure(e)
    }

    private suspend fun readBackup(rawJson: String): DeutschPathBackup = withContext(defaultDispatcher) {
        BackupSanitizer.sanitize(rawJson, json, DatabaseSeeder.CATALOG.map { it.id }.toSet())
    }

    override suspend fun importBackupJson(rawJson: String): Result<BackupImport> = try {
        var settingsRestored = true
        var packsRequested = true
        val backup = readBackup(rawJson)
        val lessonRecords = backup.lessonCompletions.associateBy { it.id }
        val storyRecords = backup.storyCompletions.associateBy { it.id }
        val radioRecords = backup.radioCompletions.associateBy { it.id }
        val videoRecords = backup.videoCompletions.associateBy { it.id }
        val roleplayRecords = backup.roleplayCompletions.associateBy { it.id }
        val today = LocalDate.now().toEpochDay()
        val unitIdByLessonId = curriculumDao.getAllLessonsOnce().associate { it.id to it.unitId }
        val lessonIdsInPathOrder = curriculumDao.getLessonIdsInPathOrderOnce()
        progressMutationMutex.withLock {
            database.withTransaction {
                progressDao.clearCompletions()
                progressDao.clearStoryCompletions()
                progressDao.clearRadioCompletions()
                progressDao.clearVideoCompletions()
                progressDao.clearRoleplayCompletions()
                progressDao.clearQuestClaims()
                progressDao.clearDailyActivities()
                progressDao.clearAchievements()
                callMemoryDao.clearCallSessions()
                callMemoryDao.clearMemoryFacts()
                srsDao.clearAll()

                val lessonCompletions = backup.completedLessonIds.map { lessonId ->
                    LessonCompletionEntity(
                        lessonId = lessonId,
                        unitId = unitIdByLessonId[lessonId].orEmpty(),
                        bestScore = backup.lessonBestScores[lessonId] ?: 100,
                        completedCount = lessonRecords[lessonId]?.completedCount ?: 1,
                        lastCompletedEpochDay = lessonRecords[lessonId]?.lastCompletedEpochDay ?: today,
                    )
                }
                progressDao.upsertCompletions(lessonCompletions)
                progressDao.upsertStoryCompletions(
                    backup.completedStoryIds.map { storyId ->
                        StoryCompletionEntity(
                            storyId = storyId,
                            completedCount = storyRecords[storyId]?.completedCount ?: 1,
                            lastCompletedEpochDay = storyRecords[storyId]?.lastCompletedEpochDay ?: today,
                        )
                    },
                )
                progressDao.upsertRadioCompletions(
                    backup.completedRadioIds.map { episodeId ->
                        RadioCompletionEntity(
                            episodeId = episodeId,
                            completedCount = radioRecords[episodeId]?.completedCount ?: 1,
                            lastCompletedEpochDay = radioRecords[episodeId]?.lastCompletedEpochDay ?: today,
                        )
                    },
                )
                progressDao.upsertVideoCompletions(
                    backup.completedVideoIds.map { videoId ->
                        VideoCompletionEntity(
                            videoId = videoId,
                            completedCount = videoRecords[videoId]?.completedCount ?: 1,
                            lastCompletedEpochDay = videoRecords[videoId]?.lastCompletedEpochDay ?: today,
                        )
                    },
                )
                progressDao.upsertRoleplayCompletions(
                    backup.completedRoleplayIds.map { scenarioId ->
                        RoleplayCompletionEntity(
                            scenarioId = scenarioId,
                            completedCount = roleplayRecords[scenarioId]?.completedCount ?: 1,
                            lastCompletedEpochDay = roleplayRecords[scenarioId]?.lastCompletedEpochDay ?: today,
                        )
                    },
                )
                progressDao.upsertQuestClaims(
                    backup.claimedQuestIds.mapNotNull { questId ->
                        val parsedDay = BackupSanitizer.parseQuestEpochDay(questId) ?: return@mapNotNull null
                        QuestClaimEntity(
                            questId = questId,
                            epochDay = parsedDay,
                            rewardXp = 0,
                        )
                    },
                )
                progressDao.upsertDailyActivities(
                    backup.dailyActivities.map {
                        DailyActivityEntity(
                            epochDay = it.epochDay,
                            xpEarned = it.xpEarned,
                            lessonsCompleted = it.lessonsCompleted,
                            reviewsCompleted = it.reviewsCompleted,
                            speakingAttempts = it.speakingAttempts,
                        )
                    },
                )
                srsDao.upsertAll(backup.srsCards.map { it.toEntity() })
                curriculumDao.refreshSrsCardText()
                if (backup.callSessions.isNotEmpty()) {
                    callMemoryDao.upsertCallSessions(backup.callSessions.map { it.toEntity() })
                }
                if (backup.learnerMemoryFacts.isNotEmpty()) {
                    callMemoryDao.upsertMemoryFacts(backup.learnerMemoryFacts.map { it.toEntity() })
                }
                progressDao.upsertAchievements(
                    backup.unlockedAchievements.mapNotNull { ach ->
                        ach.unlockedAtEpochDay?.let { day ->
                            AchievementEntity(id = ach.id.name, unlockedAtEpochDay = day)
                        }
                    },
                )
                progressDao.upsertUserStats(
                    UserStatsEntity(
                        id = 0,
                        heartsRemaining = backup.heartsRemaining,
                        bestSpeakingScore = backup.bestSpeakingScore,
                        storiesCompleted = maxOf(backup.completedStoryIds.size, backup.storiesCompleted),
                        matchBlitzBestScore = backup.matchBlitzBestScore,
                        streakFreezeAvailable = backup.preferences.streakFreezeAvailable,
                        streakFreezeUsedEpochDaysCsv = StreakCalculator.formatFrozenDaysCsv(
                            backup.preferences.streakFreezeUsedEpochDays,
                        ),
                        lastNewLessonId = backup.lastNewLessonId ?: latestLessonId(lessonCompletions, lessonIdsInPathOrder),
                    ),
                )
            }
            try {
                preferencesRepository.update { backup.preferences }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                // The progress is already replaced, so this must not look like an import that changed nothing.
                Log.e("DeutschPath", "The backup's settings were not restored", e)
                settingsRestored = false
            }
        }
        try {
            studyReminderScheduler.syncLatest { preferencesRepository.savedPreferences() }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("DeutschPath", "Post-import reminder sync failed", e)
        }
        try {
            val alreadyInstalled = packDao.getAllPacksOnce()
                .filter { it.installState == PackInstallState.INSTALLED.name }
                .map { it.id }
                .toSet()
            backup.installedPackIds
                .filter { it != DatabaseSeeder.CORE_PACK_ID && it !in alreadyInstalled }
                .forEach { contentPackRepository.installPack(it) }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("DeutschPath", "The backup's content packs were not installed", e)
            packsRequested = false
        }
        Result.success(BackupImport(backup, settingsRestored, packsRequested))
    } catch (ce: CancellationException) {
        throw ce
    } catch (e: Exception) {
        Result.failure(e)
    }
}

private fun VocabEntity.toDomain(): VocabEntry = VocabEntry(
    id = id,
    unitId = unitId,
    german = german,
    article = GrammaticalGender.valueOf(article),
    plural = plural,
    english = english,
    ipa = ipa,
    partOfSpeech = partOfSpeech,
    exampleGerman = exampleGerman,
    exampleEnglish = exampleEnglish,
    notes = notes,
)

private fun SrsCardEntity.toDomain(): SrsCard = SrsCard(
    id = id,
    vocabId = vocabId,
    unitId = unitId,
    frontGerman = frontGerman,
    backEnglish = backEnglish,
    ipa = ipa,
    article = GrammaticalGender.valueOf(article),
    exampleGerman = exampleGerman,
    repetitions = repetitions,
    intervalDays = intervalDays,
    easeFactor = easeFactor,
    nextReviewEpochDay = nextReviewEpochDay,
    totalReviews = totalReviews,
    lapses = lapses,
)

private fun SrsCard.toEntity(): SrsCardEntity = SrsCardEntity(
    id = id,
    vocabId = vocabId,
    unitId = unitId,
    frontGerman = frontGerman,
    backEnglish = backEnglish,
    ipa = ipa,
    article = article.name,
    exampleGerman = exampleGerman,
    repetitions = repetitions,
    intervalDays = intervalDays,
    easeFactor = easeFactor,
    nextReviewEpochDay = nextReviewEpochDay,
    totalReviews = totalReviews,
    lapses = lapses,
)

private fun SrsCard.toSchedule(): SrsCardSchedule = SrsCardSchedule(
    id = id,
    repetitions = repetitions,
    intervalDays = intervalDays,
    easeFactor = easeFactor,
    nextReviewEpochDay = nextReviewEpochDay,
    totalReviews = totalReviews,
    lapses = lapses,
)

private fun ContentPackEntity.toDomain(): ContentPack = ContentPack(
    id = id,
    title = title,
    description = description,
    cefrLevel = CefrLevel.valueOf(cefrLevel),
    version = version,
    assetFileName = assetFileName,
    sizeKb = sizeKb,
    isBundledCore = isBundledCore,
    installState = PackInstallState.valueOf(installState),
    progressPercent = progressPercent,
    sha256 = sha256,
)

/** The row to keep when a call is saved again. What the day already got for the call is never taken back. */
private fun CallSessionEntity.savedAfter(stored: CallSessionEntity?): CallSessionEntity = when {
    stored == null -> this
    userTurns < stored.userTurns -> stored
    else -> copy(epochDay = stored.epochDay, xpEarned = maxOf(xpEarned, stored.xpEarned))
}

private fun CallSessionEntity.speakingAttempts(): Int = userTurns.coerceAtLeast(1)

private fun CallSessionEntity.toDomain(): CallSessionRecord = CallSessionRecord(
    id = id,
    persona = CallPersona.entries.firstOrNull { it.name == persona } ?: CallPersona.KLARA,
    topicId = topicId,
    cefrLevel = CefrLevel.entries.firstOrNull { it.name == cefrLevel } ?: CefrLevel.A1,
    epochDay = epochDay,
    durationSeconds = durationSeconds,
    userTurns = userTurns,
    averagePronunciation = averagePronunciation,
    correctionsCount = correctionsCount,
    usedBlindListening = usedBlindListening,
    xpEarned = xpEarned,
    summary = summary,
)

private fun CallSessionRecord.toEntity(): CallSessionEntity = CallSessionEntity(
    id = id,
    persona = persona.name,
    topicId = topicId,
    cefrLevel = cefrLevel.name,
    epochDay = epochDay,
    durationSeconds = durationSeconds,
    userTurns = userTurns,
    averagePronunciation = averagePronunciation,
    correctionsCount = correctionsCount,
    usedBlindListening = usedBlindListening,
    xpEarned = xpEarned,
    summary = summary,
)

private fun LearnerMemoryFactEntity.toDomain(): LearnerMemoryFact = LearnerMemoryFact(
    id = id,
    category = category,
    factKey = factKey,
    factValue = factValue,
    sourceQuote = sourceQuote,
    updatedAtEpochDay = updatedAtEpochDay,
)

private fun LearnerMemoryFact.toEntity(): LearnerMemoryFactEntity = LearnerMemoryFactEntity(
    id = id,
    category = category,
    factKey = factKey,
    factValue = factValue,
    sourceQuote = sourceQuote,
    updatedAtEpochDay = updatedAtEpochDay,
)
