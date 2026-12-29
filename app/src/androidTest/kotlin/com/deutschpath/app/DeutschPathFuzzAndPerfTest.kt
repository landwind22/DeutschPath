package com.deutschpath.app

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.deutschpath.core.data.packs.ContentPackIngestor
import com.deutschpath.core.domain.ai.RuleBasedGermanTutor
import com.deutschpath.core.domain.repository.CurriculumRepository
import com.deutschpath.core.domain.repository.ProgressBackupRepository
import com.deutschpath.core.domain.speech.GermanPronunciationScorer
import com.deutschpath.core.domain.srs.Sm2Scheduler
import com.deutschpath.core.model.DeutschPathBackup
import com.deutschpath.core.model.GrammaticalGender
import com.deutschpath.core.model.ReviewRating
import com.deutschpath.core.model.SrsCard
import com.deutschpath.core.model.UserPreferences
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@EntryPoint
@InstallIn(SingletonComponent::class)
interface FuzzTestEntryPoint {
    fun curriculumRepository(): CurriculumRepository
    fun backupRepository(): ProgressBackupRepository
    fun contentPackIngestor(): ContentPackIngestor
}

@RunWith(AndroidJUnit4::class)
class DeutschPathFuzzAndPerfTest {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private fun entryPoint(): FuzzTestEntryPoint {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return EntryPointAccessors.fromApplication(context, FuzzTestEntryPoint::class.java)
    }

    @Test
    fun fuzz_backupImport_and_packIngestor_rejectHostilePayloads(): Unit = runBlocking {
        val ep = entryPoint()
        ep.curriculumRepository().ensureSeeded()
        val backupRepo = ep.backupRepository()
        val ingestor = ep.contentPackIngestor()

        val maxBytes = ProgressBackupRepository.MAX_BACKUP_BYTES
        val invalidPayloads = listOf(
            "",
            "null",
            "[]",
            "{",
            """{"schemaVersion": 0}""",
            """{"schemaVersion": -1}""",
            """{"schemaVersion": 999}""",
            """{"schemaVersion": 1, "notJson": """,
            "a".repeat(maxBytes + 1),
            "é".repeat((maxBytes / 2) + 1),
            "😀".repeat((maxBytes / 4) + 1),
            "[".repeat(200) + "]".repeat(200),
            """{"schemaVersion": "wrong-type"}""",
            """{"schemaVersion":1,"exportedAtEpochMs":1,"completedLessonIds":[],"lessonBestScores":{},"dailyActivities":[],"srsCards":[{"id":"c","vocabId":"v","unitId":"u","frontGerman":"x","backEnglish":"y","ipa":"","article":"DER","exampleGerman":"","easeFactor":1e309}],"unlockedAchievements":[],"installedPackIds":[],"preferences":{}}""",
        )

        invalidPayloads.forEachIndexed { idx, payload ->
            val res = backupRepo.importBackupJson(payload)
            assertTrue("Expected failure for invalid payload #$idx", res.isFailure)
        }

        val snapshot = backupRepo.exportBackupJson()
        var primaryFailure: Throwable? = null
        try {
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
            val restored = backupRepo.importBackupJson(json.encodeToString(extreme)).getOrThrow()
            assertEquals(listOf("u1_l1"), restored.completedLessonIds)
            assertEquals(listOf("story_u1"), restored.completedStoryIds)
            assertEquals(100, restored.lessonBestScores["u1_l1"])
            assertEquals(500, restored.preferences.dailyXpGoal)
            assertEquals(100, restored.bestSpeakingScore)
            assertEquals(10_000, restored.storiesCompleted)
            assertEquals(0, restored.heartsRemaining)
            assertEquals(listOf("pack_a1_core"), restored.installedPackIds)
            val card = restored.srsCards.single()
            assertEquals(0, card.repetitions)
            assertEquals(36_500, card.intervalDays)
            assertEquals(5.0, card.easeFactor, 0.0001)
            assertEquals(0L, card.nextReviewEpochDay)
            assertEquals(100_000, card.totalReviews)
            assertEquals(0, card.lapses)
        } catch (t: Throwable) {
            primaryFailure = t
            throw t
        } finally {
            val restoreResult = backupRepo.importBackupJson(snapshot)
            if (primaryFailure == null) {
                assertTrue("Snapshot restore failed", restoreResult.isSuccess)
            }
        }

        val badAssets = listOf(
            "", "../pack.json", "packs/pack_a1_core.json", "PACK.json", "pack.txt",
            "pack;rm.json", "pack\u0000.json", "/etc/passwd", "a/../../b.json",
        )
        badAssets.forEach { name ->
            val failed = try {
                ingestor.ingestFromAsset("pack_a1_core", name)
                false
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                true
            }
            assertTrue("Expected ingestor rejection for '$name'", failed)
        }
        Log.i("DeutschPathFuzz", "Backup+pack fuzz complete: rejected=${invalidPayloads.size + badAssets.size}")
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
        val ep = entryPoint()
        ep.curriculumRepository().ensureSeeded()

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

        repeat(3) {
            tutor.correctSentence("heute ich trinke nicht ein kaffee")
            scorer.score("Ich möchte einen Kaffee und zwei Brötchen, bitte.", "ich möchte ein kaffee und 2 brötchen")
            json.decodeFromString<DeutschPathBackup>(json.encodeToString(bigBackup))
            ep.backupRepository().exportBackupJson()
        }

        val tutorRuns = (1..7).map {
            val t0 = System.nanoTime()
            var issueCount = 0
            repeat(50) { issueCount += tutor.correctSentence("heute ich trinke nicht ein kaffee").issues.size }
            assertTrue(issueCount > 0)
            (System.nanoTime() - t0) / 1_000_000.0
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
            assertTrue(totalScore > 0)
            (System.nanoTime() - t0) / 1_000_000.0
        }.sorted()

        val backupRuns = (1..7).map {
            val t0 = System.nanoTime()
            val encoded = json.encodeToString(bigBackup)
            val decoded = json.decodeFromString<DeutschPathBackup>(encoded)
            assertEquals(100, decoded.srsCards.size)
            (System.nanoTime() - t0) / 1_000_000.0
        }.sorted()

        val exportRuns = (1..7).map {
            val t0 = System.nanoTime()
            val exported = ep.backupRepository().exportBackupJson()
            assertTrue(exported.length > 50)
            (System.nanoTime() - t0) / 1_000_000.0
        }.sorted()

        Log.i(
            "DeutschPathPerf",
            "tutor50x median=${"%.2f".format(tutorRuns[3])}ms range=[${"%.2f".format(tutorRuns.first())},${"%.2f".format(tutorRuns.last())}]ms",
        )
        Log.i(
            "DeutschPathPerf",
            "scorer50x median=${"%.2f".format(scorerRuns[3])}ms range=[${"%.2f".format(scorerRuns.first())},${"%.2f".format(scorerRuns.last())}]ms",
        )
        Log.i(
            "DeutschPathPerf",
            "backup100cards_codec median=${"%.2f".format(backupRuns[3])}ms range=[${"%.2f".format(backupRuns.first())},${"%.2f".format(backupRuns.last())}]ms",
        )
        Log.i(
            "DeutschPathPerf",
            "db_exportBackupJson median=${"%.2f".format(exportRuns[3])}ms range=[${"%.2f".format(exportRuns.first())},${"%.2f".format(exportRuns.last())}]ms",
        )

        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = context.getDatabasePath("deutschpath.db")
        assertTrue("Expected deutschpath.db to exist", dbFile.exists())
        SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            db.rawQuery("PRAGMA integrity_check", null).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("ok", c.getString(0))
            }
            db.rawQuery("PRAGMA journal_mode", null).use { c ->
                assertTrue(c.moveToFirst())
                val mode = c.getString(0)
                Log.i("DeutschPathDb", "integrity=ok journal_mode=$mode")
                assertEquals("truncate", mode.lowercase())
            }
        }
    }
}
