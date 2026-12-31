package com.deutschpath.core.domain.usecase

import com.deutschpath.core.domain.ContentPackFixtures
import com.deutschpath.core.model.AchievementId
import com.deutschpath.core.model.DailyActivity
import com.deutschpath.core.model.Exercise
import com.deutschpath.core.model.GermanText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UseCasesTest {
    @Test
    fun `evaluate achievements unlocks expected milestones without duplicates`() {
        val uc = EvaluateAchievementsUseCase()
        val unlocked = uc.findNewlyUnlocked(
            alreadyUnlocked = setOf(AchievementId.FIRST_LESSON),
            lessonsCompleted = 3,
            currentStreakDays = 3,
            srsCardsCount = 26,
            bestSpeakingScore = 92,
            storiesCompleted = 1,
            completedUnitIds = setOf("unit_1", "unit_2", "unit_3", "unit_4_home"),
            installedOptionalPacks = 1,
        )
        assertFalse(AchievementId.FIRST_LESSON in unlocked)
        assertTrue(AchievementId.STREAK_3 in unlocked)
        assertTrue(AchievementId.VOCAB_25 in unlocked)
        assertTrue(AchievementId.FIRST_SPEAKING_90 in unlocked)
        assertTrue(AchievementId.FIRST_STORY in unlocked)
        assertTrue(AchievementId.UNIT_MASTER in unlocked)
        assertTrue(AchievementId.SECTION_1_COMPLETE in unlocked)
        assertTrue(AchievementId.PACK_EXPLORER in unlocked)
    }

    @Test
    fun `evaluate achievements unlocks media, blitz, sections and polyglot packs`() {
        val uc = EvaluateAchievementsUseCase()
        val unlocked = uc.findNewlyUnlocked(
            alreadyUnlocked = emptySet(),
            lessonsCompleted = 10,
            currentStreakDays = 7,
            srsCardsCount = 60,
            bestSpeakingScore = 95,
            storiesCompleted = 4,
            completedUnitIds = setOf("unit_1", "unit_2", "unit_3", "unit_4_home"),
            installedOptionalPacks = 3,
            radioCompletedCount = 2,
            videoCompletedCount = 1,
            matchBlitzBestScore = 12,
            completedSectionIds = setOf("sec_1", "sec_2", "sec_3", "sec_4", "sec_5", "sec_6", "sec_7"),
        )
        assertTrue(AchievementId.FIRST_RADIO in unlocked)
        assertTrue(AchievementId.FIRST_VIDEO in unlocked)
        assertTrue(AchievementId.MATCH_BLITZ_ACE in unlocked)
        assertTrue(AchievementId.SECTION_2_COMPLETE in unlocked)
        assertTrue(AchievementId.SECTION_3_COMPLETE in unlocked)
        assertTrue(AchievementId.A2_NAVIGATOR in unlocked)
        assertTrue(AchievementId.B1_CHAMPION in unlocked)
        assertTrue(AchievementId.B2_VANGUARD in unlocked)
        assertTrue(AchievementId.C1_MASTER in unlocked)
        assertTrue(AchievementId.POLYGLOT_PACKS in unlocked)
    }

    @Test
    fun `compute daily quests reflects activity progress and claimed state`() {
        val uc = ComputeDailyQuestsUseCase()
        val quests = uc(
            epochDay = 20_000L,
            dailyActivity = DailyActivity(
                epochDay = 20_000L,
                xpEarned = 50,
                lessonsCompleted = 1,
                reviewsCompleted = 2,
                speakingAttempts = 1,
            ),
            dailyXpGoal = 50,
            claimedQuestIds = setOf("quest_20000_xp"),
        )
        assertEquals(3, quests.size)
        val xpQuest = quests.first { it.id == "quest_20000_xp" }
        assertTrue(xpQuest.isCompleted)
        assertTrue(xpQuest.isClaimed)
        val lessonQuest = quests.first { it.id == "quest_20000_lessons" }
        assertFalse(lessonQuest.isCompleted)
        val practiceQuest = quests.first { it.id == "quest_20000_practice" }
        assertTrue(practiceQuest.isCompleted)
        assertFalse(practiceQuest.isClaimed)
    }

    @Test
    fun `fill in blank accepts umlaut and ignores punctuation`() {
        val uc = EvaluateExerciseAnswerUseCase()
        val ex = Exercise.FillInTheBlank(
            id = "e1",
            lessonId = "l1",
            prompt = "Complete",
            grammarHint = "",
            sentenceTemplate = "Ich ___ einen Kaffee.",
            blankAnswer = "möchte",
            acceptedAnswers = listOf("moechte"),
            translation = "I would like a coffee.",
        )
        assertEquals(AnswerGrade.CORRECT, uc.gradeText(ex, "Möchte!"))
        assertEquals(AnswerGrade.CORRECT, uc.gradeText(ex, "moechte"))
        assertEquals(AnswerGrade.CORRECT, uc.gradeText(ex, "“möchte”…"))
        assertEquals(AnswerGrade.WRONG, uc.gradeText(ex, "mache"))
        assertEquals(AnswerGrade.WRONG, uc.gradeText(ex, " … "))
    }

    @Test
    fun `fill in blank forgives a slip of the keyboard`() {
        listOf("Kofer" to "Koffer", "komen" to "kommen", "färst" to "fährst", "Verrsicherung" to "Versicherung").forEach { (typed, answer) ->
            assertEquals("$typed for $answer", AnswerGrade.TYPO, grade(typed, answer))
        }
    }

    @Test
    fun `a typo is matched to the accepted answer the learner meant`() {
        val exercise = fillIn("Geheimzahl", emptyList()).copy(acceptedAnswers = listOf("Geheimnummer"))
        assertEquals("Geheimnummer", EvaluateExerciseAnswerUseCase().intendedAnswer(exercise, "Geheimnumer"))
    }

    @Test
    fun `fill in blank never forgives another form or another word`() {
        listOf(
            "kauften" to "kaufen",
            "kaufe" to "kaufen",
            "lernt" to "lernst",
            "einem" to "einen",
            "keinen" to "einen",
            "kleine" to "keine",
            "mochte" to "möchte",
            "konnten" to "könnten",
            "sprachst" to "sprichst",
            "werden" to "worden",
            "halten" to "hatten",
            "is" to "ist",
        ).forEach { (typed, answer) ->
            assertEquals("$typed for $answer", AnswerGrade.WRONG, grade(typed, answer))
        }
    }

    @Test
    fun `a real word one consonant away from an answer in the packs is another word`() {
        val accepted = listOf(
            "Stollen" to "sollen",
            "sohlten" to "sollten",
            "hakten" to "hatten",
            "eignen" to "einen",
            "Gurtes" to "gutes",
            "wählend" to "Während",
        ).filter { (typed, answer) -> grade(typed, answer) != AnswerGrade.WRONG }
        assertEquals(emptyList<Pair<String, String>>(), accepted)
        assertEquals("not a word, so a slip", AnswerGrade.TYPO, grade("solllen", "sollen"))
    }

    @Test
    fun `a hint that is not the answer is wrong however close it is`() {
        assertEquals(AnswerGrade.WRONG, grade("Kofer", "Koffer", wordHints = listOf("Koffer", "Kofer")))
    }

    @Test
    fun `hints are choices only when they contain the answer`() {
        assertTrue(fillIn("Koffer", wordHints = listOf("Tasche", "koffer")).hintsAreChoices)
        assertTrue(fillIn("möchte", wordHints = listOf("moechte")).hintsAreChoices)
        assertFalse(fillIn("fährst", wordHints = listOf("fahren")).hintsAreChoices)
        assertFalse(fillIn("Koffer").hintsAreChoices)
    }

    @Test
    fun `no word of the course is accepted as a typo of another`() {
        val packs = ContentPackFixtures.packs
        val words = packs.flatMap { pack ->
            pack.vocabulary.flatMap { listOf(it.german, it.plural.orEmpty(), it.exampleGerman) } +
                pack.stories.flatMap { story -> story.lines.map { it.german } } +
                pack.radioEpisodes.flatMap { episode -> episode.lines.map { it.german } } +
                pack.videoLessons.flatMap { video -> video.cues.map { it.german } }
        }.flatMap { it.split(Regex("[^\\p{L}]+")) }.filter { it.isNotBlank() }.toSet()
        val uc = EvaluateExerciseAnswerUseCase()
        val confused = packs.flatMap { it.exercises }.filterIsInstance<Exercise.FillInTheBlank>().flatMap { exercise ->
            words.filter { uc.gradeText(exercise, it) == AnswerGrade.TYPO }.map { "${exercise.id}: $it for ${exercise.blankAnswer}" }
        }
        assertEquals(emptyList<String>(), confused)
    }

    private fun grade(typed: String, answer: String, wordHints: List<String> = emptyList()): AnswerGrade =
        EvaluateExerciseAnswerUseCase().gradeText(fillIn(answer, wordHints), typed)

    private fun fillIn(answer: String, wordHints: List<String> = emptyList()) = Exercise.FillInTheBlank(
        id = "e1",
        lessonId = "l1",
        prompt = "Complete",
        grammarHint = "",
        sentenceTemplate = "___",
        blankAnswer = answer,
        wordHints = wordHints,
        translation = "",
    )

    @Test
    fun `sentence build checks normalized token order`() {
        val uc = EvaluateExerciseAnswerUseCase()
        val ex = Exercise.SentenceBuild(
            id = "e2",
            lessonId = "l1",
            prompt = "Build",
            grammarHint = "",
            englishPrompt = "I come from Germany.",
            targetGermanTokens = listOf("Ich", "komme", "aus", "Deutschland."),
            distractorTokens = listOf("bin", "in"),
        )
        assertTrue(uc.evaluateSentenceBuild(ex, listOf("Ich", "komme", "aus", "Deutschland.")))
        assertFalse(uc.evaluateSentenceBuild(ex, listOf("Ich", "aus", "komme", "Deutschland.")))
        assertEquals(false, uc.evaluateSentenceBuild(ex, emptyList()))
    }

    @Test
    fun `other correct word orders of the shipped exercises are accepted`() {
        val exercises = ContentPackFixtures.packs.flatMap { it.exercises }.filterIsInstance<Exercise.SentenceBuild>().associateBy { it.id }
        val uc = EvaluateExerciseAnswerUseCase()
        mapOf(
            "u6_l2_e3" to "Ich habe heute Brot gekauft",
            "u5_l2_e4" to "Die Sonne scheint heute",
            "u13_e8" to "Ich war gestern in München",
            "u17_e8" to "Es regnete als ich ankam",
            "u16_e13" to "Wir diskutieren zusammen den Bericht",
            "u4_l1_e5" to "Ich kaufe Brot und einen Apfel",
            "u3_l1_e5" to "Bitte einen Tee mit Milch",
            "u20_e13" to "Er half trotzdem sofort",
            "u24_e13" to "Mir ist das völlig egal",
        ).forEach { (id, sentence) ->
            assertTrue("$id: $sentence", uc.evaluateSentenceBuild(exercises.getValue(id), sentence.split(" ")))
        }
    }

    @Test
    fun `every accepted sentence can be built from the tiles`() {
        val impossible = ContentPackFixtures.packs.flatMap { it.exercises }.filterIsInstance<Exercise.SentenceBuild>().flatMap { exercise ->
            val tiles = (exercise.targetGermanTokens + exercise.distractorTokens).flatMap { GermanText.fold(it).split(" ") }
            exercise.acceptedSentences.filter { sentence ->
                val needed = GermanText.fold(sentence).split(" ").groupingBy { it }.eachCount()
                needed.any { (word, count) -> tiles.count { it == word } < count }
            }.map { "${exercise.id}: $it" }
        }
        assertEquals(emptyList<String>(), impossible)
    }
}
