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
import java.util.Locale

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
        "stuhl" to GrammaticalGender.DER,
        "schrank" to GrammaticalGender.DER,
        "schlüssel" to GrammaticalGender.DER,
        "balkon" to GrammaticalGender.DER,
        "flur" to GrammaticalGender.DER,
        "mantel" to GrammaticalGender.DER,
        "pullover" to GrammaticalGender.DER,
        "schuh" to GrammaticalGender.DER,
        "hut" to GrammaticalGender.DER,
        "rock" to GrammaticalGender.DER,
        "preis" to GrammaticalGender.DER,
        "euro" to GrammaticalGender.DER,
        "film" to GrammaticalGender.DER,
        "sport" to GrammaticalGender.DER,
        "urlaub" to GrammaticalGender.DER,
        "koffer" to GrammaticalGender.DER,
        "pass" to GrammaticalGender.DER,
        "bahnsteig" to GrammaticalGender.DER,
        "sitzplatz" to GrammaticalGender.DER,
        "löffel" to GrammaticalGender.DER,
        "teller" to GrammaticalGender.DER,
        "topf" to GrammaticalGender.DER,
        "koch" to GrammaticalGender.DER,
        "kopf" to GrammaticalGender.DER,
        "arm" to GrammaticalGender.DER,
        "bauch" to GrammaticalGender.DER,
        "rücken" to GrammaticalGender.DER,
        "arzt" to GrammaticalGender.DER,
        "termin" to GrammaticalGender.DER,
        "husten" to GrammaticalGender.DER,
        "schmerz" to GrammaticalGender.DER,
        "beruf" to GrammaticalGender.DER,
        "chef" to GrammaticalGender.DER,
        "kollege" to GrammaticalGender.DER,
        "computer" to GrammaticalGender.DER,
        "vertrag" to GrammaticalGender.DER,
        "lebenslauf" to GrammaticalGender.DER,
        "drucker" to GrammaticalGender.DER,
        "fluss" to GrammaticalGender.DER,
        "park" to GrammaticalGender.DER,
        "weg" to GrammaticalGender.DER,
        "berg" to GrammaticalGender.DER,
        "strand" to GrammaticalGender.DER,
        "nachbar" to GrammaticalGender.DER,
        "umzug" to GrammaticalGender.DER,
        "artikel" to GrammaticalGender.DER,
        "bericht" to GrammaticalGender.DER,
        "mensch" to GrammaticalGender.DER,
        "roman" to GrammaticalGender.DER,
        "erfolg" to GrammaticalGender.DER,
        "plan" to GrammaticalGender.DER,
        "wunsch" to GrammaticalGender.DER,
        "vorschlag" to GrammaticalGender.DER,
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
        "küche" to GrammaticalGender.DIE,
        "lampe" to GrammaticalGender.DIE,
        "tür" to GrammaticalGender.DIE,
        "wand" to GrammaticalGender.DIE,
        "miete" to GrammaticalGender.DIE,
        "jacke" to GrammaticalGender.DIE,
        "hose" to GrammaticalGender.DIE,
        "größe" to GrammaticalGender.DIE,
        "farbe" to GrammaticalGender.DIE,
        "kasse" to GrammaticalGender.DIE,
        "party" to GrammaticalGender.DIE,
        "reise" to GrammaticalGender.DIE,
        "fahrkarte" to GrammaticalGender.DIE,
        "reservierung" to GrammaticalGender.DIE,
        "verspätung" to GrammaticalGender.DIE,
        "ankunft" to GrammaticalGender.DIE,
        "abfahrt" to GrammaticalGender.DIE,
        "gabel" to GrammaticalGender.DIE,
        "suppe" to GrammaticalGender.DIE,
        "pfanne" to GrammaticalGender.DIE,
        "zwiebel" to GrammaticalGender.DIE,
        "speisekarte" to GrammaticalGender.DIE,
        "hand" to GrammaticalGender.DIE,
        "nase" to GrammaticalGender.DIE,
        "apotheke" to GrammaticalGender.DIE,
        "praxis" to GrammaticalGender.DIE,
        "erkältung" to GrammaticalGender.DIE,
        "tablette" to GrammaticalGender.DIE,
        "versicherung" to GrammaticalGender.DIE,
        "arbeit" to GrammaticalGender.DIE,
        "firma" to GrammaticalGender.DIE,
        "pause" to GrammaticalGender.DIE,
        "besprechung" to GrammaticalGender.DIE,
        "aufgabe" to GrammaticalGender.DIE,
        "bewerbung" to GrammaticalGender.DIE,
        "erfahrung" to GrammaticalGender.DIE,
        "sprache" to GrammaticalGender.DIE,
        "brücke" to GrammaticalGender.DIE,
        "kirche" to GrammaticalGender.DIE,
        "haltestelle" to GrammaticalGender.DIE,
        "schule" to GrammaticalGender.DIE,
        "nachricht" to GrammaticalGender.DIE,
        "zeitung" to GrammaticalGender.DIE,
        "gesellschaft" to GrammaticalGender.DIE,
        "umwelt" to GrammaticalGender.DIE,
        "bildung" to GrammaticalGender.DIE,
        "meinung" to GrammaticalGender.DIE,
        "idee" to GrammaticalGender.DIE,
        "lösung" to GrammaticalGender.DIE,
        "zukunft" to GrammaticalGender.DIE,
        "geschichte" to GrammaticalGender.DIE,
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
        "bett" to GrammaticalGender.DAS,
        "sofa" to GrammaticalGender.DAS,
        "bad" to GrammaticalGender.DAS,
        "fenster" to GrammaticalGender.DAS,
        "regal" to GrammaticalGender.DAS,
        "hemd" to GrammaticalGender.DAS,
        "kleid" to GrammaticalGender.DAS,
        "t-shirt" to GrammaticalGender.DAS,
        "geld" to GrammaticalGender.DAS,
        "geschenk" to GrammaticalGender.DAS,
        "wochenende" to GrammaticalGender.DAS,
        "kino" to GrammaticalGender.DAS,
        "konzert" to GrammaticalGender.DAS,
        "gleis" to GrammaticalGender.DAS,
        "gepäck" to GrammaticalGender.DAS,
        "flugzeug" to GrammaticalGender.DAS,
        "messer" to GrammaticalGender.DAS,
        "gemüse" to GrammaticalGender.DAS,
        "fleisch" to GrammaticalGender.DAS,
        "salz" to GrammaticalGender.DAS,
        "rezept" to GrammaticalGender.DAS,
        "fieber" to GrammaticalGender.DAS,
        "bein" to GrammaticalGender.DAS,
        "auge" to GrammaticalGender.DAS,
        "ohr" to GrammaticalGender.DAS,
        "krankenhaus" to GrammaticalGender.DAS,
        "medikament" to GrammaticalGender.DAS,
        "büro" to GrammaticalGender.DAS,
        "meeting" to GrammaticalGender.DAS,
        "telefon" to GrammaticalGender.DAS,
        "projekt" to GrammaticalGender.DAS,
        "gehalt" to GrammaticalGender.DAS,
        "team" to GrammaticalGender.DAS,
        "museum" to GrammaticalGender.DAS,
        "theater" to GrammaticalGender.DAS,
        "rathaus" to GrammaticalGender.DAS,
        "handy" to GrammaticalGender.DAS,
        "internet" to GrammaticalGender.DAS,
        "radio" to GrammaticalGender.DAS,
        "problem" to GrammaticalGender.DAS,
        "beispiel" to GrammaticalGender.DAS,
        "gesetz" to GrammaticalGender.DAS,
        "klima" to GrammaticalGender.DAS,
        "jahr" to GrammaticalGender.DAS,
        "ziel" to GrammaticalGender.DAS,
        "kunde" to GrammaticalGender.DER,
        "herr" to GrammaticalGender.DER,
        "mietvertrag" to GrammaticalGender.DER,
        "geldbeutel" to GrammaticalGender.DER,
        "beweis" to GrammaticalGender.DER,
        "prozess" to GrammaticalGender.DER,
        "rat" to GrammaticalGender.DER,
        "polizei" to GrammaticalGender.DIE,
        "botschaft" to GrammaticalGender.DIE,
        "presse" to GrammaticalGender.DIE,
        "meldung" to GrammaticalGender.DIE,
        "entscheidung" to GrammaticalGender.DIE,
        "wahrheit" to GrammaticalGender.DIE,
        "kaution" to GrammaticalGender.DIE,
        "konto" to GrammaticalGender.DAS,
        "gift" to GrammaticalGender.DAS,
        "gymnasium" to GrammaticalGender.DAS,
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

    /** Only people buy, eat or drink, so any other noun after these verbs is their object, whatever stands before the verb. */
    private val consumptionVerbs = setOf(
        "trinke", "trinkst", "trinkt", "trinken",
        "esse", "isst", "essen",
        "kaufe", "kaufst", "kauft", "kaufen",
        "möchte", "möchtest", "möchten",
    )
    private val personNouns = setOf(
        "mann", "vater", "bruder", "sohn", "freund", "koch", "arzt", "chef", "kollege", "nachbar", "mensch", "kunde", "herr",
    )

    /** Forms that look like a mismatch but are correct German: Konjunktiv I, "es sind drei Kinder", dative "ihr ist kalt". */
    private val alsoCorrectForms = mapOf(
        "er" to setOf("habe"),
        "sie" to setOf("habe", "sind", "haben"),
        "es" to setOf("habe", "sind", "haben"),
        "ihr" to setOf("ist", "hat"),
    )
    private val clauseOpeners = setOf("und", "oder", "aber", "denn", "dass", "weil", "ob", "obwohl", "wenn", "als", "da", "falls")

    /** Plural equals singular, so "die Zimmer" and "der Zimmer" are correct. */
    private val nounsWithUnchangedPlural = setOf(
        "kuchen", "käse", "löffel", "teller", "koffer", "schlüssel", "pullover", "computer", "drucker", "artikel",
        "geldbeutel", "rücken", "euro", "morgen", "brötchen", "zimmer", "fenster", "messer", "theater", "gemüse",
    )

    /** Lower case is also correct for these: "bis morgen", "ich reise", "er ist weg". */
    private val nounsThatAreAlsoOtherWords = setOf(
        "morgen", "reise", "miete", "arm", "weg", "regen", "husten", "rücken", "koch", "pass", "plan", "park", "platz",
        "film", "rat", "presse", "schule", "sonne", "salz", "ziel", "preis", "löffel", "wand", "beweis", "vertrag",
        "frühstück", "kleid",
    )
    private val nounMarkers = setOf(
        "der", "die", "den", "dem", "des",
        "ein", "eine", "einen", "einem", "einer", "eines",
        "kein", "keine", "keinen", "keinem", "keiner",
        "mein", "meine", "meinen", "meinem", "meiner",
        "dein", "deine", "deinen", "deinem", "deiner",
        "im", "am", "beim", "zum", "zur", "vom", "guten", "schönen", "jeden", "diesen",
    )
    private val sentenceEnd = setOf('.', '!', '?')
    private val quoteMarks = setOf('"', '\'', '„', '“', '”', '‚', '‘', '’', '«', '»')
    private val infinitiveOpeners = setOf("um", "ohne")
    private val infinitiveClauseEndRegex = Regex("(?iu)[.!?]|,\\s*(?:um|ohne|statt|anstatt)\\b")
    private val zuInfinitiveRegex = Regex("(?iu)\\bzu\\s+\\p{L}+n\\b|\\p{L}zu\\p{L}+n\\b")

    private val frontedAdverbs = setOf("heute", "morgen", "gestern", "hier", "dort", "jetzt", "oft")
    private val accusativePreps = setOf("durch", "für", "gegen", "ohne", "um")
    private val dativePreps = setOf("mit", "bei", "nach", "seit", "von", "zu", "aus")
    private val dativeArticles = setOf("der", "dem", "den", "einer", "einem", "keiner", "keinem")
    private val prepositions = accusativePreps + dativePreps + setOf(
        "an", "auf", "in", "über", "unter", "vor", "hinter", "neben", "zwischen", "wegen", "trotz", "während", "laut",
        "außerhalb", "innerhalb", "statt", "anstatt", "ab", "außer", "gegenüber", "bis", "entlang", "dank",
    )
    private val subjectJoiners = setOf("und", "oder", "noch", "auch")
    private val pluralVerbs = setOf("haben", "sind", "habt", "seid")
    private val subjectPronouns = setOf("ich", "du", "er", "sie", "es", "wir", "ihr")
    private val wordRegex = Regex("[\\p{L}]+")
    private val clauseAuxiliaryAndModalVerbs = setOf(
        "bin", "bist", "ist", "sind", "seid",
        "habe", "hast", "hat", "haben", "habt",
        "kann", "kannst", "können", "könnt",
        "muss", "musst", "müssen", "müsst",
        "will", "willst", "wollen", "wollt",
        "darf", "darfst", "dürfen", "dürft",
        "soll", "sollst", "sollen", "sollt",
        "mag", "magst", "mögen", "mögt",
        "möchte", "möchtest", "möchten", "möchtet",
        "wollte", "wolltest", "wollten", "wolltet",
        "konnte", "konntest", "konnten", "konntet",
        "sollte", "solltest", "sollten", "solltet",
        "musste", "musstest", "mussten", "musstet",
        "durfte", "durftest", "durften", "durftet",
        "mochte", "mochtest", "mochten", "mochtet",
        "könnte", "könntest", "könnten", "könntet",
        "müsste", "müsstest", "müssten", "müsstet",
        "dürfte", "dürftest", "dürften", "dürftet",
        "würde", "würdest", "würden", "würdet",
        "hätte", "hättest", "hätten", "hättet",
        "wäre", "wärest", "wärst", "wären", "wäret", "wärt",
        "wurde", "wurdest", "wurden", "wurdet",
        "werde", "wirst", "wird", "werden", "werdet",
    )
    private val sein = setOf("bin", "bist", "ist", "sind", "seid")
    private val haben = setOf("habe", "hast", "hat", "haben", "habt")
    private val infinitiveGovernors = clauseAuxiliaryAndModalVerbs - sein - haben
    private val clauseLexicalInfinitives = setOf("gehen", "kommen", "arbeiten", "lernen", "essen", "trinken")
    private val clauseMotionFiniteVerbs = setOf("gehe", "gehst", "geht", "gehen", "komme", "kommst", "kommt", "kommen")
    private val clauseLexicalVerbs = clauseMotionFiniteVerbs + setOf(
        "arbeite", "arbeitest", "arbeitet", "arbeiten",
        "lerne", "lernst", "lernt", "lernen",
        "esse", "isst", "essen",
        "trinke", "trinkst", "trinkt", "trinken",
    )
    private val finiteMainVerbs = sein + haben + clauseLexicalVerbs
    private val weilClauseRegex = Regex(
        "(?iu)\\b(weil|dass|obwohl|wenn)\\s+(ich|du|er|sie|es|wir|ihr|Sie)\\s+(${(clauseAuxiliaryAndModalVerbs + clauseLexicalVerbs).joinToString("|")})\\s+([^.,!?]+)",
    )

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
        corrected = fixNeverSayPitfalls(corrected, issues)
        corrected = fixVerbConjugation(corrected, issues)
        corrected = fixAccusativeMasculine(corrected, issues)
        corrected = fixAccusativePrepositionArticle(corrected, issues)
        corrected = fixDativePrepositionArticle(corrected, issues)
        corrected = fixGenderAgreement(corrected, issues)
        corrected = fixNounCapitalization(corrected, issues)
        corrected = fixV2WordOrder(corrected, issues)
        corrected = checkWeilVerbPosition(corrected, issues)

        val summary = if (issues.isEmpty()) {
            "No mistake found. This offline check knows only common patterns."
        } else {
            "Found ${issues.size} ${if (issues.size == 1) "suggestion" else "suggestions"}. " +
                "This offline check knows only common patterns, so there may be more."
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
        val regex = Regex("\\bnicht\\s+(einen|eine|ein)\\b(?!\\s+einzig)", RegexOption.IGNORE_CASE)
        val match = regex.find(input) ?: return input
        if (input.contains("sondern", ignoreCase = true)) return input
        // "Möchten Sie nicht einen Kaffee?" is a polite offer, not a negated noun.
        if (input.drop(match.range.last + 1).firstOrNull { it in ".!?" } == '?') return input
        val replacement = "k${match.groupValues[1].lowercase(Locale.ROOT)}"
        issues += GrammarIssue(
            span = match.value,
            rule = "Negation (kein vs nicht)",
            suggestion = replacement,
            explanation = "Use 'kein/keine/keinen' instead of 'nicht ein/eine/einen' to negate nouns with indefinite articles.",
        )
        return input.replaceRange(match.range, replacement)
    }

    private fun fixVerbConjugation(input: String, issues: MutableList<GrammarIssue>): String {
        val words = wordsOf(input)
        val edits = mutableListOf<Edit>()
        for (idx in 0 until words.size - 1) {
            val subject = words[idx]
            val verb = words[idx + 1]
            if (!verb.joined || !isClauseSubject(input, words, idx)) continue
            val subjectKey = if (subject.text == "Sie") "Sie" else subject.lower
            if (verb.lower in alsoCorrectForms[subjectKey].orEmpty()) continue
            // At the start of a sentence "Sie" can also be "she".
            if (subject.text == "Sie" && startsClause(input, subject) && verb.lower in setOf("ist", "hat", "habe")) continue
            // "Mein Mann und ich haben": two people share one plural verb.
            if (verb.lower in pluralVerbs && isJoinedToAnotherSubject(input, words, idx)) continue
            if (verb.lower == "haben" && isGovernedByModal(words, idx + 1)) continue

            for ((infinitive, forms) in listOf("sein" to seinForms, "haben" to habenForms)) {
                val expected = forms[subjectKey] ?: continue
                if (verb.lower !in forms.values || verb.lower == expected) continue
                issues += GrammarIssue(
                    span = "${subject.text} ${verb.text}",
                    rule = "Verb conjugation ($infinitive)",
                    suggestion = "${subject.text} $expected",
                    explanation = "With '${subject.text}', '$infinitive' conjugates to '$expected'.",
                )
                edits += Edit(verb.range, expected)
            }
        }
        return applyEdits(input, edits)
    }

    /** True in "mein Mann und ich", false in "ich heiße Tom und ich", where "und" starts a new clause. */
    private fun isJoinedToAnotherSubject(text: String, words: List<Word>, idx: Int): Boolean {
        val joiner = words.getOrNull(idx - 1)?.takeIf { words[idx].joined && it.joined } ?: return false
        if (joiner.lower !in subjectJoiners || startsClause(text, joiner)) return false
        val start = (idx - 1 downTo 0).first { !words[it].joined }
        val first = words[start]
        val second = words[start + 1]
        val opensWithSubjectAndVerb = first.lower in subjectPronouns - "ihr" &&
            second.text.first().isLowerCase() && second.lower !in subjectJoiners
        return !opensWithSubjectAndVerb && words.subList(start, idx - 1).none { it.text in finiteMainVerbs }
    }

    /** True for the infinitive in "das muss ich haben" and "was ich haben möchte". */
    private fun isGovernedByModal(words: List<Word>, infinitiveIdx: Int): Boolean {
        val next = words.getOrNull(infinitiveIdx + 1)?.takeIf { it.joined }
        if (next != null && next.lower in infinitiveGovernors) return true
        val start = (infinitiveIdx downTo 0).first { !words[it].joined }
        return words.subList(start, infinitiveIdx).any { it.lower in infinitiveGovernors }
    }

    /** False when the pronoun is an object or a dative, as in "weil ich sie habe" or "ein Freund von ihr ist nett". */
    private fun isClauseSubject(text: String, words: List<Word>, idx: Int): Boolean {
        val pronoun = words[idx]
        val before = words.getOrNull(idx - 1)?.takeIf { pronoun.joined } ?: return true
        return when (pronoun.lower) {
            "ihr" -> before.lower in clauseOpeners || (before.lower in frontedAdverbs && startsClause(text, before))
            "sie", "es" -> before.lower !in subjectPronouns && before.lower !in prepositions &&
                (idx == 1 || before.text.first().isLowerCase())
            else -> true
        }
    }

    private fun fixAccusativeMasculine(input: String, issues: MutableList<GrammarIssue>): String {
        val words = wordsOf(input)
        val edits = mutableListOf<Edit>()
        for (idx in 0 until words.size - 2) {
            val (verb, article, noun) = words.subList(idx, idx + 3)
            if (!article.joined || !noun.joined || isCompoundPart(input, noun)) continue
            if (verb.lower !in accusativeVerbs || knownNounGenders[noun.lower] != GrammaticalGender.DER) continue
            val fixedArticle = when (article.lower) {
                "der" -> "den"
                "ein" -> "einen"
                "kein" -> "keinen"
                else -> continue
            }
            // Without a subject in front, "hat der Zug" and "kauft der Mann" may name the subject itself.
            val subjectBefore = words.getOrNull(idx - 1)?.takeIf { verb.joined }?.lower in setOf("ich", "du", "er", "sie", "wir") &&
                words.getOrNull(idx - 2)?.lower !in prepositions
            // Only "ihr" takes "habt", so what follows is never the subject. "Ihr hat der Mann geholfen" is a dative.
            if (!subjectBefore && verb.lower != "habt" && (verb.lower !in consumptionVerbs || noun.lower in personNouns)) continue
            issues += GrammarIssue(
                span = "${verb.text} ${article.text} ${noun.text}",
                rule = "Accusative case (masculine)",
                suggestion = "${verb.text} $fixedArticle ${noun.capitalized}",
                explanation = "'${noun.capitalized}' is masculine (der). As a direct object, '${article.lower}' becomes '$fixedArticle'.",
            )
            edits += Edit(article.range.first..noun.range.last, "$fixedArticle ${noun.capitalized}")
        }
        return applyEdits(input, edits)
    }

    private fun fixGenderAgreement(input: String, issues: MutableList<GrammarIssue>): String {
        val words = wordsOf(input)
        val edits = mutableListOf<Edit>()
        for (idx in 0 until words.size - 1) {
            val article = words[idx]
            val noun = words[idx + 1]
            if (!noun.joined || isCompoundPart(input, noun)) continue
            // "Der weg ist" can be a relative clause. After "ein" only a noun makes sense.
            if (isOtherWord(noun) && article.lower !in setOf("ein", "eine")) continue
            val before = words.getOrNull(idx - 1)?.takeIf { article.joined }?.lower
            // After these the article may be accusative or dative, which the case rules check.
            if (before in accusativeVerbs || before in prepositions) continue
            val gender = knownNounGenders[noun.lower] ?: continue
            val (rule, expected, explanation) = when {
                article.lower in setOf("der", "die", "das") && article.lower != gender.article &&
                    !canBeCorrectArticle(input, words, idx, gender) -> Triple(
                    "Grammatical gender",
                    gender.article,
                    "'${noun.capitalized}' takes the article '${gender.article}' (${gender.label}).",
                )
                article.lower == "eine" && gender != GrammaticalGender.DIE -> Triple(
                    "Indefinite article gender",
                    "ein",
                    "Use 'ein' (not 'eine') with ${gender.label.lowercase(Locale.ROOT)} nouns like '${noun.capitalized}'.",
                )
                article.lower == "ein" && gender == GrammaticalGender.DIE -> Triple(
                    "Indefinite article gender",
                    "eine",
                    "Use 'eine' with feminine nouns like '${noun.capitalized}'.",
                )
                else -> continue
            }
            val suggestion = "$expected ${noun.capitalized}"
            issues += GrammarIssue(
                span = "${article.text} ${noun.text}",
                rule = rule,
                suggestion = suggestion,
                explanation = explanation,
            )
            edits += Edit(
                article.range.first..noun.range.last,
                if (article.text.first().isUpperCase()) suggestion.replaceFirstChar { it.uppercaseChar() } else suggestion,
            )
        }
        return applyEdits(input, edits)
    }

    /** True when der/die/das does not match the noun's gender but the phrase can still be correct German. */
    private fun canBeCorrectArticle(text: String, words: List<Word>, idx: Int, gender: GrammaticalGender): Boolean {
        val article = words[idx]
        val noun = words[idx + 1]
        // Dative and genitive: "ich helfe der Frau", "das Auto der Frau".
        if (article.lower == "der" && gender == GrammaticalGender.DIE) return true
        if (article.lower != "das" && noun.lower in nounsWithUnchangedPlural) return true
        // Relative pronoun: "Leute, die Kaffee trinken".
        if (text.substring(0, article.range.first).trimEnd().endsWith(',')) return true
        if (isTitleWithName(words, idx + 1)) return true
        if (article.lower != "das") return false
        // Demonstrative: "Ist das Kaffee?", "Für mich ist das Sport", "Ich weiß, dass das Arbeit ist".
        val before = words.getOrNull(idx - 1)?.takeIf { article.joined } ?: return false
        return when (before.lower) {
            "ist", "sind", "war", "waren" ->
                words.getOrNull(idx - 2)?.lower !in setOf("wo", "wie", "das", "dies", "hier", "da", "dort", "er", "sie", "es")
            "was", "warum", "wann" -> true
            else -> before.lower in clauseOpeners || startsClause(text, before)
        }
    }

    private fun fixNounCapitalization(input: String, issues: MutableList<GrammarIssue>): String {
        val words = wordsOf(input)
        val edits = mutableListOf<Edit>()
        words.forEachIndexed { idx, word ->
            val gender = knownNounGenders[word.lower] ?: return@forEachIndexed
            if (word.text.first().isUpperCase() || isCompoundPart(input, word)) return@forEachIndexed
            if (word.lower in nounsThatAreAlsoOtherWords) {
                val marker = words.getOrNull(idx - 1)?.takeIf { word.joined } ?: return@forEachIndexed
                val isPlural = marker.lower == "die" && gender != GrammaticalGender.DIE
                if (marker.lower !in nounMarkers || opensRelativeClause(input, words, idx - 1) || isPlural) return@forEachIndexed
            }
            issues += GrammarIssue(
                span = word.text,
                rule = "Noun capitalization",
                suggestion = word.capitalized,
                explanation = "In German, all nouns are always capitalized: '${word.capitalized}'.",
            )
            edits += Edit(word.range, word.capitalized)
        }
        return applyEdits(input, edits)
    }

    private fun fixV2WordOrder(input: String, issues: MutableList<GrammarIssue>): String {
        val words = wordsOf(input)
        if (words.size < 3) return input
        val (adverb, subject, verb) = words
        if (!subject.joined || !verb.joined) return input
        if (adverb.lower !in frontedAdverbs || subject.lower !in subjectPronouns) return input
        // "Hier Ihr Kaffee, bitte." has a noun there, not a verb.
        if (verb.text.first().isUpperCase()) return input
        issues += GrammarIssue(
            span = "${adverb.text} ${subject.text} ${verb.text}",
            rule = "V2 word order (Inversion)",
            suggestion = "${adverb.text} ${verb.text} ${subject.text}",
            explanation = "In German main clauses, the conjugated verb stays in position 2. When starting with '${adverb.text}', invert the subject and verb.",
        )
        return input.replaceRange(subject.range.first..verb.range.last, "${verb.text} ${subject.text}")
    }

    private fun fixDativePrepositionArticle(input: String, issues: MutableList<GrammarIssue>): String =
        fixPrepositionArticle(input, issues, dativePreps, isDative = true)

    private fun resolvePrepositionArticle(
        article: String,
        gender: GrammaticalGender,
        isDative: Boolean,
    ): String? {
        val defArticles = setOf("der", "die", "das", "den", "dem")
        val indefArticles = setOf("ein", "eine", "einen", "einem", "einer")
        val negArticles = setOf("kein", "keine", "keinen", "keinem", "keiner")
        return when (article) {
            in defArticles -> when (gender) {
                GrammaticalGender.DER -> if (isDative) "dem" else "den"
                GrammaticalGender.DIE -> if (isDative) "der" else "die"
                GrammaticalGender.DAS -> if (isDative) "dem" else "das"
                GrammaticalGender.NONE -> null
            }
            in indefArticles -> when (gender) {
                GrammaticalGender.DER -> if (isDative) "einem" else "einen"
                GrammaticalGender.DIE -> if (isDative) "einer" else "eine"
                GrammaticalGender.DAS -> if (isDative) "einem" else "ein"
                GrammaticalGender.NONE -> null
            }
            in negArticles -> when (gender) {
                GrammaticalGender.DER -> if (isDative) "keinem" else "keinen"
                GrammaticalGender.DIE -> if (isDative) "keiner" else "keine"
                GrammaticalGender.DAS -> if (isDative) "keinem" else "kein"
                GrammaticalGender.NONE -> null
            }
            else -> null
        }
    }

    private fun fixNeverSayPitfalls(input: String, issues: MutableList<GrammarIssue>): String {
        var corrected = input
        val tempMatches = Regex("\\bich\\s+bin\\s+(heiß|kalt)\\b", RegexOption.IGNORE_CASE)
            .findAll(corrected).toList().asReversed()
        for (match in tempMatches) {
            if (isQuoted(corrected, match.range.first)) continue
            val adj = match.groupValues[1].lowercase(Locale.ROOT)
            val startsSentence = isSentenceStart(corrected, match.range.first)
            val replacement = if (startsSentence) "Mir ist $adj" else "mir ist $adj"
            issues += GrammarIssue(
                span = match.value,
                rule = "Dative sensation idiom",
                suggestion = "Mir ist $adj",
                explanation = "Never say 'Ich bin $adj' for body temperature. Use 'Mir ist $adj'.",
            )
            corrected = corrected.replaceRange(match.range, replacement)
        }
        // "Ich bin voll müde" is colloquial for "really tired", so "voll" must end the phrase.
        val fullMatches = Regex("\\bich\\s+bin\\s+voll\\b(?!\\s+(?!und\\b|aber\\b)\\p{L})", RegexOption.IGNORE_CASE)
            .findAll(corrected).toList().asReversed()
        for (match in fullMatches) {
            if (isQuoted(corrected, match.range.first)) continue
            val startsSentence = isSentenceStart(corrected, match.range.first)
            val replacement = if (startsSentence) "Ich bin satt" else "ich bin satt"
            issues += GrammarIssue(
                span = match.value,
                rule = "False friend / idiom (voll vs. satt)",
                suggestion = "Ich bin satt",
                explanation = "'Ich bin voll' means 'I am drunk'. After eating, say 'Ich bin satt'.",
            )
            corrected = corrected.replaceRange(match.range, replacement)
        }
        return corrected
    }

    /** A sentence quotes a phrase to talk about it, often as the example of what not to say. */
    private fun isQuoted(text: String, index: Int): Boolean =
        text.substring(0, index).trimEnd().lastOrNull() in quoteMarks

    private fun isSentenceStart(text: String, index: Int): Boolean {
        val last = text.substring(0, index).trimEnd().lastOrNull()
        return last == null || last in sentenceEnd
    }

    /** Also after a colon, a dash or a quotation mark, where German may capitalize the next word. */
    private fun startsClause(text: String, word: Word): Boolean =
        isSentenceStart(text, word.range.first) || !text.substring(0, word.range.first).trimEnd().last().let { it.isLetterOrDigit() || it == ',' }

    private fun fixAccusativePrepositionArticle(input: String, issues: MutableList<GrammarIssue>): String =
        fixPrepositionArticle(input, issues, accusativePreps, isDative = false)

    private fun fixPrepositionArticle(
        input: String,
        issues: MutableList<GrammarIssue>,
        governing: Set<String>,
        isDative: Boolean,
    ): String {
        val words = wordsOf(input)
        val edits = mutableListOf<Edit>()
        for (idx in 0 until words.size - 2) {
            val (prep, article, noun) = words.subList(idx, idx + 3)
            if (prep.lower !in governing || !article.joined || !noun.joined) continue
            if (isCompoundPart(input, noun) || isTitleWithName(words, idx + 2)) continue
            if (isOtherWord(noun) && opensRelativeClause(input, words, idx + 1)) continue
            val gender = knownNounGenders[noun.lower] ?: continue
            val expected = resolvePrepositionArticle(article.lower, gender, isDative) ?: continue
            if (article.lower == expected || isCorrectPlural(article.lower, noun.lower, isDative)) continue
            // "Was für ein Mann ist das?" keeps the case of the noun phrase.
            if (prep.lower == "für" && words.getOrNull(idx - 1)?.lower == "was") continue
            // "um der Frau zu helfen": the infinitive decides the case, not "um".
            if (article.lower in dativeArticles && prep.lower in infinitiveOpeners && isFollowedByZuInfinitive(input, noun)) continue
            val (rule, case) = if (isDative) "Dative" to "the dative case" else "Accusative" to "accusative"
            issues += GrammarIssue(
                span = "${prep.text} ${article.text} ${noun.text}",
                rule = "$rule preposition (${prep.lower})",
                suggestion = "${prep.text} $expected ${noun.capitalized}",
                explanation = "After '${prep.lower}', always use $case: '${article.lower}' becomes '$expected' for '${noun.capitalized}'.",
            )
            edits += Edit(article.range.first..noun.range.last, "$expected ${noun.capitalized}")
        }
        return applyEdits(input, edits)
    }

    /** Looks only as far as the sentence or the next "um ..." clause goes. */
    private fun isFollowedByZuInfinitive(text: String, noun: Word): Boolean {
        val rest = text.substring(noun.range.last + 1)
        return zuInfinitiveRegex.containsMatchIn(rest.substring(0, infinitiveClauseEndRegex.find(rest)?.range?.first ?: rest.length))
    }

    /** "für die Zimmer" and "mit den Brötchen" are plurals. Most nouns add -n in the dative plural, so "mit den Zimmer" is not. */
    private fun isCorrectPlural(article: String, noun: String, isDative: Boolean): Boolean =
        noun in nounsWithUnchangedPlural && if (isDative) {
            article in setOf("den", "keinen") && noun.endsWith("n")
        } else {
            article in setOf("die", "keine")
        }

    private fun checkWeilVerbPosition(input: String, issues: MutableList<GrammarIssue>): String {
        val match = weilClauseRegex.find(input) ?: return input
        val conj = match.groupValues[1].lowercase(Locale.ROOT)
        val subject = match.groupValues[2]
        val verb = match.groupValues[3]
        val verbLower = verb.lowercase(Locale.ROOT)
        val rest = match.groupValues[4].trim()
        val lastToken = rest.substringAfterLast(' ').lowercase(Locale.ROOT)
        if (lastToken in clauseAuxiliaryAndModalVerbs) return input
        if (verbLower in clauseLexicalInfinitives && lastToken in clauseMotionFiniteVerbs) return input
        val nextToken = rest.substringBefore(' ').lowercase(Locale.ROOT)
        // The clause already ended with this verb: "weil ich lerne und arbeite", "weil ich arbeiten muss und dann schlafe".
        if (nextToken in setOf("und", "oder") || (verbLower in clauseLexicalInfinitives && nextToken in clauseAuxiliaryAndModalVerbs)) return input
        // A noun, not a verb: "dass ihr Essen gut schmeckt".
        if (verb.first().isUpperCase() && verb.drop(1).any { it.isLowerCase() }) return input
        val rewritten = "${match.groupValues[1]} $subject $rest $verb"
        issues += GrammarIssue(
            span = match.value.trim(),
            rule = "Nebensatz word order ($conj)",
            suggestion = rewritten,
            explanation = "Conjunctions like 'weil', 'dass', 'obwohl', and 'wenn' send the conjugated verb ('$verb') to the very end of the clause.",
        )
        return input.replaceRange(match.range, rewritten)
    }

    /** The fallback only names the word: a sentence around it goes wrong for "die Leute" (plural) and "der Kunde" ("den Kunden"). */
    fun generateExample(vocab: VocabEntry): String =
        vocab.exampleGerman.ifBlank { "Wir üben heute: ${vocab.displayGerman}." }

    fun suggestReviewAdvice(dueCards: List<SrsCard>): String {
        if (dueCards.isEmpty()) {
            return "All reviews are caught up! Try a café roleplay or Unit Guidebook reading."
        }
        val due = if (dueCards.size == 1) "1 card is due today." else "${dueCards.size} cards are due today."
        // Names no word, because the tip stands above the card that asks for it.
        return if (dueCards.any { it.lapses > 0 }) {
            "$due Tricky words come back sooner. Say the German aloud, nouns with their article, before you turn the card over."
        } else {
            "$due Say the German aloud before you check the meaning."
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
            openingGerman = "Hallo! Ich heiße Lukas. Wir können gern du sagen. Bist du neu hier?",
            openingEnglish = "Hello! My name is Lukas. We can use the informal 'du'. Are you new here?",
            suggestedReplies = listOf(
                "Hallo Lukas! Ich bin neu hier.",
                "Ich komme aus Amerika.",
                "Freut mich! Wie geht es dir?",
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
            openingGerman = "Kann ich Ihnen helfen? Was suchen Sie?",
            openingEnglish = "Can I help you? What are you looking for?",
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
        RoleplayScenario(
            id = "family_photos",
            unitId = "unit_2",
            title = "Share Family Photos",
            titleGerman = "Meine Familie vorstellen",
            setting = "A cozy kitchen table looking through phone photos",
            cefrLevel = CefrLevel.A1_INTRO,
            openingGerman = "Oh, ein schönes Foto! Wer ist das neben dir?",
            openingEnglish = "Oh, a nice photo! Who is that next to you?",
            suggestedReplies = listOf(
                "Das ist mein Bruder.",
                "Ich habe zwei Schwestern.",
                "Meine Familie wohnt in Köln.",
            ),
        ),
        RoleplayScenario(
            id = "apartment_tour",
            unitId = "unit_4_home",
            title = "Show a New Apartment",
            titleGerman = "Wohnungsbesichtigung",
            setting = "A bright two-room flat in Leipzig",
            cefrLevel = CefrLevel.A1_INTRO,
            openingGerman = "Hallo! Kommen Sie rein. Möchten Sie zuerst die Küche oder das Wohnzimmer sehen?",
            openingEnglish = "Hello! Come on in. Would you like to see the kitchen or the living room first?",
            suggestedReplies = listOf(
                "Die Küche zuerst, bitte.",
                "Hat die Wohnung einen Balkon?",
                "Wie hoch ist die Miete?",
            ),
        ),
        RoleplayScenario(
            id = "clothing_shop",
            unitId = "unit_7",
            title = "Shop for a Jacket",
            titleGerman = "Im Kleidungsgeschäft",
            setting = "A downtown boutique on Kaufingerstraße",
            cefrLevel = CefrLevel.A1,
            openingGerman = "Guten Tag! Suchen Sie eine bestimmte Größe oder Farbe?",
            openingEnglish = "Good day! Are you looking for a particular size or color?",
            suggestedReplies = listOf(
                "Ich suche eine blaue Jacke.",
                "Haben Sie Größe M?",
                "Kann ich sie anprobieren?",
            ),
        ),
        RoleplayScenario(
            id = "weekend_plans",
            unitId = "unit_8",
            title = "Make Weekend Plans",
            titleGerman = "Pläne fürs Wochenende",
            setting = "Texting a friend on Friday afternoon",
            cefrLevel = CefrLevel.A1,
            openingGerman = "Endlich Wochenende! Wollen wir morgen ins Kino oder in den Park gehen?",
            openingEnglish = "Finally the weekend! Should we go to the cinema or the park tomorrow?",
            suggestedReplies = listOf(
                "Ich möchte ins Kino gehen.",
                "Am Samstag kann ich um drei Uhr.",
                "Wir können auch Kaffee trinken.",
            ),
        ),
        RoleplayScenario(
            id = "bahn_ticket",
            unitId = "unit_10",
            title = "Book a Train Ticket",
            titleGerman = "Fahrkarte am Bahnhof",
            setting = "ICE service counter at Frankfurt Hauptbahnhof",
            cefrLevel = CefrLevel.A1_A2_BRIDGE,
            openingGerman = "Guten Tag! Wohin möchten Sie heute reisen?",
            openingEnglish = "Good day! Where would you like to travel today?",
            suggestedReplies = listOf(
                "Ein Ticket nach München, bitte.",
                "Wann fährt der nächste Zug ab?",
                "Auf welchem Gleis fährt er ab?",
            ),
        ),
        RoleplayScenario(
            id = "cooking_dinner",
            unitId = "unit_11",
            title = "Cook Dinner Together",
            titleGerman = "Abendessen kochen",
            setting = "A shared flat kitchen preparing vegetable soup",
            cefrLevel = CefrLevel.A1_A2_BRIDGE,
            openingGerman = "Ich schneide die Zwiebeln. Kannst du schon den Topf und das Salz holen?",
            openingEnglish = "I'm chopping the onions. Can you grab the pot and the salt already?",
            suggestedReplies = listOf(
                "Ja, wo steht der Topf?",
                "Die Suppe braucht noch Gemüse.",
                "Das schmeckt bestimmt lecker!",
            ),
        ),
        RoleplayScenario(
            id = "doctor_visit",
            unitId = "unit_12",
            title = "Visit the Doctor",
            titleGerman = "Beim Hausarzt",
            setting = "A family clinic in Dresden",
            cefrLevel = CefrLevel.A2,
            openingGerman = "Guten Tag! Was fehlt Ihnen denn heute?",
            openingEnglish = "Good day! What seems to be troubling you today?",
            suggestedReplies = listOf(
                "Ich habe Husten und Fieber.",
                "Seit zwei Tagen habe ich Schmerzen.",
                "Brauche ich ein Rezept für die Apotheke?",
            ),
        ),
        RoleplayScenario(
            id = "office_call",
            unitId = "unit_13",
            title = "Reschedule a Work Call",
            titleGerman = "Termin im Büro verschieben",
            setting = "A polite workplace phone call with a colleague",
            cefrLevel = CefrLevel.A2,
            openingGerman = "Guten Morgen, Schmidt am Apparat. Haben Sie kurz Zeit für unser Projekt?",
            openingEnglish = "Good morning, Schmidt speaking. Do you have a quick moment for our project?",
            suggestedReplies = listOf(
                "Können wir die Besprechung verschieben?",
                "Ich schicke Ihnen die Aufgabe per E-Mail.",
                "Morgen nach der Pause passt gut.",
            ),
        ),
        RoleplayScenario(
            id = "moving_day",
            unitId = "unit_14",
            title = "Arrange Furniture (Dative)",
            titleGerman = "Möbel aufstellen",
            setting = "Unpacking boxes in a new apartment with a friend",
            cefrLevel = CefrLevel.A2,
            openingGerman = "Wohin stellen wir das Sofa und den Tisch? Steht die Lampe neben dem Fenster?",
            openingEnglish = "Where should we put the sofa and table? Is the lamp next to the window?",
            suggestedReplies = listOf(
                "Der Tisch steht in der Küche.",
                "Stell das Regal neben das Bett.",
                "Ich helfe dir mit dem Schrank.",
            ),
        ),
        RoleplayScenario(
            id = "job_interview",
            unitId = "unit_18",
            title = "Discuss Your Career Goals",
            titleGerman = "Vorstellungsgespräch & Ziele",
            setting = "A friendly B1 interview at a Berlin tech startup",
            cefrLevel = CefrLevel.B1,
            openingGerman = "Erzählen Sie bitte kurz: Warum interessieren Sie sich für diese Stelle?",
            openingEnglish = "Please tell us briefly: why are you interested in this position?",
            suggestedReplies = listOf(
                "Ich bewerbe mich, weil ich gern im Team arbeite.",
                "Ich hätte gern mehr Erfahrung im Projekt.",
                "Die Umwelt ist mir besonders wichtig.",
            ),
        ),
        RoleplayScenario(
            id = "emergency_police",
            unitId = "unit_21",
            title = "Report a Lost Wallet",
            titleGerman = "Notfall & Polizei",
            setting = "A police station near Cologne Central Station",
            cefrLevel = CefrLevel.B2,
            openingGerman = "Guten Tag, wie können wir Ihnen helfen? Was genau ist passiert?",
            openingEnglish = "Good day, how can we help you? What exactly happened?",
            suggestedReplies = listOf(
                "Mein Geldbeutel wurde gerade gestohlen.",
                "Ich muss sofort meine Botschaft anrufen.",
                "Können Sie mir bitte einen Bericht geben?",
            ),
        ),
        RoleplayScenario(
            id = "bank_apartment_contract",
            unitId = "unit_20",
            title = "Bank & Lease Contract",
            titleGerman = "Bank & Mietvertrag",
            setting = "Opening a checking account for a flat deposit in Frankfurt",
            cefrLevel = CefrLevel.B2,
            openingGerman = "Willkommen! Möchten Sie ein Konto für die Kaution Ihres Mietvertrags eröffnen?",
            openingEnglish = "Welcome! Would you like to open an account for your lease deposit?",
            suggestedReplies = listOf(
                "Ja, trotz der Gebühr brauche ich ein Konto.",
                "Innerhalb einer Woche muss ich überweisen.",
                "Worauf muss ich beim Vertrag achten?",
            ),
        ),
        RoleplayScenario(
            id = "press_conference",
            unitId = "unit_23",
            title = "Press Briefing (Konjunktiv I)",
            titleGerman = "Pressekonferenz & Konjunktiv I",
            setting = "A Berlin newsroom checking official statements",
            cefrLevel = CefrLevel.C1,
            openingGerman = "Was hat die Ministerin über die Verspätung bei der Bahn gesagt?",
            openingEnglish = "What did the minister say about the railway delay?",
            suggestedReplies = listOf(
                "Sie betonte, die Lage sei stabil.",
                "Sie sagte, man habe den Fehler gefunden.",
                "Wir hätten früher fragen sollen.",
            ),
        ),
        RoleplayScenario(
            id = "policy_debate",
            unitId = "unit_22",
            title = "Future Cities (Passive Voice)",
            titleGerman = "Debatte: Zukunft & Passiv",
            setting = "Panel discussion on sustainable European cities",
            cefrLevel = CefrLevel.C1,
            openingGerman = "Wie sollte der Nahverkehr in den nächsten Jahren modernisiert werden?",
            openingEnglish = "How should public transit be modernized in the coming years?",
            suggestedReplies = listOf(
                "Die Radwege müssen weiter ausgebaut werden.",
                "Ein neuer Beschluss ist bereits gefasst worden.",
                "Trotzdem bleibt der Ausbau eine große Aufgabe.",
            ),
        ),
    )

    fun replyToRoleplay(
        scenario: RoleplayScenario,
        userText: String,
        turnCount: Int,
    ): RoleplayMessage {
        val correction = correctSentence(userText)
        val lower = userText.lowercase(Locale.ROOT)
        val words = wordRegex.findAll(lower).map { it.value }.toSet()
        fun said(vararg options: String) = options.any { it in words }
        val saidThanksOrBye = said("danke", "dank", "tschüss", "wiedersehen")

        val (replyDe, replyEn) = when (scenario.id) {
            "cafe_order" -> when {
                "rechnung" in lower || "zahlen" in lower ->
                    "Sehr gern! Das macht zusammen 6,50 Euro. Bar oder mit Karte?" to
                        "Gladly! That comes to 6.50 euros together. Cash or by card?"
                "kuchen" in lower ->
                    "Ja, unser Apfelkuchen ist sehr lecker! Möchten Sie ein Stück?" to
                        "Yes, our apple cake is very delicious! Would you like a slice?"
                said("milch", "zitrone") ->
                    "Gern, kommt sofort! Möchten Sie auch etwas essen?" to
                        "Gladly, coming right up! Would you like something to eat too?"
                words.any { it.endsWith("tee") } ->
                    "Gern, einen Tee! Mit Zitrone oder mit Milch?" to
                        "Gladly, one tea! With lemon or with milk?"
                saidThanksOrBye ->
                    "Bitte schön! Einen schönen Tag noch!" to
                        "You're welcome! Have a nice day!"
                turnCount >= 3 ->
                    "Hier ist Ihre Bestellung. Guten Appetit!" to
                        "Here is your order. Enjoy your meal!"
                else ->
                    "Sehr gern! Und möchten Sie vielleicht auch etwas essen?" to
                        "Very gladly! And would you perhaps also like to eat something?"
            }
            "new_neighbor" -> when {
                said("woher") ->
                    "Ich komme aus Bremen, aber ich wohne schon lange hier." to
                        "I come from Bremen, but I have lived here for a long time."
                said("wie") && said("geht") ->
                    "Danke, mir geht es gut! Und dir?" to
                        "Thanks, I'm doing well! And you?"
                said("komme", "aus") ->
                    "Wie schön! Sprichst du schon ein bisschen Deutsch?" to
                        "How nice! Do you already speak a little German?"
                said("neu") ->
                    "Herzlich willkommen! Woher kommst du?" to
                        "Welcome! Where do you come from?"
                saidThanksOrBye ->
                    "Bis bald im Treppenhaus!" to
                        "See you soon in the stairwell!"
                else ->
                    "Freut mich sehr! Wenn du Fragen hast, frag mich einfach." to
                        "Very nice to meet you! If you have questions, just ask me."
            }
            "wochenmarkt" -> when {
                said("kostet", "kosten", "preis") ->
                    "Der Käse kostet 4 Euro und die Äpfel kosten 2,50 Euro." to
                        "The cheese costs 4 euros and the apples cost 2.50 euros."
                "keine tomaten" in lower ->
                    "Alles klar, dann keine Tomaten. Möchten Sie noch frisches Brot?" to
                        "Alright, then no tomatoes. Would you like some fresh bread as well?"
                words.any { it.startsWith("kein") } ->
                    "Alles klar! Darf es sonst noch etwas sein?" to
                        "Alright! Would you like anything else?"
                saidThanksOrBye ->
                    "Vielen Dank! Einen schönen Samstag noch!" to
                        "Many thanks! Have a lovely Saturday!"
                else ->
                    "Kommt sofort! Brauchen Sie noch etwas? Vielleicht ein Brötchen?" to
                        "Coming right up! Do you need anything else? Maybe a bread roll?"
            }
            "directions_bahnhof" -> when {
                said("weit") ->
                    "Nein, nur fünf Minuten zu Fuß. Es ist ganz in der Nähe!" to
                        "No, only five minutes on foot. It is very close by!"
                "bahnhof" in lower || said("wo") ->
                    "Gehen Sie geradeaus und dann die zweite Straße links." to
                        "Go straight ahead and then take the second street on the left."
                saidThanksOrBye ->
                    "Gern geschehen! Gute Weiterreise!" to
                        "You're welcome! Have a good onward trip!"
                else ->
                    "Suchen Sie den Bahnhof? Er ist ganz in der Nähe." to
                        "Are you looking for the train station? It is very close by."
            }
            "family_photos" -> when {
                said("wohnt", "wohnen") ->
                    "Schön! Besuchst du deine Familie oft?" to
                        "Nice! Do you visit your family often?"
                "bruder" in lower || "schwester" in lower ->
                    "Wie toll! Hast du eine große Familie?" to
                        "How great! Do you have a big family?"
                else ->
                    "Ein wirklich schönes Foto! Alle sehen sehr freundlich aus." to
                        "A really lovely photo! Everyone looks very friendly."
            }
            "apartment_tour" -> when {
                "balkon" in lower ->
                    "Ja, der Balkon zeigt nach Süden und hat viel Sonne." to
                        "Yes, the balcony faces south and gets lots of sun."
                "miete" in lower ->
                    "Die Warmmiete beträgt 850 Euro im Monat." to
                        "The all-inclusive rent is 850 euros per month."
                "küche" in lower ->
                    "Hier rechts ist die Küche. Sie ist hell und modern." to
                        "Here on the right is the kitchen. It is bright and modern."
                "wohnzimmer" in lower ->
                    "Gern! Das Wohnzimmer ist hier links. Es ist groß und hell." to
                        "Gladly! The living room is here on the left. It is big and bright."
                else ->
                    "Gern! Haben Sie noch Fragen zur Wohnung?" to
                        "Gladly! Do you have any more questions about the apartment?"
            }
            "clothing_shop" -> when {
                "größe" in lower ->
                    "Ja, unsere Jacken gibt es in allen Größen. Möchten Sie eine anprobieren?" to
                        "Yes, our jackets come in all sizes. Would you like to try one on?"
                "anprobieren" in lower ->
                    "Natürlich! Die Umkleidekabinen sind links neben der Kasse." to
                        "Of course! The fitting rooms are to the left of the register."
                else ->
                    "Diese Jacke steht Ihnen sehr gut und kostet 69 Euro." to
                        "This jacket looks very good on you and costs 69 euros."
            }
            "weekend_plans" -> when {
                "kino" in lower ->
                    "Super Idee! Um acht Uhr läuft ein toller Film." to
                        "Great idea! A great movie is playing at eight o'clock."
                "kaffee" in lower || "café" in lower ->
                    "Gute Idee! Ich kenne ein nettes Café am Park." to
                        "Good idea! I know a nice café by the park."
                else ->
                    "Klingt perfekt! Ich freue mich schon auf das Wochenende." to
                        "Sounds perfect! I'm already looking forward to the weekend."
            }
            "bahn_ticket" -> when {
                "gleis" in lower ->
                    "Der ICE fährt von Gleis 7 ab." to
                        "The ICE departs from platform 7."
                "münchen" in lower ->
                    "Der nächste ICE nach München fährt um 14:22 Uhr ab. Hin und zurück?" to
                        "The next ICE to Munich leaves at 14:22. Round trip?"
                said("ticket", "fahrkarte", "zug", "nach") ->
                    "Der nächste ICE fährt um 14:22 Uhr ab. Möchten Sie einen Sitzplatz reservieren?" to
                        "The next ICE leaves at 14:22. Would you like to reserve a seat?"
                else ->
                    "Gute Reise und denken Sie an die Reservierung!" to
                        "Have a good trip and remember the seat reservation!"
            }
            "cooking_dinner" -> when {
                "topf" in lower ->
                    "Der große Topf steht links im Schrank." to
                        "The big pot is on the left in the cabinet."
                "gemüse" in lower ->
                    "Stimmt! Kannst du noch zwei Karotten schneiden?" to
                        "True! Can you chop two more carrots?"
                else ->
                    "Sehr gut! In zwanzig Minuten ist die Suppe fertig." to
                        "Very good! In twenty minutes the soup will be ready."
            }
            "doctor_visit" -> when {
                "rezept" in lower || "apotheke" in lower ->
                    "Ja, ich schreibe Ihnen ein Rezept. Trinken Sie viel Tee und ruhen Sie sich aus." to
                        "Yes, I'll write you a prescription. Drink lots of tea and get some rest."
                said("seit", "tage", "tagen", "woche", "wochen") ->
                    "Verstehe. Nehmen Sie schon Medikamente?" to
                        "I understand. Are you already taking any medication?"
                else ->
                    "Verstehe. Wie lange haben Sie die Beschwerden schon?" to
                        "I understand. How long have you had these symptoms?"
            }
            "office_call" -> when {
                "pause" in lower ->
                    "Nach der Pause passt es mir auch gut. Dann bis morgen!" to
                        "After the break works well for me too. See you tomorrow, then!"
                "verschieben" in lower ->
                    "Kein Problem. Passt Ihnen morgen um 11 Uhr?" to
                        "No problem. Does tomorrow at 11 o'clock work for you?"
                "mail" in lower ->
                    "Vielen Dank für die Rückmeldung! Ich warte auf Ihre E-Mail." to
                        "Thank you for the update! I'll wait for your email."
                else ->
                    "Gut! Wann passt Ihnen die Besprechung am besten?" to
                        "Good! When does the meeting suit you best?"
            }
            "moving_day" -> when {
                "tisch" in lower && "küche" in lower ->
                    "Gut, dann bleibt der Tisch in der Küche. Und wohin stellen wir das Sofa?" to
                        "Good, then the table stays in the kitchen. And where do we put the sofa?"
                "regal" in lower ->
                    "Prima, dann tragen wir das Regal zuerst ins Schlafzimmer." to
                        "Great, then we'll carry the shelf into the bedroom first."
                else ->
                    "Danke fürs Helfen! Gleich bestellen wir Pizza." to
                        "Thanks for helping! Soon we'll order pizza."
            }
            "job_interview" -> when {
                said("weil") || "erfahrung" in lower ->
                    "Das klingt überzeugend. Was würden Sie in den ersten drei Monaten erreichen wollen?" to
                        "That sounds convincing. What would you like to accomplish in the first three months?"
                else ->
                    "Vielen Dank für Ihre Antwort! Haben Sie noch Fragen an unser Team?" to
                        "Thank you for your answer! Do you have any questions for our team?"
            }
            "emergency_police" -> when {
                said("botschaft", "pass", "reisepass") ->
                    "Selbstverständlich. Wir stellen Ihnen eine Bescheinigung für die Botschaft aus." to
                        "Of course. We will issue you a certificate for the embassy."
                "bericht" in lower ->
                    "Ja, natürlich. Sie bekommen gleich eine Kopie der Anzeige." to
                        "Yes, of course. You will get a copy of the police report in a moment."
                else ->
                    "Ich nehme das sofort auf. Haben Sie Ihre Karte schon sperren lassen?" to
                        "I'll take that down right away. Have you already had your card blocked?"
            }
            "bank_apartment_contract" -> when {
                "trotz" in lower || "gebühr" in lower ->
                    "Verständlich. Mit Ihrem Mietvertrag ist das Konto im ersten Jahr kostenlos." to
                        "Understandable. With your lease agreement the account is free in the first year."
                else ->
                    "Achten Sie besonders auf die Frist für die Kaution und bringen Sie Ihren Pass mit." to
                        "Pay close attention to the deposit deadline and bring your passport."
            }
            "press_conference" -> when {
                "quelle" in lower ->
                    "Gut, dann prüfen wir das und bringen die Meldung heute Abend." to
                        "Good, then we'll check that and run the report tonight."
                said("ich", "wir") && said("hätte", "hätten") ->
                    "Stimmt. Rufen Sie noch einmal im Ministerium an?" to
                        "True. Will you call the ministry again?"
                else ->
                    "Danke! Haben Sie dafür eine zweite Quelle?" to
                        "Thanks! Do you have a second source for that?"
            }
            "policy_debate" -> when {
                "kosten" in lower ->
                    "Das ist ein wichtiger Punkt. Wer soll darüber entscheiden?" to
                        "That is an important point. Who should decide on that?"
                said("werden", "worden") ->
                    "Einverstanden. Und wie sollen die Kosten verteilt werden?" to
                        "Agreed. And how should the costs be distributed?"
                else ->
                    "Genau — nur durch klare Maßnahmen wird das Ziel langfristig erreicht." to
                        "Exactly — only through clear measures is the goal reached long term."
            }
            else -> when {
                "frühstück" in lower ->
                    "Frühstück gibt es jeden Tag von sieben bis zehn Uhr." to
                        "Breakfast is served every day from seven to ten o'clock."
                "zimmer" in lower || said("reserviert") ->
                    "Perfekt, Ihr Zimmer ist im zweiten Stock. Hier ist der Schlüssel." to
                        "Perfect, your room is on the second floor. Here is the key."
                said("angekommen", "uhr") ->
                    "Schön! Haben Sie ein Zimmer reserviert?" to
                        "Great! Have you reserved a room?"
                else ->
                    "Alles klar! Haben Sie noch Fragen zu Berlin oder zur U-Bahn?" to
                        "All right! Do you have any more questions about Berlin or the subway?"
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

    private fun wordsOf(text: String): List<Word> {
        var end = -1
        return wordRegex.findAll(text).map { match ->
            val joined = end >= 0 && text.substring(end, match.range.first).isBlank()
            end = match.range.last + 1
            Word(match.value, match.range, joined)
        }.toList()
    }

    private fun applyEdits(text: String, edits: List<Edit>): String =
        edits.sortedByDescending { it.range.first }.fold(text) { acc, edit -> acc.replaceRange(edit.range, edit.replacement) }

    /** "Kaffee" in "die Kaffee-Maschine" does not decide the article. */
    private fun isCompoundPart(text: String, word: Word): Boolean =
        text.getOrNull(word.range.last + 1) == '-' || text.getOrNull(word.range.first - 1) == '-'

    private fun isOtherWord(word: Word): Boolean =
        word.lower in nounsThatAreAlsoOtherWords && word.text.first().isLowerCase()

    /** True for "der" in "der Zug, der morgen fährt" and in "die Frau, mit der morgen alles beginnt". */
    private fun opensRelativeClause(text: String, words: List<Word>, articleIdx: Int): Boolean {
        val article = words[articleIdx]
        val preposition = words.getOrNull(articleIdx - 1)?.takeIf { article.joined && it.lower in prepositions }
        return text.substring(0, (preposition ?: article).range.first).trimEnd().endsWith(',')
    }

    /** "Frau Müller" takes no article, so the word in front of it belongs to another phrase. */
    private fun isTitleWithName(words: List<Word>, idx: Int): Boolean =
        words[idx].lower in setOf("herr", "frau") &&
            words.getOrNull(idx + 1)?.let { it.joined && it.text.first().isUpperCase() } == true

    /** [joined] is true when only whitespace separates this word from the one before it, so no rule pairs words across punctuation. */
    private class Word(val text: String, val range: IntRange, val joined: Boolean) {
        val lower: String = text.lowercase(Locale.ROOT)
        val capitalized: String get() = lower.replaceFirstChar { it.uppercaseChar() }
    }

    private class Edit(val range: IntRange, val replacement: String)
}
