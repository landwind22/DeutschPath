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

    private val frontedAdverbs = setOf("heute", "morgen", "gestern", "hier", "dort", "jetzt", "oft")
    private val accusativePreps = setOf("durch", "für", "gegen", "ohne", "um")
    private val dativePreps = setOf("mit", "bei", "nach", "seit", "von", "zu", "aus")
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
    private val clauseLexicalInfinitives = setOf("gehen", "kommen", "arbeiten", "lernen", "essen", "trinken")
    private val clauseMotionFiniteVerbs = setOf("gehe", "gehst", "geht", "gehen", "komme", "kommst", "kommt", "kommen")
    private val clauseLexicalVerbs = clauseMotionFiniteVerbs + setOf(
        "arbeite", "arbeitest", "arbeitet", "arbeiten",
        "lerne", "lernst", "lernt", "lernen",
        "esse", "isst", "essen",
        "trinke", "trinkst", "trinkt", "trinken",
    )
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
            "Looks great! No A1–C1 grammar issues detected offline."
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
        var corrected = input
        val words = wordRegex.findAll(corrected).toList()
        for (idx in 0 until words.size - 1) {
            val subject = words[idx].value
            val subjectKey = if (subject == "Sie") "Sie" else subject.lowercase(Locale.ROOT)
            val verb = words[idx + 1].value.lowercase(Locale.ROOT)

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
            val verb = tokens[idx].value.lowercase(Locale.ROOT)
            val article = tokens[idx + 1].value.lowercase(Locale.ROOT)
            val nounLower = tokens[idx + 2].value.lowercase(Locale.ROOT)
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
            val prevWord = tokens.getOrNull(idx - 1)?.value?.lowercase(Locale.ROOT)
            if (prevWord in accusativeVerbs || prevWord in dativePreps || prevWord in accusativePreps) continue
            val article = tokens[idx].value.lowercase(Locale.ROOT)
            val noun = tokens[idx + 1].value
            val gender = knownNounGenders[noun.lowercase(Locale.ROOT)] ?: continue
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
                    explanation = "Use 'ein' (not 'eine') with ${gender.label.lowercase(Locale.ROOT)} nouns like '$capitalizedNoun'.",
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
            val lower = token.lowercase(Locale.ROOT)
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
        val first = tokens[0].value.lowercase(Locale.ROOT)
        val second = tokens[1].value.lowercase(Locale.ROOT)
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

    private fun fixDativePrepositionArticle(input: String, issues: MutableList<GrammarIssue>): String {
        var corrected = input
        val tokens = wordRegex.findAll(corrected).toList()
        for (idx in 0 until tokens.size - 2) {
            val prep = tokens[idx].value.lowercase(Locale.ROOT)
            if (prep !in dativePreps) continue
            val article = tokens[idx + 1].value.lowercase(Locale.ROOT)
            val nounLower = tokens[idx + 2].value.lowercase(Locale.ROOT)
            val gender = knownNounGenders[nounLower] ?: continue
            val expectedArticle = resolvePrepositionArticle(article, gender, isDative = true) ?: continue
            if (article != expectedArticle) {
                val nounDisplay = nounLower.replaceFirstChar { it.uppercaseChar() }
                issues += GrammarIssue(
                    span = "${tokens[idx].value} ${tokens[idx + 1].value} ${tokens[idx + 2].value}",
                    rule = "Dative preposition ($prep)",
                    suggestion = "${tokens[idx].value} $expectedArticle $nounDisplay",
                    explanation = "After '$prep', always use the dative case: '$article' becomes '$expectedArticle' for '$nounDisplay'.",
                )
                corrected = corrected.replace(
                    Regex("\\b${Regex.escape(tokens[idx].value)}\\s+${Regex.escape(tokens[idx + 1].value)}\\s+${Regex.escape(tokens[idx + 2].value)}\\b"),
                    "${tokens[idx].value} $expectedArticle $nounDisplay",
                )
            }
        }
        return corrected
    }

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
        val fullMatches = Regex("\\bich\\s+bin\\s+voll\\b", RegexOption.IGNORE_CASE)
            .findAll(corrected).toList().asReversed()
        for (match in fullMatches) {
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

    private fun isSentenceStart(text: String, index: Int): Boolean {
        if (index == 0) return true
        val prefix = text.substring(0, index).trimEnd()
        return prefix.isEmpty() || prefix.endsWith(".") || prefix.endsWith("!") || prefix.endsWith("?")
    }

    private fun fixAccusativePrepositionArticle(input: String, issues: MutableList<GrammarIssue>): String {
        var corrected = input
        val tokens = wordRegex.findAll(corrected).toList()
        for (idx in 0 until tokens.size - 2) {
            val prep = tokens[idx].value.lowercase(Locale.ROOT)
            if (prep !in accusativePreps) continue
            val article = tokens[idx + 1].value.lowercase(Locale.ROOT)
            val nounLower = tokens[idx + 2].value.lowercase(Locale.ROOT)
            val gender = knownNounGenders[nounLower] ?: continue
            val expectedArticle = resolvePrepositionArticle(article, gender, isDative = false) ?: continue
            if (article != expectedArticle) {
                val nounDisplay = nounLower.replaceFirstChar { it.uppercaseChar() }
                issues += GrammarIssue(
                    span = "${tokens[idx].value} ${tokens[idx + 1].value} ${tokens[idx + 2].value}",
                    rule = "Accusative preposition ($prep)",
                    suggestion = "${tokens[idx].value} $expectedArticle $nounDisplay",
                    explanation = "After '$prep', always use accusative: '$article' becomes '$expectedArticle' for '$nounDisplay'.",
                )
                corrected = corrected.replace(
                    Regex("\\b${Regex.escape(tokens[idx].value)}\\s+${Regex.escape(tokens[idx + 1].value)}\\s+${Regex.escape(tokens[idx + 2].value)}\\b"),
                    "${tokens[idx].value} $expectedArticle $nounDisplay",
                )
            }
        }
        return corrected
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
        val rewritten = "${match.groupValues[1]} $subject $rest $verb"
        issues += GrammarIssue(
            span = match.value.trim(),
            rule = "Nebensatz word order ($conj)",
            suggestion = rewritten,
            explanation = "Conjunctions like 'weil', 'dass', 'obwohl', and 'wenn' send the conjugated verb ('$verb') to the very end of the clause.",
        )
        return input.replaceRange(match.range, rewritten)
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
            openingEnglish = "Where should we put the sofa and table? Does the lamp go next to the window?",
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
            "family_photos" -> when {
                "bruder" in lower || "schwester" in lower ->
                    "Wie toll! Haben Sie eine große Familie?" to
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
                else ->
                    "Hier rechts ist die Küche. Sie ist hell und modern." to
                        "Here on the right is the kitchen. It is bright and modern."
            }
            "clothing_shop" -> when {
                "größe" in lower || "anprobieren" in lower ->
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
                else ->
                    "Klingt perfekt! Ich freue mich schon auf das Wochenende." to
                        "Sounds perfect! I'm already looking forward to the weekend."
            }
            "bahn_ticket" -> when {
                "gleis" in lower ->
                    "Der ICE fährt von Gleis 7 ab." to
                        "The ICE departs from platform 7."
                "ticket" in lower || "zug" in lower ->
                    "Der nächste ICE nach München fährt um 14:22 Uhr ab. Hin und zurück?" to
                        "The next ICE to Munich leaves at 14:22. Round trip?"
                else ->
                    "Gute Reise und denken Sie an die Reservierung!" to
                        "Have a good trip and remember the seat reservation!"
            }
            "cooking_dinner" -> when {
                "topf" in lower ->
                    "Der große Topf steht links im Schrank." to
                        "The big pot is on the left in the cabinet."
                else ->
                    "Sehr gut! In zwanzig Minuten ist die Suppe fertig." to
                        "Very good! In twenty minutes the soup will be ready."
            }
            "doctor_visit" -> when {
                "rezept" in lower || "apotheke" in lower ->
                    "Ja, ich schreibe Ihnen ein Rezept auf. Trinken Sie viel Tee und ruhen Sie sich aus." to
                        "Yes, I'll write you a prescription. Drink lots of tea and get some rest."
                else ->
                    "Verstehe. Wie lange haben Sie die Beschwerden schon?" to
                        "I understand. How long have you had these symptoms?"
            }
            "office_call" -> when {
                "verschieben" in lower || "pause" in lower ->
                    "Kein Problem, morgen um 11 Uhr passt mir ebenfalls gut." to
                        "No problem, tomorrow at 11 o'clock works well for me too."
                else ->
                    "Vielen Dank für die Rückmeldung! Ich warte auf Ihre E-Mail." to
                        "Thank you for the update! I'll wait for your email."
            }
            "moving_day" -> when {
                "küche" in lower || "regal" in lower ->
                    "Prima, dann tragen wir das Regal zuerst ins Schlafzimmer." to
                        "Great, then we'll carry the shelf into the bedroom first."
                else ->
                    "Danke fürs Helfen! Gleich bestellen wir Pizza." to
                        "Thanks for helping! Soon we'll order pizza."
            }
            "job_interview" -> when {
                "weil" in lower || "erfahrung" in lower ->
                    "Das klingt überzeugend. Was würden Sie in den ersten drei Monaten erreichen wollen?" to
                        "That sounds convincing. What would you like to accomplish in the first three months?"
                else ->
                    "Vielen Dank für Ihre Antwort! Haben Sie noch Fragen an unser Team?" to
                        "Thank you for your answer! Do you have any questions for our team?"
            }
            "emergency_police" -> when {
                "botschaft" in lower || "pass" in lower ->
                    "Selbstverständlich. Wir stellen Ihnen eine Bescheinigung für die Botschaft aus." to
                        "Of course. We will issue you a certificate for the embassy."
                else ->
                    "Ich nehme das sofort auf. Haben Sie einen Beweis oder Ihre Karte schon sperren lassen?" to
                        "I'll log that immediately. Do you have proof or have you already blocked your card?"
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
                "sei" in lower || "habe" in lower ->
                    "Sehr präziser Konjunktiv I! So bleibt klar, dass Sie objektiv zitieren." to
                        "Very precise Konjunktiv I! That keeps it clear you are quoting objectively."
                else ->
                    "Gut formuliert — das sollte genauso in die Abendmeldung." to
                        "Well phrased — that should go straight into the evening bulletin."
            }
            "policy_debate" -> when {
                "worden" in lower || "werden" in lower ->
                    "Ein starkes Passiv-Argument! Wie würden die Kosten verteilt werden?" to
                        "A strong passive argument! How would the costs be distributed?"
                else ->
                    "Genau — nur durch klare Maßnahmen wird das Ziel langfristig erreicht." to
                        "Exactly — only through clear measures is the goal reached long term."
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
