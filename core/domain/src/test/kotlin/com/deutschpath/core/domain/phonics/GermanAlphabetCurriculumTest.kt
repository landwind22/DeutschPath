package com.deutschpath.core.domain.phonics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GermanAlphabetCurriculumTest {

    @Test
    fun `alphabet contains 26 base letters, Eszett, and 3 umlauts with valid metadata`() {
        val letters = GermanAlphabetCurriculum.letters
        assertEquals(30, letters.size)
        assertEquals(30, letters.map { it.symbol }.toSet().size)
        assertEquals(26, letters.count { !it.isUmlaut && !it.isSpecial })
        assertEquals(1, letters.count { it.isSpecial && it.symbol == "ß" })
        assertEquals(listOf("Ä", "Ö", "Ü"), letters.filter { it.isUmlaut }.map { it.symbol })
        letters.forEach { letter ->
            assertTrue(letter.ipa.isNotBlank())
            assertTrue(letter.spokenName.isNotBlank())
            assertTrue(letter.ttsPrompt.isNotBlank())
            assertTrue(letter.englishTip.isNotBlank())
            assertTrue(letter.exampleWord.isNotBlank())
        }
    }

    @Test
    fun `phonics rule modules cover all 6 video sections with non-empty syllables`() {
        val modules = GermanAlphabetCurriculum.ruleModules
        assertEquals(6, modules.size)
        assertEquals(6, modules.map { it.id }.toSet().size)
        assertEquals(
            listOf("rule_umlaute", "rule_doppellaute", "rule_sch_sp_st", "rule_ch", "rule_special", "rule_sz_ss"),
            modules.map { it.id },
        )
        modules.forEach { module ->
            assertTrue(module.syllables.isNotEmpty())
            assertTrue(module.summary.isNotBlank())
            assertTrue(module.contrastTip.isNotBlank())
            module.syllables.forEach { syl ->
                assertTrue(syl.text.isNotBlank())
                assertTrue(syl.ipa.isNotBlank())
                assertTrue(syl.ttsPrompt.isNotBlank())
            }
        }
    }

    @Test
    fun `self test contains exact 18 syllables in video order`() {
        val items = GermanAlphabetCurriculum.selfTestItems
        assertEquals(18, items.size)
        assertEquals(18, items.map { it.id }.toSet().size)
        assertEquals(
            listOf("er", "xa", "stu", "meu", "gö", "qua", "uß", "scha", "ich", "keu", "ad", "ess", "bei", "tä", "lau", "ach", "nie", "zü"),
            items.map { it.syllable },
        )
        items.forEach { item ->
            assertTrue(item.ipa.isNotBlank())
            assertTrue(item.ttsPrompt.isNotBlank())
            assertTrue(item.ruleHint.isNotBlank())
        }
    }

    @Test
    fun `anchor words contain exact 21 words and convert cleanly to VocabEntry`() {
        val words = GermanAlphabetCurriculum.anchorWords
        assertEquals(21, words.size)
        assertEquals(21, words.map { it.id }.toSet().size)
        assertEquals("Finger", words.first().german)
        assertEquals("Schwein", words.last().german)
        assertEquals(
            listOf(
                "Finger", "Buch", "Fuß", "Löffel", "Dusche", "Milch", "Handy",
                "Jacke", "Eis", "Käse", "Zug", "Auto", "Apfel", "Mund",
                "Bäume", "Euro", "Fluss", "Stuhl", "Quark", "Gürtel", "Schwein",
            ),
            words.map { it.german },
        )
        words.forEach { word ->
            val vocab = word.toVocabEntry()
            assertEquals(word.id, vocab.id)
            assertEquals(ALPHABET_UNIT_ID, vocab.unitId)
            assertEquals(word.german, vocab.german)
            assertEquals(word.article, vocab.article)
            assertTrue(vocab.ipa.isNotBlank())
            assertTrue(vocab.exampleGerman.isNotBlank())
            assertTrue(vocab.exampleEnglish.isNotBlank())
            assertTrue(!vocab.notes.isNullOrBlank())
        }
    }
}
