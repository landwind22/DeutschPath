package com.deutschpath.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class CefrLevel(val code: String, val label: String) {
    A1_INTRO("A1.1", "Rookie · A1 Intro"),
    A1("A1.2", "Explorer · A1"),
    A1_A2_BRIDGE("A1–A2", "Traveler · A1–A2 Bridge"),
    A2("A2", "Navigator · A2 Core"),
    B1("B1", "Champion · B1 Intermediate"),
    B2("B2", "Vanguard · B2 Upper-Int"),
    C1("C1", "Master · C1 Fluency"),
}

@Serializable
enum class GrammaticalGender(val article: String, val label: String) {
    DER("der", "Masculine"),
    DIE("die", "Feminine"),
    DAS("das", "Neuter"),
    NONE("", "No article"),
}

@Serializable
enum class LessonType(val label: String) {
    VOCABULARY("Vocabulary"),
    GRAMMAR("Grammar"),
    LISTENING_SPEAKING("Listening & Speaking"),
    REVIEW("Unit Review"),
}

@Serializable
data class Section(
    val id: String,
    val title: String,
    val subtitle: String,
    val cefrLevel: CefrLevel,
    val orderIndex: Int,
)

@Serializable
data class LearningUnit(
    val id: String,
    val sectionId: String,
    val packId: String,
    val title: String,
    val titleGerman: String,
    val description: String,
    val cefrLevel: CefrLevel,
    val orderIndex: Int,
    val iconKey: String,
    val objectives: List<String>,
    val isUnlocked: Boolean = false,
    val lessons: List<Lesson> = emptyList(),
    val hasGuidebook: Boolean = true,
    val storyId: String? = null,
    val radioId: String? = null,
    val videoId: String? = null,
    val roleplayId: String? = null,
)

@Serializable
data class Lesson(
    val id: String,
    val unitId: String,
    val title: String,
    val type: LessonType,
    val orderIndex: Int,
    val xpReward: Int = 20,
    val estimatedMinutes: Int = 4,
    val isCompleted: Boolean = false,
    val bestScore: Int = 0,
    val exercises: List<Exercise> = emptyList(),
)

@Serializable
data class VocabEntry(
    val id: String,
    val unitId: String,
    val german: String,
    val article: GrammaticalGender,
    val plural: String? = null,
    val english: String,
    val ipa: String,
    val partOfSpeech: String,
    val exampleGerman: String,
    val exampleEnglish: String,
    val notes: String? = null,
) {
    val displayGerman: String
        get() = if (article == GrammaticalGender.NONE) german else "${article.article} $german"
}

@Serializable
data class GrammarTable(
    val title: String,
    val caption: String,
    val headers: List<String>,
    val rows: List<List<String>>,
)

@Serializable
data class GrammarExample(
    val german: String,
    val english: String,
    val note: String? = null,
)

@Serializable
data class GrammarGuide(
    val unitId: String,
    val title: String,
    val objectives: List<String>,
    val explanationBlocks: List<String>,
    val tables: List<GrammarTable>,
    val keyExamples: List<GrammarExample>,
)

@Serializable
data class DialogueLine(
    val speaker: String,
    val german: String,
    val english: String,
    val grammarNote: String? = null,
)

@Serializable
data class ComprehensionQuestion(
    val question: String,
    val options: List<String>,
    val correctIndex: Int,
    val explanation: String,
)

@Serializable
data class StoryDialogue(
    val id: String,
    val unitId: String,
    val packId: String = "pack_a1_core",
    val titleGerman: String,
    val titleEnglish: String,
    val setting: String,
    val lines: List<DialogueLine>,
    val questions: List<ComprehensionQuestion>,
    val xpReward: Int = 25,
)
