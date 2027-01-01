package com.deutschpath.core.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CurriculumDao {
    @Query("SELECT * FROM sections ORDER BY orderIndex ASC")
    fun observeSections(): Flow<List<SectionEntity>>

    @Query("SELECT * FROM units ORDER BY orderIndex ASC")
    fun observeUnits(): Flow<List<UnitEntity>>

    @Query("SELECT * FROM units WHERE id = :unitId")
    fun observeUnit(unitId: String): Flow<UnitEntity?>

    @Query("SELECT * FROM lessons ORDER BY orderIndex ASC")
    fun observeAllLessons(): Flow<List<LessonEntity>>

    @Query("SELECT * FROM lessons ORDER BY orderIndex ASC")
    suspend fun getAllLessonsOnce(): List<LessonEntity>

    @Query(
        "SELECT lessons.id FROM lessons JOIN units ON units.id = lessons.unitId ORDER BY units.orderIndex ASC, lessons.orderIndex ASC",
    )
    suspend fun getLessonIdsInPathOrderOnce(): List<String>

    @Query("SELECT * FROM lessons WHERE unitId = :unitId ORDER BY orderIndex ASC")
    fun observeLessonsForUnit(unitId: String): Flow<List<LessonEntity>>

    @Query("SELECT * FROM lessons WHERE id = :lessonId")
    fun observeLesson(lessonId: String): Flow<LessonEntity?>

    @Query("SELECT * FROM exercises WHERE lessonId = :lessonId ORDER BY orderIndex ASC")
    fun observeExercisesForLesson(lessonId: String): Flow<List<ExerciseEntity>>

    @Query("SELECT * FROM grammar_guides WHERE unitId = :unitId")
    fun observeGrammarGuide(unitId: String): Flow<GrammarGuideEntity?>

    @Query("SELECT * FROM stories ORDER BY id ASC")
    fun observeStories(): Flow<List<StoryEntity>>

    @Query("SELECT * FROM stories WHERE id = :storyId")
    fun observeStory(storyId: String): Flow<StoryEntity?>

    @Query("SELECT * FROM radio_episodes ORDER BY id ASC")
    fun observeRadioEpisodes(): Flow<List<RadioEpisodeEntity>>

    @Query("SELECT * FROM radio_episodes WHERE id = :episodeId")
    fun observeRadioEpisode(episodeId: String): Flow<RadioEpisodeEntity?>

    @Query("SELECT * FROM video_lessons ORDER BY id ASC")
    fun observeVideoLessons(): Flow<List<VideoLessonEntity>>

    @Query("SELECT * FROM video_lessons WHERE id = :videoId")
    fun observeVideoLesson(videoId: String): Flow<VideoLessonEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSections(items: List<SectionEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertUnits(items: List<UnitEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLessons(items: List<LessonEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExercises(items: List<ExerciseEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGrammarGuides(items: List<GrammarGuideEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStories(items: List<StoryEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRadioEpisodes(items: List<RadioEpisodeEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVideoLessons(items: List<VideoLessonEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVocabulary(items: List<VocabEntity>)

    @Query("DELETE FROM units WHERE packId = :packId")
    suspend fun deleteUnitsByPack(packId: String)

    @Query("DELETE FROM stories WHERE packId = :packId")
    suspend fun deleteStoriesByPack(packId: String)

    @Query("DELETE FROM radio_episodes WHERE packId = :packId")
    suspend fun deleteRadioByPack(packId: String)

    @Query("DELETE FROM video_lessons WHERE packId = :packId")
    suspend fun deleteVideosByPack(packId: String)

    @Query("DELETE FROM sections WHERE id NOT IN (SELECT DISTINCT sectionId FROM units)")
    suspend fun deleteOrphanSections()

    @Query("DELETE FROM lessons WHERE unitId NOT IN (SELECT id FROM units)")
    suspend fun deleteOrphanLessons()

    @Query("DELETE FROM exercises WHERE lessonId NOT IN (SELECT id FROM lessons)")
    suspend fun deleteOrphanExercises()

    @Query("DELETE FROM vocabulary WHERE unitId NOT IN (SELECT id FROM units)")
    suspend fun deleteOrphanVocabulary()

    @Query("DELETE FROM grammar_guides WHERE unitId NOT IN (SELECT id FROM units)")
    suspend fun deleteOrphanGrammarGuides()

    /** Cards keep a copy of the word's text, so a corrected word must reach them. The review schedule stays as it is. */
    @Query(
        """
        UPDATE srs_cards SET
            frontGerman = (
                SELECT CASE v.article WHEN 'DER' THEN 'der ' WHEN 'DIE' THEN 'die ' WHEN 'DAS' THEN 'das ' ELSE '' END || v.german
                FROM vocabulary v WHERE v.id = srs_cards.vocabId
            ),
            backEnglish = (SELECT v.english FROM vocabulary v WHERE v.id = srs_cards.vocabId),
            ipa = (SELECT v.ipa FROM vocabulary v WHERE v.id = srs_cards.vocabId),
            article = (SELECT v.article FROM vocabulary v WHERE v.id = srs_cards.vocabId),
            exampleGerman = (SELECT v.exampleGerman FROM vocabulary v WHERE v.id = srs_cards.vocabId)
        WHERE vocabId IN (SELECT id FROM vocabulary)
        """,
    )
    suspend fun refreshSrsCardText()

    @Transaction
    suspend fun replacePackContent(
        packId: String,
        sections: List<SectionEntity>,
        units: List<UnitEntity>,
        lessons: List<LessonEntity>,
        exercises: List<ExerciseEntity>,
        vocabulary: List<VocabEntity>,
        grammarGuides: List<GrammarGuideEntity>,
        stories: List<StoryEntity>,
        radioEpisodes: List<RadioEpisodeEntity> = emptyList(),
        videoLessons: List<VideoLessonEntity> = emptyList(),
    ) {
        removePackContent(packId)
        if (sections.isNotEmpty()) upsertSections(sections)
        if (units.isNotEmpty()) upsertUnits(units)
        if (lessons.isNotEmpty()) upsertLessons(lessons)
        if (exercises.isNotEmpty()) upsertExercises(exercises)
        if (vocabulary.isNotEmpty()) upsertVocabulary(vocabulary)
        if (grammarGuides.isNotEmpty()) upsertGrammarGuides(grammarGuides)
        if (stories.isNotEmpty()) upsertStories(stories)
        if (radioEpisodes.isNotEmpty()) upsertRadioEpisodes(radioEpisodes)
        if (videoLessons.isNotEmpty()) upsertVideoLessons(videoLessons)
        refreshSrsCardText()
    }

    @Transaction
    suspend fun removePackContent(packId: String) {
        deleteUnitsByPack(packId)
        deleteStoriesByPack(packId)
        deleteRadioByPack(packId)
        deleteVideosByPack(packId)
        deleteOrphanSections()
        deleteOrphanLessons()
        deleteOrphanExercises()
        deleteOrphanVocabulary()
        deleteOrphanGrammarGuides()
    }
}

@Dao
interface VocabDao {
    @Query("SELECT * FROM vocabulary WHERE unitId = :unitId ORDER BY german COLLATE NOCASE ASC")
    fun observeForUnit(unitId: String): Flow<List<VocabEntity>>

    @Query("SELECT * FROM vocabulary ORDER BY german COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<VocabEntity>>

    @Query("SELECT * FROM vocabulary WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<String>): List<VocabEntity>

    @Query("SELECT COUNT(*) FROM vocabulary")
    fun observeCount(): Flow<Int>
}

/** What a review changes. The text stays out, because a pack upgrade can correct it while the card is on the screen. */
data class SrsCardSchedule(
    val id: String,
    val repetitions: Int,
    val intervalDays: Int,
    val easeFactor: Double,
    val nextReviewEpochDay: Long,
    val totalReviews: Int,
    val lapses: Int,
)

@Dao
interface SrsDao {
    /** Cards to relearn come last, so a card rated "Again" does not come straight back while others are waiting. */
    @Query(
        """
        SELECT * FROM srs_cards WHERE nextReviewEpochDay <= :todayEpochDay
        ORDER BY (intervalDays = 0 AND totalReviews > 0) ASC, nextReviewEpochDay ASC, lapses DESC
        """,
    )
    fun observeDueCards(todayEpochDay: Long): Flow<List<SrsCardEntity>>

    @Query("SELECT * FROM srs_cards ORDER BY nextReviewEpochDay ASC")
    fun observeAllCards(): Flow<List<SrsCardEntity>>

    @Query("SELECT * FROM srs_cards")
    suspend fun getAllCardsOnce(): List<SrsCardEntity>

    @Query("SELECT COUNT(*) FROM srs_cards")
    suspend fun countCards(): Int

    @Query("SELECT COUNT(*) FROM srs_cards WHERE intervalDays >= :minIntervalDays")
    fun observeCountWithInterval(minIntervalDays: Int): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnoreAll(cards: List<SrsCardEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(card: SrsCardEntity)

    @Update(entity = SrsCardEntity::class)
    suspend fun updateSchedule(schedule: SrsCardSchedule)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(cards: List<SrsCardEntity>)

    @Query("DELETE FROM srs_cards")
    suspend fun clearAll()
}

@Dao
interface ProgressDao {
    @Query("SELECT * FROM lesson_completions")
    fun observeCompletions(): Flow<List<LessonCompletionEntity>>

    @Query("SELECT * FROM lesson_completions")
    suspend fun getCompletionsOnce(): List<LessonCompletionEntity>

    @Query("SELECT * FROM lesson_completions WHERE lessonId = :lessonId")
    suspend fun getCompletion(lessonId: String): LessonCompletionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCompletion(entity: LessonCompletionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCompletions(items: List<LessonCompletionEntity>)

    @Query("DELETE FROM lesson_completions")
    suspend fun clearCompletions()

    @Query("SELECT * FROM daily_activity ORDER BY epochDay DESC")
    fun observeDailyActivities(): Flow<List<DailyActivityEntity>>

    @Query("SELECT * FROM daily_activity ORDER BY epochDay DESC")
    suspend fun getDailyActivitiesOnce(): List<DailyActivityEntity>

    @Query("SELECT * FROM daily_activity WHERE epochDay = :epochDay")
    suspend fun getDailyActivity(epochDay: Long): DailyActivityEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDailyActivity(entity: DailyActivityEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDailyActivities(items: List<DailyActivityEntity>)

    @Query("DELETE FROM daily_activity")
    suspend fun clearDailyActivities()

    @Query("SELECT * FROM achievements")
    fun observeAchievements(): Flow<List<AchievementEntity>>

    @Query("SELECT * FROM achievements")
    suspend fun getAchievementsOnce(): List<AchievementEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAchievement(entity: AchievementEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAchievements(items: List<AchievementEntity>)

    @Query("DELETE FROM achievements")
    suspend fun clearAchievements()

    @Query("SELECT * FROM user_stats WHERE id = 0")
    fun observeUserStats(): Flow<UserStatsEntity?>

    @Query("SELECT * FROM user_stats WHERE id = 0")
    suspend fun getUserStatsOnce(): UserStatsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertUserStats(entity: UserStatsEntity)

    @Query("SELECT storyId FROM story_completions")
    fun observeCompletedStoryIds(): Flow<List<String>>

    @Query("SELECT * FROM story_completions")
    suspend fun getStoryCompletionsOnce(): List<StoryCompletionEntity>

    @Query("SELECT * FROM story_completions WHERE storyId = :storyId")
    suspend fun getStoryCompletion(storyId: String): StoryCompletionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStoryCompletion(entity: StoryCompletionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStoryCompletions(items: List<StoryCompletionEntity>)

    @Query("DELETE FROM story_completions")
    suspend fun clearStoryCompletions()

    @Query("SELECT episodeId FROM radio_completions")
    fun observeCompletedRadioIds(): Flow<List<String>>

    @Query("SELECT * FROM radio_completions")
    suspend fun getRadioCompletionsOnce(): List<RadioCompletionEntity>

    @Query("SELECT * FROM radio_completions WHERE episodeId = :episodeId")
    suspend fun getRadioCompletion(episodeId: String): RadioCompletionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRadioCompletion(entity: RadioCompletionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRadioCompletions(items: List<RadioCompletionEntity>)

    @Query("DELETE FROM radio_completions")
    suspend fun clearRadioCompletions()

    @Query("SELECT videoId FROM video_completions")
    fun observeCompletedVideoIds(): Flow<List<String>>

    @Query("SELECT * FROM video_completions")
    suspend fun getVideoCompletionsOnce(): List<VideoCompletionEntity>

    @Query("SELECT * FROM video_completions WHERE videoId = :videoId")
    suspend fun getVideoCompletion(videoId: String): VideoCompletionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVideoCompletion(entity: VideoCompletionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVideoCompletions(items: List<VideoCompletionEntity>)

    @Query("DELETE FROM video_completions")
    suspend fun clearVideoCompletions()

    @Query("SELECT scenarioId FROM roleplay_completions")
    fun observeCompletedRoleplayIds(): Flow<List<String>>

    @Query("SELECT * FROM roleplay_completions")
    suspend fun getRoleplayCompletionsOnce(): List<RoleplayCompletionEntity>

    @Query("SELECT * FROM roleplay_completions WHERE scenarioId = :scenarioId")
    suspend fun getRoleplayCompletion(scenarioId: String): RoleplayCompletionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRoleplayCompletion(entity: RoleplayCompletionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRoleplayCompletions(items: List<RoleplayCompletionEntity>)

    @Query("DELETE FROM roleplay_completions")
    suspend fun clearRoleplayCompletions()

    @Query("SELECT questId FROM quest_claims WHERE epochDay = :epochDay")
    fun observeClaimedQuestIds(epochDay: Long): Flow<List<String>>

    @Query("SELECT questId FROM quest_claims")
    fun observeAllClaimedQuestIds(): Flow<List<String>>

    @Query("SELECT * FROM quest_claims")
    suspend fun getQuestClaimsOnce(): List<QuestClaimEntity>

    @Query("SELECT * FROM quest_claims WHERE questId = :questId")
    suspend fun getQuestClaim(questId: String): QuestClaimEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertQuestClaimIgnore(entity: QuestClaimEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertQuestClaims(items: List<QuestClaimEntity>)

    @Query("DELETE FROM quest_claims")
    suspend fun clearQuestClaims()
}

@Dao
interface PackDao {
    @Query("SELECT * FROM content_packs ORDER BY isBundledCore DESC, id ASC")
    fun observePacks(): Flow<List<ContentPackEntity>>

    @Query("SELECT * FROM content_packs WHERE id = :packId")
    suspend fun getPack(packId: String): ContentPackEntity?

    @Query("SELECT * FROM content_packs")
    suspend fun getAllPacksOnce(): List<ContentPackEntity>

    @Query(
        """
        SELECT EXISTS(SELECT 1 FROM units WHERE packId = :packId)
            OR EXISTS(SELECT 1 FROM stories WHERE packId = :packId)
            OR EXISTS(SELECT 1 FROM radio_episodes WHERE packId = :packId)
            OR EXISTS(SELECT 1 FROM video_lessons WHERE packId = :packId)
        """,
    )
    suspend fun hasContent(packId: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPack(pack: ContentPackEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnorePacks(packs: List<ContentPackEntity>)

    @Query("UPDATE content_packs SET installState = :state, progressPercent = :progress, sha256 = COALESCE(:sha256, sha256) WHERE id = :packId")
    suspend fun updatePackState(packId: String, state: String, progress: Int, sha256: String? = null)

    @Query("UPDATE content_packs SET title = :title, description = :description, version = :version, sizeKb = :sizeKb WHERE id = :packId")
    suspend fun updatePackMetadata(packId: String, title: String, description: String, version: Int, sizeKb: Int)
}

/** The calls of one day. */
data class CallDayTotals(
    val epochDay: Long,
    val callCount: Int,
    val blindCallCount: Int,
    val durationSeconds: Long,
)

@Dao
interface CallMemoryDao {
    @Query(
        """
        SELECT epochDay, COUNT(*) AS callCount, SUM(usedBlindListening) AS blindCallCount, SUM(durationSeconds) AS durationSeconds
        FROM call_sessions GROUP BY epochDay
        """,
    )
    fun observeCallDayTotals(): Flow<List<CallDayTotals>>

    @Query("SELECT * FROM call_sessions ORDER BY epochDay DESC, id DESC")
    fun observeCallSessions(): Flow<List<CallSessionEntity>>

    @Query("SELECT * FROM call_sessions ORDER BY epochDay DESC, id DESC")
    suspend fun getCallSessionsOnce(): List<CallSessionEntity>

    @Query("SELECT * FROM call_sessions WHERE id = :sessionId")
    suspend fun getCallSession(sessionId: String): CallSessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCallSession(entity: CallSessionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCallSessions(items: List<CallSessionEntity>)

    @Query("DELETE FROM call_sessions")
    suspend fun clearCallSessions()

    @Query("SELECT * FROM learner_memory_facts ORDER BY updatedAtEpochDay DESC, factKey ASC")
    fun observeMemoryFacts(): Flow<List<LearnerMemoryFactEntity>>

    @Query("SELECT * FROM learner_memory_facts ORDER BY updatedAtEpochDay DESC, factKey ASC")
    suspend fun getMemoryFactsOnce(): List<LearnerMemoryFactEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMemoryFacts(items: List<LearnerMemoryFactEntity>)

    @Query("DELETE FROM learner_memory_facts WHERE id = :factId")
    suspend fun deleteMemoryFact(factId: String)

    @Query("DELETE FROM learner_memory_facts WHERE id NOT IN (SELECT id FROM learner_memory_facts ORDER BY updatedAtEpochDay DESC, factKey ASC LIMIT :maxFacts)")
    suspend fun trimMemoryFacts(maxFacts: Int)

    @Query("DELETE FROM learner_memory_facts")
    suspend fun clearMemoryFacts()
}
