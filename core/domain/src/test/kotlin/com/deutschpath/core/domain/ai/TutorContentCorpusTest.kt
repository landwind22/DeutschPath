package com.deutschpath.core.domain.ai

import com.deutschpath.core.domain.ContentPackFixtures
import com.deutschpath.core.domain.call.CallTopicCatalog
import com.deutschpath.core.model.ContentPackPayload
import com.deutschpath.core.model.Exercise
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TutorContentCorpusTest {
    private val tutor = RuleBasedGermanTutor()

    @Test
    fun `tutor finds no mistake in any german sentence of the seven packs`() {
        assertEquals(7, ContentPackFixtures.packs.size)
        val sentences = ContentPackFixtures.packs.flatMap { sentencesIn(it) }.distinct()
        assertTrue("Expected the whole curriculum, got ${sentences.size} sentences", sentences.size > 1_000)
        assertNothingFlagged(sentences)
    }

    @Test
    fun `tutor finds no mistake in the replies the app itself suggests`() {
        assertNothingFlagged(
            tutor.roleplayScenarios().flatMap { it.suggestedReplies + it.openingGerman } +
                CallTopicCatalog.topics.flatMap { it.starterSuggestions },
        )
    }

    private fun assertNothingFlagged(sentences: List<String>) {
        val flagged = sentences.mapNotNull { sentence ->
            tutor.correctSentence(sentence).takeUnless { it.isCorrect }?.let { "$sentence -> ${it.corrected}" }
        }
        assertTrue("Correct German was flagged:\n${flagged.joinToString("\n")}", flagged.isEmpty())
    }

    private fun sentencesIn(pack: ContentPackPayload): List<String> =
        pack.vocabulary.map { it.exampleGerman } +
            pack.grammarGuides.flatMap { guide -> guide.keyExamples.map { it.german } } +
            pack.stories.flatMap { story -> story.lines.map { it.german } } +
            pack.radioEpisodes.flatMap { episode -> episode.lines.map { it.german } } +
            pack.videoLessons.flatMap { video -> video.cues.map { it.german } } +
            pack.exercises.flatMap { answersIn(it) }

    private fun answersIn(exercise: Exercise): List<String> = when (exercise) {
        is Exercise.MultipleChoice -> listOfNotNull(exercise.germanAudioText?.takeIf { it.isNotBlank() })
        is Exercise.FillInTheBlank -> listOf(exercise.sentenceTemplate.replace("___", exercise.blankAnswer))
        is Exercise.WordMatch -> exercise.pairs.map { it.german }
        is Exercise.SentenceBuild -> exercise.acceptedSentences + exercise.targetGermanTokens.joinToString(" ")
        is Exercise.ListeningComprehension -> listOf(exercise.audioGerman)
        is Exercise.SpeakingDrill -> listOf(exercise.targetGerman)
    }
}
