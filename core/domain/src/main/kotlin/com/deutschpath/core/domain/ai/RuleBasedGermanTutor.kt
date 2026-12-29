package com.deutschpath.core.domain.ai

import com.deutschpath.core.model.AiBackendType
import com.deutschpath.core.model.CefrLevel
import com.deutschpath.core.model.GrammarIssue
import com.deutschpath.core.model.GrammaticalGender
import com.deutschpath.core.model.RoleplayMessage
import com.deutschpath.core.model.RoleplayScenario
import com.deutschpath.core.model.SrsCard
import com.deutschpath.core.model.TutorCorrectionResult
import com.deutschpath.core.model.VocabEntry

class RuleBasedGermanTutor {
    private val knownNounGenders: Map<String, GrammaticalGender> = mapOf(
        "name" to GrammaticalGender.DER,
        "mann" to GrammaticalGender.DER,
        "vater" to GrammaticalGender.DER,
        "bruder" to GrammaticalGender.DER,
        "sohn" to GrammaticalGender.DER,
        "freund" to GrammaticalGender.DER,
        "kaffee" to GrammaticalGender.DER,
        "tee" to GrammaticalGender.DER,
        "kuchen" to GrammaticalGender.DER,
        "apfel" to GrammaticalGender.DER,
        "käse" to GrammaticalGender.DER,
        "salat" to GrammaticalGender.DER,
        "bahnhof" to GrammaticalGender.DER,
        "bus" to GrammaticalGender.DER,
        "zug" to GrammaticalGender.DER,
        "platz" to GrammaticalGender.DER,
        "tag" to GrammaticalGender.DER,
        "morgen" to GrammaticalGender.DER,
        "abend" to GrammaticalGender.DER,
        "regen" to GrammaticalGender.DER,
        "tisch" to GrammaticalGender.DER,
        "supermarkt" to GrammaticalGender.DER,
        "markt" to GrammaticalGender.DER,
        "flughafen" to GrammaticalGender.DER,
        "frau" to GrammaticalGender.DIE,
        "mutter" to GrammaticalGender.DIE,
        "schwester" to GrammaticalGender.DIE,
        "tochter" to GrammaticalGender.DIE,
        "familie" to GrammaticalGender.DIE,
        "milch" to GrammaticalGender.DIE,
        "rechnung" to GrammaticalGender.DIE,
        "tasse" to GrammaticalGender.DIE,
        "banane" to GrammaticalGender.DIE,
        "tomate" to GrammaticalGender.DIE,
        "kartoffel" to GrammaticalGender.DIE,
        "straße" to GrammaticalGender.DIE,
        "stadt" to GrammaticalGender.DIE,
        "sonne" to GrammaticalGender.DIE,
        "zeit" to GrammaticalGender.DIE,
        "stunde" to GrammaticalGender.DIE,
        "wohnung" to GrammaticalGender.DIE,
        "kind" to GrammaticalGender.DAS,
        "wasser" to GrammaticalGender.DAS,
        "brot" to GrammaticalGender.DAS,
        "brötchen" to GrammaticalGender.DAS,
        "haus" to GrammaticalGender.DAS,
        "foto" to GrammaticalGender.DAS,
        "buch" to GrammaticalGender.DAS,
        "wetter" to GrammaticalGender.DAS,
        "fahrrad" to GrammaticalGender.DAS,
        "ticket" to GrammaticalGender.DAS,
        "hotel" to GrammaticalGender.DAS,
        "frühstück" to GrammaticalGender.DAS,
        "zimmer" to GrammaticalGender.DAS,
        "café" to GrammaticalGender.DAS,
    )

    private val seinForms = mapOf(
        "ich" to "bin",
        "du" to "bist",
        "er" to "ist",
        "sie" to "ist",
        "es" to "ist",
        "wir" to "sind",
        "ihr" to "seid",
        "Sie" to "sind",
    )

    private val habenForms = mapOf(
        "ich" to "habe",
        "du" to "hast",
        "er" to "hat",
        "sie" to "hat",
        "es" to "hat",
        "wir" to "haben",
        "ihr" to "habt",
        "Sie" to "haben",
    )

    private val accusativeVerbs = setOf(
        "habe", "hast", "hat", "haben", "habt",
        "trinke", "trinkst", "trinkt", "trinken",
        "esse", "isst", "essen",
        "kaufe", "kaufst", "kauft", "kaufen",
        "nehme", "nimmst", "nimmt", "nehmen",
        "möchte", "möchtest", "möchten",
        "sehe", "siehst", "sieht", "sehen",
        "suche", "suchst", "sucht", "suchen",
        "brauche", "brauchst", "braucht", "brauchen",
    )

    private val frontedAdverbs = setOf("heute", "morgen", "gestern", "hier", "dort", "jetzt", "oft")
    private val subjectPronouns = setOf("ich", "du", "er", "sie", "es", "wir", "ihr")
    private val wordRegex = Regex("[\\p{L}]+")

    fun correctSentence(input: String): TutorCorrectionResult {
        val trimmed = input.trim()
        if (trimmed.isBlank()) {
            return TutorCorrectionResult(
                original = input,
                corrected = "",
                isCorrect = false,
                issues = emptyList(),
                summary = "Type or speak a short German sentence to check grammar and word order.",
                backendUsed = AiBackendType.OFFLINE_RULE_BASED,
            )
        }

        val issues = mutableListOf<GrammarIssue>()
        var corrected = trimmed
        corrected = fixNegation(corrected, issues)
        corrected = fixVerbConjugation(corrected, issues)
        corrected = fixAccusativeMasculine(corrected, issues)
        corrected = fixGenderAgreement(corrected, issues)
        corrected = fixNounCapitalization(corrected, issues)
        corrected = fixV2WordOrder(corrected, issues)

        val summary = if (issues.isEmpty()) {
            "Looks great! No A1/A2 grammar issues detected offline."
        } else {
            "Found ${issues.size} ${if (issues.size == 1) "suggestion" else "suggestions"} to tighten your German."
        }

        return TutorCorrectionResult(
            original = trimmed,
            corrected = corrected,
            isCorrect = issues.isEmpty(),
            issues = issues,
            summary = summary,
            backendUsed = AiBackendType.OFFLINE_RULE_BASED,
        )
    }

    private fun fixNegation(input: String, issues: MutableList<GrammarIssue>): String {
        val regex = Regex("\\bnicht\\s+(einen|eine|ein)\\b", RegexOption.IGNORE_CASE)
        val match = regex.find(input) ?: return input
        val replacement = "k${match.groupValues[1].lowercase()}"
        issues += GrammarIssue(
            span = match.value,
            rule = "Negation (kein vs nicht)",
            suggestion = replacement,
            explanation = "Use 'kein/keine/keinen' instead of 'nicht ein/eine/einen' to negate nouns with indefinite articles.",
        )
        return input.replaceRange(match.range, replacement)
    }

    private fun fixVerbConjugation(input: String, issues: MutableList<GrammarIssue>): String {
        var corrected = input
        val words = wordRegex.findAll(corrected).toList()
        for (idx in 0 until words.size - 1) {
            val subject = words[idx].value
            val subjectKey = if (subject == "Sie") "Sie" else subject.lowercase()
            val verb = words[idx + 1].value.lowercase()

            val expectedSein = seinForms[subjectKey]
            if (expectedSein != null && verb in seinForms.values && verb != expectedSein && !(subjectKey == "sie" && verb == "sind")) {
                issues += GrammarIssue(
                    span = "$subject ${words[idx + 1].value}",
                    rule = "Verb conjugation (sein)",
                    suggestion = "$subject $expectedSein",
                    explanation = "With '$subject', 'sein' conjugates to '$expectedSein'.",
                )
                corrected = replaceWholeToken(corrected, words[idx + 1].value, expectedSein)
            }

            val expectedHaben = habenForms[subjectKey]
            if (expectedHaben != null && verb in habenForms.values && verb != expectedHaben && !(subjectKey == "sie" && verb == "haben")) {
                issues += GrammarIssue(
                    span = "$subject ${words[idx + 1].value}",
                    rule = "Verb conjugation (haben)",
                    suggestion = "$subject $expectedHaben",
                    explanation = "With '$subject', 'haben' conjugates to '$expectedHaben'.",
                )
                corrected = replaceWholeToken(corrected, words[idx + 1].value, expectedHaben)
            }
        }
        return corrected
    }

    private fun fixAccusativeMasculine(input: String, issues: MutableList<GrammarIssue>): String {
        var corrected = input
        val tokens = wordRegex.findAll(corrected).toList()
        for (idx in 0 until tokens.size - 2) {
            val verb = tokens[idx].value.lowercase()
            val article = tokens[idx + 1].value.lowercase()
            val nounLower = tokens[idx + 2].value.lowercase()
            val gender = knownNounGenders[nounLower]
            if (verb in accusativeVerbs && gender == GrammaticalGender.DER && (article == "der" || article == "ein" || article == "kein")) {
                val fixedArticle = when (article) {
                    "der" -> "den"
                    "ein" -> "einen"
                    else -> "keinen"
                }
                val nounDisplay = nounLower.replaceFirstChar { it.uppercaseChar() }
                issues += GrammarIssue(
                    span = "${tokens[idx].value} ${tokens[idx + 1].value} ${tokens[idx + 2].value}",
                    rule = "Accusative case (masculine)",
                    suggestion = "${tokens[idx].value} $fixedArticle $nounDisplay",
                    explanation = "'$nounDisplay' is masculine (der). As a direct object, '$article' becomes '$fixedArticle'.",
                )
                corrected = corrected.replace(
                    Regex("\\b${Regex.escape(tokens[idx].value)}\\s+${Regex.escape(tokens[idx + 1].value)}\\s+${Regex.escape(tokens[idx + 2].value)}\\b"),
                    "${tokens[idx].value} $fixedArticle $nounDisplay",
                )
            }
        }
        return corrected
    }

    private fun fixGenderAgreement(input: String, issues: MutableList<GrammarIssue>): String {
        var corrected = input
        val tokens = wordRegex.findAll(corrected).toList()
        for (idx in 0 until tokens.size - 1) {
            val prevVerb = tokens.getOrNull(idx - 1)?.value?.lowercase()
            if (prevVerb in accusativeVerbs) continue
            val article = tokens[idx].value.lowercase()
            val noun = tokens[idx + 1].value
            val gender = knownNounGenders[noun.lowercase()] ?: continue
            val capitalizedNoun = noun.replaceFirstChar { it.uppercaseChar() }
            if (article in setOf("der", "die", "das") && article != gender.article) {
                issues += GrammarIssue(
                    span = "${tokens[idx].value} $noun",
                    rule = "Grammatical gender",
                    suggestion = "${gender.article} $capitalizedNoun",
                    explanation = "'$capitalizedNoun' takes the article '${gender.article}' (${gender.label}).",
                )
                corrected = corrected.replace(
                    Regex("\\b${Regex.escape(tokens[idx].value)}\\s+${Regex.escape(noun)}\\b"),
                    "${gender.article} $capitalizedNoun",
                )
            } else if (article == "eine" && gender != GrammaticalGender.DIE) {
                issues += GrammarIssue(
                    span = "${tokens[idx].value} $noun",
                    rule = "Indefinite article gender",
                    suggestion = "ein $capitalizedNoun",
                    explanation = "Use 'ein' (not 'eine') with ${gender.label.lowercase()} nouns like '$capitalizedNoun'.",
                )
                corrected = corrected.replace(
                    Regex("\\b${Regex.escape(tokens[idx].value)}\\s+${Regex.escape(noun)}\\b"),
                    "ein $capitalizedNoun",
                )
            } else if (article == "ein" && gender == GrammaticalGender.DIE) {
                issues += GrammarIssue(
                    span = "${tokens[idx].value} $noun",
                    rule = "Indefinite article gender",
                    suggestion = "eine $capitalizedNoun",
                    explanation = "Use 'eine' with feminine nouns like '$capitalizedNoun'.",
                )
                corrected = corrected.replace(
                    Regex("\\b${Regex.escape(tokens[idx].value)}\\s+${Regex.escape(noun)}\\b"),
                    "eine $capitalizedNoun",
                )
            }
        }
        return corrected
    }

    private fun fixNounCapitalization(input: String, issues: MutableList<GrammarIssue>): String {
        var corrected = input
        wordRegex.findAll(corrected).toList().forEach { match ->
            val token = match.value
            val lower = token.lowercase()
            if (lower in knownNounGenders && token.first().isLowerCase() && !(lower == "morgen" && match.range.first == 0)) {
                val capitalized = token.replaceFirstChar { it.uppercaseChar() }
                issues += GrammarIssue(
                    span = token,
                    rule = "Noun capitalization",
                    suggestion = capitalized,
                    explanation = "In German, all nouns are always capitalized: '$capitalized'.",
                )
                corrected = replaceWholeToken(corrected, token, capitalized)
            }
        }
        return corrected
    }

    private fun fixV2WordOrder(input: String, issues: MutableList<GrammarIssue>): String {
        val tokens = wordRegex.findAll(input).toList()
        if (tokens.size < 3) return input
        val first = tokens[0].value.lowercase()
        val second = tokens[1].value.lowercase()
        val third = tokens[2].value
        if (first !in frontedAdverbs || second !in subjectPronouns) return input
        issues += GrammarIssue(
            span = "${tokens[0].value} ${tokens[1].value} $third",
            rule = "V2 word order (Inversion)",
            suggestion = "${tokens[0].value} $third ${tokens[1].value}",
            explanation = "In German main clauses, the conjugated verb stays in position 2. When starting with '${tokens[0].value}', invert the subject and verb.",
        )
        return input.replace(
            Regex("^${Regex.escape(tokens[0].value)}\\s+${Regex.escape(tokens[1].value)}\\s+${Regex.escape(third)}"),
            "${tokens[0].value} $third ${tokens[1].value}",
        )
    }

    fun generateExample(vocab: VocabEntry): String = when (vocab.article) {
        GrammaticalGender.DER -> "Ich sehe den ${vocab.german}. / Das ist der ${vocab.german}."
        GrammaticalGender.DIE -> "Wo ist die ${vocab.german}? / Ich mag die ${vocab.german}."
        GrammaticalGender.DAS -> "Das ${vocab.german} ist sehr gut."
        GrammaticalGender.NONE -> vocab.exampleGerman.ifBlank { "Wir üben heute: ${vocab.german}." }
    }

    fun suggestReviewAdvice(dueCards: List<SrsCard>): String {
        if (dueCards.isEmpty()) {
            return "All reviews are caught up! Try a café roleplay or Unit Guidebook reading."
        }
        val weakest = dueCards.maxByOrNull { it.lapses } ?: dueCards.first()
        return if (weakest.lapses > 0) {
            "Priority: '${weakest.frontGerman}' (${weakest.backEnglish}) has ${weakest.lapses} lapse(s). Say it aloud with its article before flipping."
        } else {
            "${dueCards.size} card(s) due today. Say the German phrase aloud before checking the English meaning."
        }
    }

    fun roleplayScenarios(): List<RoleplayScenario> = listOf(
        RoleplayScenario(
            id = "cafe_order",
            unitId = "unit_3",
            title = "Order at a Café",
            titleGerman = "Im Café bestellen",
            setting = "A sunny neighborhood café in Berlin-Kreuzberg",
            cefrLevel = CefrLevel.A1_INTRO,
            openingGerman = "Guten Tag! Was möchten Sie trinken?",
            openingEnglish = "Good day! What would you like to drink?",
            suggestedReplies = listOf(
                "Ich möchte einen Kaffee, bitte.",
                "Einen Tee mit Milch, bitte.",
                "Haben Sie auch Kuchen?",
            ),
        ),
        RoleplayScenario(
            id = "new_neighbor",
            unitId = "unit_1",
            title = "Meet a Neighbor",
            titleGerman = "Neue Nachbarn",
            setting = "The hallway of your apartment building in Hamburg",
            cefrLevel = CefrLevel.A1_INTRO,
            openingGerman = "Hallo! Sind Sie neu hier? Ich heiße Lukas.",
            openingEnglish = "Hello! Are you new here? My name is Lukas.",
            suggestedReplies = listOf(
                "Hallo Lukas! Ich bin neu hier.",
                "Ich komme aus Amerika.",
                "Freut mich! Du kannst du sagen.",
            ),
        ),
        RoleplayScenario(
            id = "wochenmarkt",
            unitId = "unit_4",
            title = "Saturday Market",
            titleGerman = "Auf dem Wochenmarkt",
            setting = "A fresh produce stall in Munich",
            cefrLevel = CefrLevel.A1,
            openingGerman = "Guten Morgen! Die Äpfel sind heute frisch. Was brauchen Sie?",
            openingEnglish = "Good morning! The apples are fresh today. What do you need?",
            suggestedReplies = listOf(
                "Ich kaufe einen Apfel und Brot.",
                "Ich brauche keine Tomaten.",
                "Was kostet der Käse?",
            ),
        ),
        RoleplayScenario(
            id = "directions_bahnhof",
            unitId = "unit_5",
            title = "Ask for Directions",
            titleGerman = "Wo ist der Bahnhof?",
            setting = "Outside the town square on a rainy afternoon",
            cefrLevel = CefrLevel.A1,
            openingGerman = "Entschuldigung, können Sie mir helfen? Wo suchen Sie etwas?",
            openingEnglish = "Excuse me, can you help me? Where are you looking for something?",
            suggestedReplies = listOf(
                "Wo ist der Bahnhof, bitte?",
                "Ist das weit von hier?",
                "Vielen Dank für die Hilfe!",
            ),
        ),
        RoleplayScenario(
            id = "berlin_travel",
            unitId = "unit_6",
            title = "Check In & Talk About Today",
            titleGerman = "Reise nach Berlin",
            setting = "Reception desk of a small hotel near Alexanderplatz",
            cefrLevel = CefrLevel.A1_A2_BRIDGE,
            openingGerman = "Willkommen im Hotel! Wann sind Sie in Berlin angekommen?",
            openingEnglish = "Welcome to the hotel! When did you arrive in Berlin?",
            suggestedReplies = listOf(
                "Ich bin um zwei Uhr angekommen.",
                "Ich habe ein Zimmer reserviert.",
                "Wann gibt es Frühstück?",
            ),
        ),
    )

    fun replyToRoleplay(
        scenario: RoleplayScenario,
        userText: String,
        turnCount: Int,
    ): RoleplayMessage {
        val correction = correctSentence(userText)
        val lower = userText.lowercase()

        val (replyDe, replyEn) = when (scenario.id) {
            "cafe_order" -> when {
                "rechnung" in lower || "zahlen" in lower ->
                    "Sehr gern! Das macht zusammen 6,50 Euro. Bar oder mit Karte?" to
                        "Gladly! That comes to 6.50 euros together. Cash or by card?"
                "kuchen" in lower ->
                    "Ja, unser Apfelkuchen ist sehr lecker! Möchten Sie ein Stück?" to
                        "Yes, our apple cake is very delicious! Would you like a slice?"
                "tee" in lower ->
                    "Gern, einen Tee! Mit Zitrone oder mit Milch?" to
                        "Gladly, one tea! With lemon or with milk?"
                "danke" in lower || "tschüss" in lower ->
                    "Bitte schön! Einen schönen Tag noch!" to
                        "You're welcome! Have a nice day!"
                turnCount >= 3 ->
                    "Hier ist Ihre Bestellung. Guten Appetit und viel Spaß!" to
                        "Here is your order. Enjoy and have fun!"
                else ->
                    "Sehr gern! Und möchten Sie vielleicht auch etwas essen?" to
                        "Very gladly! And would you perhaps also like to eat something?"
            }
            "new_neighbor" -> when {
                "du" in lower ->
                    "Super, dann per Du! Woher kommst du?" to
                        "Great, then we'll use informal 'du'! Where do you come from?"
                "komme" in lower || "aus" in lower ->
                    "Wie schön! Sprichst du schon ein bisschen Deutsch?" to
                        "How nice! Do you already speak a little German?"
                "danke" in lower || "tschüss" in lower ->
                    "Bis bald im Treppenhaus!" to
                        "See you soon in the stairwell!"
                else ->
                    "Freut mich sehr! Wenn du Fragen hast, frag mich einfach." to
                        "Very nice to meet you! If you have questions, just ask me."
            }
            "wochenmarkt" -> when {
                "kostet" in lower || "preis" in lower ->
                    "Der Käse kostet 4 Euro und die Äpfel kosten 2,50 Euro." to
                        "The cheese costs 4 euros and the apples cost 2.50 euros."
                "kein" in lower ->
                    "Alles klar, dann keine Tomaten. Möchten Sie noch frisches Brot?" to
                        "Alright, then no tomatoes. Would you like some fresh bread as well?"
                "danke" in lower || "tschüss" in lower ->
                    "Vielen Dank! Einen schönen Samstag noch!" to
                        "Many thanks! Have a lovely Saturday!"
                else ->
                    "Kommt sofort! Brauchen Sie noch etwas? Vielleicht ein Brötchen?" to
                        "Coming right up! Do you need anything else? Maybe a bread roll?"
            }
            "directions_bahnhof" -> when {
                "weit" in lower ->
                    "Nein, nur fünf Minuten zu Fuß. Es ist ganz in der Nähe!" to
                        "No, only five minutes on foot. It is very close by!"
                "bahnhof" in lower || "wo" in lower ->
                    "Gehen Sie geradeaus und dann die zweite Straße links." to
                        "Go straight ahead and then take the second street on the left."
                else ->
                    "Gern geschehen! Gute Weiterreise!" to
                        "You're welcome! Have a good onward trip!"
            }
            else -> when {
                "frühstück" in lower ->
                    "Frühstück gibt es jeden Tag von sieben bis zehn Uhr." to
                        "Breakfast is served every day from seven to ten o'clock."
                "zimmer" in lower ->
                    "Perfekt, Ihr Zimmer ist im zweiten Stock. Hier ist der Schlüssel." to
                        "Perfect, your room is on the second floor. Here is the key."
                else ->
                    "Willkommen! Haben Sie noch Fragen zu Berlin oder zur U-Bahn?" to
                        "Welcome! Do you have any more questions about Berlin or the subway?"
            }
        }

        return RoleplayMessage(
            id = "assistant_${scenario.id}_${turnCount + 1}",
            isUser = false,
            text = replyDe,
            englishTranslation = replyEn,
            correction = correction.takeIf { !it.isCorrect },
            backendUsed = AiBackendType.OFFLINE_RULE_BASED,
        )
    }

    private fun replaceWholeToken(source: String, target: String, replacement: String): String =
        source.replace(Regex("\\b${Regex.escape(target)}\\b"), replacement)
}
