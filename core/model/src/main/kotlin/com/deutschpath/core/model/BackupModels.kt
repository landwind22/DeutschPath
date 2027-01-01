package com.deutschpath.core.model

import kotlinx.serialization.Serializable

/** How often and when something was last completed. Backups from older app versions list only the ids. */
@Serializable
data class CompletionRecord(
    val id: String,
    val completedCount: Int = 1,
    val lastCompletedEpochDay: Long = 0L,
)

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
    val lessonCompletions: List<CompletionRecord> = emptyList(),
    val storyCompletions: List<CompletionRecord> = emptyList(),
    val radioCompletions: List<CompletionRecord> = emptyList(),
    val videoCompletions: List<CompletionRecord> = emptyList(),
    val completedRoleplayIds: List<String> = emptyList(),
    val roleplayCompletions: List<CompletionRecord> = emptyList(),
    val lastNewLessonId: String? = null,
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 3
    }
}

/** What a backup file holds, so the learner can check it before it replaces their progress. */
data class BackupPreview(
    val totalXp: Int,
    val lessonsCompleted: Int,
    val longestStreakDays: Int,
    val srsCardCount: Int,
    val exportedAtEpochMs: Long?,
)

/** An import that replaced the progress. The settings and the content packs come after that and can still fail. */
data class BackupImport(
    val backup: DeutschPathBackup,
    val settingsRestored: Boolean = true,
    /** Each pack installs in the background and shows its own state in Profile. */
    val packsRequested: Boolean = true,
)
