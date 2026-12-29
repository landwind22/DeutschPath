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
    PACK_EXPLORER("Pack Explorer", "Install an optional offline content pack.", "download"),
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
    val lessonsCompletedCount: Int = 0,
    val masteredVocabCount: Int = 0,
    val totalVocabCount: Int = 0,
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
    MLKIT_GENAI("ML Kit GenAI STT"),
    ANDROID_OFFLINE("Android Offline STT"),
}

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
    val streakFreezeAvailable: Boolean = true,
)
