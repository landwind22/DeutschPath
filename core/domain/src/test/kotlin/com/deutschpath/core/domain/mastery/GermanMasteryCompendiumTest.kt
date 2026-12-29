package com.deutschpath.core.domain.mastery

import com.deutschpath.core.model.CefrLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GermanMasteryCompendiumTest {

    @Test
    fun `false friends contain 24 unique entries with safe alternatives`() {
        val items = GermanMasteryCompendium.falseFriends
        assertEquals(24, items.size)
        assertEquals(24, items.map { it.id }.toSet().size)
        items.forEach { entry ->
            assertTrue(entry.germanTrap.isNotBlank())
            assertTrue(entry.looksLike.isNotBlank())
            assertTrue(entry.actualMeaning.isNotBlank())
            assertTrue(entry.safeGermanAlternative.isNotBlank())
            assertTrue(entry.ipa.startsWith("["))
            assertTrue(entry.warningNote.isNotBlank())
        }
    }

    @Test
    fun `native expressions contain 24 unique entries with examples`() {
        val items = GermanMasteryCompendium.nativeExpressions
        assertEquals(24, items.size)
        assertEquals(24, items.map { it.id }.toSet().size)
        items.forEach { entry ->
            assertTrue(entry.german.isNotBlank())
            assertTrue(entry.englishMeaning.isNotBlank())
            assertTrue(entry.exampleGerman.isNotBlank())
            assertTrue(entry.ipa.startsWith("["))
            assertTrue(entry.category.isNotBlank())
        }
    }

    @Test
    fun `grammar cheat sheets contain 8 well formed tables`() {
        val tables = GermanMasteryCompendium.grammarCheatSheets
        assertEquals(8, tables.size)
        tables.forEach { table ->
            assertTrue(table.title.isNotBlank())
            assertTrue(table.headers.size >= 3)
            assertTrue(table.rows.isNotEmpty())
            table.rows.forEach { row ->
                assertEquals(table.headers.size, row.size)
            }
        }
    }

    @Test
    fun `speaking sprint prompts cover all 7 CEFR levels with 30 unique entries`() {
        val prompts = GermanMasteryCompendium.speakingSprintPrompts
        assertEquals(30, prompts.size)
        assertEquals(30, prompts.map { it.id }.toSet().size)
        val coveredLevels = prompts.map { it.level }.toSet()
        assertEquals(CefrLevel.entries.toSet(), coveredLevels)
        prompts.forEach { prompt ->
            assertTrue(prompt.englishPrompt.isNotBlank())
            assertTrue(prompt.germanTarget.isNotBlank())
            assertTrue(prompt.ipa.startsWith("["))
            assertTrue(prompt.grammarFocus.isNotBlank())
        }
    }
}
