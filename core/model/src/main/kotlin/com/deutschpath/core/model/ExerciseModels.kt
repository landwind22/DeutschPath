package com.deutschpath.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class WordPair(
    val german: String,
    val english: String,
)

@Serializable
sealed interface Exercise {
    val id: String
    val lessonId: String
    val prompt: String
    val grammarHint: String
    val relatedVocabIds: List<String>

    @Serializable
    @SerialName("multiple_choice")
    data class MultipleChoice(
        override val id: String,
        override val lessonId: String,
        override val prompt: String,
        override val grammarHint: String,
        override val relatedVocabIds: List<String> = emptyList(),
        val germanAudioText: String? = null,
        val options: List<String>,
        val correctIndex: Int,
    ) : Exercise

    @Serializable
    @SerialName("fill_in_blank")
    data class FillInTheBlank(
        override val id: String,
        override val lessonId: String,
        override val prompt: String,
        override val grammarHint: String,
        override val relatedVocabIds: List<String> = emptyList(),
        val sentenceTemplate: String,
        val blankAnswer: String,
        val acceptedAnswers: List<String> = emptyList(),
        val wordHints: List<String> = emptyList(),
        val translation: String,
    ) : Exercise {
        /** Every accepted answer in the form that [GermanText.fold] gives the learner's input. */
        val acceptedForms: Set<String>
            get() = (acceptedAnswers + blankAnswer).map { GermanText.fold(it) }.toSet()

        /** True when the hints contain the answer, so they work as choices to tap. Otherwise they only point to it. */
        val hintsAreChoices: Boolean
            get() = acceptedForms.let { forms -> wordHints.any { GermanText.fold(it) in forms } }
    }

    @Serializable
    @SerialName("word_match")
    data class WordMatch(
        override val id: String,
        override val lessonId: String,
        override val prompt: String,
        override val grammarHint: String,
        override val relatedVocabIds: List<String> = emptyList(),
        val pairs: List<WordPair>,
    ) : Exercise

    @Serializable
    @SerialName("sentence_build")
    data class SentenceBuild(
        override val id: String,
        override val lessonId: String,
        override val prompt: String,
        override val grammarHint: String,
        override val relatedVocabIds: List<String> = emptyList(),
        val englishPrompt: String,
        val targetGermanTokens: List<String>,
        val distractorTokens: List<String>,
        val acceptedSentences: List<String> = emptyList(),
    ) : Exercise

    @Serializable
    @SerialName("listening")
    data class ListeningComprehension(
        override val id: String,
        override val lessonId: String,
        override val prompt: String,
        override val grammarHint: String,
        override val relatedVocabIds: List<String> = emptyList(),
        val audioGerman: String,
        val englishQuestion: String,
        val options: List<String>,
        val correctIndex: Int,
    ) : Exercise

    @Serializable
    @SerialName("speaking")
    data class SpeakingDrill(
        override val id: String,
        override val lessonId: String,
        override val prompt: String,
        override val grammarHint: String,
        override val relatedVocabIds: List<String> = emptyList(),
        val targetGerman: String,
        val englishMeaning: String,
        val ipaHint: String,
        val phoneticFocus: String,
    ) : Exercise
}
