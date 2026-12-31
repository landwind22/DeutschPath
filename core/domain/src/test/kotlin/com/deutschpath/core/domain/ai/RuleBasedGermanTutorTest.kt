package com.deutschpath.core.domain.ai

import com.deutschpath.core.model.GrammaticalGender
import com.deutschpath.core.model.RoleplayScenario
import com.deutschpath.core.model.SrsCard
import com.deutschpath.core.model.VocabEntry
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleBasedGermanTutorTest {
    private val tutor = RuleBasedGermanTutor()

    @Test
    fun `detects wrong sein conjugation`() {
        val res = tutor.correctSentence("Ich ist müde.")
        assertFalse(res.isCorrect)
        assertTrue(res.corrected.contains("Ich bin"))
    }

    @Test
    fun `detects missing accusative masculine article`() {
        val res = tutor.correctSentence("Ich möchte ein Kaffee.")
        assertFalse(res.isCorrect)
        assertTrue("Expected einen Kaffee, got ${res.corrected}", res.corrected.contains("einen Kaffee"))
    }

    @Test
    fun `detects nicht ein negation`() {
        val res = tutor.correctSentence("Ich habe nicht ein Auto.")
        assertFalse(res.isCorrect)
        assertTrue(res.corrected.contains("kein"))
    }

    @Test
    fun `detects lowercase noun capitalization`() {
        val res = tutor.correctSentence("Das wasser ist kalt.")
        assertFalse(res.isCorrect)
        assertTrue(res.corrected.contains("Wasser"))
    }

    @Test
    fun `detects V2 inversion after fronted adverb`() {
        val res = tutor.correctSentence("Heute ich gehe nach Berlin.")
        assertFalse(res.isCorrect)
        assertTrue(res.corrected.startsWith("Heute gehe ich"))
    }

    @Test
    fun `clean A1 sentence passes with zero issues`() {
        val res = tutor.correctSentence("Ich möchte einen Kaffee, bitte.")
        assertTrue(res.isCorrect)
        assertTrue(res.issues.isEmpty())
    }

    @Test
    fun `roleplay scenarios reply naturally and include grammar corrections`() {
        val cafe = tutor.roleplayScenarios().first { it.id == "cafe_order" }
        val reply = tutor.replyToRoleplay(cafe, "Ich möchte ein Kaffee und Kuchen", 1)
        assertFalse(reply.isUser)
        assertTrue(reply.text.isNotBlank())
        assertTrue(reply.correction != null)
    }

    @Test
    fun `provides 19 roleplay scenarios across A1 to C1`() {
        val scenarios = tutor.roleplayScenarios()
        assertEquals(19, scenarios.size)
        assertEquals(19, scenarios.map { it.id }.toSet().size)
    }

    @Test
    fun `detects dative preposition article and weil verb position`() {
        val dative = tutor.correctSentence("Ich fahre mit der Zug.")
        assertFalse(dative.isCorrect)
        assertTrue("Expected dem Zug, got ${dative.corrected}", dative.corrected.contains("dem Zug"))

        val weil = tutor.correctSentence("Ich lerne, weil ich bin müde.")
        assertFalse(weil.isCorrect)
        assertTrue(weil.issues.any { it.rule.contains("weil") })
    }

    @Test
    fun `detects never-say pitfalls, accusative prepositions, and obwohl verb position`() {
        val temp = tutor.correctSentence("Ich bin heiß.")
        assertFalse(temp.isCorrect)
        assertTrue("Expected Mir ist heiß, got ${temp.corrected}", temp.corrected.contains("Mir ist heiß"))

        val midTemp = tutor.correctSentence("Heute sage ich: ich bin kalt.")
        assertTrue(midTemp.corrected.contains("mir ist kalt"))

        val accPrep = tutor.correctSentence("Ich gehe durch der Park.")
        assertFalse(accPrep.isCorrect)
        assertTrue("Expected durch den Park, got ${accPrep.corrected}", accPrep.corrected.contains("durch den Park"))

        val accNeut = tutor.correctSentence("Ich gehe durch das Park.")
        assertTrue("Expected durch den Park, got ${accNeut.corrected}", accNeut.corrected.contains("durch den Park"))

        val datIndef = tutor.correctSentence("Ich fahre mit ein Zug.")
        assertTrue("Expected mit einem Zug, got ${datIndef.corrected}", datIndef.corrected.contains("mit einem Zug"))
        assertTrue("Expected explanation quoting 'ein', got ${datIndef.issues}", datIndef.issues.any { it.explanation.contains("'ein' becomes 'einem'") })

        val obwohl = tutor.correctSentence("Obwohl ich bin müde, lerne ich.")
        assertFalse(obwohl.isCorrect)
        assertTrue(obwohl.issues.any { it.rule.contains("obwohl") })
        assertTrue("Expected rewritten clause, got ${obwohl.corrected}", obwohl.corrected.contains("Obwohl ich müde bin"))

        val validModal = tutor.correctSentence("Ich lerne, weil ich essen will.")
        assertTrue("Valid modal clause should pass, got ${validModal.issues}", validModal.isCorrect)

        val validPastModal = tutor.correctSentence("Ich blieb, weil ich essen wollte.")
        assertTrue("Valid past modal clause should pass, got ${validPastModal.issues}", validPastModal.isCorrect)
    }

    @Test
    fun `accepts konjunktiv II umlauted and ihr trailing modals in nebensatz under turkish locale`() {
        val originalLocale = Locale.getDefault()
        Locale.setDefault(Locale.forLanguageTag("tr-TR"))
        try {
            val validClauses = listOf(
                "Ich lerne, weil ich essen könnte.",
                "Ich bleibe, weil ich arbeiten müsste.",
                "Er fragt, weil ich gehen dürfte.",
                "Ich freue mich, dass ihr essen wolltet.",
                "Es wäre toll, wenn ihr kommen würdet.",
                "Wir starten, obwohl ihr gehen solltet.",
                "Ich weiß, dass ihr arbeiten werdet.",
                "Es stimmt, weil ihr essen möchtet.",
                "Ich komme, obwohl ihr kommen könntet.",
                "Wir gehen, weil ihr arbeiten müsstet.",
                "Ich freue mich, weil ihr gehen dürftet.",
                "Ich weiß, dass ihr arbeiten mögt.",
                "ICH BIN müde.",
                "Ich lerne, WEIL ich essen KÖNNTE.",
                "Ich freue mich, weil wir essen gehen.",
                "Ich bleibe, weil er arbeiten geht.",
            )
            validClauses.forEach { sentence ->
                val result = tutor.correctSentence(sentence)
                assertTrue("Expected valid clause for '$sentence', got ${result.issues}", result.isCorrect)
            }
            val badSein = tutor.correctSentence("ICH IST müde.")
            assertFalse(badSein.isCorrect)
            assertTrue("Expected sein rule for ICH IST, got ${badSein.issues}", badSein.issues.any { it.rule.contains("sein") })

            val badNeg = tutor.correctSentence("Ich habe NICHT EIN Auto.")
            assertFalse(badNeg.isCorrect)
            assertTrue("Expected kein fix for NICHT EIN, got ${badNeg.corrected}", badNeg.corrected.contains("kein"))

            val invalidClauses = listOf(
                "Ich lerne, weil ich bin müde.",
                "Ich lerne, WEIL ICH BIN müde.",
                "Ich lerne, WEIL ich KÖNNTE essen.",
                "Ich lerne, weil ich könnte essen.",
                "Ich bleibe, weil ich müsste arbeiten.",
                "Es wäre toll, wenn ihr würdet kommen.",
                "Ich weiß, dass ihr werdet arbeiten.",
                "Ich freue mich, weil ich gehe essen.",
            )
            invalidClauses.forEach { sentence ->
                val result = tutor.correctSentence(sentence)
                assertFalse("Expected invalid Nebensatz for '$sentence'", result.isCorrect)
                assertTrue("Expected Nebensatz rule for '$sentence', got ${result.issues}", result.issues.any { it.rule.contains("Nebensatz") })
            }
            val motionRewrite = tutor.correctSentence("Ich freue mich, weil ich gehe essen.")
            assertTrue("Expected 'weil ich essen gehe', got ${motionRewrite.corrected}", motionRewrite.corrected.contains("weil ich essen gehe"))
        } finally {
            Locale.setDefault(originalLocale)
        }
    }

    @Test
    fun `accepts correct german that looks like a mistake`() {
        val correct = listOf(
            "Sie ist eine zuverlässige Kollegin.",
            "Sie hat eine Tochter.",
            "Man sagt, sie habe Geld.",
            "Sagen Sie, ist das Zimmer frei?",
            "Es sind drei Kinder hier.",
            "Wenn ich sie habe, bin ich froh.",
            "Ein Freund von ihr ist nett.",
            "Ihr ist kalt.",
            "Das muss ich haben!",
            "Ich wohne in der Stadt.",
            "Ich gebe der Frau das Buch.",
            "Das Auto der Frau ist rot.",
            "Die Brötchen sind frisch.",
            "Das ist für die Brötchen.",
            "Hat der Mann Zeit?",
            "Heute hat ein Arzt angerufen.",
            "Was für ein Mann ist das?",
            "Ich bleibe, um der Frau zu helfen.",
            "Leute, die Kaffee trinken, schlafen schlecht.",
            "Ist das Kaffee?",
            "Wir können uns morgen treffen.",
            "Ich reise gern.",
            "Pass auf, er ist weg!",
            "Morgen! Ich bin Anna.",
            "Ich bin voll müde.",
            "Man soll nie 'Ich bin voll' sagen.",
            "Ich bleibe, weil ich lerne und arbeite.",
            "Mein Mann und ich haben zwei Kinder.",
            "Mein Bruder und ich sind müde.",
            "Seine Frau und er haben ein Haus.",
            "Möchten Sie nicht einen Kaffee trinken?",
            "Kannst du nicht einen Moment warten?",
            "Hier Ihr Kaffee, bitte.",
        )
        correct.forEach { sentence ->
            val result = tutor.correctSentence(sentence)
            assertTrue("'$sentence' is correct but became '${result.corrected}'", result.isCorrect)
        }
    }

    @Test
    fun `still corrects real mistakes next to the accepted forms`() {
        val corrections = mapOf(
            "Sie bin nett." to "Sie sind nett.",
            "Wir hat Zeit." to "Wir haben Zeit.",
            "Er hat ein Bruder." to "Er hat einen Bruder.",
            "Maria trinkt ein Kaffee." to "Maria trinkt einen Kaffee.",
            "Die Mann ist nett." to "Der Mann ist nett.",
            "Wo ist das Bahnhof?" to "Wo ist der Bahnhof?",
            "Das ist eine Tisch." to "Das ist ein Tisch.",
            "Guten morgen!" to "Guten Morgen!",
            "Die reise ist lang." to "Die Reise ist lang.",
            "Ich bin voll." to "Ich bin satt.",
            "Und ich haben Zeit." to "Und ich habe Zeit.",
            "Ich heiße Tom und ich ist müde." to "Ich heiße Tom und ich bin müde.",
            "Ich habe nicht ein Auto." to "Ich habe kein Auto.",
        )
        corrections.forEach { (mistake, corrected) ->
            assertEquals(corrected, tutor.correctSentence(mistake).corrected)
        }
    }

    @Test
    fun `a correction leaves other words with the same spelling alone`() {
        assertEquals("Ich bin müde und er ist hier.", tutor.correctSentence("Ich ist müde und er ist hier.").corrected)
    }

    @Test
    fun `the review tip never gives the answer of a card away`() {
        val card = SrsCard("c1", "v1", "u1", "Guten Morgen", "good morning", "", GrammaticalGender.NONE, "", lapses = 1)

        val tip = tutor.suggestReviewAdvice(listOf(card))

        assertTrue(tip.startsWith("1 card is due today."))
        assertFalse(tip.contains("good morning") || tip.contains("Guten Morgen"))
        assertTrue(tutor.suggestReviewAdvice(listOf(card, card.copy(id = "c2", lapses = 0))).startsWith("2 cards are due today."))
    }

    @Test
    fun `an exception for one clause does not hide a mistake in another`() {
        val corrections = mapOf(
            "Ich heiße Tom und ich haben Zeit." to "Ich heiße Tom und ich habe Zeit.",
            "Ich heiße Tom, und ich haben Zeit." to "Ich heiße Tom, und ich habe Zeit.",
            "Tom ist hier und ich haben Zeit." to "Tom ist hier und ich habe Zeit.",
            "Ich bin hier. Er haben Zeit." to "Ich bin hier. Er hat Zeit.",
            "Heute ihr sind müde." to "Heute seid ihr müde.",
            "Ich gehe mit die schule." to "Ich gehe mit der Schule.",
            "Das ist eine park." to "Das ist ein Park.",
            "Ihr habt ein Bruder." to "Ihr habt einen Bruder.",
            "Ich gehe durch der Park, um Deutsch zu lernen." to "Ich gehe durch den Park, um Deutsch zu lernen.",
        )
        corrections.forEach { (mistake, corrected) -> assertEquals(corrected, tutor.correctSentence(mistake).corrected) }
    }

    @Test
    fun `the exceptions still accept correct sentences`() {
        listOf(
            "Mein Mann und ich haben zwei Kinder.",
            "Meine kleine Schwester und ich sind müde.",
            "Du und ich haben Zeit.",
            "Das müssen du und ich haben.",
            "Das muss ich haben!",
            "Das ist alles, was ich haben möchte.",
            "Ich bleibe, um der Frau zu helfen.",
            "Ich komme, um der Frau, die krank ist, zu helfen.",
            "Er geht, ohne der Frau zu helfen.",
            "Ein Freund von ihr ist nett.",
            "Ihr ist kalt.",
            "Ihr hat der Mann geholfen.",
            "Ihr habt einen Bruder.",
            "Bis morgen!",
            "Ich reise gern.",
            "Das ist die Frau, mit der morgen alles beginnt.",
        ).forEach { sentence -> assertEquals(sentence, tutor.correctSentence(sentence).corrected) }
    }

    @Test
    fun `the summary never promises more than the check knows`() {
        listOf("Er gehen nach Hause.", "asdf", "Ich möchte einen Kaffee, bitte.", "Er gehen mit der Zug.").forEach { sentence ->
            val summary = tutor.correctSentence(sentence).summary
            assertTrue("'$sentence' got '$summary'", "This offline check knows only common patterns" in summary)
        }
    }

    @Test
    fun `an example for a word without one is correct german`() {
        fun entry(german: String, article: GrammaticalGender, example: String = "") =
            VocabEntry("v", "u", german, article, english = "", ipa = "", partOfSpeech = "noun", exampleGerman = example, exampleEnglish = "")

        assertEquals("Wir üben heute: der Kunde.", tutor.generateExample(entry("Kunde", GrammaticalGender.DER)))
        assertEquals("Wir üben heute: die Leute.", tutor.generateExample(entry("Leute", GrammaticalGender.DIE)))
        assertEquals(
            "Der Kunde wartet.",
            tutor.generateExample(entry("Kunde", GrammaticalGender.DER, example = "Der Kunde wartet.")),
        )
    }

    @Test
    fun `the roleplay partner answers what the learner said`() {
        listOf(
            Triple("cafe_order", "Einen Tee mit Milch, bitte.", "kommt sofort"),
            Triple("new_neighbor", "Hallo Lukas! Ich bin neu hier.", "Woher kommst du?"),
            Triple("new_neighbor", "Freut mich! Wie geht es dir?", "mir geht es gut"),
            Triple("wochenmarkt", "Ich brauche keinen Käse.", "Alles klar! Darf es"),
            Triple("directions_bahnhof", "Ich suche ein Hotel.", "Suchen Sie den Bahnhof?"),
            Triple("directions_bahnhof", "Vielen Dank für die Hilfe!", "Gern geschehen"),
            Triple("berlin_travel", "Ich bin um zwei Uhr angekommen.", "Zimmer reserviert?"),
            Triple("family_photos", "Meine Familie wohnt in Köln.", "Besuchst du deine Familie"),
            Triple("apartment_tour", "Das Wohnzimmer, bitte.", "Das Wohnzimmer ist"),
            Triple("clothing_shop", "Haben Sie Größe M?", "in allen Größen"),
            Triple("clothing_shop", "Kann ich sie anprobieren?", "Umkleidekabinen"),
            Triple("weekend_plans", "Wir können auch Kaffee trinken.", "Café"),
            Triple("bahn_ticket", "Ein Ticket nach München, bitte.", "nach München"),
            Triple("cooking_dinner", "Die Suppe braucht noch Gemüse.", "Karotten"),
            Triple("doctor_visit", "Seit zwei Tagen habe ich Schmerzen.", "Medikamente"),
            Triple("office_call", "Können wir die Besprechung verschieben?", "Passt Ihnen morgen"),
            Triple("office_call", "Ja, ich habe Zeit.", "Wann passt"),
            Triple("moving_day", "Der Tisch steht in der Küche.", "der Tisch in der Küche"),
            Triple("emergency_police", "Können Sie mir bitte einen Bericht geben?", "Kopie der Anzeige"),
            Triple("press_conference", "Sie betonte, die Lage sei stabil.", "zweite Quelle"),
            Triple("press_conference", "Wir hätten früher fragen sollen.", "Stimmt."),
            Triple("policy_debate", "Die Kosten sollten vom Staat getragen werden.", "Wer soll darüber entscheiden?"),
        ).forEach { (scenario, line, expected) ->
            val reply = replyIn(scenario, line)
            assertTrue("$scenario: '$line' got '$reply'", expected in reply)
        }
    }

    @Test
    fun `the roleplay partner invents nothing and praises no grammar`() {
        listOf(
            Triple("emergency_police", "Das ist am Bahnhof passiert.", "Botschaft"),
            Triple("bahn_ticket", "Ein Ticket nach Hamburg, bitte.", "München"),
            Triple("wochenmarkt", "Ich brauche keinen Käse.", "Tomaten"),
            Triple("family_photos", "Ich habe zwei Schwestern.", "Haben Sie"),
            Triple("press_conference", "Ich habe seit gestern keine Antwort.", "Konjunktiv"),
            Triple("press_conference", "Die Ministerin gesagt nichts.", "Gut formuliert"),
            Triple("policy_debate", "Wir werden sehen.", "Passiv"),
        ).forEach { (scenario, line, unwanted) ->
            val reply = replyIn(scenario, line)
            assertFalse("$scenario: '$line' got '$reply'", unwanted in reply)
        }
    }

    @Test
    fun `every roleplay stays with du or with Sie`() {
        val familiar = Regex("""\b(?:du|dir|dich|dein(?:e[nmrs]?)?)\b""", RegexOption.IGNORE_CASE)
        val formal = Regex("""(?<=[\p{L},] )(?:Sie|Ihnen|Ihre?[nmrs]?)\b""")
        tutor.roleplayScenarios().forEach { scenario ->
            val lines = listOf(scenario.openingGerman) + scenario.suggestedReplies + partnerLines(scenario)
            val du = lines.filter { familiar.containsMatchIn(it) }
            val sie = lines.filter { formal.containsMatchIn(it) }
            assertTrue("${scenario.id} mixes $du with $sie", du.isEmpty() || sie.isEmpty())
        }
    }

    @Test
    fun `the tutor finds no mistake in what the roleplay partner says`() {
        val flagged = tutor.roleplayScenarios().flatMap { partnerLines(it) }.distinct()
            .map { tutor.correctSentence(it) }
            .filterNot { it.isCorrect }
        assertTrue("$flagged", flagged.isEmpty())
    }

    private fun replyIn(scenarioId: String, line: String): String =
        tutor.replyToRoleplay(tutor.roleplayScenarios().first { it.id == scenarioId }, line, 1).text

    /** The answers to the suggested lines of every scenario, so each partner also hears lines that fit another scene. */
    private fun partnerLines(scenario: RoleplayScenario): List<String> =
        (tutor.roleplayScenarios().flatMap { it.suggestedReplies } + "Vielen Dank!")
            .flatMap { line -> listOf(1, 3).map { turn -> tutor.replyToRoleplay(scenario, line, turn).text } }
}
