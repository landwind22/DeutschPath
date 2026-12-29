package com.deutschpath.core.domain.progress

import com.deutschpath.core.model.CefrEstimate
import com.deutschpath.core.model.LearningUnit
import kotlin.math.roundToInt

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
        val curriculumScale = (totalUnits.toFloat() / FULL_CURRICULUM_UNITS.toFloat()).coerceIn(0.33f, 1f)
        val duolingoStyleScore = if (completedUnits == 0 && masteredWords == 0) {
            0
        } else {
            (readiness * MAX_DUOLINGO_SCORE * curriculumScale).roundToInt().coerceIn(0, MAX_DUOLINGO_SCORE)
        }

        val (subLevel, label, milestone) = if (totalUnits <= 6) {
            when {
                completedUnits >= 6 && masteredWords >= 60 -> Triple(
                    "A2-Ready",
                    "Traveler · Entering A2",
                    "Install Navigator A2, Champion B1, Vanguard B2 & Master C1 packs to reach Score 160.",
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
                    "Finish Section 1 to unlock Explorer A1.",
                )
                else -> Triple(
                    "Pre-A1",
                    "Starter · First Words",
                    "Complete Unit 1 (Hallo & Willkommen) to build your A1 foundation.",
                )
            }
        } else {
            when {
                completedUnits >= 24 && masteredWords >= 220 -> Triple(
                    "C1",
                    "Master · C1 Fluency",
                    "Maintain C1 sharpness with 90-day speaking sprints, Konjunktiv I & immersion media.",
                )
                completedUnits >= 24 -> Triple(
                    "C1",
                    "Master · Entering C1",
                    "Review SRS vocabulary to reach 220 mastered words for full C1 fluency.",
                )
                completedUnits >= 21 -> Triple(
                    "C1",
                    "Master · Entering C1",
                    "Complete Section 7: Passive voice, Konjunktiv I/II & native word-formation.",
                )
                completedUnits >= 18 -> Triple(
                    "B2",
                    "Vanguard · Upper-Intermediate B2",
                    "Master adjective declension, Da-/Wo-compounds & emergency fluency in Section 6.",
                )
                completedUnits >= 15 -> Triple(
                    "B1",
                    "Champion · Intermediate B1",
                    "Complete Konjunktiv II, passive voice, and relative clauses in Section 5.",
                )
                completedUnits >= 13 -> Triple(
                    "A2.2",
                    "Navigator · Upper A2",
                    "Finish subordinate clauses (weil/dass/wenn) to unlock Section 5: B1.",
                )
                completedUnits >= 10 -> Triple(
                    "A2.1",
                    "Navigator · Core A2",
                    "Practice dative verbs and two-way prepositions across Section 4.",
                )
                completedUnits >= 8 -> Triple(
                    "A1–A2",
                    "Traveler · A1–A2 Bridge",
                    "Complete Traveler units (routines, trains & Perfekt) to enter A2.",
                )
                completedUnits >= 4 || readiness >= 0.28f -> Triple(
                    "A1.2",
                    "Explorer · Core A1",
                    "Complete Section 2 (market, directions, clothing & modal verbs).",
                )
                completedUnits >= 1 || masteredWords >= 12 -> Triple(
                    "A1.1",
                    "Rookie · A1 Intro",
                    "Finish Section 1 (Units 1–4) to unlock Explorer A1.",
                )
                else -> Triple(
                    "Pre-A1",
                    "Starter · First Words",
                    "Complete Unit 1 (Hallo & Willkommen) to build your A1 foundation.",
                )
            }
        }

        return CefrEstimate(
            currentLabel = label,
            subLevelCode = subLevel,
            readinessFraction = readiness,
            completedUnits = completedUnits,
            totalUnits = units.size,
            masteredWords = masteredWords,
            nextMilestone = milestone,
            duolingoStyleScore = duolingoStyleScore,
        )
    }

    companion object {
        const val FULL_CURRICULUM_UNITS = 24
        const val MAX_DUOLINGO_SCORE = 160
    }
}
