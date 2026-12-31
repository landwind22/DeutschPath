package com.deutschpath.core.domain.lesson

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LessonSessionTest {

    private fun LessonSession.answer(outcome: StepOutcome) = record(outcome).advance()

    @Test
    fun `clean run visits every exercise once and scores 100`() {
        var session = LessonSession(exerciseCount = 3)
        val visited = mutableListOf<Int>()
        while (!session.isFinished) {
            visited += session.currentIndex!!
            session = session.answer(StepOutcome.CORRECT)
        }
        assertEquals(listOf(0, 1, 2), visited)
        assertEquals(100, session.scorePercent)
        assertEquals(3, session.bestCombo)
        assertEquals(1f, session.progress, 0f)
    }

    @Test
    fun `missed exercise returns at the end and does not raise accuracy`() {
        var session = LessonSession(exerciseCount = 3)
        session = session.answer(StepOutcome.INCORRECT)
        session = session.answer(StepOutcome.CORRECT)
        session = session.answer(StepOutcome.CORRECT)

        assertFalse(session.isFinished)
        assertEquals(0, session.currentIndex)
        assertTrue(session.isRetry)

        session = session.answer(StepOutcome.CORRECT)
        assertTrue(session.isFinished)
        assertEquals(66, session.scorePercent)
    }

    @Test
    fun `progress only moves forward and a miss leaves it in place`() {
        var session = LessonSession(exerciseCount = 4)
        session = session.record(StepOutcome.CORRECT)
        assertEquals(0.25f, session.progress, 0f)
        session = session.advance()
        assertEquals(0.25f, session.progress, 0f)
        session = session.record(StepOutcome.INCORRECT)
        assertEquals(0.25f, session.progress, 0f)
        session = session.advance()
        assertEquals(0.25f, session.progress, 0f)
    }

    @Test
    fun `a miss on the last queued exercise is not the last step`() {
        val session = LessonSession(exerciseCount = 1)
        assertFalse(session.record(StepOutcome.INCORRECT).isLastStep)
        assertTrue(session.record(StepOutcome.CORRECT).isLastStep)
        assertTrue(session.record(StepOutcome.SKIPPED).isLastStep)
    }

    @Test
    fun `step changes when the same exercise comes straight back`() {
        val session = LessonSession(exerciseCount = 1).answer(StepOutcome.INCORRECT)
        assertEquals(0, session.currentIndex)
        assertEquals(1, session.step)
    }

    @Test
    fun `second record before advance is ignored`() {
        val session = LessonSession(exerciseCount = 2)
            .record(StepOutcome.INCORRECT)
            .record(StepOutcome.CORRECT)
        assertEquals(StepOutcome.INCORRECT, session.pending)
        assertTrue(session.firstTryCorrect.isEmpty())
        assertEquals(0, session.combo)
    }

    @Test
    fun `skipping without an attempt is not graded but skipping a retry still counts as a miss`() {
        val skippedFresh = LessonSession(exerciseCount = 2)
            .answer(StepOutcome.CORRECT)
            .answer(StepOutcome.SKIPPED)
        assertEquals(1, skippedFresh.gradedCount)
        assertEquals(100, skippedFresh.scorePercent)

        val skippedRetry = LessonSession(exerciseCount = 2)
            .answer(StepOutcome.INCORRECT)
            .answer(StepOutcome.CORRECT)
            .answer(StepOutcome.SKIPPED)
        assertEquals(2, skippedRetry.gradedCount)
        assertEquals(50, skippedRetry.scorePercent)
    }

    @Test
    fun `skipping everything scores zero instead of dividing by zero`() {
        val session = LessonSession(exerciseCount = 1).answer(StepOutcome.SKIPPED)
        assertEquals(0, session.scorePercent)
    }

    @Test
    fun `combo resets on a miss, survives a skip and keeps its best`() {
        var session = LessonSession(exerciseCount = 5)
        repeat(3) { session = session.answer(StepOutcome.CORRECT) }
        session = session.answer(StepOutcome.SKIPPED)
        assertEquals(3, session.combo)
        session = session.answer(StepOutcome.INCORRECT)
        assertEquals(0, session.combo)
        assertEquals(3, session.bestCombo)
    }

    @Test
    fun `combo milestones are 3, 5, 10 and every further 5`() {
        assertEquals(listOf(3, 5, 10, 15), (1..15).filter(LessonSession::isComboMilestone))
    }

    @Test
    fun `empty lesson is finished immediately`() {
        val session = LessonSession(exerciseCount = 0)
        assertTrue(session.isFinished)
        assertNull(session.currentIndex)
        assertEquals(session, session.record(StepOutcome.CORRECT).advance())
    }

    @Test
    fun `session survives a serialization round trip mid-lesson`() {
        val session = LessonSession(exerciseCount = 4)
            .answer(StepOutcome.CORRECT)
            .answer(StepOutcome.INCORRECT)
            .record(StepOutcome.SKIPPED)
        val restored = Json.decodeFromString<LessonSession>(Json.encodeToString(session))
        assertEquals(session, restored)
    }
}
