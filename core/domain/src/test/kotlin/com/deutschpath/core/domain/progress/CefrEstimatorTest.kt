package com.deutschpath.core.domain.progress

import com.deutschpath.core.model.CefrLevel
import com.deutschpath.core.model.LearningUnit
import com.deutschpath.core.model.Lesson
import com.deutschpath.core.model.LessonType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CefrEstimatorTest {
    private val estimator = CefrEstimator()

    private fun unit(id: String, completed: Boolean): LearningUnit = LearningUnit(
        id = id,
        sectionId = "sec_1",
        packId = "pack_a1_core",
        title = id,
        titleGerman = id,
        description = "",
        cefrLevel = CefrLevel.A1_INTRO,
        orderIndex = 1,
        iconKey = "star",
        objectives = emptyList(),
        lessons = listOf(
            Lesson("${id}_l1", id, "L1", LessonType.VOCABULARY, 1, isCompleted = completed),
        ),
    )

    @Test
    fun `starter learner gets Pre-A1`() {
        val estimate = estimator.estimate(
            units = listOf(unit("unit_1", false), unit("unit_2", false), unit("unit_3", false)),
            masteredWords = 0,
            totalWords = 60,
        )
        assertEquals("Pre-A1", estimate.subLevelCode)
        assertEquals(0f, estimate.readinessFraction, 0.001f)
    }

    @Test
    fun `completing section 1 estimates A1_2`() {
        val estimate = estimator.estimate(
            units = (1..6).map { unit("unit_$it", it <= 3) },
            masteredWords = 35,
            totalWords = 90,
        )
        assertEquals("A1.2", estimate.subLevelCode)
        assertEquals(3, estimate.completedUnits)
        assertTrue(estimate.readinessFraction in 0.4f..0.75f)
    }

    @Test
    fun `completing all 6 units and 60 words estimates A2-Ready`() {
        val estimate = estimator.estimate(
            units = (1..6).map { unit("unit_$it", true) },
            masteredWords = 70,
            totalWords = 90,
        )
        assertEquals("A2-Ready", estimate.subLevelCode)
        assertTrue(estimate.readinessFraction >= 0.9f)
        assertTrue(estimate.duolingoStyleScore in 1..160)
    }

    @Test
    fun `full 24 unit curriculum scales across A2, B1, B2, and C1 up to score 160`() {
        val a2 = estimator.estimate(
            units = (1..24).map { unit("unit_$it", it <= 12) },
            masteredWords = 120,
            totalWords = 420,
        )
        assertEquals("A2.1", a2.subLevelCode)
        assertTrue(a2.duolingoStyleScore in 50..100)

        val b2 = estimator.estimate(
            units = (1..24).map { unit("unit_$it", it <= 19) },
            masteredWords = 200,
            totalWords = 420,
        )
        assertEquals("B2", b2.subLevelCode)

        val c1 = estimator.estimate(
            units = (1..24).map { unit("unit_$it", true) },
            masteredWords = 420,
            totalWords = 420,
        )
        assertEquals("C1", c1.subLevelCode)
        assertEquals(160, c1.duolingoStyleScore)
    }
}
