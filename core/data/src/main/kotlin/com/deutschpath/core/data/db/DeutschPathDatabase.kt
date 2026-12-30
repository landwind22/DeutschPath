package com.deutschpath.core.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        SectionEntity::class,
        UnitEntity::class,
        LessonEntity::class,
        ExerciseEntity::class,
        VocabEntity::class,
        GrammarGuideEntity::class,
        StoryEntity::class,
        RadioEpisodeEntity::class,
        VideoLessonEntity::class,
        SrsCardEntity::class,
        LessonCompletionEntity::class,
        StoryCompletionEntity::class,
        RadioCompletionEntity::class,
        VideoCompletionEntity::class,
        QuestClaimEntity::class,
        DailyActivityEntity::class,
        AchievementEntity::class,
        UserStatsEntity::class,
        ContentPackEntity::class,
        CallSessionEntity::class,
        LearnerMemoryFactEntity::class,
    ],
    version = 4,
    exportSchema = true,
)
abstract class DeutschPathDatabase : RoomDatabase() {
    abstract fun curriculumDao(): CurriculumDao
    abstract fun vocabDao(): VocabDao
    abstract fun srsDao(): SrsDao
    abstract fun progressDao(): ProgressDao
    abstract fun packDao(): PackDao
    abstract fun callMemoryDao(): CallMemoryDao

    companion object {
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `units` ADD COLUMN `radioId` TEXT")
                db.execSQL("ALTER TABLE `units` ADD COLUMN `videoId` TEXT")
                db.execSQL("ALTER TABLE `units` ADD COLUMN `roleplayId` TEXT")
                db.execSQL("ALTER TABLE `stories` ADD COLUMN `packId` TEXT NOT NULL DEFAULT 'pack_a1_core'")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_stories_packId` ON `stories` (`packId`)")
                db.execSQL("ALTER TABLE `user_stats` ADD COLUMN `matchBlitzBestScore` INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `radio_episodes` (`id` TEXT NOT NULL, `unitId` TEXT NOT NULL, `packId` TEXT NOT NULL, `payloadJson` TEXT NOT NULL, PRIMARY KEY(`id`))",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_radio_episodes_unitId` ON `radio_episodes` (`unitId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_radio_episodes_packId` ON `radio_episodes` (`packId`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `video_lessons` (`id` TEXT NOT NULL, `unitId` TEXT NOT NULL, `packId` TEXT NOT NULL, `payloadJson` TEXT NOT NULL, PRIMARY KEY(`id`))",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_video_lessons_unitId` ON `video_lessons` (`unitId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_video_lessons_packId` ON `video_lessons` (`packId`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `radio_completions` (`episodeId` TEXT NOT NULL, `completedCount` INTEGER NOT NULL, `lastCompletedEpochDay` INTEGER NOT NULL, PRIMARY KEY(`episodeId`))",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `video_completions` (`videoId` TEXT NOT NULL, `completedCount` INTEGER NOT NULL, `lastCompletedEpochDay` INTEGER NOT NULL, PRIMARY KEY(`videoId`))",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `quest_claims` (`questId` TEXT NOT NULL, `epochDay` INTEGER NOT NULL, `rewardXp` INTEGER NOT NULL, PRIMARY KEY(`questId`))",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_quest_claims_epochDay` ON `quest_claims` (`epochDay`)")
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `call_sessions` (`id` TEXT NOT NULL, `persona` TEXT NOT NULL, `topicId` TEXT NOT NULL, `cefrLevel` TEXT NOT NULL, `epochDay` INTEGER NOT NULL, `durationSeconds` INTEGER NOT NULL, `userTurns` INTEGER NOT NULL, `averagePronunciation` INTEGER NOT NULL, `correctionsCount` INTEGER NOT NULL, `usedBlindListening` INTEGER NOT NULL, `xpEarned` INTEGER NOT NULL, `summary` TEXT NOT NULL, PRIMARY KEY(`id`))",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_call_sessions_epochDay` ON `call_sessions` (`epochDay`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `learner_memory_facts` (`id` TEXT NOT NULL, `category` TEXT NOT NULL, `factKey` TEXT NOT NULL, `factValue` TEXT NOT NULL, `sourceQuote` TEXT NOT NULL, `updatedAtEpochDay` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_learner_memory_facts_factKey` ON `learner_memory_facts` (`factKey`)")
            }
        }

        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `user_stats` ADD COLUMN `streakFreezeAvailable` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `user_stats` ADD COLUMN `streakFreezeUsedEpochDaysCsv` TEXT NOT NULL DEFAULT ''")
            }
        }
    }
}
