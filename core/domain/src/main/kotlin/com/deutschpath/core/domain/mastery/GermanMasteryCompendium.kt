package com.deutschpath.core.domain.mastery

import com.deutschpath.core.model.CefrLevel
import com.deutschpath.core.model.GrammarTable

data class FalseFriendEntry(
    val id: String,
    val germanTrap: String,
    val looksLike: String,
    val actualMeaning: String,
    val safeGermanAlternative: String,
    val ipa: String,
    val warningNote: String,
)

data class NativeExpressionEntry(
    val id: String,
    val german: String,
    val literalOrNuance: String,
    val englishMeaning: String,
    val ipa: String,
    val exampleGerman: String,
    val category: String,
)

data class SpeakingSprintPrompt(
    val id: String,
    val level: CefrLevel,
    val englishPrompt: String,
    val germanTarget: String,
    val ipa: String,
    val grammarFocus: String,
)

object GermanMasteryCompendium {
    val falseFriends: List<FalseFriendEntry> = listOf(
        FalseFriendEntry("ff_01", "bekommen", "to become", "to get / receive", "Er wird Arzt.", "[bəˈkɔmən]", "Use werden for 'to become'."),
        FalseFriendEntry("ff_02", "das Gift", "gift / present", "poison", "Ich habe ein Geschenk.", "[ɡɪft]", "Use das Geschenk for a present."),
        FalseFriendEntry("ff_03", "das Gymnasium", "gym / fitness club", "academic high school", "Ich gehe ins Fitnesscenter.", "[ɡʏmˈnaːzi̯ʊm]", "Top-tier German secondary school."),
        FalseFriendEntry("ff_04", "das Handy", "handy / useful", "cell phone", "Wo ist mein Handy?", "[ˈhɛndi]", "Pseudo-English loanword meaning mobile phone."),
        FalseFriendEntry("ff_05", "Ich bin heiß", "I feel warm/hot", "slang: sexually aroused", "Mir ist heiß.", "[ɪç bɪn haɪ̯s]", "Use dative mir/dir/ihm + ist for temperature."),
        FalseFriendEntry("ff_06", "Ich bin kalt", "I feel cold", "I have a cold personality", "Mir ist kalt.", "[ɪç bɪn kalt]", "Always say Mir ist kalt when chilly."),
        FalseFriendEntry("ff_07", "Ich bin voll", "I am full (food)", "slang: I am drunk", "Danke, ich bin satt.", "[ɪç bɪn fɔl]", "Use satt after meals."),
        FalseFriendEntry("ff_08", "kennen vs. wissen", "one verb 'to know'", "acquainted vs. factual knowledge", "Ich kenne Berlin, aber ich weiß die Zeit nicht.", "[ˈkɛnən / ˈvɪsn̩]", "kennen = people/places; wissen = facts."),
        FalseFriendEntry("ff_09", "essen vs. fressen", "both mean 'to eat'", "humans vs. animals", "Ich esse gern Pommes.", "[ˈɛsn̩ / ˈfʁɛsn̩]", "fressen is rude when used for people."),
        FalseFriendEntry("ff_10", "aktuell", "actual", "current / up to date", "Das ist tatsächlich wahr.", "[aktuˈɛl]", "Use tatsächlich for 'actually'."),
        FalseFriendEntry("ff_11", "der Chef", "restaurant chef", "boss / manager", "Der Koch kocht die Suppe.", "[ʃɛf]", "Use der Koch / die Köchin for a cook."),
        FalseFriendEntry("ff_12", "fast", "fast / quick", "almost", "Das Auto fährt schnell.", "[fast]", "Use schnell or rasch for speed."),
        FalseFriendEntry("ff_13", "bald", "hairless / bald", "soon", "Bis bald!", "[balt]", "Use kahl for bald."),
        FalseFriendEntry("ff_14", "der Brief", "brief / short", "letter (mail)", "Ich schreibe einen kurzen Brief.", "[bʁiːf]", "Use kurz for the adjective 'brief'."),
        FalseFriendEntry("ff_15", "der Mist", "light fog / mist", "manure / rubbish", "Es gibt Nebel am Morgen.", "[mɪst]", "Use der Nebel for mist/fog."),
        FalseFriendEntry("ff_16", "sensibel", "sensible / practical", "sensitive", "Eine vernünftige Idee.", "[zɛnˈziːbl̩]", "Use vernünftig for 'sensible'."),
        FalseFriendEntry("ff_17", "sympathisch", "sympathetic", "likeable / friendly", "Sie ist sehr mitfühlend.", "[zʏmˈpaːtɪʃ]", "Use mitfühlend for 'sympathetic'."),
        FalseFriendEntry("ff_18", "also", "also / too", "so / therefore / thus", "Ich lerne auch Deutsch.", "[ˈalzo]", "Use auch for 'also'."),
        FalseFriendEntry("ff_19", "das Lokal", "local person", "pub / restaurant / venue", "Das ist ein gutes Lokal.", "[loˈkaːl]", "Usually means a neighborhood eatery or bar."),
        FalseFriendEntry("ff_20", "der Roman", "Roman person", "novel (book)", "Ich lese einen Roman.", "[ʁoˈmaːn]", "Roman citizen is der Römer."),
        FalseFriendEntry("ff_21", "die Kaution", "caution / care", "security deposit / bail", "Vorsicht! Die Straße ist nass.", "[kaʊ̯ˈtsjoːn]", "Use die Vorsicht for caution."),
        FalseFriendEntry("ff_22", "die Provision", "supply / provision", "commission / fee", "Die Provision ist fair.", "[pʁoviˈzi̯oːn]", "Often used in real estate and sales."),
        FalseFriendEntry("ff_23", "der Prozess", "process only", "trial / lawsuit (or process)", "Der Prozess beginnt morgen.", "[pʁoˈtsɛs]", "Commonly refers to a court trial."),
        FalseFriendEntry("ff_24", "der Rat / der Sekt", "rodent / religious sect", "advice / sparkling wine", "Danke für deinen Rat!", "[ʁaːt / zɛkt]", "Rat = advice; Sekt = sparkling wine."),
    )

    val nativeExpressions: List<NativeExpressionEntry> = listOf(
        NativeExpressionEntry("ne_01", "Alles klar!", "Literally: Everything clear!", "Got it! / Sounds clear!", "[ˈaləs klaːɐ̯]", "Alles klar, bis morgen um acht!", "Agreement"),
        NativeExpressionEntry("ne_02", "Doch!", "Positive reply to a negative", "Yes, I do! / On the contrary!", "[dɔx]", "Du kommst nicht mit? — Doch!", "Particles"),
        NativeExpressionEntry("ne_03", "Genau!", "Literally: Exact!", "Exactly! / Spot on!", "[ɡəˈnaʊ̯]", "Genau das habe ich gemeint.", "Agreement"),
        NativeExpressionEntry("ne_04", "Stimmt's? / Stimmt so.", "Isn't it right? / Keep change", "Right? / Keep the change.", "[ʃtɪmts / ʃtɪmt zoː]", "Hier sind 20 Euro — stimmt so!", "Everyday"),
        NativeExpressionEntry("ne_05", "Keine Ahnung!", "Literally: No hunch/idea", "No idea!", "[ˈkaɪ̯nə ˈaːnʊŋ]", "Keine Ahnung, wann der Bus kommt.", "Everyday"),
        NativeExpressionEntry("ne_06", "Das klingt gut!", "Literally: That sounds good", "That sounds good!", "[das klɪŋt ɡuːt]", "Kino am Freitag? Das klingt gut!", "Agreement"),
        NativeExpressionEntry("ne_07", "Es zieht!", "Literally: It pulls", "There's a draft!", "[ɛs tsiːt]", "Mach bitte das Fenster zu, es zieht!", "Culture"),
        NativeExpressionEntry("ne_08", "Nicht zu fassen!", "Literally: Not to grasp", "Unbelievable! / I can't believe it!", "[nɪçt tsuː ˈfasn̩]", "Schon wieder Verspätung — nicht zu fassen!", "Emotion"),
        NativeExpressionEntry("ne_09", "Was ist los?", "Literally: What is loose?", "What's wrong? / What's going on?", "[vas ɪst loːs]", "Du wirkst müde — was ist los?", "Everyday"),
        NativeExpressionEntry("ne_10", "Du hast Recht!", "Formal: Sie haben Recht!", "You're right!", "[duː hast ʁɛçt]", "Du hast Recht, wir gehen lieber früher.", "Agreement"),
        NativeExpressionEntry("ne_11", "Nicht schlecht!", "Reserved German praise", "Not bad! (Actually impressive)", "[nɪçt ʃlɛçt]", "Dein Deutsch klingt schon nicht schlecht!", "Culture"),
        NativeExpressionEntry("ne_12", "Das ist mir egal.", "Dative + egal", "I don't mind / I don't care.", "[das ɪst miːɐ̯ eˈɡaːl]", "Pizza oder Pasta? Das ist mir egal.", "Particles"),
        NativeExpressionEntry("ne_13", "Ich habe Lust auf ...", "Literally: I have desire for", "I feel like ...", "[ɪç ˈhaːbə lʊst aʊ̯f]", "Ich habe Lust auf ein Eis.", "Everyday"),
        NativeExpressionEntry("ne_14", "Naja / Tja / Ach so", "Thinking & listening fillers", "Well... / Hmm... / Oh I see", "[naˈja / tja / ax zoː]", "Ach so, jetzt verstehe ich den Grund!", "Particles"),
        NativeExpressionEntry("ne_15", "Die Daumen drücken", "Literally: Press the thumbs", "Keep fingers crossed / Good luck", "[diː ˈdaʊ̯mən ˈdʁʏkn̩]", "Ich drücke dir morgen die Daumen!", "Idioms"),
        NativeExpressionEntry("ne_16", "Ich bin fix und fertig.", "Literally: Quick and ready", "I'm completely wiped out / exhausted", "[fɪks ʊnt ˈfɛʁtɪç]", "Nach dem Umzug bin ich fix und fertig.", "Idioms"),
        NativeExpressionEntry("ne_17", "Das ist ein Katzensprung.", "Literally: A cat's jump", "It's a stone's throw away", "[aɪ̯n ˈkatsn̩ʃpʁʊŋ]", "Zum Markt ist es nur ein Katzensprung.", "Idioms"),
        NativeExpressionEntry("ne_18", "Du nimmst mich auf den Arm!", "Literally: Taking me on the arm", "You're pulling my leg!", "[aʊ̯f deːn aʁm]", "Echt jetzt? Du nimmst mich auf den Arm!", "Idioms"),
        NativeExpressionEntry("ne_19", "Ab sofort", "Time marker", "As of now / from now on", "[ap zoˈfɔʁt]", "Ab sofort spreche ich jeden Tag Deutsch.", "Everyday"),
        NativeExpressionEntry("ne_20", "Unbedingt!", "Strong emphasis", "Absolutely! / By all means!", "[ˈʊnbədɪŋt]", "Du musst unbedingt nach Wien fahren!", "Agreement"),
        NativeExpressionEntry("ne_21", "Schönes Wochenende!", "Friday farewell", "Have a great weekend!", "[ˈʃøːnəs ˈvɔxn̩ˌʔɛndə]", "Tschüss und schönes Wochenende!", "Culture"),
        NativeExpressionEntry("ne_22", "Macht nichts.", "Literally: Makes nothing", "Never mind / Doesn't matter", "[maxt nɪçts]", "Zu spät? Macht nichts!", "Everyday"),
        NativeExpressionEntry("ne_23", "Einverstanden!", "Agreement marker", "Agreed! / Deal!", "[ˈaɪ̯nfɛɐ̯ˌʃtandn̩]", "Treffen um sechs? Einverstanden!", "Agreement"),
        NativeExpressionEntry("ne_24", "Viel Glück!", "Wishing success", "Good luck!", "[fiːl ɡlʏk]", "Viel Glück bei der Prüfung!", "Culture"),
    )

    val grammarCheatSheets: List<GrammarTable> = listOf(
        GrammarTable(
            title = "1. Noun Gender Signals & Komposita",
            caption = "Suffix rules predict gender reliably; compounds always inherit the LAST noun's gender.",
            headers = listOf("der (Masc.)", "die (Fem.)", "das (Neuter)"),
            rows = listOf(
                listOf("Days, months, seasons", "Most -e nouns & fruits", "-chen, -lein diminutives"),
                listOf("-ismus, -or, -ling, -er*", "-heit, -keit, -ung, -schaft", "-ment, -um, -tum, Ge-*"),
                listOf("Male persons & jobs", "-ei, -tät, -ion, -ik, -ur", "Infinitives as nouns (das Essen)"),
                listOf("Compound rule:", "der Kaffee + die Maschine =", "die Kaffeemaschine (LAST wins)"),
            ),
        ),
        GrammarTable(
            title = "2. 4-Case Articles, Pronouns & N-Declension",
            caption = "Definite articles, personal pronouns, and weak masculine noun marker -(e)n.",
            headers = listOf("Case", "Masc / Fem / Neut / Pl", "Pronouns (ich/du/er/sie/wir)", "Weak Noun (Mensch)"),
            rows = listOf(
                listOf("Nominative", "der / die / das / die", "ich / du / er / sie / wir", "der Mensch"),
                listOf("Accusative", "den / die / das / die", "mich / dich / ihn / sie / uns", "den Menschen"),
                listOf("Dative", "dem / der / dem / den (+n)", "mir / dir / ihm / ihr / uns", "dem Menschen"),
                listOf("Genitive", "des(+s) / der / des(+s) / der", "— (possessive: mein/dein)", "des Menschen"),
            ),
        ),
        GrammarTable(
            title = "3. Adjective Endings (Weak / Mixed / Strong)",
            caption = "Show gender/case once — if the article already shows it clearly, use -e or -en.",
            headers = listOf("Declension", "Nom (M/F/N/Pl)", "Acc (M/F/N/Pl)", "Dat (M/F/N/Pl)"),
            rows = listOf(
                listOf("Weak (der/die/das)", "-e / -e / -e / -en", "-en / -e / -e / -en", "-en / -en / -en / -en"),
                listOf("Mixed (ein/kein/mein)", "-er / -e / -es / -en", "-en / -e / -es / -en", "-en / -en / -en / -en"),
                listOf("Strong (no article)", "-er / -e / -es / -e", "-en / -e / -es / -e", "-em / -er / -em / -en"),
            ),
        ),
        GrammarTable(
            title = "4. Preposition Case Map & Contractions",
            caption = "Group prepositions by required case; common contractions: im, am, zum, zur, ins, ans, vom.",
            headers = listOf("Case", "Prepositions", "Rule / Example"),
            rows = listOf(
                listOf("Accusative", "durch, für, gegen, ohne, um, bis", "durch den Park, ohne dich"),
                listOf("Dative", "aus, außer, bei, mit, nach, seit, von, zu", "mit dem Zug, seit einem Jahr"),
                listOf("Two-Way", "an, auf, hinter, in, neben, über, unter, vor, zwischen", "Wohin? Acc / Wo? Dat"),
                listOf("Genitive", "trotz, während, wegen, anstatt, innerhalb", "trotz des Regens"),
            ),
        ),
        GrammarTable(
            title = "5. Tense, Passive & Konjunktiv Matrix",
            caption = "Complete verb architecture from A1 present to C1 reported speech and passive chains.",
            headers = listOf("Form", "Formula", "Example"),
            rows = listOf(
                listOf("Perfekt (spoken past)", "haben/sein + P.II", "Ich bin nach Wien gefahren."),
                listOf("Präteritum (written)", "simple past stem", "Es war spät; er ging heim."),
                listOf("Future I / Modal", "werden + Inf. / Modal + Inf.", "Wir werden lernen. / Ich muss gehen."),
                listOf("Process Passive", "werden + P.II / ist + P.II + worden", "Es wird geprüft / ist geprüft worden."),
                listOf("State Passive", "sein + P.II", "Die Tür ist geschlossen."),
                listOf("Konjunktiv II / I", "hätte/wäre/würde | sei/habe/komme", "Hätte ich Zeit! / Er sagte, er sei da."),
            ),
        ),
        GrammarTable(
            title = "6. Word Order & Connector Positions",
            caption = "The conjugated verb stays Position 2 in main clauses, Position 1 in questions, LAST in Nebensätze.",
            headers = listOf("Type", "Connectors / Cues", "Verb Position"),
            rows = listOf(
                listOf("Coordinating (Pos 0)", "und, oder, aber, sondern, denn", "Normal V2 after subject"),
                listOf("Adverbial (Pos 1)", "deswegen, trotzdem, dann, heute", "Inverted: Verb right after"),
                listOf("Subordinating", "weil, dass, wenn, als, ob, obwohl, damit", "Conjugated verb at END"),
                listOf("Infinitive Clause", "um ... zu, ohne ... zu", "zu + Inf. at END"),
            ),
        ),
        GrammarTable(
            title = "7. Prefixes & Derivational Suffixes",
            caption = "Unlock thousands of unfamiliar German words quickly by parsing stems.",
            headers = listOf("Affix", "Separable?", "Core Meaning / Example"),
            rows = listOf(
                listOf("ab-, an-, auf-, aus-, ein-, mit-, vor-, zu-, zurück-", "Yes (splits)", "aufstehen → Ich stehe auf."),
                listOf("be-, emp-, ent-, er-, ge-, ver-, zer-", "No (no ge- P.II)", "verstehen → verstanden; zerlegen"),
                listOf("-heit / -keit / -ung / -schaft", "Noun (die)", "Freundschaft, Einsamkeit, Lösung"),
                listOf("-bar / -los / -lich / -ig / -isch", "Adjective", "erkennbar, hilflos, zuverlässig"),
            ),
        ),
        GrammarTable(
            title = "8. 90-Day Daily Fluency Blueprint",
            caption = "Short, loud, daily recall beats weekly cramming (15–20 min every day).",
            headers = listOf("Phase", "Daily Routine", "Target Outcome"),
            rows = listOf(
                listOf("Days 1–30 (A1)", "Alphabet Lab + 10 words aloud + 1 lesson", "Core sounds, articles, present, café/home"),
                listOf("Days 31–60 (A2)", "EN→DE review + 1 roleplay + Perfekt/Cases", "Travel, dative, modal bracket, stories"),
                listOf("Days 61–90 (B1–C1)", "Speaking Sprint + Radio/Video + Passiv/Konj.", "Complex clauses, idioms, spontaneous speech"),
            ),
        ),
    )

    val speakingSprintPrompts: List<SpeakingSprintPrompt> = listOf(
        SpeakingSprintPrompt("sp_01", CefrLevel.A1_INTRO, "Good morning, what is your name (formal)?", "Guten Morgen, wie heißen Sie?", "[ˈɡuːtn̩ ˈmɔʁɡn̩ viː ˈhaɪ̯sn̩ ziː]", "Formal Sie & sharp ß"),
        SpeakingSprintPrompt("sp_02", CefrLevel.A1_INTRO, "I would like a coffee with milk, please.", "Ich möchte einen Kaffee mit Milch, bitte.", "[ɪç ˈmœçtə ˈaɪ̯nən ˈkafe mɪt mɪlç]", "Accusative einen"),
        SpeakingSprintPrompt("sp_03", CefrLevel.A1_INTRO, "Where are you from? I come from the USA.", "Woher kommen Sie? Ich komme aus den USA.", "[voˈheːɐ̯ ˈkɔmən ziː]", "woher + aus"),
        SpeakingSprintPrompt("sp_04", CefrLevel.A1_INTRO, "I am full (not drunk!) and feel warm.", "Ich bin satt und mir ist warm.", "[ɪç bɪn zat ʊnt miːɐ̯ ɪst vaʁm]", "satt & dative sensation"),
        SpeakingSprintPrompt("sp_05", CefrLevel.A1, "Today I am buying bread, cheese, and no tomatoes.", "Heute kaufe ich Brot, Käse und keine Tomaten.", "[ˈhɔɪ̯tə ˈkaʊ̯fə ɪç bʁoːt]", "V2 inversion & keine"),
        SpeakingSprintPrompt("sp_06", CefrLevel.A1, "Excuse me, where is the train station?", "Entschuldigung, wo ist der Bahnhof, bitte?", "[ɛntˈʃʊldɪɡʊŋ voː ɪst deːɐ̯ ˈbaːnhoːf]", "Polite request"),
        SpeakingSprintPrompt("sp_07", CefrLevel.A1, "Can I try on this blue jacket?", "Kann ich diese blaue Jacke anprobieren?", "[kan ɪç ˈdiːzə ˈblaʊ̯ə ˈjakə ˈanpʁoˌbiːʁən]", "Modal bracket + separable"),
        SpeakingSprintPrompt("sp_08", CefrLevel.A1, "We want to meet in the park on Saturday.", "Wir wollen uns am Samstag im Park treffen.", "[viːɐ̯ ˈvɔlən ʊns am ˈzamstaːk ɪm paʁk]", "Satzklammer"),
        SpeakingSprintPrompt("sp_09", CefrLevel.A1_A2_BRIDGE, "I get up every day at half past six.", "Ich stehe jeden Tag um halb sieben auf.", "[ɪç ˈʃteːə ˈjeːdn̩ taːk ʊm halp ˈziːbn̩ aʊ̯f]", "Separable verb & halb"),
        SpeakingSprintPrompt("sp_10", CefrLevel.A1_A2_BRIDGE, "Yesterday I traveled to Munich by train.", "Gestern bin ich mit dem Zug nach München gefahren.", "[ˈɡɛstɐn bɪn ɪç mɪt deːm tsuːk]", "Perfekt with sein"),
        SpeakingSprintPrompt("sp_11", CefrLevel.A1_A2_BRIDGE, "Do I have to transfer in Frankfurt?", "Muss ich in Frankfurt umsteigen?", "[mʊs ɪç ɪn ˈfʁaŋkfʊʁt ˈʊmˌʃtaɪ̯ɡn̩]", "Modal + umsteigen"),
        SpeakingSprintPrompt("sp_12", CefrLevel.A1_A2_BRIDGE, "One round-trip ticket to Berlin, please.", "Eine Fahrkarte nach Berlin, hin und zurück, bitte.", "[ˈaɪ̯nə ˈfaːɐ̯ˌkaʁtə naːx bɛʁˈliːn]", "Travel phrase"),
        SpeakingSprintPrompt("sp_13", CefrLevel.A2, "I have had a cough for two days.", "Ich habe seit zwei Tagen Husten.", "[ɪç ˈhaːbə zaɪ̯t tsvaɪ̯ ˈtaːɡn̩ ˈhuːstn̩]", "seit + Dative plural"),
        SpeakingSprintPrompt("sp_14", CefrLevel.A2, "The picture hangs on the wall (static).", "Das Bild hängt an der Wand.", "[das bɪlt hɛŋt an deːɐ̯ vant]", "Two-way prep → Dative"),
        SpeakingSprintPrompt("sp_15", CefrLevel.A2, "I am learning German because I work in Vienna.", "Ich lerne Deutsch, weil ich in Wien arbeite.", "[ɪç ˈlɛʁnə dɔɪ̯tʃ vaɪ̯l ɪç ɪn viːn ˈaʁbaɪ̯tə]", "weil verb-final"),
        SpeakingSprintPrompt("sp_16", CefrLevel.A2, "Could we move the appointment to Friday?", "Könnten wir den Termin auf Freitag verschieben?", "[ˈkœntn̩ viːɐ̯ deːn tɛʁˈmiːn]", "Polite könnten"),
        SpeakingSprintPrompt("sp_17", CefrLevel.B1, "If I had more time, I would travel more often.", "Wenn ich mehr Zeit hätte, würde ich häufiger reisen.", "[vɛn ɪç meːɐ̯ tsaɪ̯t ˈhɛtə]", "Konjunktiv II"),
        SpeakingSprintPrompt("sp_18", CefrLevel.B1, "Although it rains, many ride their bikes.", "Obwohl es regnet, fahren viele mit dem Fahrrad.", "[ɔpˈvoːl ɛs ˈʁeːɡnət]", "obwohl + V2 main"),
        SpeakingSprintPrompt("sp_19", CefrLevel.B1, "Many commute by train in order to save time.", "Viele pendeln mit dem Zug, um Zeit zu sparen.", "[ʊm tsaɪ̯t tsuː ˈʃpaːʁən]", "um ... zu clause"),
        SpeakingSprintPrompt("sp_20", CefrLevel.B1, "I don't know whether she is coming today.", "Ich weiß nicht, ob sie heute kommt.", "[ɪç vaɪ̯s nɪçt ɔp ziː ˈhɔɪ̯tə kɔmt]", "Indirect ob clause"),
        SpeakingSprintPrompt("sp_21", CefrLevel.B2, "The more I practice, the clearer I speak.", "Je mehr ich übe, desto klarer spreche ich.", "[jeː meːɐ̯ ɪç ˈyːbə ˈdɛsto ˈklaːʁɐ]", "je ... desto"),
        SpeakingSprintPrompt("sp_22", CefrLevel.B2, "Despite the bad weather we head outside.", "Trotz des schlechten Wetters gehen wir raus.", "[tʁɔts dɛs ˈʃlɛçtn̩ ˈvɛtɐs]", "trotz + Genitive"),
        SpeakingSprintPrompt("sp_23", CefrLevel.B2, "What are you talking about? I look forward to it.", "Worüber sprecht ihr? Ich freue mich darauf.", "[voˈʁyːbɐ ʃpʁɛçt iːɐ̯ / ˈdaːʁaʊ̯f]", "wo-/da-compounds"),
        SpeakingSprintPrompt("sp_24", CefrLevel.B2, "Please memorize your PIN and call the police in an emergency.", "Merken Sie sich die Geheimzahl und rufen Sie im Notfall die Polizei.", "[ˈmɛʁkn̩ ziː zɪç diː ɡəˈhaɪ̯mtsaːl]", "Dative reflexive"),
        SpeakingSprintPrompt("sp_25", CefrLevel.B2, "He had no time, nevertheless he helped right away.", "Er hatte keine Zeit, trotzdem half er sofort.", "[ˈtʁɔtsdeːm half eːɐ̯ zoˈfɔʁt]", "trotzdem + V2"),
        SpeakingSprintPrompt("sp_26", CefrLevel.C1, "The problem has already been completely resolved.", "Das Problem ist bereits völlig geklärt worden.", "[das pʁoˈbleːm ɪst bəˈʁaɪ̯ts ˈfœlɪç ɡəˈklɛːɐ̯t ˈvɔʁdn̩]", "Perfekt passive worden"),
        SpeakingSprintPrompt("sp_27", CefrLevel.C1, "The contract will have to be confirmed on time.", "Der Vertrag wird pünktlich bestätigt werden müssen.", "[vɪʁt ˈpʏŋktlɪç bəˈʃtɛːtɪçt ˈveːɐ̯dn̩ ˈmʏsn̩]", "1-4-3-2 modal passive"),
        SpeakingSprintPrompt("sp_28", CefrLevel.C1, "I should have read the lease agreement earlier.", "Ich hätte den Mietvertrag früher lesen sollen.", "[ɪç ˈhɛtə deːn ˈmiːtfɛɐ̯ˌtʁaːk]", "Past Konj. II double inf."),
        SpeakingSprintPrompt("sp_29", CefrLevel.C1, "She emphasized that the situation was stable.", "Sie betonte, die Lage sei stabil.", "[ziː bəˈtoːntə diː ˈlaːɡə zaɪ̯ ʃtaˈbiːl]", "Konjunktiv I press style"),
        SpeakingSprintPrompt("sp_30", CefrLevel.C1, "Oh I see — it's just a stone's throw away, keep the change!", "Ach so, es ist nur ein Katzensprung — stimmt so!", "[ax zoː / ˈkatsn̩ʃpʁʊŋ / ʃtɪmt zoː]", "Native idioms & particles"),
    )
}
