package com.deutschpath.core.domain.lesson

import kotlinx.serialization.Serializable

@Serializable
enum class StepOutcome { CORRECT, INCORRECT, SKIPPED }

/**
 * One run through a lesson. A missed exercise goes to the back of [queue] and the lesson ends only when the
 * queue is empty, but accuracy counts first attempts only, so repeating a mistake cannot raise the score.
 */
@Serializable
data class LessonSession(
    val exerciseCount: Int,
    val queue: List<Int> = List(exerciseCount) { it },
    val firstTryCorrect: Set<Int> = emptySet(),
    val missed: Set<Int> = emptySet(),
    val skipped: Set<Int> = emptySet(),
    val combo: Int = 0,
    val bestCombo: Int = 0,
    val step: Int = 0,
    val pending: StepOutcome? = null,
) {
    val currentIndex: Int? get() = queue.firstOrNull()
    val isFinished: Boolean get() = queue.isEmpty()

    /** Every exercise is shown once before the first repeat comes up. */
    val isRetry: Boolean get() = step >= exerciseCount

    /** True when continuing from the answered step ends the lesson. */
    val isLastStep: Boolean get() = queue.size == 1 && pending != StepOutcome.INCORRECT

    val progress: Float
        get() {
            if (exerciseCount == 0) return 0f
            val clearing = if (pending == StepOutcome.CORRECT || pending == StepOutcome.SKIPPED) 1 else 0
            return (exerciseCount - queue.size + clearing).toFloat() / exerciseCount
        }

    /** Exercises that count towards accuracy: everything except the ones skipped without a first attempt. */
    val gradedCount: Int get() = exerciseCount - (skipped - missed).size

    val scorePercent: Int
        get() = if (gradedCount == 0) 0 else firstTryCorrect.size * 100 / gradedCount

    fun record(outcome: StepOutcome): LessonSession {
        val index = currentIndex ?: return this
        if (pending != null) return this
        return when (outcome) {
            StepOutcome.CORRECT -> copy(
                pending = outcome,
                firstTryCorrect = if (index in missed) firstTryCorrect else firstTryCorrect + index,
                combo = combo + 1,
                bestCombo = maxOf(bestCombo, combo + 1),
            )
            StepOutcome.INCORRECT -> copy(pending = outcome, missed = missed + index, combo = 0)
            StepOutcome.SKIPPED -> copy(pending = outcome, skipped = skipped + index)
        }
    }

    fun advance(): LessonSession {
        val index = currentIndex ?: return this
        val outcome = pending ?: return this
        val rest = queue.drop(1)
        return copy(
            queue = if (outcome == StepOutcome.INCORRECT) rest + index else rest,
            step = step + 1,
            pending = null,
        )
    }

    companion object {
        /** Combo lengths worth celebrating, so the cue stays rare enough to mean something. */
        fun isComboMilestone(combo: Int): Boolean = combo == 3 || (combo >= 5 && combo % 5 == 0)
    }
}
