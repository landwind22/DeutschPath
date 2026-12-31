package com.deutschpath.core.domain.srs

import com.deutschpath.core.model.ReviewRating
import com.deutschpath.core.model.SrsCard
import com.deutschpath.core.model.SrsSchedulePreview
import kotlin.math.roundToInt

class Sm2Scheduler {
    fun schedule(
        card: SrsCard,
        rating: ReviewRating,
        todayEpochDay: Long,
    ): SrsCard {
        val quality = rating.quality
        val nextEaseFactor = (
            card.easeFactor + (0.1 - (5 - quality) * (0.08 + (5 - quality) * 0.02))
            ).coerceAtLeast(MIN_EASE_FACTOR)

        return if (quality < 3) {
            // A lapsed card comes back in the same session, so missing it again there is still the same lapse.
            val isBeingRelearned = card.lapses > 0 && card.isWaitingToBeLearned(todayEpochDay)
            card.copy(
                repetitions = 0,
                intervalDays = 0,
                easeFactor = if (isBeingRelearned) card.easeFactor else nextEaseFactor,
                nextReviewEpochDay = todayEpochDay,
                totalReviews = card.totalReviews + 1,
                lapses = if (isBeingRelearned) card.lapses else card.lapses + 1,
            )
        } else {
            val nextInterval = when (card.repetitions) {
                0 -> if (rating == ReviewRating.EASY) FIRST_EASY_INTERVAL_DAYS else 1
                1 -> 6
                else -> (card.intervalDays * nextEaseFactor).roundToInt().coerceAtLeast(1)
            }
            card.copy(
                repetitions = card.repetitions + 1,
                intervalDays = nextInterval,
                easeFactor = nextEaseFactor,
                nextReviewEpochDay = todayEpochDay + nextInterval.toLong(),
                totalReviews = card.totalReviews + 1,
            )
        }
    }

    /**
     * The card after its word was missed outside a review: due today like a card rated "Again".
     * A card that already waits to be learned stays as it is.
     */
    fun markMissed(card: SrsCard, todayEpochDay: Long): SrsCard =
        if (card.isWaitingToBeLearned(todayEpochDay)) card else schedule(card, ReviewRating.AGAIN, todayEpochDay)

    private fun SrsCard.isWaitingToBeLearned(todayEpochDay: Long): Boolean =
        repetitions == 0 && nextReviewEpochDay <= todayEpochDay

    fun previewIntervals(
        card: SrsCard,
        todayEpochDay: Long,
    ): SrsSchedulePreview {
        val previews = ReviewRating.entries.associateWith { rating ->
            schedule(card, rating, todayEpochDay).intervalDays
        }
        return SrsSchedulePreview(
            cardId = card.id,
            intervalByRating = previews,
        )
    }

    companion object {
        const val MIN_EASE_FACTOR = 1.3
        const val FIRST_EASY_INTERVAL_DAYS = 4

        /** Three weeks is the usual convention for a mature card. */
        const val MASTERED_INTERVAL_DAYS = 21
    }
}
