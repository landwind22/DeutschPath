package com.deutschpath.app

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.deutschpath.core.data.db.DeutschPathDatabase
import com.deutschpath.core.data.db.SrsCardEntity
import com.deutschpath.core.data.db.VocabEntity
import com.deutschpath.core.data.di.DataProvidesModule
import com.deutschpath.core.data.repository.JsonProgressBackupRepositoryImpl
import com.deutschpath.core.data.repository.SrsRepositoryImpl
import com.deutschpath.core.domain.repository.ContentPackRepository
import com.deutschpath.core.domain.repository.StudyReminderScheduler
import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.model.ContentPack
import com.deutschpath.core.model.UserPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Corrected words must reach the review cards and stay there. Runs on the real database. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ReviewCardTextTest {
    private val db: DeutschPathDatabase = DataProvidesModule.createDatabase(ApplicationProvider.getApplicationContext(), "card_text_test.db")
    private val cards = SrsRepositoryImpl(db, db.srsDao(), db.vocabDao())

    @After
    fun closeDatabase() {
        db.close()
        ApplicationProvider.getApplicationContext<android.content.Context>().deleteDatabase("card_text_test.db")
    }

    private suspend fun storeWord(example: String) = db.curriculumDao().upsertVocabulary(
        listOf(VocabEntity("v_regen", "unit_8", "Regen", "DER", null, "rain", "[ˈʁeːɡn̩]", "noun", example, "", null)),
    )

    private suspend fun storeCard() = db.srsDao().upsertAll(
        listOf(SrsCardEntity("srs_v_regen", "v_regen", "unit_8", "der Regen", "rain", "[ˈʁeːɡn̩]", "DER", OLD, 2, 6, 2.5, 100L, 2, 0)),
    )

    @Test
    fun `rating a card keeps the text that an upgrade corrected meanwhile`() = runBlocking {
        storeCard()
        val onScreen = cards.observeAllCards().first().single()
        storeWord(CORRECTED)
        db.curriculumDao().refreshSrsCardText()

        cards.saveCard(onScreen.copy(repetitions = 3, intervalDays = 15, nextReviewEpochDay = 115L, totalReviews = 3))

        val saved = cards.observeAllCards().first().single()
        assertEquals(CORRECTED, saved.exampleGerman)
        assertEquals(listOf(3, 15, 3), listOf(saved.repetitions, saved.intervalDays, saved.totalReviews))
        assertEquals(115L, saved.nextReviewEpochDay)
    }

    @Test
    fun `restoring an old backup keeps the corrected text and the backup's schedule`() = runBlocking {
        val backups = JsonProgressBackupRepositoryImpl(
            database = db,
            curriculumDao = db.curriculumDao(),
            progressDao = db.progressDao(),
            srsDao = db.srsDao(),
            packDao = db.packDao(),
            callMemoryDao = db.callMemoryDao(),
            preferencesRepository = object : UserPreferencesRepository {
                override fun observePreferences(): Flow<UserPreferences> = flowOf(UserPreferences())
                override suspend fun update(transform: (UserPreferences) -> UserPreferences) = Unit
            },
            contentPackRepository = object : ContentPackRepository {
                override fun observePacks(): Flow<List<ContentPack>> = flowOf(emptyList())
                override suspend fun installPack(packId: String) = Unit
                override suspend fun removePack(packId: String) = Unit
            },
            studyReminderScheduler = object : StudyReminderScheduler {
                override fun sync(preferences: UserPreferences) = Unit
                override fun syncOnStartup(preferences: UserPreferences) = Unit
                override fun scheduleNextAfterRun(preferences: UserPreferences) = Unit
                override fun cancel() = Unit
            },
            json = DataProvidesModule.provideJson(),
        )
        storeCard()
        val oldBackup = backups.exportBackupJson()
        storeWord(CORRECTED)

        backups.importBackupJson(oldBackup).getOrThrow()

        val restored = cards.observeAllCards().first().single()
        assertEquals(CORRECTED, restored.exampleGerman)
        assertEquals(listOf(2, 6), listOf(restored.repetitions, restored.intervalDays))
    }

    private companion object {
        const val OLD = "Es regnet schon wieder."
        const val CORRECTED = "Der Regen hört nicht auf."
    }
}
