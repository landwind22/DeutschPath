package com.deutschpath.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class AchievementId(
    val title: String,
    val description: String,
    val iconKey: String,
) {
    FIRST_LESSON("First Step", "Complete your first German lesson.", "school"),
    STREAK_3("3-Day Rhythm", "Practice German 3 days in a row.", "flame"),
    STREAK_7("Week Warrior", "Maintain a 7-day learning streak.", "trophy"),
    VOCAB_25("Word Collector", "Add or review 25 German vocabulary cards.", "book"),
    VOCAB_50("Lexicon Builder", "Add or review 50 German vocabulary cards.", "library"),
    FIRST_SPEAKING_90("Clear Voice", "Score 90%+ on a German speaking drill.", "mic"),
    FIRST_STORY("Story Reader", "Finish your first German dialogue story.", "story"),
    UNIT_MASTER("Unit Master", "Complete every lesson in a unit.", "star"),
    SECTION_1_COMPLETE("A1 Intro Graduate", "Finish all units in Section 1: Rookie.", "medal"),
    SECTION_2_COMPLETE("Explorer Graduate", "Finish all units in Section 2: Explorer.", "explore"),
    SECTION_3_COMPLETE("Traveler Graduate", "Finish all units in Section 3: Traveler.", "train"),
    A2_NAVIGATOR("A2 Navigator", "Finish all units in Section 4: Navigator.", "compass"),
    B1_CHAMPION("B1 Champion", "Finish all units in Section 5: Champion.", "crown"),
    B2_VANGUARD("B2 Vanguard", "Finish all units in Section 6: Vanguard.", "shield"),
    C1_MASTER("C1 Master", "Finish all units in Section 7: Master.", "trophy"),
    FIRST_RADIO("Radio Listener", "Complete your first DeutschRadio episode.", "radio"),
    FIRST_VIDEO("Video Explorer", "Finish your first offline German video lesson.", "video"),
    MATCH_BLITZ_ACE("Match Blitz Ace", "Match 10+ pairs in a single Match Blitz round.", "bolt"),
    PACK_EXPLORER("Pack Explorer", "Install an optional offline content pack.", "download"),
    POLYGLOT_PACKS("Full Library", "Install 3 or more optional offline content packs.", "library"),
    FIRST_VIDEO_CALL("First Call", "Finish your first live voice or video call with Klara or Bruno.", "call"),
    CALL_STREAK_3("3-Day Call Streak", "Complete live German calls 3 days in a row.", "flame"),
    CALL_STREAK_7("7-Day Call Streak", "Maintain a 7-day live German calling streak.", "trophy"),
    BLIND_LISTENER("Blind Listener", "Complete a call or DeutschRadio episode with German text hidden.", "hearing"),
    TEN_CALLS("Conversationalist", "Complete 10 live German voice or video calls.", "forum"),
}

@Serializable
data class Achievement(
    val id: AchievementId,
    val unlockedAtEpochDay: Long? = null,
) {
    val isUnlocked: Boolean get() = unlockedAtEpochDay != null
}

@Serializable
data class DailyActivity(
    val epochDay: Long,
    val xpEarned: Int,
    val lessonsCompleted: Int,
    val reviewsCompleted: Int,
    val speakingAttempts: Int = 0,
)

@Serializable
data class UserProgress(
    val totalXp: Int = 0,
    val currentStreakDays: Int = 0,
    val longestStreakDays: Int = 0,
    val lastStudyEpochDay: Long? = null,
    val heartsRemaining: Int = 5,
    val maxHearts: Int = 5,
    val bestSpeakingScore: Int = 0,
    val storiesCompleted: Int = 0,
    val radioCompleted: Int = 0,
    val videosCompleted: Int = 0,
    val matchBlitzBestScore: Int = 0,
    val lessonsCompletedCount: Int = 0,
    val masteredVocabCount: Int = 0,
    val totalVocabCount: Int = 0,
    val callStreakDays: Int = 0,
    val longestCallStreakDays: Int = 0,
    val totalCallsCompleted: Int = 0,
    val blindCallsCompleted: Int = 0,
    val totalCallMinutes: Int = 0,
    val streakFreezeAvailable: Boolean = true,
    val streakFreezeProtected: Boolean = false,
    val streakFreezeRechargeDays: Int = 0,
    val streakFreezeUsedEpochDays: List<Long> = emptyList(),
    /** The lesson that the learner last finished for the first time. Its content pack can be missing. */
    val lastNewLessonId: String? = null,
) {
    val level: Int get() = (totalXp / 150) + 1
    val xpIntoCurrentLevel: Int get() = totalXp % 150
    val xpPerLevel: Int get() = 150
}

@Serializable
data class CefrEstimate(
    val currentLabel: String,
    val subLevelCode: String,
    val readinessFraction: Float,
    val completedUnits: Int,
    val totalUnits: Int,
    val masteredWords: Int,
    val nextMilestone: String,
    val duolingoStyleScore: Int = 0,
)

@Serializable
enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
}

@Serializable
enum class AiEnginePreference(val label: String) {
    AUTO("Auto (Best Available)"),
    MLKIT_GEMINI_NANO("ML Kit Gemini Nano"),
    LITERT_LOCAL("LiteRT Local Model"),
    RULE_BASED("Offline Rule Engine"),
}

@Serializable
enum class SttEnginePreference(val label: String) {
    AUTO("Auto (Best Offline)"),
    TINY_ASR("TinyASR Local (Offline)"),
    MLKIT_GENAI("ML Kit GenAI STT"),
    ANDROID_OFFLINE("Android Offline STT"),
}

@Serializable
data class DailyStudyBar(
    val epochDay: Long,
    val shortDayLabel: String,
    val fullDateLabel: String,
    val xpEarned: Int,
    val goalXp: Int,
    val goalMet: Boolean,
    val isToday: Boolean,
    val isFrozen: Boolean,
    val lessonsCompleted: Int,
    val reviewsCompleted: Int,
    val speakingAttempts: Int,
)

@Serializable
data class StudyAnalyticsSummary(
    val days: List<DailyStudyBar> = emptyList(),
    val todayXp: Int = 0,
    val dailyGoalXp: Int = 50,
    val totalXp14Days: Int = 0,
    val totalXp7Days: Int = 0,
    val activeDays14: Int = 0,
    val goalMetDays14: Int = 0,
    val lessons14Days: Int = 0,
    val reviews14Days: Int = 0,
    val speaking14Days: Int = 0,
    val bestDayXp14: Int = 0,
)

@Serializable
data class UserPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val useDynamicColor: Boolean = false,
    val dailyXpGoal: Int = 50,
    val heartsEnabled: Boolean = false,
    val defaultTtsSpeed: TtsSpeed = TtsSpeed.NORMAL,
    val aiEnginePreference: AiEnginePreference = AiEnginePreference.AUTO,
    val sttEnginePreference: SttEnginePreference = SttEnginePreference.AUTO,
    val hapticsEnabled: Boolean = true,
    val soundEffectsEnabled: Boolean = true,
    val streakFreezeAvailable: Boolean = true,
    val streakFreezeUsedEpochDays: List<Long> = emptyList(),
    val dailyReminderEnabled: Boolean = false,
    val dailyReminderHour: Int = 19,
)
