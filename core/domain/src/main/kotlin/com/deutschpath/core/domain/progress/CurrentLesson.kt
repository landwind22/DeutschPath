package com.deutschpath.core.domain.progress

import com.deutschpath.core.model.LearningUnit
import com.deutschpath.core.model.Lesson

/**
 * The lesson that "Continue" opens, or null when everything is finished. The place follows the lesson that the learner
 * last finished for the first time, so skipped units do not call anyone back, and a repeat does not move the place.
 *
 * @param units all units in path order
 */
fun currentLesson(units: List<LearningUnit>, lastNewLessonId: String?): Lesson? {
    val place = units.indexOfFirst { unit -> unit.lessons.any { it.id == lastNewLessonId } }.coerceAtLeast(0)
    return (units.drop(place) + units.take(place))
        .filter { it.isUnlocked }
        .flatMap { it.lessons }
        .firstOrNull { !it.isCompleted }
}
