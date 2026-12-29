package com.deutschpath.core.model

import kotlinx.serialization.Serializable

@Serializable
data class RadioLine(
    val speaker: String,
    val isHost: Boolean = false,
    val german: String,
    val english: String,
    val focusNote: String? = null,
)

@Serializable
data class RadioEpisode(
    val id: String,
    val unitId: String,
    val packId: String = "pack_a1_core",
    val titleGerman: String,
    val titleEnglish: String,
    val hostName: String,
    val topic: String,
    val cefrLevel: CefrLevel,
    val estimatedMinutes: Int = 3,
    val xpReward: Int = 25,
    val lines: List<RadioLine>,
    val checkpoints: List<ComprehensionQuestion>,
)

@Serializable
data class VideoCue(
    val startMs: Long,
    val endMs: Long,
    val speaker: String,
    val german: String,
    val english: String,
    val ipa: String = "",
    val keyVocabNote: String? = null,
)

@Serializable
data class VideoCheckpoint(
    val triggerMs: Long,
    val question: String,
    val options: List<String>,
    val correctIndex: Int,
    val explanation: String,
)

@Serializable
data class VideoLesson(
    val id: String,
    val unitId: String,
    val packId: String = "pack_a1_core",
    val titleGerman: String,
    val titleEnglish: String,
    val city: String,
    val cefrLevel: CefrLevel,
    val durationSeconds: Int,
    val assetVideoFile: String,
    val accentColorKey: String = "forest",
    val xpReward: Int = 30,
    val cues: List<VideoCue>,
    val checkpoints: List<VideoCheckpoint>,
)

@Serializable
enum class QuestKind {
    EARN_XP,
    COMPLETE_LESSONS,
    IMMERSION_ACTIVITY,
}

@Serializable
data class DailyQuest(
    val id: String,
    val epochDay: Long,
    val kind: QuestKind,
    val title: String,
    val subtitle: String,
    val current: Int,
    val target: Int,
    val rewardXp: Int,
    val isClaimed: Boolean = false,
) {
    val isCompleted: Boolean
        get() = current >= target
}
