package com.deutschpath.core.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "sections")
data class SectionEntity(
    @PrimaryKey val id: String,
    val title: String,
    val subtitle: String,
    val cefrLevel: String,
    val orderIndex: Int,
)

@Entity(
    tableName = "units",
    indices = [Index("sectionId"), Index("packId")],
)
data class UnitEntity(
    @PrimaryKey val id: String,
    val sectionId: String,
    val packId: String,
    val title: String,
    val titleGerman: String,
    val description: String,
    val cefrLevel: String,
    val orderIndex: Int,
    val iconKey: String,
    val objectivesJson: String,
    val hasGuidebook: Boolean,
    val storyId: String?,
    val radioId: String? = null,
    val videoId: String? = null,
    val roleplayId: String? = null,
)

@Entity(
    tableName = "lessons",
    indices = [Index("unitId")],
)
data class LessonEntity(
    @PrimaryKey val id: String,
    val unitId: String,
    val title: String,
    val type: String,
    val orderIndex: Int,
    val xpReward: Int,
    val estimatedMinutes: Int,
)

@Entity(
    tableName = "exercises",
    indices = [Index("lessonId")],
)
data class ExerciseEntity(
    @PrimaryKey val id: String,
    val lessonId: String,
    val orderIndex: Int,
    val payloadJson: String,
)

@Entity(
    tableName = "vocabulary",
    indices = [Index("unitId"), Index("german")],
)
data class VocabEntity(
    @PrimaryKey val id: String,
    val unitId: String,
    val german: String,
    val article: String,
    val plural: String?,
    val english: String,
    val ipa: String,
    val partOfSpeech: String,
    val exampleGerman: String,
    val exampleEnglish: String,
    val notes: String?,
)

@Entity(tableName = "grammar_guides")
data class GrammarGuideEntity(
    @PrimaryKey val unitId: String,
    val payloadJson: String,
)

@Entity(
    tableName = "stories",
    indices = [Index("unitId"), Index("packId")],
)
data class StoryEntity(
    @PrimaryKey val id: String,
    val unitId: String,
    @ColumnInfo(defaultValue = "'pack_a1_core'")
    val packId: String = "pack_a1_core",
    val payloadJson: String,
)

@Entity(
    tableName = "radio_episodes",
    indices = [Index("unitId"), Index("packId")],
)
data class RadioEpisodeEntity(
    @PrimaryKey val id: String,
    val unitId: String,
    val packId: String,
    val payloadJson: String,
)

@Entity(
    tableName = "video_lessons",
    indices = [Index("unitId"), Index("packId")],
)
data class VideoLessonEntity(
    @PrimaryKey val id: String,
    val unitId: String,
    val packId: String,
    val payloadJson: String,
)

@Entity(
    tableName = "srs_cards",
    indices = [
        Index(value = ["nextReviewEpochDay"]),
        Index(value = ["vocabId"], unique = true),
    ],
)
data class SrsCardEntity(
    @PrimaryKey val id: String,
    val vocabId: String,
    val unitId: String,
    val frontGerman: String,
    val backEnglish: String,
    val ipa: String,
    val article: String,
    val exampleGerman: String,
    val repetitions: Int,
    val intervalDays: Int,
    val easeFactor: Double,
    val nextReviewEpochDay: Long,
    val totalReviews: Int,
    val lapses: Int,
)

@Entity(tableName = "lesson_completions")
data class LessonCompletionEntity(
    @PrimaryKey val lessonId: String,
    val unitId: String,
    val bestScore: Int,
    val completedCount: Int,
    val lastCompletedEpochDay: Long,
)

@Entity(tableName = "daily_activity")
data class DailyActivityEntity(
    @PrimaryKey val epochDay: Long,
    val xpEarned: Int,
    val lessonsCompleted: Int,
    val reviewsCompleted: Int,
    val speakingAttempts: Int,
)

@Entity(tableName = "achievements")
data class AchievementEntity(
    @PrimaryKey val id: String,
    val unlockedAtEpochDay: Long,
)

@Entity(tableName = "user_stats")
data class UserStatsEntity(
    @PrimaryKey val id: Int = 0,
    val heartsRemaining: Int = 5,
    val bestSpeakingScore: Int = 0,
    val storiesCompleted: Int = 0,
    @ColumnInfo(defaultValue = "0")
    val matchBlitzBestScore: Int = 0,
    @ColumnInfo(defaultValue = "1")
    val streakFreezeAvailable: Boolean = true,
    @ColumnInfo(defaultValue = "''")
    val streakFreezeUsedEpochDaysCsv: String = "",
    val lastNewLessonId: String? = null,
)

@Entity(tableName = "story_completions")
data class StoryCompletionEntity(
    @PrimaryKey val storyId: String,
    val completedCount: Int,
    val lastCompletedEpochDay: Long,
)

@Entity(tableName = "radio_completions")
data class RadioCompletionEntity(
    @PrimaryKey val episodeId: String,
    val completedCount: Int,
    val lastCompletedEpochDay: Long,
)

@Entity(tableName = "video_completions")
data class VideoCompletionEntity(
    @PrimaryKey val videoId: String,
    val completedCount: Int,
    val lastCompletedEpochDay: Long,
)

@Entity(tableName = "roleplay_completions")
data class RoleplayCompletionEntity(
    @PrimaryKey val scenarioId: String,
    val completedCount: Int,
    val lastCompletedEpochDay: Long,
)

@Entity(
    tableName = "quest_claims",
    indices = [Index("epochDay")],
)
data class QuestClaimEntity(
    @PrimaryKey val questId: String,
    val epochDay: Long,
    val rewardXp: Int,
)

@Entity(tableName = "content_packs")
data class ContentPackEntity(
    @PrimaryKey val id: String,
    val title: String,
    val description: String,
    val cefrLevel: String,
    val version: Int,
    val assetFileName: String,
    val sizeKb: Int,
    val isBundledCore: Boolean,
    val installState: String,
    val progressPercent: Int,
    val sha256: String?,
)

@Entity(
    tableName = "call_sessions",
    indices = [Index("epochDay")],
)
data class CallSessionEntity(
    @PrimaryKey val id: String,
    val persona: String,
    val topicId: String,
    val cefrLevel: String,
    val epochDay: Long,
    val durationSeconds: Int,
    val userTurns: Int,
    val averagePronunciation: Int,
    val correctionsCount: Int,
    val usedBlindListening: Boolean,
    val xpEarned: Int,
    val summary: String,
)

@Entity(
    tableName = "learner_memory_facts",
    indices = [Index(value = ["factKey"], unique = true)],
)
data class LearnerMemoryFactEntity(
    @PrimaryKey val id: String,
    val category: String,
    val factKey: String,
    val factValue: String,
    val sourceQuote: String,
    val updatedAtEpochDay: Long,
)
