package com.deutschpath.core.domain.search

import com.deutschpath.core.model.GrammaticalGender
import com.deutschpath.core.model.VocabEntry
import org.junit.Assert.assertEquals
import org.junit.Test

class DictionarySearchTest {
    private val kitchen = entry("v_kueche", "Küche", GrammaticalGender.DIE, "kitchen", "[ˈkʏçə]")
    private val cake = entry("v_kuchen", "Kuchen", GrammaticalGender.DER, "cake", "[ˈkuːxn̩]")
    private val street = entry("v_strasse", "Straße", GrammaticalGender.DIE, "street", "[ˈʃtʁaːsə]")
    private val cafe = entry("v_cafe", "Café", GrammaticalGender.DAS, "coffee shop", "[kaˈfeː]")
    private val entries = listOf(kitchen, cake, street, cafe)

    @Test
    fun `finds an umlaut word however it is typed`() {
        assertEquals(listOf(kitchen), searchVocab(entries, "küche"))
        assertEquals(listOf(kitchen), searchVocab(entries, "Kueche"))
        assertEquals(listOf(kitchen, cake), searchVocab(entries, "kuche"))
        assertEquals(listOf(street), searchVocab(entries, "strasse"))
        assertEquals(listOf(cafe), searchVocab(entries, "cafe"))
    }

    @Test
    fun `matches article, english and ipa`() {
        assertEquals(listOf(street), searchVocab(entries, "die straße"))
        assertEquals(listOf(kitchen), searchVocab(entries, " KITCHEN "))
        assertEquals(listOf(kitchen), searchVocab(entries, "ˈkʏçə"))
    }

    @Test
    fun `does not match across two fields`() {
        assertEquals(emptyList<VocabEntry>(), searchVocab(entries, "küche kitchen"))
    }

    @Test
    fun `gender narrows the result and an empty query keeps everything`() {
        assertEquals(entries, searchVocab(entries, "  "))
        assertEquals(listOf(kitchen, street), searchVocab(entries, "", GrammaticalGender.DIE))
        assertEquals(listOf(cake), searchVocab(entries, "kuche", GrammaticalGender.DER))
    }

    private fun entry(id: String, german: String, article: GrammaticalGender, english: String, ipa: String) = VocabEntry(
        id = id,
        unitId = "unit_1",
        german = german,
        article = article,
        english = english,
        ipa = ipa,
        partOfSpeech = "noun",
        exampleGerman = "",
        exampleEnglish = "",
    )
}
