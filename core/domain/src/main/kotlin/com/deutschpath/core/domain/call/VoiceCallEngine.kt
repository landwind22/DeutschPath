package com.deutschpath.core.domain.call

import com.deutschpath.core.domain.ai.RuleBasedGermanTutor
import com.deutschpath.core.domain.speech.GermanPronunciationScorer
import com.deutschpath.core.model.AiBackendType
import com.deutschpath.core.model.AnswerExplanation
import com.deutschpath.core.model.AvatarMood
import com.deutschpath.core.model.CallPersona
import com.deutschpath.core.model.CallTurn
import com.deutschpath.core.model.CefrLevel
import com.deutschpath.core.model.Exercise
import com.deutschpath.core.model.LearnerMemoryFact
import com.deutschpath.core.model.TutorCorrectionResult
import java.util.Locale

data class CallTopic(
    val id: String,
    val title: String,
    val titleGerman: String,
    val cefrLevel: CefrLevel,
    val setting: String,
    val klaraOpeningDe: String,
    val klaraOpeningEn: String,
    val brunoOpeningDe: String,
    val brunoOpeningEn: String,
    val starterSuggestions: List<String>,
)

data class CallReplyResult(
    val partnerTurn: CallTurn,
    val mood: AvatarMood,
    val isCloser: Boolean,
    val suggestions: List<String>,
    val userCorrection: TutorCorrectionResult,
    val extractedFacts: List<LearnerMemoryFact>,
    val pronunciationScore: Int?,
)

object CallTopicCatalog {
    val topics: List<CallTopic> = listOf(
        CallTopic(
            id = "free_catchup",
            title = "Daily Catch-Up",
            titleGerman = "Kurz quatschen",
            cefrLevel = CefrLevel.A1,
            setting = "Casual voice check-in about your day",
            klaraOpeningDe = "Na, endlich gehst du ran. Wie läuft dein Tag bisher?",
            klaraOpeningEn = "Well, you finally picked up. How's your day going so far?",
            brunoOpeningDe = "Servus! Schön, dass du anrufst. Wie geht es dir heute?",
            brunoOpeningEn = "Hi there! Great that you called. How are you doing today?",
            starterSuggestions = listOf("Mir geht es gut!", "Ich lerne heute Deutsch.", "Ich bin ein bisschen müde."),
        ),
        CallTopic(
            id = "berlin_cafe",
            title = "Café Order",
            titleGerman = "Im Berliner Café",
            cefrLevel = CefrLevel.A1_INTRO,
            setting = "Ordering coffee and pastries in Kreuzberg",
            klaraOpeningDe = "Okay, ich steh schon vor dem Café. Was willst du bestellen?",
            klaraOpeningEn = "Okay, I'm already outside the café. What do you want to order?",
            brunoOpeningDe = "Willkommen im Café! Möchtest du einen Kaffee oder einen Tee?",
            brunoOpeningEn = "Welcome to the café! Would you like a coffee or a tea?",
            starterSuggestions = listOf("Ich möchte einen Kaffee, bitte.", "Ich nehme eine Apfelschorle.", "Was kostet der Kuchen?"),
        ),
        CallTopic(
            id = "weekend_plans",
            title = "Weekend Plans",
            titleGerman = "Pläne fürs Wochenende",
            cefrLevel = CefrLevel.A1_A2_BRIDGE,
            setting = "Deciding what to do on Saturday",
            klaraOpeningDe = "Wochenende steht an. Bleibst du zu Hause oder machst du was Spannendes?",
            klaraOpeningEn = "Weekend's coming up. Staying home or doing something interesting?",
            brunoOpeningDe = "Das Wochenende kommt bald! Was möchtest du am Samstag machen?",
            brunoOpeningEn = "The weekend is almost here! What would you like to do on Saturday?",
            starterSuggestions = listOf("Ich möchte ins Kino gehen.", "Ich treffe meine Freunde.", "Ich bleibe lieber zu Hause."),
        ),
        CallTopic(
            id = "munich_market",
            title = "Market Shopping",
            titleGerman = "Auf dem Viktualienmarkt",
            cefrLevel = CefrLevel.A1,
            setting = "Buying fresh fruit, bread, and cheese",
            klaraOpeningDe = "Riesenschlange hier am Markt. Soll ich Äpfel oder Käse mitnehmen?",
            klaraOpeningEn = "Huge line at the market here. Should I grab apples or cheese?",
            brunoOpeningDe = "Guten Tag am Marktstand! Was darf es heute für dich sein?",
            brunoOpeningEn = "Good day at the market stall! What can I get for you today?",
            starterSuggestions = listOf("Ich brauche zwei Äpfel.", "Ein Stück Käse, bitte.", "Wie viel macht das zusammen?"),
        ),
        CallTopic(
            id = "travel_trains",
            title = "Train Station",
            titleGerman = "Am Hauptbahnhof",
            cefrLevel = CefrLevel.A2,
            setting = "Catching a delayed ICE train to Hamburg",
            klaraOpeningDe = "Super — mein ICE hat zwanzig Minuten Verspätung. Wann kommst du an?",
            klaraOpeningEn = "Great — my ICE train is twenty minutes late. When do you arrive?",
            brunoOpeningDe = "Wir stehen am Gleis. Wohin fährst du heute mit dem Zug?",
            brunoOpeningEn = "We're on the platform. Where are you heading by train today?",
            starterSuggestions = listOf("Ich fahre nach Berlin.", "Wann fährt der nächste Zug?", "Ich habe eine Fahrkarte."),
        ),
        CallTopic(
            id = "work_office",
            title = "Work & Career",
            titleGerman = "Arbeit & Projekte",
            cefrLevel = CefrLevel.B1,
            setting = "Quick phone update about work and goals",
            klaraOpeningDe = "Stressige Woche im Büro? Erzähl mal, woran arbeitest du gerade?",
            klaraOpeningEn = "Stressful week at the office? Tell me what you're working on right now.",
            brunoOpeningDe = "Lass uns kurz über deinen Beruf sprechen. Was machst du gern bei der Arbeit?",
            brunoOpeningEn = "Let's chat briefly about your job. What do you enjoy at work?",
            starterSuggestions = listOf("Ich arbeite als Entwickler.", "Heute habe ich ein Meeting.", "Ich mag mein Team sehr."),
        ),
        CallTopic(
            id = "doctor_health",
            title = "At the Doctor",
            titleGerman = "Beim Arzt",
            cefrLevel = CefrLevel.A2,
            setting = "Explaining symptoms and scheduling care",
            klaraOpeningDe = "Du klingst ein bisschen krank. Was tut dir weh?",
            klaraOpeningEn = "You sound a bit sick. What hurts?",
            brunoOpeningDe = "Keine Sorge, wir üben das Arztgespräch zusammen. Wie fühlst du dich?",
            brunoOpeningEn = "No worries, we'll practice the doctor visit together. How do you feel?",
            starterSuggestions = listOf("Mir ist kalt.", "Ich habe Kopfschmerzen.", "Ich brauche einen Termin."),
        ),
        CallTopic(
            id = "culture_debate",
            title = "Culture & Opinions",
            titleGerman = "Debatte & Meinung",
            cefrLevel = CefrLevel.B2,
            setting = "Discussing city life, remote work, and habits",
            klaraOpeningDe = "Ehrlich gesagt: Homeoffice oder Büro — was findest du wirklich besser?",
            klaraOpeningEn = "Honestly: remote work or the office — what do you actually prefer?",
            brunoOpeningDe = "Spannendes Thema! Findest du das Leben in der Stadt oder auf dem Land besser?",
            brunoOpeningEn = "Interesting topic! Do you prefer living in the city or the countryside?",
            starterSuggestions = listOf("Ich finde Homeoffice praktisch.", "Auf der einen Seite ist es ruhig.", "Mir ist Flexibilität wichtig."),
        ),
    )

    fun findOrDefault(topicId: String?): CallTopic =
        topics.firstOrNull { it.id == topicId } ?: topics.first()
}

object LearnerMemoryExtractor {
    private const val MAX_VALUE_LEN = 60

    private val patterns: List<Pair<Triple<String, String, String>, Regex>> = listOf(
        Triple("name", "profile", "Name") to Regex("\\b(?:ich\\s+heiße|ich\\s+heisse|mein\\s+name\\s+ist)\\s+([\\p{L}-]{2,30})\\b", RegexOption.IGNORE_CASE),
        Triple("city", "location", "City") to Regex("\\b(?:ich\\s+wohne\\s+in|ich\\s+lebe\\s+in|ich\\s+komme\\s+aus)\\s+([\\p{L}\\s-]{2,30}?)(?=[.,!?]|\\s+(?:und|aber|weil)\\b|$)", RegexOption.IGNORE_CASE),
        Triple("job", "work", "Job") to Regex("\\b(?:ich\\s+arbeite\\s+als|ich\\s+bin\\s+von\\s+beruf)\\s+([\\p{L}\\s-]{2,35}?)(?=[.,!?]|\\s+(?:und|aber|in)\\b|$)", RegexOption.IGNORE_CASE),
        Triple("hobby", "interest", "Hobby") to Regex("\\b(?:mein\\s+hobby\\s+ist|ich\\s+spiele\\s+gerne?|ich\\s+höre\\s+gerne?|ich\\s+hoere\\s+gerne?)\\s+([\\p{L}\\s-]{2,35}?)(?=[.,!?]|\\s+(?:und|aber)\\b|$)", RegexOption.IGNORE_CASE),
        Triple("pet", "life", "Pet") to Regex("\\bich\\s+habe\\s+(?:einen\\s+|eine\\s+|ein\\s+)?(hund|katze|vogel|hamster|kaninchen)\\b", RegexOption.IGNORE_CASE),
        Triple("favorite_food", "taste", "Favorite food") to Regex("\\b(?:ich\\s+esse\\s+gerne?|ich\\s+trinke\\s+gerne?|mein\\s+lieblingsessen\\s+ist)\\s+([\\p{L}\\s-]{2,35}?)(?=[.,!?]|\\s+(?:und|aber)\\b|$)", RegexOption.IGNORE_CASE),
    )

    fun extract(userMessage: String, epochDay: Long): List<LearnerMemoryFact> {
        val trimmed = userMessage.trim()
        if (trimmed.isEmpty()) return emptyList()
        val found = linkedMapOf<String, LearnerMemoryFact>()
        for ((meta, regex) in patterns) {
            val match = regex.find(trimmed) ?: continue
            val rawValue = match.groupValues[1].trim().replace(Regex("\\s+"), " ")
            if (rawValue.length < 2) continue
            val factKey = meta.first
            val normalizedValue = if (factKey == "pet") {
                rawValue.replaceFirstChar { it.uppercaseChar() }
            } else {
                rawValue
            }
            val safeValue = normalizedValue.take(MAX_VALUE_LEN).trimEnd()
            found[factKey] = LearnerMemoryFact(
                id = "mem_$factKey",
                category = meta.second,
                factKey = factKey,
                factValue = safeValue,
                sourceQuote = trimmed.take(90),
                updatedAtEpochDay = epochDay,
            )
        }
        return found.values.toList()
    }
}

class VoiceCallDialogueEngine(
    private val tutor: RuleBasedGermanTutor = RuleBasedGermanTutor(),
    private val scorer: GermanPronunciationScorer = GermanPronunciationScorer(),
) {
    fun buildOpeningTurn(
        persona: CallPersona,
        topic: CallTopic,
        memoryFacts: List<LearnerMemoryFact>,
    ): CallTurn {
        val baseDe = if (persona == CallPersona.KLARA) topic.klaraOpeningDe else topic.brunoOpeningDe
        val baseEn = if (persona == CallPersona.KLARA) topic.klaraOpeningEn else topic.brunoOpeningEn
        val memoryPrefix = buildMemoryGreeting(persona, memoryFacts)
        return CallTurn(
            id = "call_open_${persona.name.lowercase(Locale.ROOT)}_${topic.id}",
            isUser = false,
            german = if (memoryPrefix != null) "${memoryPrefix.first} $baseDe" else baseDe,
            english = if (memoryPrefix != null) "${memoryPrefix.second} $baseEn" else baseEn,
        )
    }

    fun reply(
        persona: CallPersona,
        topic: CallTopic,
        userText: String,
        userTurnNumber: Int,
        memoryFacts: List<LearnerMemoryFact>,
        epochDay: Long,
        expectedTarget: String? = null,
    ): CallReplyResult {
        val cleaned = userText.trim()
        val correction = tutor.correctSentence(cleaned)
        val extracted = LearnerMemoryExtractor.extract(cleaned, epochDay)
        val pronScore = expectedTarget?.takeIf { it.isNotBlank() }?.let {
            scorer.score(it, cleaned).score
        }
        val lower = cleaned.lowercase(Locale.ROOT)
        val isCloser = userTurnNumber >= persona.targetTurns

        val mergedFacts = (extracted + memoryFacts).distinctBy { it.factKey }
        val (replyDe, replyEn, mood, nextSuggestions) = if (isCloser) {
            buildCloser(persona, mergedFacts)
        } else {
            buildConversationalTurn(persona, topic, lower, userTurnNumber, mergedFacts)
        }

        val turn = CallTurn(
            id = "call_partner_${persona.name.lowercase(Locale.ROOT)}_$userTurnNumber",
            isUser = false,
            german = replyDe,
            english = replyEn,
        )
        return CallReplyResult(
            partnerTurn = turn,
            mood = mood,
            isCloser = isCloser,
            suggestions = nextSuggestions,
            userCorrection = correction,
            extractedFacts = extracted,
            pronunciationScore = pronScore,
        )
    }

    private fun buildMemoryGreeting(
        persona: CallPersona,
        memoryFacts: List<LearnerMemoryFact>,
    ): Pair<String, String>? {
        val name = memoryFacts.firstOrNull { it.factKey == "name" }?.factValue
        val city = memoryFacts.firstOrNull { it.factKey == "city" }?.factValue
        val hobby = memoryFacts.firstOrNull { it.factKey == "hobby" }?.factValue
        return when {
            name != null && city != null -> if (persona == CallPersona.KLARA) {
                "Oh, $name aus $city." to "Oh, $name from $city."
            } else {
                "Hallo $name! Grüße nach $city!" to "Hello $name! Greetings to $city!"
            }
            name != null -> if (persona == CallPersona.KLARA) {
                "Ach, $name." to "Ah, $name."
            } else {
                "Schön, dich wiederzuhören, $name!" to "Nice to hear from you again, $name!"
            }
            hobby != null -> if (persona == CallPersona.KLARA) {
                "Immer noch mit $hobby beschäftigt?" to "Still busy with $hobby?"
            } else {
                "Bleibt dir noch Zeit für $hobby?" to "Do you still find time for $hobby?"
            }
            city != null -> if (persona == CallPersona.KLARA) {
                "Wie ist das Wetter in $city?" to "How's the weather in $city?"
            } else {
                "Alles gut bei dir in $city?" to "Everything good over in $city?"
            }
            else -> null
        }
    }

    private fun buildCloser(
        persona: CallPersona,
        facts: List<LearnerMemoryFact>,
    ): QuadResponse {
        val name = facts.firstOrNull { it.factKey == "name" }?.factValue
        return if (persona == CallPersona.KLARA) {
            val tag = if (name != null) ", $name" else ""
            QuadResponse(
                "Okay$tag, mein Akku stirbt gleich. War gar nicht schlecht — wir quatschen bald wieder!",
                "Okay$tag, my battery is about to die. Not bad at all — we'll talk again soon!",
                AvatarMood.AMUSED,
                emptyList(),
            )
        } else {
            val tag = if (name != null) ", $name" else ""
            QuadResponse(
                "Super gemacht$tag! Ich muss jetzt los, aber dein Deutsch wird jeden Tag besser. Bis zum nächsten Anruf!",
                "Great job$tag! I have to head out now, but your German gets better every day. Until next call!",
                AvatarMood.ENCOURAGING,
                emptyList(),
            )
        }
    }

    private fun buildConversationalTurn(
        persona: CallPersona,
        topic: CallTopic,
        lower: String,
        turnNumber: Int,
        facts: List<LearnerMemoryFact>,
    ): QuadResponse {
        val rememberedCity = facts.firstOrNull { it.factKey == "city" }?.factValue
        val rememberedPet = facts.firstOrNull { it.factKey == "pet" }?.factValue
        val isKlara = persona == CallPersona.KLARA

        return when {
            "kaffee" in lower || "tee" in lower || "apfelschorle" in lower -> if (isKlara) {
                QuadResponse(
                    "Gute Wahl. Mit Hafermilch oder ganz klassisch?",
                    "Good choice. With oat milk or completely classic?",
                    AvatarMood.AMUSED,
                    listOf("Mit Hafermilch, bitte.", "Ganz klassisch, schwarz.", "Und ein Stück Kuchen dazu."),
                )
            } else {
                QuadResponse(
                    "Wunderbar! Möchtest du auch noch ein Brötchen oder ein Stück Kuchen bestellen?",
                    "Wonderful! Would you also like to order a bread roll or a piece of cake?",
                    AvatarMood.ENCOURAGING,
                    listOf("Ja, ein Stück Apfelkuchen.", "Nein danke, nur das Getränk.", "Was kannst du empfehlen?"),
                )
            }
            "müde" in lower || "stress" in lower || "krank" in lower || "schmerz" in lower -> if (isKlara) {
                QuadResponse(
                    "Klingt hart. Trink mal Wasser und mach heute früher Schluss, okay?",
                    "Sounds rough. Drink some water and wrap up early today, okay?",
                    AvatarMood.IDLE,
                    listOf("Gute Idee, danke!", "Ich versuche es.", "Mir ist schon etwas besser."),
                )
            } else {
                QuadResponse(
                    "Oh je, gute Besserung! Hast du heute schon genug Pause gemacht?",
                    "Oh dear, get well soon! Have you taken enough breaks today?",
                    AvatarMood.ENCOURAGING,
                    listOf("Ich mache gleich eine Pause.", "Nein, ich hatte viel zu tun.", "Danke, das ist lieb."),
                )
            }
            "hund" in lower || "katze" in lower -> if (isKlara) {
                val petPhrase = when (rememberedPet?.lowercase(Locale.ROOT)) {
                    "katze" -> "deine Katze"
                    null -> "dein Tier"
                    else -> "dein $rememberedPet"
                }
                val petEn = when (rememberedPet?.lowercase(Locale.ROOT)) {
                    "hund" -> "dog"
                    "katze" -> "cat"
                    "vogel" -> "bird"
                    "hamster" -> "hamster"
                    "kaninchen" -> "rabbit"
                    else -> "pet"
                }
                QuadResponse(
                    "Echt? Okay, Pluspunkte für dich. Wie heißt denn $petPhrase?",
                    "Really? Okay, bonus points for you. What's your $petEn's name?",
                    AvatarMood.AMUSED,
                    listOf("Er heißt Bello.", "Sie heißt Luna.", "Wir gehen jeden Tag spazieren."),
                )
            } else {
                QuadResponse(
                    "Wie schön! Ich merke mir das. Gehst du gern mit deinem Haustier spazieren?",
                    "How lovely! I'll remember that. Do you enjoy walking with your pet?",
                    AvatarMood.ENCOURAGING,
                    listOf("Ja, jeden Morgen im Park.", "Manchmal am Wochenende.", "Sehr gern!"),
                )
            }
            turnNumber == 1 -> if (isKlara) {
                val locQuestion = if (rememberedCity != null) "Ist es in $rememberedCity auch so laut gerade?" else "Wo steckst du gerade eigentlich?"
                val locEn = if (rememberedCity != null) "Is it this loud in $rememberedCity too right now?" else "Where are you right now anyway?"
                QuadResponse(
                    "Verstehe. $locQuestion",
                    "Got it. $locEn",
                    AvatarMood.SPEAKING,
                    listOf("Ich bin zu Hause.", "Ich wohne in Berlin.", "Ich arbeite gerade im Büro."),
                )
            } else {
                QuadResponse(
                    "Prima Antwort! Erzähl mir noch ein Detail: Was machst du heute Abend gern?",
                    "Great answer! Tell me one more detail: what do you enjoy doing tonight?",
                    AvatarMood.ENCOURAGING,
                    listOf("Ich koche gern Pasta.", "Ich lese ein Buch.", "Ich schaue einen Film."),
                )
            }
            turnNumber == 2 -> if (isKlara) {
                QuadResponse(
                    "Spannend — ich hätte gedacht, du sagst was völlig anderes. Was isst du eigentlich am liebsten?",
                    "Interesting — I thought you'd say something completely different. What's your favorite food anyway?",
                    AvatarMood.AMUSED,
                    listOf("Ich esse gern Pizza.", "Ich mag Käsespätzle.", "Ich trinke gern Kaffee."),
                )
            } else {
                QuadResponse(
                    "Sehr klar gesprochen! Was ist dein Lieblingshobby? Sag es mir auf Deutsch!",
                    "Very clearly spoken! What's your favorite hobby? Tell me in German!",
                    AvatarMood.ENCOURAGING,
                    listOf("Ich spiele gern Fußball.", "Ich höre gern Musik.", "Ich reise sehr gern."),
                )
            }
            turnNumber == 3 -> if (isKlara) {
                QuadResponse(
                    "Okay, letzter Fakt vor meinem Termin: Warum lernst du eigentlich Deutsch?",
                    "Okay, last fact before my appointment: why are you actually learning German?",
                    AvatarMood.SPEAKING,
                    listOf("Für meine Reise nach Berlin.", "Für meinen Beruf.", "Weil die Sprache toll klingt."),
                )
            } else {
                QuadResponse(
                    "Fantastisch! Wenn du morgen frei hättest, wohin würdest du gern fahren?",
                    "Fantastic! If you were free tomorrow, where would you like to go?",
                    AvatarMood.ENCOURAGING,
                    listOf("Ich würde nach München fahren.", "Ich möchte ans Meer.", "Vielleicht nach Wien!"),
                )
            }
            else -> if (isKlara) {
                QuadResponse(
                    "Klingt plausibel. Sag noch kurz: Was nimmst du dir für '${topic.titleGerman}' als Nächstes vor?",
                    "Sounds plausible. Briefly tell me: what's your next goal for '${topic.titleGerman}'?",
                    AvatarMood.SPEAKING,
                    listOf("Ich möchte flüssiger sprechen.", "Ich übe jeden Tag zehn Minuten.", "Alles klar, mache ich!"),
                )
            } else {
                QuadResponse(
                    "Super Tempo! Noch eine letzte Frage zu '${topic.titleGerman}': Was hat dir heute am besten gefallen?",
                    "Great pace! One last question about '${topic.titleGerman}': what did you enjoy most today?",
                    AvatarMood.ENCOURAGING,
                    listOf("Das freie Sprechen!", "Die neuen Wörter.", "Dass ich alles verstanden habe."),
                )
            }
        }
    }

    private data class QuadResponse(
        val german: String,
        val english: String,
        val mood: AvatarMood,
        val suggestions: List<String>,
    )
}

class ExplainMyAnswerUseCase(
    private val tutor: RuleBasedGermanTutor = RuleBasedGermanTutor(),
) {
    operator fun invoke(
        exercise: Exercise,
        userAnswer: String,
        isCorrect: Boolean,
    ): AnswerExplanation {
        val statusHeadline = if (isCorrect) "Why this answer is right" else "Why this answer needs a tweak"
        val checkResult = if (userAnswer.isNotBlank() && exercise !is Exercise.WordMatch) {
            tutor.correctSentence(userAnswer)
        } else {
            null
        }
        val firstIssue = checkResult?.issues?.firstOrNull()

        return when (exercise) {
            is Exercise.MultipleChoice -> {
                val correctOption = exercise.options.getOrElse(exercise.correctIndex) { "" }
                AnswerExplanation(
                    headline = statusHeadline,
                    ruleName = firstIssue?.rule ?: "Pattern & Grammar Choice",
                    whyRuleApplies = buildString {
                        if (!isCorrect && userAnswer.isNotBlank()) {
                            append("You picked \"$userAnswer\", while the target form is \"$correctOption\". ")
                        }
                        append(exercise.grammarHint.ifBlank { "Match the verb ending, article gender, or case to the sentence structure." })
                        if (firstIssue != null) {
                            append(" ${firstIssue.explanation}")
                        }
                    },
                    targetExample = exercise.germanAudioText?.takeIf { it.isNotBlank() } ?: correctOption,
                    memoryTip = "Read \"$correctOption\" out loud twice so the gender/case sound feels automatic.",
                )
            }
            is Exercise.ListeningComprehension -> {
                val correctOption = exercise.options.getOrElse(exercise.correctIndex) { "" }
                AnswerExplanation(
                    headline = statusHeadline,
                    ruleName = "Audio Comprehension & Key Cue",
                    whyRuleApplies = "The clip said \"${exercise.audioGerman}\". ${exercise.grammarHint.ifBlank { "Listen for the verb position and stressed content words first." }}",
                    targetExample = "${exercise.audioGerman} → $correctOption",
                    memoryTip = "Replay at 0.7x and listen without reading English to lock in the German cadence.",
                )
            }
            is Exercise.FillInTheBlank -> {
                AnswerExplanation(
                    headline = statusHeadline,
                    ruleName = firstIssue?.rule ?: "Missing Inflection / Keyword",
                    whyRuleApplies = buildString {
                        if (!isCorrect && userAnswer.isNotBlank()) {
                            append("You entered \"$userAnswer\" instead of \"${exercise.blankAnswer}\". ")
                        }
                        append(exercise.grammarHint.ifBlank { "Check subject-verb agreement, case endings, and noun capitalization." })
                        if (firstIssue != null) {
                            append(" ${firstIssue.explanation}")
                        }
                    },
                    targetExample = exercise.sentenceTemplate.replace("___", exercise.blankAnswer),
                    memoryTip = if (exercise.wordHints.isNotEmpty()) {
                        "Cue: ${exercise.wordHints.joinToString(" · ")}"
                    } else {
                        "Meaning: ${exercise.translation}"
                    },
                )
            }
            is Exercise.SentenceBuild -> {
                val target = exercise.targetGermanTokens.joinToString(" ")
                AnswerExplanation(
                    headline = statusHeadline,
                    ruleName = firstIssue?.rule ?: "German Word Order (V2 / Bracket)",
                    whyRuleApplies = buildString {
                        if (!isCorrect && userAnswer.isNotBlank()) {
                            append("Your order: \"$userAnswer\". ")
                        }
                        append(exercise.grammarHint.ifBlank { "In main clauses, the conjugated verb always sits in Position 2; subordinate clauses push it to the end." })
                        if (firstIssue != null) {
                            append(" ${firstIssue.explanation}")
                        }
                    },
                    targetExample = target,
                    memoryTip = "English prompt: \"${exercise.englishPrompt}\" — spot the Position-2 verb first.",
                )
            }
            is Exercise.WordMatch -> {
                val sample = exercise.pairs.take(2).joinToString(" · ") { "${it.german} = ${it.english}" }
                AnswerExplanation(
                    headline = statusHeadline,
                    ruleName = "Lexical Pair & Gender Mapping",
                    whyRuleApplies = exercise.grammarHint.ifBlank { "Pairing German nouns together with their article (der/die/das) cuts guessing in half." },
                    targetExample = sample,
                    memoryTip = "Say each noun with its article and color-code der (blue), die (rose), das (green).",
                )
            }
            is Exercise.SpeakingDrill -> {
                AnswerExplanation(
                    headline = statusHeadline,
                    ruleName = "Pronunciation & Rhythm",
                    whyRuleApplies = "${exercise.phoneticFocus}. ${exercise.grammarHint}".trim(),
                    targetExample = "${exercise.targetGerman} ${exercise.ipaHint}",
                    memoryTip = "Shadow at 0.7x first, then match normal pace — meaning: ${exercise.englishMeaning}.",
                )
            }
        }
    }
}
