package com.deutschpath.core.data.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.work.WorkManager
import com.deutschpath.core.data.db.CallMemoryDao
import com.deutschpath.core.data.db.CurriculumDao
import com.deutschpath.core.data.db.DeutschPathDatabase
import com.deutschpath.core.data.db.PackDao
import com.deutschpath.core.data.db.ProgressDao
import com.deutschpath.core.data.db.SrsDao
import com.deutschpath.core.data.db.VocabDao
import com.deutschpath.core.data.preferences.UserPreferencesRepositoryImpl
import com.deutschpath.core.data.repository.ContentPackRepositoryImpl
import com.deutschpath.core.data.repository.CurriculumRepositoryImpl
import com.deutschpath.core.data.repository.JsonProgressBackupRepositoryImpl
import com.deutschpath.core.data.repository.ProgressRepositoryImpl
import com.deutschpath.core.data.repository.SrsRepositoryImpl
import com.deutschpath.core.data.repository.VoiceCallRepositoryImpl
import com.deutschpath.core.data.workers.StudyReminderSchedulerImpl
import com.deutschpath.core.domain.call.ExplainMyAnswerUseCase
import com.deutschpath.core.domain.repository.ContentPackRepository
import com.deutschpath.core.domain.repository.CurriculumRepository
import com.deutschpath.core.domain.repository.ProgressBackupRepository
import com.deutschpath.core.domain.repository.ProgressRepository
import com.deutschpath.core.domain.repository.SrsRepository
import com.deutschpath.core.domain.repository.StudyReminderScheduler
import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.domain.repository.VoiceCallRepository
import com.deutschpath.core.domain.usecase.CompleteLessonUseCase
import com.deutschpath.core.domain.usecase.ComputeCefrEstimateUseCase
import com.deutschpath.core.domain.usecase.ComputeDailyQuestsUseCase
import com.deutschpath.core.domain.usecase.EvaluateAchievementsUseCase
import com.deutschpath.core.domain.usecase.EvaluateExerciseAnswerUseCase
import com.deutschpath.core.domain.usecase.EvaluateSpeechAttemptUseCase
import com.deutschpath.core.domain.usecase.ExportBackupUseCase
import com.deutschpath.core.domain.usecase.GetDueReviewCardsUseCase
import com.deutschpath.core.domain.usecase.GetReviewAdviceUseCase
import com.deutschpath.core.domain.usecase.GetRoadmapUseCase
import com.deutschpath.core.domain.usecase.ImportBackupUseCase
import com.deutschpath.core.domain.usecase.SubmitSrsReviewUseCase
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.Json

private val Context.deutschPathDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "deutschpath_preferences",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

@Module
@InstallIn(SingletonComponent::class)
abstract class DataBindingsModule {
    @Binds
    abstract fun bindCurriculumRepository(impl: CurriculumRepositoryImpl): CurriculumRepository

    @Binds
    abstract fun bindProgressRepository(impl: ProgressRepositoryImpl): ProgressRepository

    @Binds
    abstract fun bindSrsRepository(impl: SrsRepositoryImpl): SrsRepository

    @Binds
    abstract fun bindContentPackRepository(impl: ContentPackRepositoryImpl): ContentPackRepository

    @Binds
    abstract fun bindUserPreferencesRepository(
        impl: UserPreferencesRepositoryImpl,
    ): UserPreferencesRepository

    @Binds
    abstract fun bindBackupRepository(impl: JsonProgressBackupRepositoryImpl): ProgressBackupRepository

    @Binds
    abstract fun bindVoiceCallRepository(impl: VoiceCallRepositoryImpl): VoiceCallRepository

    @Binds
    abstract fun bindStudyReminderScheduler(impl: StudyReminderSchedulerImpl): StudyReminderScheduler
}

@Module
@InstallIn(SingletonComponent::class)
object DataProvidesModule {
    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
        coerceInputValues = true
    }

    @Provides
    @DefaultDispatcher
    fun provideDefaultDispatcher(): CoroutineDispatcher = Dispatchers.Default

    fun createDatabase(context: Context, name: String = "deutschpath.db"): DeutschPathDatabase =
        Room.databaseBuilder(
            context,
            DeutschPathDatabase::class.java,
            name,
        )
            .addMigrations(
                DeutschPathDatabase.MIGRATION_1_2,
                DeutschPathDatabase.MIGRATION_2_3,
                DeutschPathDatabase.MIGRATION_3_4,
                DeutschPathDatabase.MIGRATION_4_5,
            )
            // Single-file DB avoids omitting -wal/-shm sidecars during Android Auto Backup.
            .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
            .build()

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): DeutschPathDatabase =
        createDatabase(context)

    @Provides
    fun provideCurriculumDao(db: DeutschPathDatabase): CurriculumDao = db.curriculumDao()

    @Provides
    fun provideVocabDao(db: DeutschPathDatabase): VocabDao = db.vocabDao()

    @Provides
    fun provideSrsDao(db: DeutschPathDatabase): SrsDao = db.srsDao()

    @Provides
    fun provideProgressDao(db: DeutschPathDatabase): ProgressDao = db.progressDao()

    @Provides
    fun providePackDao(db: DeutschPathDatabase): PackDao = db.packDao()

    @Provides
    fun provideCallMemoryDao(db: DeutschPathDatabase): CallMemoryDao = db.callMemoryDao()

    @Provides
    @Singleton
    fun provideDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        context.deutschPathDataStore

    @Provides
    @Singleton
    fun provideWorkManager(@ApplicationContext context: Context): WorkManager =
        WorkManager.getInstance(context)

    @Provides
    fun provideGetRoadmapUseCase(repo: CurriculumRepository) = GetRoadmapUseCase(repo)

    @Provides
    fun provideEvaluateExerciseAnswerUseCase() = EvaluateExerciseAnswerUseCase()

    @Provides
    fun provideEvaluateAchievementsUseCase() = EvaluateAchievementsUseCase()

    @Provides
    fun provideCompleteLessonUseCase(
        curriculumRepo: CurriculumRepository,
        progressRepo: ProgressRepository,
        srsRepo: SrsRepository,
        achievementsUseCase: EvaluateAchievementsUseCase,
    ) = CompleteLessonUseCase(curriculumRepo, progressRepo, srsRepo, achievementsUseCase)

    @Provides
    fun provideGetDueReviewCardsUseCase(srsRepo: SrsRepository) = GetDueReviewCardsUseCase(srsRepo)

    @Provides
    fun provideSubmitSrsReviewUseCase(
        srsRepo: SrsRepository,
        progressRepo: ProgressRepository,
    ) = SubmitSrsReviewUseCase(srsRepo, progressRepo)

    @Provides
    fun provideEvaluateSpeechAttemptUseCase(
        progressRepo: ProgressRepository,
    ) = EvaluateSpeechAttemptUseCase(progressRepository = progressRepo)

    @Provides
    fun provideComputeCefrEstimateUseCase() = ComputeCefrEstimateUseCase()

    @Provides
    fun provideExportBackupUseCase(repo: ProgressBackupRepository) = ExportBackupUseCase(repo)

    @Provides
    fun provideImportBackupUseCase(repo: ProgressBackupRepository) = ImportBackupUseCase(repo)

    @Provides
    fun provideGetReviewAdviceUseCase() = GetReviewAdviceUseCase()

    @Provides
    fun provideComputeDailyQuestsUseCase() = ComputeDailyQuestsUseCase()

    @Provides
    fun provideExplainMyAnswerUseCase() = ExplainMyAnswerUseCase()
}
