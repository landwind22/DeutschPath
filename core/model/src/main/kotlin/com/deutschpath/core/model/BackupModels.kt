package com.deutschpath.core.model

import kotlinx.serialization.Serializable

@Serializable
data class DeutschPathBackup(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val exportedAtEpochMs: Long,
    val completedLessonIds: List<String>,
    val completedStoryIds: List<String> = emptyList(),
    val completedRadioIds: List<String> = emptyList(),
    val completedVideoIds: List<String> = emptyList(),
    val claimedQuestIds: List<String> = emptyList(),
    val lessonBestScores: Map<String, Int>,
    val dailyActivities: List<DailyActivity>,
    val srsCards: List<SrsCard>,
    val unlockedAchievements: List<Achievement>,
    val installedPackIds: List<String>,
    val preferences: UserPreferences,
    val bestSpeakingScore: Int = 0,
    val storiesCompleted: Int = 0,
    val matchBlitzBestScore: Int = 0,
    val heartsRemaining: Int = 5,
    val callSessions: List<CallSessionRecord> = emptyList(),
    val learnerMemoryFacts: List<LearnerMemoryFact> = emptyList(),
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 3
    }
}
