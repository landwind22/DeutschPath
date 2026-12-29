package com.deutschpath.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class CaptionVisibilityMode(val label: String) {
    BLURRED_GERMAN("Audio-Only"),
    GERMAN_ONLY("DE Text"),
    GERMAN_AND_ENGLISH("DE + EN"),
}

@Serializable
enum class CallPersona(
    val displayName: String,
    val subtitle: String,
    val city: String,
    val defaultCaptionMode: CaptionVisibilityMode,
    val isGuided: Boolean,
    val targetTurns: Int,
) {
    KLARA(
        displayName = "Klara",
        subtitle = "Spontaneous Berlin Video Call",
        city = "Berlin",
        defaultCaptionMode = CaptionVisibilityMode.BLURRED_GERMAN,
        isGuided = false,
        targetTurns = 5,
    ),
    BRUNO(
        displayName = "Bruno",
        subtitle = "Guided Munich Coach Call",
        city = "Munich",
        defaultCaptionMode = CaptionVisibilityMode.GERMAN_ONLY,
        isGuided = true,
        targetTurns = 5,
    ),
}

@Serializable
enum class AvatarMood {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING,
    AMUSED,
    ENCOURAGING,
}

@Serializable
data class LearnerMemoryFact(
    val id: String,
    val category: String,
    val factKey: String,
    val factValue: String,
    val sourceQuote: String = "",
    val updatedAtEpochDay: Long = 0L,
)

@Serializable
data class CallSessionRecord(
    val id: String,
    val persona: CallPersona,
    val topicId: String,
    val cefrLevel: CefrLevel,
    val epochDay: Long,
    val durationSeconds: Int,
    val userTurns: Int,
    val averagePronunciation: Int,
    val correctionsCount: Int,
    val usedBlindListening: Boolean,
    val xpEarned: Int,
    val summary: String,
)

@Serializable
data class CallTurn(
    val id: String,
    val isUser: Boolean,
    val german: String,
    val english: String,
    val pronunciationScore: Int? = null,
    val correction: TutorCorrectionResult? = null,
)

@Serializable
data class AnswerExplanation(
    val headline: String,
    val ruleName: String,
    val whyRuleApplies: String,
    val targetExample: String,
    val memoryTip: String,
    val backendUsed: AiBackendType = AiBackendType.OFFLINE_RULE_BASED,
)
