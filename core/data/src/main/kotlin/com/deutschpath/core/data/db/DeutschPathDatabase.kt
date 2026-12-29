package com.deutschpath.core.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        SectionEntity::class,
        UnitEntity::class,
        LessonEntity::class,
        ExerciseEntity::class,
        VocabEntity::class,
        GrammarGuideEntity::class,
        StoryEntity::class,
        SrsCardEntity::class,
        LessonCompletionEntity::class,
        StoryCompletionEntity::class,
        DailyActivityEntity::class,
        AchievementEntity::class,
        UserStatsEntity::class,
        ContentPackEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class DeutschPathDatabase : RoomDatabase() {
    abstract fun curriculumDao(): CurriculumDao
    abstract fun vocabDao(): VocabDao
    abstract fun srsDao(): SrsDao
    abstract fun progressDao(): ProgressDao
    abstract fun packDao(): PackDao
}
