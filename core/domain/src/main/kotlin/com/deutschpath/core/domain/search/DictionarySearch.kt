package com.deutschpath.core.domain.search

import com.deutschpath.core.model.GermanText
import com.deutschpath.core.model.GrammaticalGender
import com.deutschpath.core.model.VocabEntry

/** Finds "Küche" for "küche", "kueche" and "kuche". Matches German with or without article, English and IPA. */
fun searchVocab(
    entries: List<VocabEntry>,
    query: String,
    gender: GrammaticalGender? = null,
): List<VocabEntry> {
    val needle = GermanText.fold(query)
    return entries.filter { entry ->
        (gender == null || entry.article == gender) && (needle.isEmpty() || entry.matches(needle))
    }
}

private fun VocabEntry.matches(needle: String): Boolean {
    // The separator keeps a query from matching the end of one field plus the start of the next.
    val text = "$displayGerman | $english | $ipa"
    return needle in GermanText.fold(text) || needle in GermanText.withoutAccents(text)
}
