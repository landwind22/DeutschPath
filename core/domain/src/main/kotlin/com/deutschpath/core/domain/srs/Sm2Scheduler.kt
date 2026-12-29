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
            card.copy(
                repetitions = 0,
                intervalDays = 1,
                easeFactor = nextEaseFactor,
                nextReviewEpochDay = todayEpochDay + 1L,
                totalReviews = card.totalReviews + 1,
                lapses = card.lapses + 1,
            )
        } else {
            val nextInterval = when (card.repetitions) {
                0 -> 1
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
        const val MASTERED_INTERVAL_DAYS = 6
    }
}
