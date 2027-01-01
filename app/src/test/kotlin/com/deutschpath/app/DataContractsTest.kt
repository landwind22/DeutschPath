package com.deutschpath.app

import android.content.Context
import android.database.SQLException
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.deutschpath.core.data.db.DeutschPathDatabase
import com.deutschpath.core.data.db.ExerciseEntity
import com.deutschpath.core.data.db.LessonEntity
import com.deutschpath.core.data.db.VocabEntity
import com.deutschpath.core.data.di.DataProvidesModule
import com.deutschpath.core.data.packs.ContentPackIngestor
import com.deutschpath.core.data.packs.DatabaseSeeder
import com.deutschpath.core.data.repository.CurriculumRepositoryImpl
import com.deutschpath.core.data.repository.JsonProgressBackupRepositoryImpl
import com.deutschpath.core.data.repository.ProgressRepositoryImpl
import com.deutschpath.core.data.repository.SrsRepositoryImpl
import com.deutschpath.core.data.repository.VoiceCallRepositoryImpl
import com.deutschpath.core.domain.repository.ContentPackRepository
import com.deutschpath.core.domain.repository.ProgressRepository
import com.deutschpath.core.domain.repository.StudyReminderScheduler
import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.domain.usecase.CompleteLessonUseCase
import com.deutschpath.core.domain.usecase.EvaluateAchievementsUseCase
import com.deutschpath.core.domain.usecase.LessonCompletion
import com.deutschpath.core.domain.usecase.SubmitSrsReviewUseCase
import com.deutschpath.core.model.AchievementId
import com.deutschpath.core.model.CallPersona
import com.deutschpath.core.model.CallSessionRecord
import com.deutschpath.core.model.CefrLevel
import com.deutschpath.core.model.ContentPack
import com.deutschpath.core.model.DailyActivity
import com.deutschpath.core.model.Exercise
import com.deutschpath.core.model.GrammaticalGender
import com.deutschpath.core.model.LearnerMemoryFact
import com.deutschpath.core.model.LessonType
import com.deutschpath.core.model.ReviewRating
import com.deutschpath.core.model.SrsCard
import com.deutschpath.core.model.UserPreferences
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Saving the same thing twice, or half of it, must not cost or pay the learner anything. Runs on the real database. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class DataContractsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val db: DeutschPathDatabase = DataProvidesModule.createDatabase(context, DB_NAME)
    private val json = DataProvidesModule.provideJson()
    private val progress = ProgressRepositoryImpl(db, db.progressDao(), db.srsDao(), db.vocabDao(), db.callMemoryDao())
    private val cards = SrsRepositoryImpl(db, db.srsDao(), db.vocabDao())
    private val calls = VoiceCallRepositoryImpl(db, db.callMemoryDao(), db.progressDao(), db.srsDao())
    private val curriculum = CurriculumRepositoryImpl(
        db.curriculumDao(),
        db.vocabDao(),
        db.progressDao(),
        db.packDao(),
        DatabaseSeeder(db.packDao(), ContentPackIngestor(context, db.curriculumDao(), db.packDao(), json)),
        json,
    )

    @After
    fun closeDatabase() {
        db.close()
        context.deleteDatabase(DB_NAME)
    }

    // Calls

    @Test
    fun `a call saved again with more turns ends like one save of the longer call`() = runBlocking {
        calls.recordCallSession(longCall, listOf(name, home))
        val savedOnce = everythingSaved()
        assertEquals(listOf(day(YESTERDAY, xp = 32, speaking = 3)), progress.observeDailyActivities().first())
        progress.resetAllProgress()

        val shortCall = longCall.copy(userTurns = 1, xpEarned = 24, durationSeconds = 20, summary = "1 turn")
        assertTrue(AchievementId.FIRST_VIDEO_CALL in calls.recordCallSession(shortCall, listOf(name)))
        val afterMidnight = longCall.copy(epochDay = TODAY)
        assertEquals(emptyList<AchievementId>(), calls.recordCallSession(afterMidnight, listOf(name, home)))
        assertEquals(savedOnce, everythingSaved())

        calls.recordCallSession(afterMidnight, listOf(name, home))
        assertEquals("a retry of the last save", savedOnce, everythingSaved())
    }

    @Test
    fun `an old save of a call that arrives late changes nothing`() = runBlocking {
        calls.recordCallSession(longCall, listOf(name))
        val saved = everythingSaved()

        val oldSave = longCall.copy(userTurns = 1, xpEarned = 24, durationSeconds = 20, averagePronunciation = 70, summary = "1 turn")
        calls.recordCallSession(oldSave, listOf(name))

        assertEquals(saved, everythingSaved())
    }

    @Test
    fun `showing the German text later in a call takes back no xp and pays none twice`() = runBlocking {
        val hidden = longCall.copy(userTurns = 1, xpEarned = 34, usedBlindListening = true)
        calls.recordCallSession(hidden, emptyList())
        calls.recordCallSession(hidden.copy(userTurns = 2, xpEarned = 28, usedBlindListening = false), emptyList())
        assertEquals(listOf(day(YESTERDAY, xp = 34, speaking = 2)), progress.observeDailyActivities().first())
        assertEquals(34, calls.observeCallSessions().first().single().xpEarned)

        calls.recordCallSession(hidden.copy(userTurns = 4, xpEarned = 36, usedBlindListening = false), emptyList())
        assertEquals(listOf(day(YESTERDAY, xp = 36, speaking = 4)), progress.observeDailyActivities().first())
    }

    @Test
    fun `each save of a call returns only the achievements that it unlocked`() = runBlocking {
        assertEquals(listOf(AchievementId.FIRST_VIDEO_CALL), calls.recordCallSession(longCall, emptyList()))

        val clearer = longCall.copy(userTurns = 4, xpEarned = 36, averagePronunciation = 92)
        assertEquals(listOf(AchievementId.FIRST_SPEAKING_90), calls.recordCallSession(clearer, emptyList()))
        assertEquals(emptyList<AchievementId>(), calls.recordCallSession(clearer, emptyList()))
    }

    @Test
    fun `two different calls both count`() = runBlocking {
        calls.recordCallSession(longCall, emptyList())
        calls.recordCallSession(longCall.copy(id = "call_2"), emptyList())

        assertEquals(listOf(day(YESTERDAY, xp = 64, speaking = 6)), progress.observeDailyActivities().first())
        assertEquals(2, progress.observeUserProgress().first().totalCallsCompleted)
    }

    private suspend fun everythingSaved(): List<Any> = listOf(
        calls.observeCallSessions().first(),
        calls.observeMemoryFacts().first(),
        progress.observeDailyActivities().first(),
        progress.observeAchievements().first(),
        progress.observeUserProgress().first(),
    )

    // Lessons

    @Test
    fun `a lesson that was saved before the process died is not saved again`() = runBlocking {
        storeLesson()
        val countAtStart = progress.lessonCompletedCount(LESSON_ID)

        val first = finishLesson(countAtStart)
        val cardsAfterFirst = cards.observeAllCards().first()
        val second = finishLesson(countAtStart, todayEpochDay = TODAY + 1)

        assertEquals(30, first.xpEarned)
        assertTrue(AchievementId.FIRST_LESSON in first.newlyUnlocked)
        assertEquals(first, second)
        assertEquals(listOf(day(TODAY, xp = 30, lessons = 1)), progress.observeDailyActivities().first())
        assertEquals(1, progress.lessonCompletedCount(LESSON_ID))
        assertEquals(cardsAfterFirst, cards.observeAllCards().first())
    }

    @Test
    fun `a lesson that could not be saved pays the full reward on the next try`() = runBlocking {
        storeLesson()
        val countAtStart = progress.lessonCompletedCount(LESSON_ID)

        failingWrites("daily_activity") { finishLesson(countAtStart) }
        assertEquals(0, progress.lessonCompletedCount(LESSON_ID))

        assertEquals(30, finishLesson(countAtStart).xpEarned)
        assertEquals(listOf(day(TODAY, xp = 30, lessons = 1)), progress.observeDailyActivities().first())
        assertEquals("missed once", 1, cards.observeAllCards().first().single { it.vocabId == MISSED_WORD }.lapses)
    }

    @Test
    fun `a lesson that is opened again counts again and pays the replay reward`() = runBlocking {
        storeLesson()
        finishLesson(progress.lessonCompletedCount(LESSON_ID))

        val replay = finishLesson(progress.lessonCompletedCount(LESSON_ID))

        assertEquals(ProgressRepository.REPLAY_LESSON_XP, replay.xpEarned)
        assertEquals(2, progress.lessonCompletedCount(LESSON_ID))
        assertEquals(listOf(day(TODAY, xp = 35, lessons = 2)), progress.observeDailyActivities().first())
    }

    /** A lesson with two words. The learner already knows [MISSED_WORD] and gets it wrong in the lesson. */
    private suspend fun storeLesson() {
        val exercise: Exercise = Exercise.MultipleChoice(
            id = "e1",
            lessonId = LESSON_ID,
            prompt = "",
            grammarHint = "",
            relatedVocabIds = listOf("v_tee", MISSED_WORD),
            options = listOf("a", "b"),
            correctIndex = 0,
        )
        db.curriculumDao().upsertLessons(listOf(LessonEntity(LESSON_ID, "unit_3", "Café", LessonType.VOCABULARY.name, 1, 20, 4)))
        db.curriculumDao().upsertExercises(listOf(ExerciseEntity("e1", LESSON_ID, 1, json.encodeToString(Exercise.serializer(), exercise))))
        db.curriculumDao().upsertVocabulary(listOf(word("v_tee", "Tee"), word(MISSED_WORD, "Kaffee")))
        cards.insertCardIgnore(knownCard)
    }

    private fun word(id: String, german: String, example: String = "") =
        VocabEntity(id, "unit_3", german, "DER", null, german, "", "noun", example, "", null)

    private suspend fun finishLesson(completedCountAtStart: Int, todayEpochDay: Long = TODAY): LessonCompletion =
        CompleteLessonUseCase(curriculum, progress, cards, EvaluateAchievementsUseCase())(
            unitId = "unit_3",
            lessonId = LESSON_ID,
            scorePercent = 90,
            baseXp = 20,
            missedVocabIds = setOf(MISSED_WORD),
            todayEpochDay = todayEpochDay,
            streakAtStart = 0,
            unlockedAtStart = emptySet(),
            completedCountAtStart = completedCountAtStart,
        )

    // Radio

    @Test
    fun `a radio episode and its listening award are saved together or not at all`() = runBlocking {
        val listenBlind = suspend { progress.recordRadioCompletion("radio_1", xpEarned = 25, epochDay = TODAY, usedBlindListening = true) }

        failingWrites("achievements", onlyId = AchievementId.BLIND_LISTENER.name) { listenBlind() }
        assertEquals(emptySet<String>(), progress.observeCompletedRadioIds().first())

        listenBlind()
        assertTrue(isUnlocked(AchievementId.BLIND_LISTENER))
        assertEquals(1, db.progressDao().getRadioCompletion("radio_1")?.completedCount)
        assertEquals(listOf(day(TODAY, xp = 25, speaking = 1)), progress.observeDailyActivities().first())
    }

    @Test
    fun `reading along with a radio episode does not earn the listening award`() = runBlocking {
        progress.recordRadioCompletion("radio_1", xpEarned = 25, epochDay = TODAY)

        assertTrue(isUnlocked(AchievementId.FIRST_RADIO))
        assertFalse(isUnlocked(AchievementId.BLIND_LISTENER))
    }

    @Test
    fun `a repeat pays less, and the caller is told what was paid`() = runBlocking {
        val complete = listOf<suspend () -> Int>(
            { progress.recordStoryCompletion("story_1", xpEarned = 25, epochDay = TODAY) },
            { progress.recordRadioCompletion("radio_1", xpEarned = 25, epochDay = TODAY) },
            { progress.recordVideoCompletion("video_1", xpEarned = 25, epochDay = TODAY) },
        )

        assertEquals(listOf(25, 25, 25), complete.map { it() })
        assertEquals(listOf(5, 5, 5), complete.map { it() })
        assertEquals(90, progress.observeDailyActivities().first().single().xpEarned)
    }

    private suspend fun isUnlocked(id: AchievementId) = progress.observeAchievements().first().single { it.id == id }.isUnlocked

    // Reviews

    @Test
    fun `a review whose activity cannot be saved leaves the card where it was`() = runBlocking {
        val submit = SubmitSrsReviewUseCase(cards, progress)
        cards.insertCardIgnore(knownCard)

        failingWrites("daily_activity") { submit(knownCard, ReviewRating.GOOD, TODAY) }
        assertEquals(listOf(knownCard), cards.observeAllCards().first())

        val rated = submit(knownCard, ReviewRating.GOOD, TODAY)
        assertEquals(listOf(rated), cards.observeAllCards().first())
        assertEquals(listOf(day(TODAY, xp = 5, reviews = 1)), progress.observeDailyActivities().first())
    }

    @Test
    fun `a review keeps the card text that an upgrade corrected while the card was on screen`() = runBlocking {
        cards.insertCardIgnore(knownCard)
        db.curriculumDao().upsertVocabulary(listOf(word(MISSED_WORD, "Kaffee", example = "Der Kaffee ist heiß.")))
        db.curriculumDao().refreshSrsCardText()

        val rated = SubmitSrsReviewUseCase(cards, progress)(knownCard, ReviewRating.GOOD, TODAY)

        val saved = cards.observeAllCards().first().single()
        assertEquals("Der Kaffee ist heiß.", saved.exampleGerman)
        assertEquals(rated, saved.copy(exampleGerman = ""))
    }

    @Test
    fun `a forgotten card is saved and does not count`() = runBlocking {
        cards.insertCardIgnore(knownCard)

        val rated = SubmitSrsReviewUseCase(cards, progress)(knownCard, ReviewRating.AGAIN, TODAY)

        assertEquals(1, rated.lapses)
        assertEquals(listOf(rated), cards.observeAllCards().first())
        assertEquals(emptyList<DailyActivity>(), progress.observeDailyActivities().first())
    }

    // Backup

    @Test
    fun `an import that replaced the progress succeeds even when a pack cannot be installed`() = runBlocking {
        progress.recordPractice(xpEarned = 15, epochDay = TODAY)
        val exported = backups.exportBackup().copy(installedPackIds = listOf(OPTIONAL_PACK))
        progress.resetAllProgress()

        val result = backups.importBackupJson(json.encodeToString(exported))

        assertEquals(listOf(day(TODAY, xp = 15, reviews = 1)), progress.observeDailyActivities().first())
        assertEquals(listOf(OPTIONAL_PACK), requestedPacks)
        assertFalse(result.getOrThrow().packsRequested)
        assertTrue(result.getOrThrow().settingsRestored)
    }

    @Test
    fun `an import whose settings cannot be written restores the progress and says so`() = runBlocking {
        progress.recordPractice(xpEarned = 15, epochDay = TODAY)
        val exported = json.encodeToString(backups.exportBackup())
        progress.resetAllProgress()
        settingsFailure = IOException("disk full")

        val result = backups.importBackupJson(exported)

        assertEquals(listOf(day(TODAY, xp = 15, reviews = 1)), progress.observeDailyActivities().first())
        assertFalse(result.getOrThrow().settingsRestored)
    }

    @Test
    fun `a backup is not written with default settings when the saved ones cannot be read`() {
        settingsFailure = IOException("unreadable")

        assertThrows(IOException::class.java) { runBlocking { backups.exportBackup() } }
    }

    private var settingsFailure: IOException? = null

    private val requestedPacks = mutableListOf<String>()
    private val backups = JsonProgressBackupRepositoryImpl(
        database = db,
        curriculumDao = db.curriculumDao(),
        progressDao = db.progressDao(),
        srsDao = db.srsDao(),
        packDao = db.packDao(),
        callMemoryDao = db.callMemoryDao(),
        preferencesRepository = object : UserPreferencesRepository {
            override fun observePreferences(): Flow<UserPreferences> = flowOf(UserPreferences())
            override suspend fun savedPreferences(): UserPreferences = settingsFailure?.let { throw it } ?: UserPreferences()
            override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
                settingsFailure?.let { throw it }
            }
        },
        contentPackRepository = object : ContentPackRepository {
            override fun observePacks(): Flow<List<ContentPack>> = flowOf(emptyList())
            override suspend fun installPack(packId: String) {
                requestedPacks += packId
                error("disk full")
            }
            override suspend fun removePack(packId: String) = Unit
        },
        studyReminderScheduler = object : StudyReminderScheduler {
            override fun sync(preferences: UserPreferences) = Unit
            override fun syncOnStartup(preferences: UserPreferences) = Unit
            override fun scheduleNextAfterRun(preferences: UserPreferences) = Unit
            override fun cancel() = Unit
        },
        json = json,
    )

    /** Runs [write] while the database refuses new rows in [table], and expects it to fail. */
    private suspend fun failingWrites(table: String, onlyId: String? = null, write: suspend () -> Unit) {
        val sqlite = db.openHelper.writableDatabase
        val condition = onlyId?.let { "WHEN NEW.id = '$it'" }.orEmpty()
        sqlite.execSQL("CREATE TRIGGER disk_full BEFORE INSERT ON $table $condition BEGIN SELECT RAISE(ABORT, 'disk full'); END")
        val failure = runCatching { write() }.exceptionOrNull()
        sqlite.execSQL("DROP TRIGGER disk_full")
        assertTrue("expected the write to fail, but got $failure", failure is SQLException)
    }

    private companion object {
        const val DB_NAME = "data_contracts_test.db"
        const val LESSON_ID = "u3_l1"
        const val MISSED_WORD = "v_kaffee"
        const val OPTIONAL_PACK = "pack_a2_navigator"
        val TODAY = LocalDate.now().toEpochDay()
        val YESTERDAY = TODAY - 1

        val longCall = CallSessionRecord(
            id = "call_1",
            persona = CallPersona.KLARA,
            topicId = "berlin_cafe",
            cefrLevel = CefrLevel.A1,
            epochDay = YESTERDAY,
            durationSeconds = 75,
            userTurns = 3,
            averagePronunciation = 80,
            correctionsCount = 1,
            usedBlindListening = false,
            xpEarned = 32,
            summary = "3 turns",
        )

        fun day(epochDay: Long, xp: Int, lessons: Int = 0, reviews: Int = 0, speaking: Int = 0) =
            DailyActivity(epochDay, xp, lessons, reviews, speaking)

        val name = LearnerMemoryFact("mem_name", "profile", "name", "Maya", "Ich heiße Maya", YESTERDAY)
        val home = LearnerMemoryFact("mem_home", "profile", "home", "Berlin", "Ich wohne in Berlin", YESTERDAY)
        val knownCard = SrsCard(
            id = "srs_$MISSED_WORD",
            vocabId = MISSED_WORD,
            unitId = "unit_3",
            frontGerman = "der Kaffee",
            backEnglish = "Kaffee",
            ipa = "",
            article = GrammaticalGender.DER,
            exampleGerman = "",
            repetitions = 2,
            intervalDays = 6,
            nextReviewEpochDay = TODAY,
            totalReviews = 2,
        )
    }
}
