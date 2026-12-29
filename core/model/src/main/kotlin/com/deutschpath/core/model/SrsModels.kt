package com.deutschpath.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class ReviewRating(val label: String, val quality: Int) {
    AGAIN("Again", 1),
    HARD("Hard", 3),
    GOOD("Good", 4),
    EASY("Easy", 5),
}

@Serializable
data class SrsCard(
    val id: String,
    val vocabId: String,
    val unitId: String,
    val frontGerman: String,
    val backEnglish: String,
    val ipa: String,
    val article: GrammaticalGender,
    val exampleGerman: String,
    val repetitions: Int = 0,
    val intervalDays: Int = 0,
    val easeFactor: Double = 2.5,
    val nextReviewEpochDay: Long = 0L,
    val totalReviews: Int = 0,
    val lapses: Int = 0,
)

@Serializable
data class SrsSchedulePreview(
    val cardId: String,
    val intervalByRating: Map<ReviewRating, Int>,
)
