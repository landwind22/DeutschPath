package com.deutschpath.core.domain.progress

import com.deutschpath.core.model.CefrEstimate
import com.deutschpath.core.model.LearningUnit

class CefrEstimator {
    fun estimate(
        units: List<LearningUnit>,
        masteredWords: Int,
        totalWords: Int,
    ): CefrEstimate {
        val totalUnits = units.size.coerceAtLeast(1)
        val completedUnits = units.count { unit ->
            unit.lessons.isNotEmpty() && unit.lessons.all { it.isCompleted }
        }
        val unitRatio = completedUnits.toFloat() / totalUnits.toFloat()
        val vocabDenom = totalWords.coerceAtLeast(30).toFloat()
        val vocabRatio = (masteredWords.toFloat() / vocabDenom).coerceIn(0f, 1f)
        val readiness = (unitRatio * 0.65f + vocabRatio * 0.35f).coerceIn(0f, 1f)

        val (subLevel, label, milestone) = when {
            completedUnits >= 6 && masteredWords >= 60 -> Triple(
                "A2-Ready",
                "Traveler · Entering A2",
                "Continue daily reviews and expand into A2 past & subordinate clauses.",
            )
            completedUnits >= 5 || readiness >= 0.72f -> Triple(
                "A1–A2",
                "Traveler · A1–A2 Bridge",
                "Complete Unit 6 (Alltag, Zeit & Perfekt) to reach A2 readiness.",
            )
            completedUnits >= 3 || readiness >= 0.40f -> Triple(
                "A1.2",
                "Explorer · Core A1",
                "Master accusative articles, negation (kein), and V2 word order.",
            )
            completedUnits >= 1 || masteredWords >= 12 -> Triple(
                "A1.1",
                "Rookie · A1 Intro",
                "Finish Section 1 (Units 1–3) to unlock Explorer A1.",
            )
            else -> Triple(
                "Pre-A1",
                "Starter · First Words",
                "Complete Unit 1 (Hallo & Willkommen) to build your A1 foundation.",
            )
        }

        return CefrEstimate(
            currentLabel = label,
            subLevelCode = subLevel,
            readinessFraction = readiness,
            completedUnits = completedUnits,
            totalUnits = units.size,
            masteredWords = masteredWords,
            nextMilestone = milestone,
        )
    }
}
