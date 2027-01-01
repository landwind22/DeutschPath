package com.deutschpath.core.domain.progress

import com.deutschpath.core.model.CefrLevel
import com.deutschpath.core.model.LearningUnit
import com.deutschpath.core.model.Lesson
import com.deutschpath.core.model.LessonType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CurrentLessonTest {
    /** A unit whose lessons are `<number>a`, `<number>b`, `<number>c`. */
    private fun unit(number: Int, done: String = "", isUnlocked: Boolean = true) = LearningUnit(
        id = "unit_$number",
        sectionId = "sec_1",
        packId = "pack_a1_core",
        title = "",
        titleGerman = "",
        description = "",
        cefrLevel = CefrLevel.A1_INTRO,
        orderIndex = number,
        iconKey = "star",
        objectives = emptyList(),
        isUnlocked = isUnlocked,
        lessons = "abc".mapIndexed { index, letter ->
            Lesson("$number$letter", "unit_$number", "", LessonType.VOCABULARY, index + 1, isCompleted = letter in done)
        },
    )

    private fun continueAt(vararg units: LearningUnit, lastNew: String?) = currentLesson(units.toList(), lastNew)?.id

    @Test
    fun `a B1 learner who never did Unit 1 stays in B1`() {
        assertEquals("16b", continueAt(unit(1), unit(2, isUnlocked = false), unit(16, done = "a"), lastNew = "16a"))
    }

    @Test
    fun `a learner who goes back and finishes a new lesson in Unit 2 is in Unit 2`() {
        assertEquals("2b", continueAt(unit(1), unit(2, done = "a"), unit(16, done = "a"), lastNew = "2a"))
    }

    @Test
    fun `a lesson that was skipped in the same unit comes before the next unit`() {
        assertEquals("2a", continueAt(unit(1), unit(2, done = "bc"), unit(3), lastNew = "2c"))
    }

    @Test
    fun `the last lesson of a unit leads to the next unlocked unit`() {
        assertEquals("3a", continueAt(unit(1), unit(2, done = "abc"), unit(3), lastNew = "2c"))
        assertEquals("16a", continueAt(unit(1), unit(2, done = "abc"), unit(3, isUnlocked = false), unit(16), lastNew = "2c"))
        assertEquals("4b", continueAt(unit(1), unit(2, done = "abc"), unit(3, done = "abc"), unit(4, done = "a"), lastNew = "2c"))
    }

    @Test
    fun `after the end of the path the earlier gaps come`() {
        assertEquals("1b", continueAt(unit(1, done = "a"), unit(2), unit(3, done = "abc"), lastNew = "3c"))
        assertEquals("2a", continueAt(unit(1, isUnlocked = false), unit(2), unit(3, done = "abc"), lastNew = "3c"))
    }

    @Test
    fun `without a known place the first unfinished lesson comes`() {
        val units = arrayOf(unit(1, done = "abc"), unit(2, done = "a"), unit(3, done = "a"))

        assertEquals("2b", continueAt(*units, lastNew = null))
        assertEquals("2b", continueAt(*units, lastNew = "lesson_of_a_removed_pack"))
        assertEquals("2a", continueAt(unit(1, isUnlocked = false), unit(2), lastNew = null))
    }

    @Test
    fun `a locked unit is never chosen`() {
        assertNull(continueAt(unit(1, done = "abc"), unit(2, isUnlocked = false), lastNew = "1c"))
        assertNull(continueAt(unit(1, isUnlocked = false), lastNew = null))
    }

    @Test
    fun `nothing is left when everything is finished`() {
        assertNull(continueAt(unit(1, done = "abc"), unit(2, done = "abc"), lastNew = "1c"))
        assertNull(continueAt(unit(1, done = "abc"), lastNew = null))
        assertNull(continueAt(lastNew = null))
    }
}
