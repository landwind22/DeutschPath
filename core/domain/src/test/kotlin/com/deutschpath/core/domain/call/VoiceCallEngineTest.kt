package com.deutschpath.core.domain.call

import com.deutschpath.core.model.CallPersona
import com.deutschpath.core.model.CaptionVisibilityMode
import com.deutschpath.core.model.Exercise
import com.deutschpath.core.model.WordPair
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCallEngineTest {
    private val engine = VoiceCallDialogueEngine()
    private val explainUseCase = ExplainMyAnswerUseCase()

    @Test
    fun `personas use expected caption defaults`() {
        assertEquals(CaptionVisibilityMode.BLURRED_GERMAN, CallPersona.KLARA.defaultCaptionMode)
        assertFalse(CallPersona.KLARA.isGuided)
        assertEquals(CaptionVisibilityMode.GERMAN_ONLY, CallPersona.BRUNO.defaultCaptionMode)
        assertTrue(CallPersona.BRUNO.isGuided)
    }

    @Test
    fun `memory extractor parses name city job hobby pet and food including gerne`() {
        val text = "Ich heiße Lukas, ich wohne in München, ich arbeite als Entwickler, ich spiele gerne Gitarre, ich habe eine katze und ich trinke gerne Espresso."
        val facts = LearnerMemoryExtractor.extract(text, epochDay = 100L)
        val byKey = facts.associateBy { it.factKey }
        assertEquals("Lukas", byKey["name"]?.factValue)
        assertEquals("München", byKey["city"]?.factValue)
        assertEquals("Entwickler", byKey["job"]?.factValue)
        assertEquals("Gitarre", byKey["hobby"]?.factValue)
        assertEquals("Katze", byKey["pet"]?.factValue)
        assertEquals("Espresso", byKey["favorite_food"]?.factValue)
    }

    @Test
    fun `newly extracted facts override stale facts and german grammar stays accurate`() {
        val topic = CallTopicCatalog.findOrDefault("berlin_cafe")
        val oldFacts = LearnerMemoryExtractor.extract("Ich wohne in Berlin und mein Hobby ist Musik.", 1L)

        val brunoOpen = engine.buildOpeningTurn(CallPersona.BRUNO, topic, oldFacts)
        assertFalse(brunoOpen.german.contains("Musik gemacht"))
        assertTrue(brunoOpen.german.contains("Musik"))

        val catTurn = engine.reply(CallPersona.KLARA, topic, "Ich habe eine katze.", 1, oldFacts, 10L)
        assertTrue("Expected deine Katze, got ${catTurn.partnerTurn.german}", catTurn.partnerTurn.german.contains("deine Katze"))

        val updatedTurn = engine.reply(CallPersona.KLARA, topic, "Ich wohne in München.", 1, oldFacts, 10L)
        assertTrue("Expected updated city München, got ${updatedTurn.partnerTurn.german}", updatedTurn.partnerTurn.german.contains("München"))

        val brunoCloserNoName = engine.reply(CallPersona.BRUNO, topic, "Danke!", CallPersona.BRUNO.targetTurns, emptyList(), 10L)
        assertTrue(brunoCloserNoName.isCloser)
        assertFalse("Unexpected comma before !: ${brunoCloserNoName.partnerTurn.german}", brunoCloserNoName.partnerTurn.german.contains(",!"))
    }

    @Test
    fun `opening weaves remembered name and city and closer triggers on target turn`() {
        val topic = CallTopicCatalog.findOrDefault("berlin_cafe")
        val facts = LearnerMemoryExtractor.extract("Ich heiße Maya und ich wohne in Hamburg.", 10L)

        val klaraOpen = engine.buildOpeningTurn(CallPersona.KLARA, topic, facts)
        assertTrue(klaraOpen.german.contains("Maya"))
        assertTrue(klaraOpen.german.contains("Hamburg"))

        val brunoOpen = engine.buildOpeningTurn(CallPersona.BRUNO, topic, facts)
        assertTrue(brunoOpen.german.contains("Maya"))
        assertTrue(brunoOpen.german.contains("Hamburg"))

        val midTurn = engine.reply(CallPersona.KLARA, topic, "Ich möchte ein Kaffee.", 1, facts, 10L)
        assertFalse(midTurn.isCloser)
        assertFalse(midTurn.userCorrection.isCorrect)

        val closerTurn = engine.reply(CallPersona.KLARA, topic, "Alles klar, danke!", CallPersona.KLARA.targetTurns, facts, 10L)
        assertTrue(closerTurn.isCloser)
        assertTrue(closerTurn.suggestions.isEmpty())
    }

    @Test
    fun `explain my answer handles all six exercise subtypes cleanly`() {
        val exercises = listOf(
            Exercise.MultipleChoice("mc", "l1", "Prompt", "Use einen after möchte.", options = listOf("ein Kaffee", "einen Kaffee"), correctIndex = 1, germanAudioText = "einen Kaffee"),
            Exercise.ListeningComprehension("li", "l1", "Listen", "Listen for verb.", audioGerman = "Wo ist der Bahnhof?", englishQuestion = "Where?", options = listOf("Station", "Park"), correctIndex = 0),
            Exercise.FillInTheBlank("fb", "l1", "Fill", "Use bin with ich.", sentenceTemplate = "Ich ___ Anna.", blankAnswer = "bin", translation = "I am Anna."),
            Exercise.SentenceBuild("sb", "l1", "Build", "V2 verb rule.", englishPrompt = "Today I go.", targetGermanTokens = listOf("Heute", "gehe", "ich."), distractorTokens = listOf("du")),
            Exercise.WordMatch("wm", "l1", "Match", "Learn noun genders.", pairs = listOf(WordPair("der Hund", "dog"), WordPair("die Katze", "cat"))),
            Exercise.SpeakingDrill("sp", "l1", "Speak", "Soft ch.", targetGerman = "Ich bin hier.", englishMeaning = "I am here.", ipaHint = "[ɪç]", phoneticFocus = "Ich-Laut"),
        )
        exercises.forEach { ex ->
            val explanation = explainUseCase(ex, "Ich möchte ein Kaffee", isCorrect = false)
            assertTrue("Missing rule for ${ex.id}", explanation.ruleName.isNotBlank())
            assertTrue("Missing why for ${ex.id}", explanation.whyRuleApplies.isNotBlank())
            assertTrue("Missing example for ${ex.id}", explanation.targetExample.isNotBlank())
            assertTrue("Missing tip for ${ex.id}", explanation.memoryTip.isNotBlank())
        }
    }

    @Test
    fun `a pick is explained by its question and never by the rules for sentences`() {
        val stop = Exercise.MultipleChoice(
            "u14_e2", "l1", "What is 'die Haltestelle'?", "Where you wait for a bus or tram.",
            germanAudioText = "die Haltestelle", options = listOf("bridge", "transit stop", "mountain", "museum"), correctIndex = 1,
        )
        val clip = Exercise.ListeningComprehension(
            "li", "l1", "Listen", "Catch the place.", audioGerman = "Das Museum ist zu.", englishQuestion = "What is closed?",
            options = listOf("museum", "station"), correctIndex = 0,
        )
        val chips = Exercise.FillInTheBlank(
            "fb", "l1", "Fill", "Masculine noun.", sentenceTemplate = "Der ___ ist kalt.", blankAnswer = "Tee",
            wordHints = listOf("Tee", "kaffee"), translation = "The tea is cold.",
        )
        listOf(stop to "museum", clip to "museum", chips to "kaffee").forEach { (exercise, pick) ->
            val explanation = explainUseCase(exercise, pick, isCorrect = false)
            assertTrue(explanation.whyRuleApplies, exercise.grammarHint in explanation.whyRuleApplies)
            assertFalse(explanation.toString(), "capital" in explanation.toString().lowercase())
        }
    }

    @Test
    fun `a wrong answer that the learner wrote or built still gets the rule it breaks`() {
        val blank = Exercise.FillInTheBlank(
            "fb", "l1", "Fill", "Masculine noun.", sentenceTemplate = "Der ___ ist kalt.", blankAnswer = "Tee", translation = "The tea is cold.",
        )
        val sentence = Exercise.SentenceBuild(
            "sb", "l1", "Build", "The verb is second.", englishPrompt = "Today I drive.", targetGermanTokens = listOf("Heute", "fahre", "ich."), distractorTokens = emptyList(),
        )
        assertEquals("Noun capitalization", explainUseCase(blank, "kaffee", isCorrect = false).ruleName)
        assertEquals("V2 word order (Inversion)", explainUseCase(sentence, "Heute ich fahre.", isCorrect = false).ruleName)
        assertFalse(
            "an accepted answer broke no rule",
            "capital" in explainUseCase(blank.copy(blankAnswer = "Kaffee"), "kaffee", isCorrect = true).toString().lowercase(),
        )
    }

    @Test
    fun `voice call engine uses root locale for pet lookup and coffee trigger under turkish locale`() {
        val originalLocale = Locale.getDefault()
        Locale.setDefault(Locale.forLanguageTag("tr-TR"))
        try {
            val topic = CallTopicCatalog.findOrDefault("berlin_cafe")
            val opening = engine.buildOpeningTurn(CallPersona.KLARA, topic, emptyList())
            assertEquals("call_open_klara_berlin_cafe", opening.id)

            val catFacts = LearnerMemoryExtractor.extract("Ich habe eine KATZE.", 1L)
            val catReply = engine.reply(CallPersona.KLARA, topic, "Ich habe eine KATZE.", 1, catFacts, 2L)
            assertEquals("call_partner_klara_1", catReply.partnerTurn.id)
            assertTrue("Expected deine Katze, got ${catReply.partnerTurn.german}", catReply.partnerTurn.german.contains("deine Katze"))
            assertTrue("Expected cat in English, got ${catReply.partnerTurn.english}", catReply.partnerTurn.english.contains("cat"))

            val tiredReply = engine.reply(CallPersona.KLARA, topic, "ICH BIN MÜDE.", 1, emptyList(), 2L)
            assertTrue("Expected Wasser prompt, got ${tiredReply.partnerTurn.german}", tiredReply.partnerTurn.german.contains("Wasser"))

            val dogFacts = LearnerMemoryExtractor.extract("Ich habe einen Hund.", 1L)
            val dogReply = engine.reply(CallPersona.KLARA, topic, "Ich habe einen Hund.", 1, dogFacts, 2L)
            assertTrue("Expected dog in English, got ${dogReply.partnerTurn.english}", dogReply.partnerTurn.english.contains("dog"))

            val coffeeReply = engine.reply(CallPersona.KLARA, topic, "ICH TRINKE KAFFEE.", 1, emptyList(), 2L)
            assertTrue("Expected oat milk prompt, got ${coffeeReply.partnerTurn.german}", coffeeReply.partnerTurn.german.contains("Hafermilch"))
        } finally {
            Locale.setDefault(originalLocale)
        }
    }
}
