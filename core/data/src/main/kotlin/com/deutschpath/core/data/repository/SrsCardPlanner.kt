package com.deutschpath.core.data.repository

import com.deutschpath.core.domain.srs.Sm2Scheduler
import com.deutschpath.core.model.SrsCard
import com.deutschpath.core.model.VocabEntry

/** Decides which cards to write. Some units teach the same headword under another id, and the learner should get one card for it. */
internal object SrsCardPlanner {
    private val scheduler = Sm2Scheduler()

    fun newCards(words: List<VocabEntry>, existing: List<SrsCard>, firstDueEpochDay: Long): List<SrsCard> {
        val knownVocabIds = existing.mapTo(mutableSetOf()) { it.vocabId }
        val knownHeadwords = existing.mapTo(mutableSetOf()) { it.frontGerman }
        return words
            .filter { it.id !in knownVocabIds && knownHeadwords.add(it.displayGerman) }
            .map { it.toNewCard(firstDueEpochDay) }
    }

    /** [words] are the vocabulary entries of [vocabIds]. A card added by hand can exist without one. */
    fun missedCards(
        vocabIds: Collection<String>,
        words: List<VocabEntry>,
        existing: List<SrsCard>,
        todayEpochDay: Long,
    ): List<SrsCard> {
        val headwords = words.associate { it.id to it.displayGerman }
        val cardByVocabId = existing.associateBy { it.vocabId }
        val cardByHeadword = existing.associateBy { it.frontGerman }
        val lapsed = vocabIds
            .mapNotNull { id -> cardByVocabId[id] ?: headwords[id]?.let { cardByHeadword[it] } }
            .distinctBy { it.id }
            .map { scheduler.markMissed(it, todayEpochDay) }
        return lapsed + newCards(words, existing, todayEpochDay)
    }

    private fun VocabEntry.toNewCard(dueEpochDay: Long) = SrsCard(
        id = "srs_$id",
        vocabId = id,
        unitId = unitId,
        frontGerman = displayGerman,
        backEnglish = english,
        ipa = ipa,
        article = article,
        exampleGerman = exampleGerman,
        nextReviewEpochDay = dueEpochDay,
    )
}
