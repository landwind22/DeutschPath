package com.deutschpath.core.data

import com.deutschpath.core.data.packs.ContentPackIngestor
import com.deutschpath.core.data.repository.BackupSanitizer
import com.deutschpath.core.domain.srs.Sm2Scheduler
import com.deutschpath.core.model.ContentPackPayload
import com.deutschpath.core.model.DailyActivity
import com.deutschpath.core.model.DeutschPathBackup
import com.deutschpath.core.model.Exercise
import com.deutschpath.core.model.GrammaticalGender
import com.deutschpath.core.model.SrsCard
import com.deutschpath.core.model.UserPreferences
import java.io.File
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentPackAndBackupTest {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test
    fun `both content packs deserialize cleanly with valid curriculum integrity`() {
        val coreFile = File("src/main/assets/packs/pack_a1_core.json")
        val bridgeFile = File("src/main/assets/packs/pack_a2_bridge.json")
        val core = json.decodeFromString<ContentPackPayload>(coreFile.readText())
        val bridge = json.decodeFromString<ContentPackPayload>(bridgeFile.readText())

        assertEquals(5, core.units.size)
        assertEquals(1, bridge.units.size)

        val allVocab = core.vocabulary + bridge.vocabulary
        assertTrue("Expected >= 100 vocab items, got ${allVocab.size}", allVocab.size >= 100)
        assertEquals(allVocab.size, allVocab.map { it.id }.toSet().size)

        val allUnits = core.units + bridge.units
        val allLessons = core.lessons + bridge.lessons
        val allExercises = core.exercises + bridge.exercises
        val allGuides = core.grammarGuides + bridge.grammarGuides
        val allStories = core.stories + bridge.stories

        allUnits.forEach { unit ->
            assertTrue("Missing guide for ${unit.id}", allGuides.any { it.unitId == unit.id })
            assertTrue("Missing story for ${unit.id}", allStories.any { it.unitId == unit.id })
            val unitLessons = allLessons.filter { it.unitId == unit.id }
            assertEquals("Unit ${unit.id} should have 3 lessons", 3, unitLessons.size)
            unitLessons.forEach { lesson ->
                val lessonEx = allExercises.filter { it.lessonId == lesson.id }
                assertTrue("Lesson ${lesson.id} should have >= 5 exercises", lessonEx.size >= 5)
            }
        }

        allExercises.forEach { ex ->
            when (ex) {
                is Exercise.MultipleChoice -> assertTrue(ex.correctIndex in ex.options.indices)
                is Exercise.ListeningComprehension -> assertTrue(ex.correctIndex in ex.options.indices)
                is Exercise.FillInTheBlank -> assertTrue(ex.blankAnswer.isNotBlank())
                is Exercise.WordMatch -> assertTrue(ex.pairs.size >= 3)
                is Exercise.SentenceBuild -> {
                    assertTrue(ex.targetGermanTokens.isNotEmpty())
                    val overlap = ex.targetGermanTokens.toSet().intersect(ex.distractorTokens.toSet())
                    assertTrue("Token overlap in ${ex.id}: $overlap", overlap.isEmpty())
                }
                is Exercise.SpeakingDrill -> assertTrue(ex.targetGerman.isNotBlank())
            }
        }

        allVocab.filter { it.partOfSpeech == "noun" }.forEach { noun ->
            assertTrue("Noun ${noun.german} missing gender", noun.article != GrammaticalGender.NONE)
            assertTrue("Noun ${noun.german} missing IPA", noun.ipa.startsWith("["))
        }
    }

    @Test
    fun `backup serialization round trips losslessly`() {
        val backup = DeutschPathBackup(
            exportedAtEpochMs = 1_767_000_000_000L,
            completedLessonIds = listOf("u1_l1", "u1_l2"),
            completedStoryIds = listOf("story_u1"),
            lessonBestScores = mapOf("u1_l1" to 100, "u1_l2" to 85),
            dailyActivities = emptyList(),
            srsCards = listOf(
                SrsCard(
                    id = "srs_v_kaffee",
                    vocabId = "v_kaffee",
                    unitId = "unit_3",
                    frontGerman = "der Kaffee",
                    backEnglish = "coffee",
                    ipa = "[ˈkafe]",
                    article = GrammaticalGender.DER,
                    exampleGerman = "Ich möchte einen Kaffee.",
                    repetitions = 2,
                    intervalDays = 6,
                ),
            ),
            unlockedAchievements = emptyList(),
            installedPackIds = listOf("pack_a1_core", "pack_a2_bridge"),
            preferences = UserPreferences(dailyXpGoal = 75, heartsEnabled = true),
            bestSpeakingScore = 94,
            storiesCompleted = 1,
            heartsRemaining = 4,
        )
        val encoded = json.encodeToString(backup)
        val decoded = BackupSanitizer.sanitize(encoded, json, setOf("pack_a1_core", "pack_a2_bridge"))
        assertEquals(backup, decoded)
    }

    @Test
    fun `backup sanitizer clamps invalid fields and strips unknown packs`() {
        val hostile = DeutschPathBackup(
            schemaVersion = 1,
            exportedAtEpochMs = 1L,
            completedLessonIds = listOf("u1_l1", "u1_l1"),
            completedStoryIds = listOf("story_u1", "story_u1"),
            lessonBestScores = mapOf("u1_l1" to 999),
            dailyActivities = emptyList(),
            srsCards = listOf(
                SrsCard(
                    id = "bad",
                    vocabId = "v1",
                    unitId = "u1",
                    frontGerman = "der Test",
                    backEnglish = "test",
                    ipa = "[tɛst]",
                    article = GrammaticalGender.DER,
                    exampleGerman = "",
                    repetitions = -3,
                    intervalDays = -5,
                    easeFactor = 0.1,
                    totalReviews = -1,
                    lapses = -2,
                ),
            ),
            unlockedAchievements = emptyList(),
            installedPackIds = listOf("pack_a1_core", "../evil_pack"),
            preferences = UserPreferences(dailyXpGoal = 99999),
            bestSpeakingScore = 250,
            storiesCompleted = -4,
            heartsRemaining = -10,
        )
        val sanitized = BackupSanitizer.sanitize(
            json.encodeToString(hostile),
            json,
            setOf("pack_a1_core", "pack_a2_bridge"),
        )
        assertEquals(listOf("u1_l1"), sanitized.completedLessonIds)
        assertEquals(listOf("story_u1"), sanitized.completedStoryIds)
        assertEquals(100, sanitized.lessonBestScores["u1_l1"])
        assertEquals(500, sanitized.preferences.dailyXpGoal)
        assertEquals(100, sanitized.bestSpeakingScore)
        assertEquals(0, sanitized.storiesCompleted)
        assertEquals(0, sanitized.heartsRemaining)
        assertEquals(listOf("pack_a1_core"), sanitized.installedPackIds)
        val card = sanitized.srsCards.single()
        assertEquals(0, card.repetitions)
        assertEquals(0, card.intervalDays)
        assertEquals(Sm2Scheduler.MIN_EASE_FACTOR, card.easeFactor, 0.0001)
        assertEquals(0, card.totalReviews)
        assertEquals(0, card.lapses)
    }

    @Test
    fun `backup sanitizer clamps upper bounds and non finite ease factors`() {
        val extreme = DeutschPathBackup(
            schemaVersion = 1,
            exportedAtEpochMs = 1L,
            completedLessonIds = emptyList(),
            lessonBestScores = emptyMap(),
            dailyActivities = listOf(
                DailyActivity(
                    epochDay = 20_000L,
                    xpEarned = Int.MAX_VALUE,
                    lessonsCompleted = 999_999,
                    reviewsCompleted = 999_999,
                    speakingAttempts = 999_999,
                ),
            ),
            srsCards = listOf(
                SrsCard(
                    id = "c1",
                    vocabId = "v1",
                    unitId = "u1",
                    frontGerman = "der Baum",
                    backEnglish = "tree",
                    ipa = "[baʊ̯m]",
                    article = GrammaticalGender.DER,
                    exampleGerman = "",
                    repetitions = 999_999,
                    intervalDays = 999_999,
                    easeFactor = 1234.5,
                    nextReviewEpochDay = Long.MAX_VALUE,
                    totalReviews = 999_999,
                    lapses = 999_999,
                ),
                SrsCard(
                    id = "c2",
                    vocabId = "v2",
                    unitId = "u1",
                    frontGerman = "die Tür",
                    backEnglish = "door",
                    ipa = "[tyːɐ̯]",
                    article = GrammaticalGender.DIE,
                    exampleGerman = "",
                    easeFactor = 99.0,
                    nextReviewEpochDay = -5L,
                ),
            ),
            unlockedAchievements = emptyList(),
            installedPackIds = emptyList(),
            preferences = UserPreferences(),
            storiesCompleted = 999_999,
        )
        val raw = json.encodeToString(extreme).replace("1234.5", "1e309")
        val strictRejected = runCatching {
            BackupSanitizer.sanitize(raw, json, setOf("pack_a1_core"))
        }.isFailure
        assertTrue("Strict JSON must reject Infinity (1e309)", strictRejected)

        val lenientJson = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            allowSpecialFloatingPointValues = true
        }
        val sanitized = BackupSanitizer.sanitize(
            raw,
            lenientJson,
            setOf("pack_a1_core"),
        )
        assertEquals(10_000, sanitized.storiesCompleted)
        val day = sanitized.dailyActivities.single()
        assertEquals(100_000, day.xpEarned)
        assertEquals(10_000, day.lessonsCompleted)
        assertEquals(10_000, day.reviewsCompleted)
        assertEquals(10_000, day.speakingAttempts)
        val c1 = sanitized.srsCards[0]
        assertEquals(10_000, c1.repetitions)
        assertEquals(36_500, c1.intervalDays)
        assertEquals(2.5, c1.easeFactor, 0.0001)
        assertEquals(100_000L, c1.nextReviewEpochDay)
        assertEquals(100_000, c1.totalReviews)
        assertEquals(100_000, c1.lapses)
        val c2 = sanitized.srsCards[1]
        assertEquals(5.0, c2.easeFactor, 0.0001)
        assertEquals(0L, c2.nextReviewEpochDay)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `backup sanitizer rejects oversized payload`() {
        val huge = "a".repeat(BackupSanitizer.MAX_BACKUP_BYTES + 1)
        BackupSanitizer.sanitize(huge, json, setOf("pack_a1_core"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `backup sanitizer rejects unsupported schema version`() {
        val bad = DeutschPathBackup(
            schemaVersion = 99,
            exportedAtEpochMs = 1L,
            completedLessonIds = emptyList(),
            lessonBestScores = emptyMap(),
            dailyActivities = emptyList(),
            srsCards = emptyList(),
            unlockedAchievements = emptyList(),
            installedPackIds = emptyList(),
            preferences = UserPreferences(),
        )
        BackupSanitizer.sanitize(json.encodeToString(bad), json, setOf("pack_a1_core"))
    }

    @Test
    fun `content pack asset name validator blocks path traversal`() {
        ContentPackIngestor.validateAssetFileName("pack_a1_core.json")
        ContentPackIngestor.validateAssetFileName("pack_a2_bridge.json")
        val badNames = listOf("../secret.json", "packs/evil.json", "pack.txt", "PACK.json", "")
        badNames.forEach { bad ->
            val threw = runCatching { ContentPackIngestor.validateAssetFileName(bad) }.isFailure
            assertTrue("Expected rejection for $bad", threw)
        }
    }
}
