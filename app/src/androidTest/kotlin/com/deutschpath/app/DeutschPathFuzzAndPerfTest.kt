package com.deutschpath.app

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.deutschpath.core.data.db.QuestClaimEntity
import com.deutschpath.core.data.db.RadioCompletionEntity
import com.deutschpath.core.data.db.VideoCompletionEntity
import com.deutschpath.core.data.di.DataProvidesModule
import com.deutschpath.core.data.packs.ContentPackIngestor
import com.deutschpath.core.data.packs.DatabaseSeeder
import com.deutschpath.core.data.repository.CurriculumRepositoryImpl
import com.deutschpath.core.data.repository.JsonProgressBackupRepositoryImpl
import com.deutschpath.core.data.repository.ProgressRepositoryImpl
import com.deutschpath.core.domain.ai.RuleBasedGermanTutor
import com.deutschpath.core.domain.repository.ContentPackRepository
import com.deutschpath.core.domain.repository.CurriculumRepository
import com.deutschpath.core.domain.repository.ProgressBackupRepository
import com.deutschpath.core.domain.repository.StudyReminderScheduler
import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.domain.speech.GermanPronunciationScorer
import com.deutschpath.core.domain.srs.Sm2Scheduler
import com.deutschpath.core.model.ContentPack
import com.deutschpath.core.model.DeutschPathBackup
import com.deutschpath.core.model.GrammaticalGender
import com.deutschpath.core.model.ReviewRating
import com.deutschpath.core.model.SrsCard
import com.deutschpath.core.model.UserPreferences
import java.io.File
import java.util.Locale
import kotlin.random.Random
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

private enum class ExpectedRejection {
    SERIALIZATION,
    VALIDATION,
}

private class IsolatedTestDeps(
    val curriculumRepository: CurriculumRepository,
    val backupRepository: ProgressBackupRepository,
    val contentPackIngestor: ContentPackIngestor,
    val installedPackRequests: MutableList<String>,
    val queryJournalMode: () -> String,
)

@RunWith(AndroidJUnit4::class)
class DeutschPathFuzzAndPerfTest {
    private val noOpReminderScheduler = object : StudyReminderScheduler {
        override fun sync(preferences: UserPreferences) = Unit
        override fun syncOnStartup(preferences: UserPreferences) = Unit
        override fun scheduleNextAfterRun(preferences: UserPreferences) = Unit
        override fun cancel() = Unit
    }

    private val prodJson = DataProvidesModule.provideJson()

    private suspend fun <T> withIsolatedDeps(
        afterClose: (File) -> Unit = {},
        block: suspend (IsolatedTestDeps) -> T,
    ): T {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "deutschpath_test_${System.nanoTime()}.db"
        val dbFile = context.getDatabasePath(dbName)
        val db = DataProvidesModule.createDatabase(context, dbName)
        try {
            val result = try {
                val curriculumDao = db.curriculumDao()
                val vocabDao = db.vocabDao()
                val srsDao = db.srsDao()
                val progressDao = db.progressDao()
                val packDao = db.packDao()
                val ingestor = ContentPackIngestor(context, curriculumDao, packDao, prodJson)
                val seeder = DatabaseSeeder(packDao, ingestor)
                val curriculumRepo = CurriculumRepositoryImpl(
                    curriculumDao = curriculumDao,
                    vocabDao = vocabDao,
                    progressDao = progressDao,
                    packDao = packDao,
                    seeder = seeder,
                    json = prodJson,
                )
                val prefsFlow = MutableStateFlow(UserPreferences())
                val prefsRepo = object : UserPreferencesRepository {
                    override fun observePreferences(): Flow<UserPreferences> = prefsFlow
                    override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
                        prefsFlow.value = transform(prefsFlow.value)
                    }
                }
                val installedRequests = mutableListOf<String>()
                val stubPackRepo = object : ContentPackRepository {
                    override fun observePacks(): Flow<List<ContentPack>> = MutableStateFlow(emptyList())
                    override suspend fun installPack(packId: String) {
                        installedRequests.add(packId)
                    }
                    override suspend fun removePack(packId: String) = Unit
                }
                val backupRepo = JsonProgressBackupRepositoryImpl(
                    database = db,
                    curriculumDao = curriculumDao,
                    progressDao = progressDao,
                    srsDao = srsDao,
                    packDao = packDao,
                    callMemoryDao = db.callMemoryDao(),
                    preferencesRepository = prefsRepo,
                    contentPackRepository = stubPackRepo,
                    studyReminderScheduler = noOpReminderScheduler,
                    json = prodJson,
                )
                block(
                    IsolatedTestDeps(
                        curriculumRepository = curriculumRepo,
                        backupRepository = backupRepo,
                        contentPackIngestor = ingestor,
                        installedPackRequests = installedRequests,
                        queryJournalMode = {
                            db.openHelper.readableDatabase.query("PRAGMA journal_mode").use { c ->
                                check(c.moveToFirst())
                                c.getString(0).lowercase(Locale.ROOT)
                            }
                        },
                    ),
                )
            } finally {
                db.close()
            }
            afterClose(dbFile)
            return result
        } finally {
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun fuzz_backupImport_and_packIngestor_rejectHostilePayloads(): Unit = runBlocking {
        withIsolatedDeps { deps ->
            deps.curriculumRepository.ensureSeeded()
            val backupRepo = deps.backupRepository
            val ingestor = deps.contentPackIngestor

            val maxBytes = ProgressBackupRepository.MAX_BACKUP_BYTES
            val baseBackup = DeutschPathBackup(
                schemaVersion = DeutschPathBackup.CURRENT_SCHEMA_VERSION,
                exportedAtEpochMs = 1L,
                completedLessonIds = emptyList(),
                lessonBestScores = emptyMap(),
                dailyActivities = emptyList(),
                srsCards = emptyList(),
                unlockedAchievements = emptyList(),
                installedPackIds = emptyList(),
                preferences = UserPreferences(),
            )
            val invalidCases: List<Pair<String, ExpectedRejection>> = listOf(
                "" to ExpectedRejection.SERIALIZATION,
                "null" to ExpectedRejection.SERIALIZATION,
                "[]" to ExpectedRejection.SERIALIZATION,
                "{" to ExpectedRejection.SERIALIZATION,
                """{"schemaVersion": 1, "notJson": """ to ExpectedRejection.SERIALIZATION,
                ("[".repeat(200) + "]".repeat(200)) to ExpectedRejection.SERIALIZATION,
                """{"schemaVersion": "wrong-type"}""" to ExpectedRejection.SERIALIZATION,
                """{"schemaVersion":1,"exportedAtEpochMs":1,"completedLessonIds":[],"lessonBestScores":{},"dailyActivities":[],"srsCards":[{"id":"c","vocabId":"v","unitId":"u","frontGerman":"x","backEnglish":"y","ipa":"","article":"DER","exampleGerman":"","easeFactor":1e309}],"unlockedAchievements":[],"installedPackIds":[],"preferences":{}}""" to ExpectedRejection.SERIALIZATION,
                prodJson.encodeToString(baseBackup.copy(schemaVersion = 0)) to ExpectedRejection.VALIDATION,
                prodJson.encodeToString(baseBackup.copy(schemaVersion = -1)) to ExpectedRejection.VALIDATION,
                prodJson.encodeToString(baseBackup.copy(schemaVersion = 999)) to ExpectedRejection.VALIDATION,
                """{"p":"${"a".repeat(maxBytes)}"}""" to ExpectedRejection.VALIDATION,
                """{"p":"${"é".repeat((maxBytes / 2) + 1)}"}""" to ExpectedRejection.VALIDATION,
                """{"p":"${"😀".repeat((maxBytes / 4) + 1)}"}""" to ExpectedRejection.VALIDATION,
            )

            invalidCases.forEachIndexed { idx, (payload, expected) ->
                val res = backupRepo.importBackupJson(payload)
                val ex = res.exceptionOrNull()
                val matches = when (expected) {
                    ExpectedRejection.SERIALIZATION -> ex is SerializationException
                    ExpectedRejection.VALIDATION -> ex is IllegalArgumentException && ex !is SerializationException
                }
                assertTrue(
                    "Expected $expected for payload #$idx, got $ex",
                    matches,
                )
            }

            val extreme = DeutschPathBackup(
                schemaVersion = 1,
                exportedAtEpochMs = 1L,
                completedLessonIds = listOf("u1_l1", "u1_l1"),
                completedStoryIds = listOf("story_u1", "story_u1"),
                lessonBestScores = mapOf("u1_l1" to 999),
                dailyActivities = emptyList(),
                srsCards = listOf(
                    SrsCard(
                        id = "fuzz_c1",
                        vocabId = "fuzz_v1",
                        unitId = "unit_1",
                        frontGerman = "der Test 😀 ' OR 1=1;--",
                        backEnglish = "test",
                        ipa = "[tɛst]",
                        article = GrammaticalGender.DER,
                        exampleGerman = "",
                        repetitions = -999,
                        intervalDays = 999_999,
                        easeFactor = 99.0,
                        nextReviewEpochDay = -5L,
                        totalReviews = 999_999,
                        lapses = -10,
                    ),
                ),
                unlockedAchievements = emptyList(),
                installedPackIds = listOf("pack_a1_core", "../evil"),
                preferences = UserPreferences(dailyXpGoal = 99_999),
                bestSpeakingScore = 250,
                storiesCompleted = 999_999,
                heartsRemaining = -10,
            )
            val restored = backupRepo.importBackupJson(prodJson.encodeToString(extreme)).getOrThrow().backup
            assertEquals(listOf("u1_l1"), restored.completedLessonIds)
            assertEquals(listOf("story_u1"), restored.completedStoryIds)
            assertEquals(100, restored.lessonBestScores["u1_l1"])
            assertEquals(500, restored.preferences.dailyXpGoal)
            assertEquals(100, restored.bestSpeakingScore)
            assertEquals(10_000, restored.storiesCompleted)
            assertEquals(0, restored.heartsRemaining)
            assertEquals(listOf("pack_a1_core"), restored.installedPackIds)
            assertTrue(deps.installedPackRequests.isEmpty())
            val card = restored.srsCards.single()
            assertEquals(0, card.repetitions)
            assertEquals(36_500, card.intervalDays)
            assertEquals(5.0, card.easeFactor, 0.0001)
            assertEquals(0L, card.nextReviewEpochDay)
            assertEquals(100_000, card.totalReviews)
            assertEquals(0, card.lapses)

            val optionalBackup = extreme.copy(installedPackIds = listOf("pack_a1_core", "pack_a2_bridge", "../evil"))
            val restoredOptional = backupRepo.importBackupJson(prodJson.encodeToString(optionalBackup)).getOrThrow().backup
            assertEquals(listOf("pack_a1_core", "pack_a2_bridge"), restoredOptional.installedPackIds)
            assertEquals(listOf("pack_a2_bridge"), deps.installedPackRequests)

            val badAssets = listOf(
                "", "../pack.json", "packs/pack_a1_core.json", "PACK.json", "pack.txt",
                "pack;rm.json", "pack\u0000.json", "/etc/passwd", "a/../../b.json",
            )
            badAssets.forEach { name ->
                val rejected = try {
                    ingestor.ingestFromAsset("pack_a1_core", name)
                    false
                } catch (e: IllegalArgumentException) {
                    e !is SerializationException
                }
                assertTrue("Expected IllegalArgumentException for '$name'", rejected)
            }
            Log.i("DeutschPathFuzz", "Backup+pack fuzz complete: rejected=${invalidCases.size + badAssets.size}")
        }
    }

    @Test
    fun fuzz_domainEngines_surviveRandomAndAdversarialInputs() {
        val tutor = RuleBasedGermanTutor()
        val scorer = GermanPronunciationScorer()
        val scheduler = Sm2Scheduler()
        val rng = Random(424242)

        val adversarialInputs = buildList {
            add("")
            add("   \n\t  ")
            add("ich bin nicht ein apfel")
            add("heute ich gehe nach hause")
            add("Ich trinke der kaffee")
            add("'; DROP TABLE vocabulary; --")
            add("مرحبا بالعالم Deutsch 你好 😀🎉")
            add("!!!???...,,,---;;;")
            add("a\u0308o\u0308u\u0308ß")
            add("0 1 2 10 12 20 999999")
            add("wort ".repeat(2000))
            val alphabet = "abcdefghijklmnopqrstuvwxyzäöüßABCDEFGHIJKLMNOPQRSTUVWXYZÄÖÜ0123456789 .,!?-'\"😀"
            repeat(100) {
                val len = rng.nextInt(1, 120)
                add(buildString { repeat(len) { append(alphabet[rng.nextInt(alphabet.length)]) } })
            }
        }

        adversarialInputs.forEach { input ->
            val corr = tutor.correctSentence(input)
            assertTrue(corr.summary.isNotBlank())
            val score = scorer.score("Ich möchte einen Kaffee, bitte.", input)
            assertTrue("Out-of-range score ${score.score}", score.score in 0..100)
        }

        var card = SrsCard(
            id = "fuzz_card",
            vocabId = "v1",
            unitId = "u1",
            frontGerman = "der Kaffee",
            backEnglish = "coffee",
            ipa = "[ˈkafe]",
            article = GrammaticalGender.DER,
            exampleGerman = "",
        )
        val ratings = ReviewRating.entries
        repeat(500) { step ->
            val rating = ratings[rng.nextInt(ratings.size)]
            card = scheduler.schedule(card, rating, step.toLong())
            assertTrue(card.easeFactor.isFinite() && card.easeFactor >= Sm2Scheduler.MIN_EASE_FACTOR)
            assertTrue(card.intervalDays >= 0)
            assertTrue(card.repetitions >= 0)
            assertTrue(card.nextReviewEpochDay >= step.toLong())
        }
        Log.i("DeutschPathFuzz", "Domain fuzz complete: strings=${adversarialInputs.size} sm2Steps=500")
    }

    @Test
    fun perf_onDeviceArtBenchmarks_and_dbIntegrityCheck(): Unit = runBlocking {
        var roomJournalMode = ""
        withIsolatedDeps(
            afterClose = { dbFile ->
                assertTrue("Expected isolated DB to exist", dbFile.exists())
                assertTrue("Unexpected WAL sidecar", !File("${dbFile.absolutePath}-wal").exists())
                assertTrue("Unexpected SHM sidecar", !File("${dbFile.absolutePath}-shm").exists())
                val integrityRows = mutableListOf<String>()
                SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { sqlite ->
                    sqlite.rawQuery("PRAGMA integrity_check", null).use { c ->
                        while (c.moveToNext()) {
                            integrityRows.add(c.getString(0))
                        }
                    }
                }
                assertEquals(listOf("ok"), integrityRows)
            },
        ) { deps ->
            deps.curriculumRepository.ensureSeeded()

            val tutor = RuleBasedGermanTutor()
            val scorer = GermanPronunciationScorer()
            val bigBackup = DeutschPathBackup(
                exportedAtEpochMs = System.currentTimeMillis(),
                completedLessonIds = (1..18).map { "l_$it" },
                lessonBestScores = (1..18).associate { "l_$it" to 95 },
                dailyActivities = emptyList(),
                srsCards = (1..100).map { i ->
                    SrsCard("srs_$i", "v_$i", "unit_1", "der Tisch $i", "table $i", "[tɪʃ]", GrammaticalGender.DER, "Das ist ein Tisch.")
                },
                unlockedAchievements = emptyList(),
                installedPackIds = listOf("pack_a1_core"),
                preferences = UserPreferences(),
            )
            deps.backupRepository.importBackupJson(prodJson.encodeToString(bigBackup)).getOrThrow()

            repeat(10) {
                tutor.correctSentence("heute ich trinke nicht ein kaffee")
                scorer.score("Ich möchte einen Kaffee und zwei Brötchen, bitte.", "ich möchte ein kaffee und 2 brötchen")
                prodJson.decodeFromString<DeutschPathBackup>(prodJson.encodeToString(bigBackup))
                deps.backupRepository.exportBackupJson()
            }

            val tutorRuns = (1..7).map {
                val t0 = System.nanoTime()
                var issueCount = 0
                repeat(50) { issueCount += tutor.correctSentence("heute ich trinke nicht ein kaffee").issues.size }
                val elapsedMs = (System.nanoTime() - t0) / 1_000_000.0
                assertTrue(issueCount > 0)
                elapsedMs
            }.sorted()

            val scorerRuns = (1..7).map {
                val t0 = System.nanoTime()
                var totalScore = 0
                repeat(50) {
                    totalScore += scorer.score(
                        "Ich möchte einen Kaffee und zwei Brötchen, bitte.",
                        "ich möchte ein kaffee und 2 brötchen",
                    ).score
                }
                val elapsedMs = (System.nanoTime() - t0) / 1_000_000.0
                assertTrue(totalScore > 0)
                elapsedMs
            }.sorted()

            val backupRuns = (1..7).map {
                val t0 = System.nanoTime()
                val encoded = prodJson.encodeToString(bigBackup)
                val decoded = prodJson.decodeFromString<DeutschPathBackup>(encoded)
                val elapsedMs = (System.nanoTime() - t0) / 1_000_000.0
                assertEquals(100, decoded.srsCards.size)
                elapsedMs
            }.sorted()

            val exportedPayloads = mutableListOf<String>()
            val exportRuns = (1..7).map {
                val t0 = System.nanoTime()
                val exported = deps.backupRepository.exportBackupJson()
                val elapsedMs = (System.nanoTime() - t0) / 1_000_000.0
                exportedPayloads.add(exported)
                elapsedMs
            }.sorted()
            assertEquals(7, exportedPayloads.size)
            exportedPayloads.forEach { exported ->
                val utf8Bytes = exported.toByteArray(Charsets.UTF_8).size
                assertTrue("Expected non-trivial backup JSON, got $utf8Bytes bytes", utf8Bytes > 5_000)
                assertEquals(100, prodJson.decodeFromString<DeutschPathBackup>(exported).srsCards.size)
            }
            val lastExportBytes = exportedPayloads.last().toByteArray(Charsets.UTF_8).size

            Log.i(
                "DeutschPathPerf",
                "tutor50x median=${String.format(Locale.ROOT, "%.2f", tutorRuns[3])}ms range=[${String.format(Locale.ROOT, "%.2f", tutorRuns.first())},${String.format(Locale.ROOT, "%.2f", tutorRuns.last())}]ms",
            )
            Log.i(
                "DeutschPathPerf",
                "scorer50x median=${String.format(Locale.ROOT, "%.2f", scorerRuns[3])}ms range=[${String.format(Locale.ROOT, "%.2f", scorerRuns.first())},${String.format(Locale.ROOT, "%.2f", scorerRuns.last())}]ms",
            )
            Log.i(
                "DeutschPathPerf",
                "backup100cards_codec median=${String.format(Locale.ROOT, "%.2f", backupRuns[3])}ms range=[${String.format(Locale.ROOT, "%.2f", backupRuns.first())},${String.format(Locale.ROOT, "%.2f", backupRuns.last())}]ms",
            )
            Log.i(
                "DeutschPathPerf",
                "db_exportBackupJson median=${String.format(Locale.ROOT, "%.2f", exportRuns[3])}ms range=[${String.format(Locale.ROOT, "%.2f", exportRuns.first())},${String.format(Locale.ROOT, "%.2f", exportRuns.last())}]ms bytes=$lastExportBytes",
            )
            roomJournalMode = deps.queryJournalMode()
            assertEquals("truncate", roomJournalMode)
        }

        val context = ApplicationProvider.getApplicationContext<Context>()
        val liveDb = context.getDatabasePath("deutschpath.db")
        if (liveDb.exists()) {
            assertTrue("Unexpected live WAL sidecar", !File("${liveDb.absolutePath}-wal").exists())
            assertTrue("Unexpected live SHM sidecar", !File("${liveDb.absolutePath}-shm").exists())
        }
        Log.i(
            "DeutschPathDb",
            "isolated_integrity=ok room_journal_mode=$roomJournalMode isolated_wal_sidecars=false live_wal_sidecars=${if (liveDb.exists()) "false" else "skipped"}",
        )
    }

    @Test
    fun migration_v1_to_v2_preservesProgress_and_upgradesCorePack(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "deutschpath_mig_test_${System.nanoTime()}.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        try {
            SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { v1 ->
                v1.execSQL("CREATE TABLE IF NOT EXISTS `sections` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, `subtitle` TEXT NOT NULL, `cefrLevel` TEXT NOT NULL, `orderIndex` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                v1.execSQL("CREATE TABLE IF NOT EXISTS `units` (`id` TEXT NOT NULL, `sectionId` TEXT NOT NULL, `packId` TEXT NOT NULL, `title` TEXT NOT NULL, `titleGerman` TEXT NOT NULL, `description` TEXT NOT NULL, `cefrLevel` TEXT NOT NULL, `orderIndex` INTEGER NOT NULL, `iconKey` TEXT NOT NULL, `objectivesJson` TEXT NOT NULL, `hasGuidebook` INTEGER NOT NULL, `storyId` TEXT, PRIMARY KEY(`id`))")
                v1.execSQL("CREATE INDEX IF NOT EXISTS `index_units_sectionId` ON `units` (`sectionId`)")
                v1.execSQL("CREATE INDEX IF NOT EXISTS `index_units_packId` ON `units` (`packId`)")
                v1.execSQL("CREATE TABLE IF NOT EXISTS `lessons` (`id` TEXT NOT NULL, `unitId` TEXT NOT NULL, `title` TEXT NOT NULL, `type` TEXT NOT NULL, `orderIndex` INTEGER NOT NULL, `xpReward` INTEGER NOT NULL, `estimatedMinutes` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                v1.execSQL("CREATE INDEX IF NOT EXISTS `index_lessons_unitId` ON `lessons` (`unitId`)")
                v1.execSQL("CREATE TABLE IF NOT EXISTS `exercises` (`id` TEXT NOT NULL, `lessonId` TEXT NOT NULL, `orderIndex` INTEGER NOT NULL, `payloadJson` TEXT NOT NULL, PRIMARY KEY(`id`))")
                v1.execSQL("CREATE INDEX IF NOT EXISTS `index_exercises_lessonId` ON `exercises` (`lessonId`)")
                v1.execSQL("CREATE TABLE IF NOT EXISTS `vocabulary` (`id` TEXT NOT NULL, `unitId` TEXT NOT NULL, `german` TEXT NOT NULL, `article` TEXT NOT NULL, `plural` TEXT, `english` TEXT NOT NULL, `ipa` TEXT NOT NULL, `partOfSpeech` TEXT NOT NULL, `exampleGerman` TEXT NOT NULL, `exampleEnglish` TEXT NOT NULL, `notes` TEXT, PRIMARY KEY(`id`))")
                v1.execSQL("CREATE INDEX IF NOT EXISTS `index_vocabulary_unitId` ON `vocabulary` (`unitId`)")
                v1.execSQL("CREATE INDEX IF NOT EXISTS `index_vocabulary_german` ON `vocabulary` (`german`)")
                v1.execSQL("CREATE TABLE IF NOT EXISTS `grammar_guides` (`unitId` TEXT NOT NULL, `payloadJson` TEXT NOT NULL, PRIMARY KEY(`unitId`))")
                v1.execSQL("CREATE TABLE IF NOT EXISTS `stories` (`id` TEXT NOT NULL, `unitId` TEXT NOT NULL, `payloadJson` TEXT NOT NULL, PRIMARY KEY(`id`))")
                v1.execSQL("CREATE INDEX IF NOT EXISTS `index_stories_unitId` ON `stories` (`unitId`)")
                v1.execSQL("CREATE TABLE IF NOT EXISTS `srs_cards` (`id` TEXT NOT NULL, `vocabId` TEXT NOT NULL, `unitId` TEXT NOT NULL, `frontGerman` TEXT NOT NULL, `backEnglish` TEXT NOT NULL, `ipa` TEXT NOT NULL, `article` TEXT NOT NULL, `exampleGerman` TEXT NOT NULL, `repetitions` INTEGER NOT NULL, `intervalDays` INTEGER NOT NULL, `easeFactor` REAL NOT NULL, `nextReviewEpochDay` INTEGER NOT NULL, `totalReviews` INTEGER NOT NULL, `lapses` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                v1.execSQL("CREATE INDEX IF NOT EXISTS `index_srs_cards_nextReviewEpochDay` ON `srs_cards` (`nextReviewEpochDay`)")
                v1.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_srs_cards_vocabId` ON `srs_cards` (`vocabId`)")
                v1.execSQL("CREATE TABLE IF NOT EXISTS `lesson_completions` (`lessonId` TEXT NOT NULL, `unitId` TEXT NOT NULL, `bestScore` INTEGER NOT NULL, `completedCount` INTEGER NOT NULL, `lastCompletedEpochDay` INTEGER NOT NULL, PRIMARY KEY(`lessonId`))")
                v1.execSQL("CREATE TABLE IF NOT EXISTS `story_completions` (`storyId` TEXT NOT NULL, `completedCount` INTEGER NOT NULL, `lastCompletedEpochDay` INTEGER NOT NULL, PRIMARY KEY(`storyId`))")
                v1.execSQL("CREATE TABLE IF NOT EXISTS `daily_activity` (`epochDay` INTEGER NOT NULL, `xpEarned` INTEGER NOT NULL, `lessonsCompleted` INTEGER NOT NULL, `reviewsCompleted` INTEGER NOT NULL, `speakingAttempts` INTEGER NOT NULL, PRIMARY KEY(`epochDay`))")
                v1.execSQL("CREATE TABLE IF NOT EXISTS `achievements` (`id` TEXT NOT NULL, `unlockedAtEpochDay` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                v1.execSQL("CREATE TABLE IF NOT EXISTS `user_stats` (`id` INTEGER NOT NULL, `heartsRemaining` INTEGER NOT NULL, `bestSpeakingScore` INTEGER NOT NULL, `storiesCompleted` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                v1.execSQL("CREATE TABLE IF NOT EXISTS `content_packs` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, `description` TEXT NOT NULL, `cefrLevel` TEXT NOT NULL, `version` INTEGER NOT NULL, `assetFileName` TEXT NOT NULL, `sizeKb` INTEGER NOT NULL, `isBundledCore` INTEGER NOT NULL, `installState` TEXT NOT NULL, `progressPercent` INTEGER NOT NULL, `sha256` TEXT, PRIMARY KEY(`id`))")
                v1.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
                v1.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '32149131c9b2ac871629caffe6bca8fc')")

                v1.execSQL("INSERT INTO `units` VALUES ('unit_1','sec_1','pack_a1_core','Greetings','Hallo','Desc','A1_INTRO',1,'waving_hand','[]',1,'story_u1')")
                v1.execSQL("INSERT INTO `stories` VALUES ('story_u1','unit_1','{}')")
                v1.execSQL("INSERT INTO `lesson_completions` VALUES ('u1_l1','unit_1',95,2,20000)")
                v1.execSQL("INSERT INTO `story_completions` VALUES ('story_u1',1,20000)")
                v1.execSQL("INSERT INTO `daily_activity` VALUES (20000,50,1,2,1)")
                v1.execSQL("INSERT INTO `srs_cards` VALUES ('srs_v1','v_kaffee','unit_3','der Kaffee','coffee','[ˈkafe]','DER','Ich trinke ein Kaffee.',2,6,2.6,20006,3,0)")
                v1.execSQL("INSERT INTO `achievements` VALUES ('FIRST_LESSON',20000)")
                v1.execSQL("INSERT INTO `user_stats` VALUES (0,4,88,1)")
                v1.execSQL("INSERT INTO `content_packs` VALUES ('pack_a1_core','Core v1','Old','A1_INTRO',1,'pack_a1_core.json',40,1,'INSTALLED',100,'abc')")
                v1.version = 1
            }

            val db = DataProvidesModule.createDatabase(context, dbName)
            try {
                db.openHelper.writableDatabase.query("SELECT packId FROM stories WHERE id='story_u1'").use { c ->
                    assertTrue(c.moveToFirst())
                    assertEquals("pack_a1_core", c.getString(0))
                }
                db.openHelper.writableDatabase.query("SELECT radioId, videoId, roleplayId FROM units WHERE id='unit_1'").use { c ->
                    assertTrue(c.moveToFirst())
                    assertTrue(c.isNull(0) && c.isNull(1) && c.isNull(2))
                }
                assertEquals(0, db.progressDao().getUserStatsOnce()?.matchBlitzBestScore)
                assertEquals(4, db.progressDao().getUserStatsOnce()?.heartsRemaining)
                assertEquals(88, db.progressDao().getUserStatsOnce()?.bestSpeakingScore)
                assertEquals(true, db.progressDao().getUserStatsOnce()?.streakFreezeAvailable)
                assertEquals("", db.progressDao().getUserStatsOnce()?.streakFreezeUsedEpochDaysCsv)
                assertEquals(1, db.progressDao().getCompletionsOnce().size)
                assertEquals(95, db.progressDao().getCompletionsOnce().single().bestScore)
                assertEquals(1, db.progressDao().getStoryCompletionsOnce().size)
                assertEquals(1, db.srsDao().getAllCardsOnce().size)

                db.progressDao().upsertRadioCompletion(RadioCompletionEntity("radio_u1", 1, 20001))
                db.progressDao().upsertVideoCompletion(VideoCompletionEntity("video_u1", 1, 20001))
                assertTrue(db.progressDao().insertQuestClaimIgnore(QuestClaimEntity("quest_20001_xp", 20001, 15)) != -1L)
                assertEquals(1, db.progressDao().getRadioCompletionsOnce().size)
                assertEquals(1, db.progressDao().getVideoCompletionsOnce().size)
                assertEquals(1, db.progressDao().getQuestClaimsOnce().size)

                val ingestor = ContentPackIngestor(context, db.curriculumDao(), db.packDao(), prodJson)
                val seeder = DatabaseSeeder(db.packDao(), ingestor)
                val catalogVersion = DatabaseSeeder.CATALOG.first { it.id == "pack_a1_core" }.version
                val oldVersion = db.packDao().getPack("pack_a1_core")!!.version
                assertTrue("v$oldVersion must be older than the catalog's v$catalogVersion", oldVersion < catalogVersion)
                val oldCard = db.srsDao().getAllCardsOnce().single()

                seeder.ensureSeeded()

                assertEquals(catalogVersion, db.packDao().getPack("pack_a1_core")?.version)
                assertEquals(1, db.progressDao().getCompletionsOnce().size)
                assertEquals(1, db.progressDao().getStoryCompletionsOnce().size)
                val card = db.srsDao().getAllCardsOnce().single()
                val word = db.vocabDao().getByIds(listOf("v_kaffee")).single()
                assertFalse("The wrong example is still on the card", card.exampleGerman == oldCard.exampleGerman)
                assertEquals(word.exampleGerman, card.exampleGerman)
                assertEquals(
                    listOf(oldCard.repetitions, oldCard.intervalDays, oldCard.easeFactor, oldCard.nextReviewEpochDay, oldCard.totalReviews, oldCard.lapses),
                    listOf(card.repetitions, card.intervalDays, card.easeFactor, card.nextReviewEpochDay, card.totalReviews, card.lapses),
                )
                Log.i("DeutschPathDb", "MIGRATION_1_2 verified: v1 progress preserved & core pack upgraded v$oldVersion->v$catalogVersion")
            } finally {
                db.close()
            }
        } finally {
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun migration_v3_to_v4_and_atomicStreakFreeze_roundTrip(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "deutschpath_mig34_test_${System.nanoTime()}.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        try {
            SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { v3 ->
                v3.execSQL("CREATE TABLE IF NOT EXISTS `sections` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, `subtitle` TEXT NOT NULL, `cefrLevel` TEXT NOT NULL, `orderIndex` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                v3.execSQL("CREATE TABLE IF NOT EXISTS `units` (`id` TEXT NOT NULL, `sectionId` TEXT NOT NULL, `packId` TEXT NOT NULL, `title` TEXT NOT NULL, `titleGerman` TEXT NOT NULL, `description` TEXT NOT NULL, `cefrLevel` TEXT NOT NULL, `orderIndex` INTEGER NOT NULL, `iconKey` TEXT NOT NULL, `objectivesJson` TEXT NOT NULL, `hasGuidebook` INTEGER NOT NULL, `storyId` TEXT, `radioId` TEXT, `videoId` TEXT, `roleplayId` TEXT, PRIMARY KEY(`id`))")
                v3.execSQL("CREATE INDEX IF NOT EXISTS `index_units_sectionId` ON `units` (`sectionId`)")
                v3.execSQL("CREATE INDEX IF NOT EXISTS `index_units_packId` ON `units` (`packId`)")
                v3.execSQL("CREATE TABLE IF NOT EXISTS `lessons` (`id` TEXT NOT NULL, `unitId` TEXT NOT NULL, `title` TEXT NOT NULL, `type` TEXT NOT NULL, `orderIndex` INTEGER NOT NULL, `xpReward` INTEGER NOT NULL, `estimatedMinutes` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                v3.execSQL("CREATE INDEX IF NOT EXISTS `index_lessons_unitId` ON `lessons` (`unitId`)")
                v3.execSQL("CREATE TABLE IF NOT EXISTS `exercises` (`id` TEXT NOT NULL, `lessonId` TEXT NOT NULL, `orderIndex` INTEGER NOT NULL, `payloadJson` TEXT NOT NULL, PRIMARY KEY(`id`))")
                v3.execSQL("CREATE INDEX IF NOT EXISTS `index_exercises_lessonId` ON `exercises` (`lessonId`)")
                v3.execSQL("CREATE TABLE IF NOT EXISTS `vocabulary` (`id` TEXT NOT NULL, `unitId` TEXT NOT NULL, `german` TEXT NOT NULL, `article` TEXT NOT NULL, `plural` TEXT, `english` TEXT NOT NULL, `ipa` TEXT NOT NULL, `partOfSpeech` TEXT NOT NULL, `exampleGerman` TEXT NOT NULL, `exampleEnglish` TEXT NOT NULL, `notes` TEXT, PRIMARY KEY(`id`))")
                v3.execSQL("CREATE INDEX IF NOT EXISTS `index_vocabulary_unitId` ON `vocabulary` (`unitId`)")
                v3.execSQL("CREATE INDEX IF NOT EXISTS `index_vocabulary_german` ON `vocabulary` (`german`)")
                v3.execSQL("CREATE TABLE IF NOT EXISTS `grammar_guides` (`unitId` TEXT NOT NULL, `payloadJson` TEXT NOT NULL, PRIMARY KEY(`unitId`))")
                v3.execSQL("CREATE TABLE IF NOT EXISTS `stories` (`id` TEXT NOT NULL, `unitId` TEXT NOT NULL, `packId` TEXT NOT NULL DEFAULT 'pack_a1_core', `payloadJson` TEXT NOT NULL, PRIMARY KEY(`id`))")
                v3.execSQL("CREATE INDEX IF NOT EXISTS `index_stories_unitId` ON `stories` (`unitId`)")
                v3.execSQL("CREATE INDEX IF NOT EXISTS `index_stories_packId` ON `stories` (`packId`)")
                v3.execSQL("CREATE TABLE IF NOT EXISTS `radio_episodes` (`id` TEXT NOT NULL, `unitId` TEXT NOT NULL, `packId` TEXT NOT NULL, `payloadJson` TEXT NOT NULL, PRIMARY KEY(`id`))")
                v3.execSQL("CREATE INDEX IF NOT EXISTS `index_radio_episodes_unitId` ON `radio_episodes` (`unitId`)")
                v3.execSQL("CREATE INDEX IF NOT EXISTS `index_radio_episodes_packId` ON `radio_episodes` (`packId`)")
                v3.execSQL("CREATE TABLE IF NOT EXISTS `video_lessons` (`id` TEXT NOT NULL, `unitId` TEXT NOT NULL, `packId` TEXT NOT NULL, `payloadJson` TEXT NOT NULL, PRIMARY KEY(`id`))")
                v3.execSQL("CREATE INDEX IF NOT EXISTS `index_video_lessons_unitId` ON `video_lessons` (`unitId`)")
                v3.execSQL("CREATE INDEX IF NOT EXISTS `index_video_lessons_packId` ON `video_lessons` (`packId`)")
                v3.execSQL("CREATE TABLE IF NOT EXISTS `srs_cards` (`id` TEXT NOT NULL, `vocabId` TEXT NOT NULL, `unitId` TEXT NOT NULL, `frontGerman` TEXT NOT NULL, `backEnglish` TEXT NOT NULL, `ipa` TEXT NOT NULL, `article` TEXT NOT NULL, `exampleGerman` TEXT NOT NULL, `repetitions` INTEGER NOT NULL, `intervalDays` INTEGER NOT NULL, `easeFactor` REAL NOT NULL, `nextReviewEpochDay` INTEGER NOT NULL, `totalReviews` INTEGER NOT NULL, `lapses` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                v3.execSQL("CREATE INDEX IF NOT EXISTS `index_srs_cards_nextReviewEpochDay` ON `srs_cards` (`nextReviewEpochDay`)")
                v3.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_srs_cards_vocabId` ON `srs_cards` (`vocabId`)")
                v3.execSQL("CREATE TABLE IF NOT EXISTS `lesson_completions` (`lessonId` TEXT NOT NULL, `unitId` TEXT NOT NULL, `bestScore` INTEGER NOT NULL, `completedCount` INTEGER NOT NULL, `lastCompletedEpochDay` INTEGER NOT NULL, PRIMARY KEY(`lessonId`))")
                v3.execSQL("CREATE TABLE IF NOT EXISTS `story_completions` (`storyId` TEXT NOT NULL, `completedCount` INTEGER NOT NULL, `lastCompletedEpochDay` INTEGER NOT NULL, PRIMARY KEY(`storyId`))")
                v3.execSQL("CREATE TABLE IF NOT EXISTS `radio_completions` (`episodeId` TEXT NOT NULL, `completedCount` INTEGER NOT NULL, `lastCompletedEpochDay` INTEGER NOT NULL, PRIMARY KEY(`episodeId`))")
                v3.execSQL("CREATE TABLE IF NOT EXISTS `video_completions` (`videoId` TEXT NOT NULL, `completedCount` INTEGER NOT NULL, `lastCompletedEpochDay` INTEGER NOT NULL, PRIMARY KEY(`videoId`))")
                v3.execSQL("CREATE TABLE IF NOT EXISTS `quest_claims` (`questId` TEXT NOT NULL, `epochDay` INTEGER NOT NULL, `rewardXp` INTEGER NOT NULL, PRIMARY KEY(`questId`))")
                v3.execSQL("CREATE INDEX IF NOT EXISTS `index_quest_claims_epochDay` ON `quest_claims` (`epochDay`)")
                v3.execSQL("CREATE TABLE IF NOT EXISTS `daily_activity` (`epochDay` INTEGER NOT NULL, `xpEarned` INTEGER NOT NULL, `lessonsCompleted` INTEGER NOT NULL, `reviewsCompleted` INTEGER NOT NULL, `speakingAttempts` INTEGER NOT NULL, PRIMARY KEY(`epochDay`))")
                v3.execSQL("CREATE TABLE IF NOT EXISTS `achievements` (`id` TEXT NOT NULL, `unlockedAtEpochDay` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                v3.execSQL("CREATE TABLE IF NOT EXISTS `user_stats` (`id` INTEGER NOT NULL, `heartsRemaining` INTEGER NOT NULL, `bestSpeakingScore` INTEGER NOT NULL, `storiesCompleted` INTEGER NOT NULL, `matchBlitzBestScore` INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(`id`))")
                v3.execSQL("CREATE TABLE IF NOT EXISTS `content_packs` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, `description` TEXT NOT NULL, `cefrLevel` TEXT NOT NULL, `version` INTEGER NOT NULL, `assetFileName` TEXT NOT NULL, `sizeKb` INTEGER NOT NULL, `isBundledCore` INTEGER NOT NULL, `installState` TEXT NOT NULL, `progressPercent` INTEGER NOT NULL, `sha256` TEXT, PRIMARY KEY(`id`))")
                v3.execSQL("CREATE TABLE IF NOT EXISTS `call_sessions` (`id` TEXT NOT NULL, `persona` TEXT NOT NULL, `topicId` TEXT NOT NULL, `cefrLevel` TEXT NOT NULL, `epochDay` INTEGER NOT NULL, `durationSeconds` INTEGER NOT NULL, `userTurns` INTEGER NOT NULL, `averagePronunciation` INTEGER NOT NULL, `correctionsCount` INTEGER NOT NULL, `usedBlindListening` INTEGER NOT NULL, `xpEarned` INTEGER NOT NULL, `summary` TEXT NOT NULL, PRIMARY KEY(`id`))")
                v3.execSQL("CREATE INDEX IF NOT EXISTS `index_call_sessions_epochDay` ON `call_sessions` (`epochDay`)")
                v3.execSQL("CREATE TABLE IF NOT EXISTS `learner_memory_facts` (`id` TEXT NOT NULL, `category` TEXT NOT NULL, `factKey` TEXT NOT NULL, `factValue` TEXT NOT NULL, `sourceQuote` TEXT NOT NULL, `updatedAtEpochDay` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                v3.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_learner_memory_facts_factKey` ON `learner_memory_facts` (`factKey`)")
                v3.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
                v3.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '4ffb15dd5b832af49485232c31361a75')")

                v3.execSQL("INSERT INTO `user_stats` VALUES (0, 3, 91, 2, 7)")
                v3.execSQL("INSERT INTO `call_sessions` VALUES ('c_v3', 'KLARA', 'berlin_cafe', 'A1_INTRO', 9, 45, 3, 84, 1, 1, 30, 'preserved')")
                v3.execSQL("INSERT INTO `learner_memory_facts` VALUES ('mem_name', 'profile', 'name', 'Maya', 'Ich heiße Maya', 9)")
                v3.version = 3
            }

            val db = DataProvidesModule.createDatabase(context, dbName)
            try {
                val migratedStats = db.progressDao().getUserStatsOnce()
                assertEquals(3, migratedStats?.heartsRemaining)
                assertEquals(91, migratedStats?.bestSpeakingScore)
                assertEquals(2, migratedStats?.storiesCompleted)
                assertEquals(7, migratedStats?.matchBlitzBestScore)
                assertEquals(true, migratedStats?.streakFreezeAvailable)
                assertEquals("", migratedStats?.streakFreezeUsedEpochDaysCsv)
                assertEquals(1, db.callMemoryDao().getCallSessionsOnce().size)
                assertEquals("Maya", db.callMemoryDao().getMemoryFactsOnce().single().factValue)

                val progressRepo = ProgressRepositoryImpl(
                    database = db,
                    progressDao = db.progressDao(),
                    srsDao = db.srsDao(),
                    vocabDao = db.vocabDao(),
                    callMemoryDao = db.callMemoryDao(),
                )
                val prefsFlow = MutableStateFlow(UserPreferences())
                val prefsRepo = object : UserPreferencesRepository {
                    override fun observePreferences(): Flow<UserPreferences> = prefsFlow
                    override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
                        prefsFlow.value = transform(prefsFlow.value)
                    }
                }
                val stubPackRepo = object : ContentPackRepository {
                    override fun observePacks(): Flow<List<ContentPack>> = MutableStateFlow(emptyList())
                    override suspend fun installPack(packId: String) = Unit
                    override suspend fun removePack(packId: String) = Unit
                }
                val backupRepo = JsonProgressBackupRepositoryImpl(
                    database = db,
                    curriculumDao = db.curriculumDao(),
                    progressDao = db.progressDao(),
                    srsDao = db.srsDao(),
                    packDao = db.packDao(),
                    callMemoryDao = db.callMemoryDao(),
                    preferencesRepository = prefsRepo,
                    contentPackRepository = stubPackRepo,
                    studyReminderScheduler = noOpReminderScheduler,
                    json = prodJson,
                )

                listOf(10L, 11L, 12L, 14L).forEach { day ->
                    progressRepo.recordLessonCompletion("u1_l_$day", "unit_1", 100, 20, day)
                }
                val afterGap = db.progressDao().getUserStatsOnce()
                assertEquals(false, afterGap?.streakFreezeAvailable)
                assertEquals("13", afterGap?.streakFreezeUsedEpochDaysCsv)
                assertFalse(progressRepo.observeUserProgress().first().streakFreezeAvailable)

                val exported = backupRepo.exportBackupJson()
                progressRepo.resetAllProgress()
                val afterReset = db.progressDao().getUserStatsOnce()
                assertEquals(true, afterReset?.streakFreezeAvailable)
                assertEquals("", afterReset?.streakFreezeUsedEpochDaysCsv)
                assertTrue(progressRepo.observeUserProgress().first().streakFreezeAvailable)

                backupRepo.importBackupJson(exported).getOrThrow()
                val afterImport = db.progressDao().getUserStatsOnce()
                assertEquals(false, afterImport?.streakFreezeAvailable)
                assertEquals("13", afterImport?.streakFreezeUsedEpochDaysCsv)
                assertFalse(progressRepo.observeUserProgress().first().streakFreezeAvailable)
                assertEquals(false, prefsFlow.value.streakFreezeAvailable)
                assertEquals(listOf(13L), prefsFlow.value.streakFreezeUsedEpochDays)
                Log.i("DeutschPathDb", "MIGRATION_3_4 verified: v3 progress preserved & atomic freeze round-tripped")
            } finally {
                db.close()
            }
        } finally {
            context.deleteDatabase(dbName)
        }
    }
}
