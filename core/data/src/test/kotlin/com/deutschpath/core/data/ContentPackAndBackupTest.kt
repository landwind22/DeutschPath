package com.deutschpath.core.data

import com.deutschpath.core.data.di.DataProvidesModule
import com.deutschpath.core.data.packs.ContentPackIngestor
import com.deutschpath.core.data.packs.DatabaseSeeder
import com.deutschpath.core.data.packs.PackUpgrade
import com.deutschpath.core.data.packs.packUpgrade
import com.deutschpath.core.data.repository.BackupSanitizer
import com.deutschpath.core.data.repository.speakingAttemptXp
import com.deutschpath.core.domain.srs.Sm2Scheduler
import com.deutschpath.core.model.AchievementId
import com.deutschpath.core.model.BackupPreview
import com.deutschpath.core.model.CompletionRecord
import com.deutschpath.core.model.ContentPackPayload
import com.deutschpath.core.model.DailyActivity
import com.deutschpath.core.model.DeutschPathBackup
import com.deutschpath.core.model.Exercise
import com.deutschpath.core.model.GrammaticalGender
import com.deutschpath.core.model.PackInstallState
import com.deutschpath.core.model.SrsCard
import com.deutschpath.core.model.ThemeMode
import com.deutschpath.core.model.UserPreferences
import java.io.File
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentPackAndBackupTest {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test
    fun `all seven content packs deserialize cleanly with valid curriculum integrity`() {
        val packFiles = listOf(
            "pack_a1_core.json",
            "pack_a2_bridge.json",
            "pack_a2_navigator.json",
            "pack_b1_champion.json",
            "pack_immersion_media.json",
            "pack_b2_vanguard.json",
            "pack_c1_master.json",
        ).map { File("src/main/assets/packs/$it") }
        val packs = packFiles.map { json.decodeFromString<ContentPackPayload>(it.readText()) }
        val totalBytes = packFiles.sumOf { it.length() }
        assertTrue("Expected total packs < 1 MB, got $totalBytes bytes", totalBytes < 1024 * 1024)

        val core = packs.first { it.packId == "pack_a1_core" }
        val bridge = packs.first { it.packId == "pack_a2_bridge" }
        val navigator = packs.first { it.packId == "pack_a2_navigator" }
        val champion = packs.first { it.packId == "pack_b1_champion" }
        val vanguard = packs.first { it.packId == "pack_b2_vanguard" }
        val master = packs.first { it.packId == "pack_c1_master" }
        val immersion = packs.first { it.packId == "pack_immersion_media" }

        assertEquals(8, core.units.size)
        assertEquals(3, bridge.units.size)
        assertEquals(4, navigator.units.size)
        assertEquals(3, champion.units.size)
        assertEquals(3, vanguard.units.size)
        assertEquals(3, master.units.size)
        assertEquals(0, immersion.units.size)

        val allSections = packs.flatMap { it.sections }
        val allUnits = packs.flatMap { it.units }
        val allLessons = packs.flatMap { it.lessons }
        val allExercises = packs.flatMap { it.exercises }
        val allVocab = packs.flatMap { it.vocabulary }
        val allGuides = packs.flatMap { it.grammarGuides }
        val allStories = packs.flatMap { it.stories }
        val allRadio = packs.flatMap { it.radioEpisodes }
        val allVideos = packs.flatMap { it.videoLessons }

        assertEquals(7, allSections.size)
        assertEquals(24, allUnits.size)
        assertEquals(72, allLessons.size)
        assertTrue("Expected >= 360 exercises, got ${allExercises.size}", allExercises.size >= 360)
        assertTrue("Expected >= 425 vocab items, got ${allVocab.size}", allVocab.size >= 425)
        assertEquals(24, allGuides.size)
        assertEquals(28, allStories.size)
        assertEquals(21, allRadio.size)
        assertEquals(16, allVideos.size)

        assertEquals(allVocab.size, allVocab.map { it.id }.toSet().size)
        assertEquals(allStories.size, allStories.map { it.id }.toSet().size)
        assertEquals(allRadio.size, allRadio.map { it.id }.toSet().size)
        assertEquals(allVideos.size, allVideos.map { it.id }.toSet().size)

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
                is Exercise.MultipleChoice -> {
                    assertTrue(ex.correctIndex in ex.options.indices)
                    assertTrue("Placeholder option in ${ex.id}", ex.options.none { "__" in it })
                }
                is Exercise.ListeningComprehension -> {
                    assertTrue(ex.correctIndex in ex.options.indices)
                    assertTrue("Placeholder option in ${ex.id}", ex.options.none { "__" in it })
                }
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

        val videosDir = File("../../app/src/main/assets/videos")
        allVideos.forEach { video ->
            assertTrue("Bad asset filename ${video.assetVideoFile}", Regex("^[a-z0-9_]+\\.mp4$").matches(video.assetVideoFile))
            assertTrue("Missing video asset ${video.assetVideoFile}", File(videosDir, video.assetVideoFile).exists())
            video.cues.forEach { cue ->
                assertTrue("Bad cue range in ${video.id}", cue.startMs in 0 until cue.endMs)
            }
            video.checkpoints.forEach { cp ->
                assertTrue("Bad checkpoint index in ${video.id}", cp.correctIndex in cp.options.indices)
            }
        }
        allRadio.forEach { ep ->
            assertTrue("Empty lines in ${ep.id}", ep.lines.isNotEmpty())
            ep.checkpoints.forEach { cp ->
                assertTrue("Bad checkpoint index in ${ep.id}", cp.correctIndex in cp.options.indices)
            }
        }
    }

    @Test
    fun `every pack has the version that the catalog promises`() {
        DatabaseSeeder.CATALOG.forEach { entry ->
            val payload = json.decodeFromString<ContentPackPayload>(File("src/main/assets/packs/${entry.assetFileName}").readText())
            assertEquals("Raise both versions of ${entry.id} together", payload.version, entry.version)
        }
    }

    @Test
    fun `a sentence build shows one English sentence`() {
        val twoSentences = exercisesOf<Exercise.SentenceBuild>()
            .filterNot { it.prompt.contains(it.englishPrompt.trimEnd('.', '!', '?'), ignoreCase = true) }
            .map { "${it.id}: ${it.prompt} / ${it.englishPrompt}" }
        assertEquals(emptyList<String>(), twoSentences)
    }

    @Test
    fun `no clip gives the answer away before the check`() {
        val spoilers = exercisesOf<Exercise.MultipleChoice>().mapNotNull { ex ->
            val clip = ex.germanAudioText.orEmpty()
            val answer = ex.options[ex.correctIndex]
            // The lesson keeps a clip that says the whole answer for after the check.
            if (clip.contains(answer.trim('.', '!', '?', ' '), ignoreCase = true)) return@mapNotNull null
            val known = (ex.options - answer + ex.prompt).flatMap { phrasesOf(it) }.toSet()
            val given = phrasesOf(answer).filter { it !in known && it in phrasesOf(clip) }
            "${ex.id}: $given".takeIf { given.isNotEmpty() }
        }
        assertEquals(emptyList<String>(), spoilers)
    }

    @Test
    fun `no word hint spells the answer`() {
        val spoilers = exercisesOf<Exercise.FillInTheBlank>().flatMap { ex ->
            val answers = (ex.acceptedAnswers + ex.blankAnswer).map { it.lowercase() }
            val areChoices = ex.wordHints.any { it.lowercase() in answers }
            // "Complete the advice with 'sollen'" names the verb on purpose.
            val secret = answers.filter { it !in wordsOf(ex.prompt) }
            ex.wordHints
                .filter { hint -> !areChoices && secret.any { it in wordsOf(hint) || it == wordsOf(hint).joinToString("") } }
                .map { "${ex.id}: $it" }
        }
        assertEquals(emptyList<String>(), spoilers)
    }

    @Test
    fun `a hint about a sound names a word of its own sentence`() {
        val soundInWord = Regex("""'?([äöüß]|(?<=')\p{L}{1,4}(?='))'? in (?!position)(\p{L}+)""")
        val strayHints = exercisesOf<Exercise.SpeakingDrill>().flatMap { ex ->
            listOfNotNull(ex.grammarHint, ex.phoneticFocus).flatMap { hint ->
                soundInWord.findAll(hint).filter { match ->
                    val (sound, word) = match.destructured
                    word.lowercase() !in wordsOf(ex.targetGerman) || (sound in listOf("ä", "ö", "ü", "ß") && sound !in word)
                }.map { "${ex.id}: ${it.value}" }
            }
        }
        assertEquals(emptyList<String>(), strayHints)
    }

    private inline fun <reified T : Exercise> exercisesOf(): List<T> =
        DatabaseSeeder.CATALOG
            .flatMap { json.decodeFromString<ContentPackPayload>(File("src/main/assets/packs/${it.assetFileName}").readText()).exercises }
            .filterIsInstance<T>()

    private fun wordsOf(text: String): List<String> = Regex("\\p{L}+").findAll(text.lowercase()).map { it.value }.toList()

    /** Every run of words in [text], so "ohne mich" is found in "ohne mich zu fragen". */
    private fun phrasesOf(text: String): Set<List<String>> {
        val words = wordsOf(text)
        return words.indices.flatMap { from -> (from + 1..words.size).map { to -> words.subList(from, to) } }.toSet()
    }

    @Test
    fun `a pack whose upgrade failed is tried again as long as its old content is there`() {
        val catalog = DatabaseSeeder.CATALOG.first { it.id == DatabaseSeeder.BRIDGE_PACK_ID }
        val outdated = catalog.copy(version = catalog.version - 1)
        fun upgrade(state: PackInstallState, version: Int, hasContent: Boolean) =
            packUpgrade(outdated.copy(installState = state.name, version = version), catalog, hasContent)

        assertEquals(PackUpgrade.REPLACE_CONTENT, upgrade(PackInstallState.INSTALLED, outdated.version, hasContent = true))
        assertEquals(PackUpgrade.REPLACE_CONTENT, upgrade(PackInstallState.FAILED, outdated.version, hasContent = true))
        assertEquals(PackUpgrade.REPLACE_CONTENT, upgrade(PackInstallState.FAILED, catalog.version, hasContent = true))
        assertEquals(PackUpgrade.METADATA_ONLY, upgrade(PackInstallState.AVAILABLE, outdated.version, hasContent = false))
        assertEquals(PackUpgrade.NONE, upgrade(PackInstallState.FAILED, catalog.version, hasContent = false))
        assertEquals(PackUpgrade.NONE, upgrade(PackInstallState.INSTALLED, catalog.version, hasContent = true))
    }

    @Test
    fun `a speaking attempt that is only noise earns no XP`() {
        assertEquals(listOf(0, 0, 3, 3, 8, 8), listOf(0, 19, 20, 69, 70, 100).map { speakingAttemptXp(it) })
    }

    @Test
    fun `backup keeps completion counts and dates and drops records of unknown ids`() {
        val backup = emptyBackup().copy(
            completedLessonIds = listOf("u1_l1"),
            completedStoryIds = listOf("story_u1"),
            lessonCompletions = listOf(
                CompletionRecord("u1_l1", completedCount = 4, lastCompletedEpochDay = 20_800L),
                CompletionRecord("not_completed", completedCount = 9, lastCompletedEpochDay = 20_800L),
            ),
            storyCompletions = listOf(CompletionRecord("story_u1", completedCount = -2, lastCompletedEpochDay = -7L)),
        )

        val restored = BackupSanitizer.sanitize(json.encodeToString(backup), json, emptySet())

        assertEquals(listOf(CompletionRecord("u1_l1", 4, 20_800L)), restored.lessonCompletions)
        assertEquals(listOf(CompletionRecord("story_u1", 1, 0L)), restored.storyCompletions)
        assertEquals(emptyList<CompletionRecord>(), restored.videoCompletions)
    }

    @Test
    fun `backup keeps finished roleplays, and the learner's place only if its lesson was finished`() {
        val backup = emptyBackup().copy(
            completedLessonIds = listOf("u1_l1", "u1_l2"),
            completedRoleplayIds = listOf("cafe_order", "cafe_order"),
            roleplayCompletions = listOf(
                CompletionRecord("cafe_order", completedCount = -2, lastCompletedEpochDay = -7L),
                CompletionRecord("not_completed", completedCount = 9, lastCompletedEpochDay = 20_800L),
            ),
            lastNewLessonId = "u1_l1",
        )
        fun restored(backup: DeutschPathBackup) = BackupSanitizer.sanitize(json.encodeToString(backup), json, emptySet())

        assertEquals(listOf("cafe_order"), restored(backup).completedRoleplayIds)
        assertEquals(listOf(CompletionRecord("cafe_order", 1, 0L)), restored(backup).roleplayCompletions)
        assertEquals("u1_l1", restored(backup).lastNewLessonId)
        assertNull(restored(backup.copy(lastNewLessonId = "not_completed")).lastNewLessonId)
    }

    @Test
    fun `backup from a newer version loses only the values this version does not know`() {
        val raw = """
            {
              "exportedAtEpochMs": 1,
              "completedLessonIds": ["u1_l1"],
              "lessonBestScores": {"u1_l1": 90},
              "dailyActivities": [],
              "srsCards": [],
              "unlockedAchievements": [
                {"id": "FIRST_LESSON", "unlockedAtEpochDay": 5},
                {"id": "WALKED_ON_THE_MOON", "unlockedAtEpochDay": 6}
              ],
              "installedPackIds": [],
              "preferences": {"themeMode": "NEON", "dailyXpGoal": 80},
              "callSessions": [
                {"id": "c1", "persona": "ROBOT", "topicId": "t", "cefrLevel": "A1", "epochDay": 1, "durationSeconds": 1,
                 "userTurns": 1, "averagePronunciation": 1, "correctionsCount": 0, "usedBlindListening": false, "xpEarned": 1, "summary": ""}
              ]
            }
        """.trimIndent()

        val restored = BackupSanitizer.sanitize(raw, DataProvidesModule.provideJson(), emptySet())

        assertEquals(listOf("u1_l1"), restored.completedLessonIds)
        assertEquals(listOf(AchievementId.FIRST_LESSON), restored.unlockedAchievements.map { it.id })
        assertEquals(ThemeMode.SYSTEM, restored.preferences.themeMode)
        assertEquals(80, restored.preferences.dailyXpGoal)
        assertTrue(restored.callSessions.isEmpty())
    }

    @Test
    fun `a file that is not a backup is rejected as unreadable`() {
        listOf("", "null", "[]", "42", "{", "{}").forEach { raw ->
            val error = runCatching { BackupSanitizer.sanitize(raw, DataProvidesModule.provideJson(), emptySet()) }.exceptionOrNull()
            assertTrue("Expected a SerializationException for '$raw', got $error", error is SerializationException)
        }
    }

    @Test
    fun `a file nested absurdly deep is rejected as unreadable`() {
        val deep = "[".repeat(100_000) + "]".repeat(100_000)
        listOf(deep, """{"completedLessonIds":$deep}""", """{"srsCards":[{"id":$deep}]}""", """{"newField":$deep}""").forEach { file ->
            assertThrows(SerializationException::class.java) { BackupSanitizer.sanitize(file, json, emptySet()) }
        }
    }

    @Test
    fun `brackets inside a text do not count as nesting`() {
        val name = "[{".repeat(100) + "\\\"" + "[{".repeat(100)
        val backup = """{"schemaVersion":3,"exportedAtEpochMs":1,"completedLessonIds":["$name"],"lessonBestScores":{},"dailyActivities":[],"srsCards":[],"unlockedAchievements":[],"installedPackIds":[],"preferences":{}}"""
        assertEquals(1, BackupSanitizer.sanitize(backup, json, emptySet()).completedLessonIds.size)
    }

    @Test
    fun `preview tells what a backup holds`() {
        val backup = emptyBackup().copy(
            exportedAtEpochMs = 1_767_000_000_000L,
            completedLessonIds = listOf("u1_l1", "u1_l2"),
            dailyActivities = listOf(10L, 11L, 12L, 20L).map { DailyActivity(it, xpEarned = 30, lessonsCompleted = 1, reviewsCompleted = 0) } +
                DailyActivity(13L, xpEarned = 0, lessonsCompleted = 0, reviewsCompleted = 0),
            srsCards = listOf(SrsCard("c1", "v1", "u1", "der Test", "test", "[tɛst]", GrammaticalGender.DER, "")),
        )

        assertEquals(
            BackupPreview(
                totalXp = 120,
                lessonsCompleted = 2,
                longestStreakDays = 3,
                srsCardCount = 1,
                exportedAtEpochMs = 1_767_000_000_000L,
            ),
            BackupSanitizer.preview(backup),
        )
        assertEquals(BackupPreview(0, 0, 0, 0, exportedAtEpochMs = null), BackupSanitizer.preview(emptyBackup()))
    }

    private fun emptyBackup() = DeutschPathBackup(
        exportedAtEpochMs = 0L,
        completedLessonIds = emptyList(),
        lessonBestScores = emptyMap(),
        dailyActivities = emptyList(),
        srsCards = emptyList(),
        unlockedAchievements = emptyList(),
        installedPackIds = emptyList(),
        preferences = UserPreferences(),
    )

    @Test
    fun `backup v1 JSON imports cleanly into schema v2 with defaults`() {
        val v1Json = """
            {
              "schemaVersion": 1,
              "exportedAtEpochMs": 1767000000000,
              "completedLessonIds": ["u1_l1"],
              "completedStoryIds": ["story_u1"],
              "lessonBestScores": {"u1_l1": 90},
              "dailyActivities": [],
              "srsCards": [],
              "unlockedAchievements": [],
              "installedPackIds": ["pack_a1_core"],
              "preferences": {},
              "bestSpeakingScore": 80,
              "storiesCompleted": 1,
              "heartsRemaining": 5
            }
        """.trimIndent()
        val decoded = BackupSanitizer.sanitize(v1Json, json, setOf("pack_a1_core"))
        assertEquals(1, decoded.schemaVersion)
        assertEquals(emptyList<String>(), decoded.completedRadioIds)
        assertEquals(emptyList<String>(), decoded.completedVideoIds)
        assertEquals(emptyList<String>(), decoded.claimedQuestIds)
        assertEquals(0, decoded.matchBlitzBestScore)
        assertEquals(emptyList<String>(), decoded.completedRoleplayIds)
        assertNull(decoded.lastNewLessonId)
    }

    @Test
    fun `backup v2 clamps matchBlitzBestScore and deduplicates media and quest ids`() {
        val backup = DeutschPathBackup(
            schemaVersion = DeutschPathBackup.CURRENT_SCHEMA_VERSION,
            exportedAtEpochMs = 1L,
            completedLessonIds = listOf("u1_l1"),
            completedRadioIds = listOf("radio_u1", "radio_u1"),
            completedVideoIds = listOf("video_berlin_greetings", "video_berlin_greetings"),
            claimedQuestIds = listOf("quest_100_xp", "quest_100_xp", "foo_-999_bar", "quest_999999999_xp"),
            lessonBestScores = emptyMap(),
            dailyActivities = listOf(
                com.deutschpath.core.model.DailyActivity(-5L, 10, 1, 0, 0),
                com.deutschpath.core.model.DailyActivity(0L, 20, 1, 0, 0),
            ),
            srsCards = listOf(
                SrsCard("c1", "v1", "u1", "der Test", "test", "[tɛst]", GrammaticalGender.DER, ""),
                SrsCard("c2", "v1", "u1", "der Test dup", "test", "[tɛst]", GrammaticalGender.DER, ""),
            ),
            unlockedAchievements = listOf(
                com.deutschpath.core.model.Achievement(com.deutschpath.core.model.AchievementId.FIRST_LESSON, -10L),
                com.deutschpath.core.model.Achievement(com.deutschpath.core.model.AchievementId.FIRST_LESSON, 50L),
            ),
            installedPackIds = listOf("pack_a1_core", "pack_immersion_media"),
            preferences = UserPreferences(),
            matchBlitzBestScore = 999_999,
        )
        val sanitized = BackupSanitizer.sanitize(
            json.encodeToString(backup),
            json,
            setOf("pack_a1_core", "pack_immersion_media"),
        )
        assertEquals(listOf("radio_u1"), sanitized.completedRadioIds)
        assertEquals(listOf("video_berlin_greetings"), sanitized.completedVideoIds)
        assertEquals(listOf("quest_100_xp"), sanitized.claimedQuestIds)
        assertEquals(1, sanitized.dailyActivities.size)
        assertEquals(0L, sanitized.dailyActivities.single().epochDay)
        assertEquals(1, sanitized.srsCards.size)
        assertEquals(1, sanitized.unlockedAchievements.size)
        assertEquals(0L, sanitized.unlockedAchievements.single().unlockedAtEpochDay)
        assertEquals(10_000, sanitized.matchBlitzBestScore)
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
            completedRoleplayIds = listOf("cafe_order"),
            roleplayCompletions = listOf(CompletionRecord("cafe_order", 2, 20_800L)),
            lastNewLessonId = "u1_l2",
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

    @Test
    fun `backup v3 sanitizes call sessions and learner memory facts and preserves v2 compat`() {
        val v3 = DeutschPathBackup(
            schemaVersion = DeutschPathBackup.CURRENT_SCHEMA_VERSION,
            exportedAtEpochMs = 42L,
            completedLessonIds = emptyList(),
            lessonBestScores = emptyMap(),
            dailyActivities = emptyList(),
            srsCards = emptyList(),
            unlockedAchievements = emptyList(),
            installedPackIds = listOf("pack_a1_core"),
            preferences = UserPreferences(),
            callSessions = listOf(
                com.deutschpath.core.model.CallSessionRecord(
                    id = "c1",
                    persona = com.deutschpath.core.model.CallPersona.KLARA,
                    topicId = "berlin_cafe",
                    cefrLevel = com.deutschpath.core.model.CefrLevel.A1_INTRO,
                    epochDay = 2L,
                    durationSeconds = 40,
                    userTurns = 2,
                    averagePronunciation = 60,
                    correctionsCount = 1,
                    usedBlindListening = false,
                    xpEarned = 28,
                    summary = "stale",
                ),
                com.deutschpath.core.model.CallSessionRecord(
                    id = "c1",
                    persona = com.deutschpath.core.model.CallPersona.BRUNO,
                    topicId = "berlin_cafe",
                    cefrLevel = com.deutschpath.core.model.CefrLevel.A1_INTRO,
                    epochDay = 10L,
                    durationSeconds = 30,
                    userTurns = 3,
                    averagePronunciation = 80,
                    correctionsCount = 0,
                    usedBlindListening = false,
                    xpEarned = 32,
                    summary = "newest",
                ),
                com.deutschpath.core.model.CallSessionRecord(
                    id = "c2",
                    persona = com.deutschpath.core.model.CallPersona.KLARA,
                    topicId = "berlin_cafe",
                    cefrLevel = com.deutschpath.core.model.CefrLevel.A1_INTRO,
                    epochDay = -5L,
                    durationSeconds = 99_999,
                    userTurns = 5,
                    averagePronunciation = 140,
                    correctionsCount = 1,
                    usedBlindListening = true,
                    xpEarned = 999,
                    summary = "x".repeat(400),
                ),
            ),
            learnerMemoryFacts = listOf(
                com.deutschpath.core.model.LearnerMemoryFact("m1", "profile", "name", "Old", "", 2L),
                com.deutschpath.core.model.LearnerMemoryFact("m2", "profile", "name", "New", "", 5L),
                com.deutschpath.core.model.LearnerMemoryFact("m3", "location", "city", "A".repeat(120), "ich wohne in", -2L),
            ),
        )
        val sanitized = BackupSanitizer.sanitize(json.encodeToString(v3), json, setOf("pack_a1_core"))
        assertEquals(2, sanitized.callSessions.size)
        val newestCall = sanitized.callSessions.first { it.id == "c1" }
        assertEquals(10L, newestCall.epochDay)
        assertEquals("newest", newestCall.summary)
        val clampedCall = sanitized.callSessions.first { it.id == "c2" }
        assertEquals(0L, clampedCall.epochDay)
        assertEquals(7_200, clampedCall.durationSeconds)
        assertEquals(100, clampedCall.averagePronunciation)
        assertEquals(500, clampedCall.xpEarned)
        assertEquals(240, clampedCall.summary.length)
        assertEquals(2, sanitized.learnerMemoryFacts.size)
        val newestFact = sanitized.learnerMemoryFacts.first { it.factKey == "name" }
        assertEquals("New", newestFact.factValue)
        assertEquals(5L, newestFact.updatedAtEpochDay)
        val clampedFact = sanitized.learnerMemoryFacts.first { it.factKey == "city" }
        assertEquals(60, clampedFact.factValue.length)
        assertEquals(0L, clampedFact.updatedAtEpochDay)

        val v2Json = """
            {
              "schemaVersion": 2,
              "exportedAtEpochMs": 1,
              "completedLessonIds": [],
              "lessonBestScores": {},
              "dailyActivities": [],
              "srsCards": [],
              "unlockedAchievements": [],
              "installedPackIds": ["pack_a1_core"],
              "preferences": {}
            }
        """.trimIndent()
        val decodedV2 = BackupSanitizer.sanitize(v2Json, json, setOf("pack_a1_core"))
        assertEquals(emptyList<com.deutschpath.core.model.CallSessionRecord>(), decodedV2.callSessions)
        assertEquals(emptyList<com.deutschpath.core.model.LearnerMemoryFact>(), decodedV2.learnerMemoryFacts)
        assertEquals(emptyList<Long>(), decodedV2.preferences.streakFreezeUsedEpochDays)
    }

    @Test
    fun `backup sanitizer drops out-of-range deduplicates and caps streakFreezeUsedEpochDays`() {
        val rawDays = (0..75).map { it.toLong() } + listOf(-10L, 50L, 50L, 999_999L)
        val backup = DeutschPathBackup(
            schemaVersion = DeutschPathBackup.CURRENT_SCHEMA_VERSION,
            exportedAtEpochMs = 1L,
            completedLessonIds = emptyList(),
            lessonBestScores = emptyMap(),
            dailyActivities = emptyList(),
            srsCards = emptyList(),
            unlockedAchievements = emptyList(),
            installedPackIds = listOf("pack_a1_core"),
            preferences = UserPreferences(
                streakFreezeAvailable = false,
                streakFreezeUsedEpochDays = rawDays,
            ),
        )
        val sanitized = BackupSanitizer.sanitize(json.encodeToString(backup), json, setOf("pack_a1_core"))
        val frozen = sanitized.preferences.streakFreezeUsedEpochDays
        assertEquals(false, sanitized.preferences.streakFreezeAvailable)
        assertEquals(60, frozen.size)
        assertEquals(75L, frozen.first())
        assertEquals(16L, frozen.last())
        assertTrue(frozen.none { it < 0L || it > 100_000L })
        assertEquals(frozen.sortedDescending(), frozen)
        assertEquals(frozen.size, frozen.toSet().size)
    }

    @Test
    fun `backup sanitizer applies reminder defaults and clamps out-of-range reminder hours`() {
        val v1Json = """
            {
              "schemaVersion": 1,
              "exportedAtEpochMs": 1,
              "completedLessonIds": [],
              "lessonBestScores": {},
              "dailyActivities": [],
              "srsCards": [],
              "unlockedAchievements": [],
              "installedPackIds": ["pack_a1_core"],
              "preferences": {}
            }
        """.trimIndent()
        val decodedV1 = BackupSanitizer.sanitize(v1Json, json, setOf("pack_a1_core"))
        assertEquals(false, decodedV1.preferences.dailyReminderEnabled)
        assertEquals(19, decodedV1.preferences.dailyReminderHour)

        val low = DeutschPathBackup(
            schemaVersion = DeutschPathBackup.CURRENT_SCHEMA_VERSION,
            exportedAtEpochMs = 1L,
            completedLessonIds = emptyList(),
            lessonBestScores = emptyMap(),
            dailyActivities = emptyList(),
            srsCards = emptyList(),
            unlockedAchievements = emptyList(),
            installedPackIds = listOf("pack_a1_core"),
            preferences = UserPreferences(dailyReminderEnabled = true, dailyReminderHour = -5),
        )
        val sanitizedLow = BackupSanitizer.sanitize(json.encodeToString(low), json, setOf("pack_a1_core"))
        assertEquals(true, sanitizedLow.preferences.dailyReminderEnabled)
        assertEquals(0, sanitizedLow.preferences.dailyReminderHour)

        val high = low.copy(preferences = low.preferences.copy(dailyReminderHour = 99))
        val sanitizedHigh = BackupSanitizer.sanitize(json.encodeToString(high), json, setOf("pack_a1_core"))
        assertEquals(23, sanitizedHigh.preferences.dailyReminderHour)
    }
}
