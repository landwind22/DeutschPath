package com.deutschpath.app

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.deutschpath.core.data.di.DataProvidesModule
import com.deutschpath.core.data.packs.ContentPackIngestor
import com.deutschpath.core.data.packs.DatabaseSeeder
import com.deutschpath.core.data.repository.CurriculumRepositoryImpl
import com.deutschpath.core.data.repository.JsonProgressBackupRepositoryImpl
import com.deutschpath.core.domain.ai.RuleBasedGermanTutor
import com.deutschpath.core.domain.repository.ContentPackRepository
import com.deutschpath.core.domain.repository.CurriculumRepository
import com.deutschpath.core.domain.repository.ProgressBackupRepository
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
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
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
                    preferencesRepository = prefsRepo,
                    contentPackRepository = stubPackRepo,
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
            val restored = backupRepo.importBackupJson(prodJson.encodeToString(extreme)).getOrThrow()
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
            val restoredOptional = backupRepo.importBackupJson(prodJson.encodeToString(optionalBackup)).getOrThrow()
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
            assertTrue(card.intervalDays >= 1)
            assertTrue(card.repetitions >= 0)
            assertTrue(card.nextReviewEpochDay > step.toLong())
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
}
