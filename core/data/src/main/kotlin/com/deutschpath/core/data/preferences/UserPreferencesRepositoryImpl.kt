package com.deutschpath.core.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.deutschpath.core.domain.progress.StreakCalculator
import com.deutschpath.core.domain.progress.StudyReminderSchedule
import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.model.AiEnginePreference
import com.deutschpath.core.model.SttEnginePreference
import com.deutschpath.core.model.ThemeMode
import com.deutschpath.core.model.TtsSpeed
import com.deutschpath.core.model.UserPreferences
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen

@Singleton
class UserPreferencesRepositoryImpl @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : UserPreferencesRepository {

    override fun observePreferences(): Flow<UserPreferences> = dataStore.data
        .retryWhen { cause, attempt ->
            if (cause !is IOException) return@retryWhen false
            // Defaults keep the app usable. Reading again later brings the saved settings back without a restart.
            emit(emptyPreferences())
            delay(READ_RETRY_DELAY_MS * (attempt + 1).coerceAtMost(MAX_READ_RETRY_FACTOR))
            true
        }
        .map { prefs -> prefs.toUserPreferences() }

    override suspend fun savedPreferences(): UserPreferences = dataStore.data.first().toUserPreferences()

    override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
        dataStore.edit { prefs ->
            val next = transform(prefs.toUserPreferences())
            prefs[KEY_THEME_MODE] = next.themeMode.name
            prefs[KEY_DYNAMIC_COLOR] = next.useDynamicColor
            prefs[KEY_DAILY_XP_GOAL] = next.dailyXpGoal
            prefs[KEY_HEARTS_ENABLED] = next.heartsEnabled
            prefs[KEY_TTS_SPEED] = next.defaultTtsSpeed.name
            prefs[KEY_AI_ENGINE] = next.aiEnginePreference.name
            prefs[KEY_STT_ENGINE] = next.sttEnginePreference.name
            prefs[KEY_HAPTICS] = next.hapticsEnabled
            prefs[KEY_SOUND_EFFECTS] = next.soundEffectsEnabled
            prefs[KEY_STREAK_FREEZE] = next.streakFreezeAvailable
            prefs[KEY_STREAK_FREEZE_USED_DAYS] = StreakCalculator.formatFrozenDaysCsv(next.streakFreezeUsedEpochDays)
            prefs[KEY_DAILY_REMINDER_ENABLED] = next.dailyReminderEnabled
            prefs[KEY_DAILY_REMINDER_HOUR] = next.dailyReminderHour.coerceIn(0, 23)
        }
    }

    private fun Preferences.toUserPreferences(): UserPreferences = UserPreferences(
        themeMode = this[KEY_THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
            ?: ThemeMode.SYSTEM,
        useDynamicColor = this[KEY_DYNAMIC_COLOR] ?: false,
        dailyXpGoal = this[KEY_DAILY_XP_GOAL] ?: 50,
        heartsEnabled = this[KEY_HEARTS_ENABLED] ?: false,
        defaultTtsSpeed = this[KEY_TTS_SPEED]?.let { runCatching { TtsSpeed.valueOf(it) }.getOrNull() }
            ?: TtsSpeed.NORMAL,
        aiEnginePreference = this[KEY_AI_ENGINE]?.let { runCatching { AiEnginePreference.valueOf(it) }.getOrNull() }
            ?: AiEnginePreference.AUTO,
        sttEnginePreference = this[KEY_STT_ENGINE]?.let { runCatching { SttEnginePreference.valueOf(it) }.getOrNull() }
            ?: SttEnginePreference.AUTO,
        hapticsEnabled = this[KEY_HAPTICS] ?: true,
        soundEffectsEnabled = this[KEY_SOUND_EFFECTS] ?: true,
        streakFreezeAvailable = this[KEY_STREAK_FREEZE] ?: true,
        streakFreezeUsedEpochDays = StreakCalculator.parseFrozenDaysCsv(
            this[KEY_STREAK_FREEZE_USED_DAYS].orEmpty(),
        ).toList(),
        dailyReminderEnabled = this[KEY_DAILY_REMINDER_ENABLED] ?: false,
        dailyReminderHour = (this[KEY_DAILY_REMINDER_HOUR] ?: StudyReminderSchedule.DEFAULT_REMINDER_HOUR)
            .coerceIn(0, 23),
    )

    private companion object {
        const val READ_RETRY_DELAY_MS = 1_000L
        const val MAX_READ_RETRY_FACTOR = 30L
        val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        val KEY_DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val KEY_DAILY_XP_GOAL = intPreferencesKey("daily_xp_goal")
        val KEY_HEARTS_ENABLED = booleanPreferencesKey("hearts_enabled")
        val KEY_TTS_SPEED = stringPreferencesKey("tts_speed")
        val KEY_AI_ENGINE = stringPreferencesKey("ai_engine")
        val KEY_STT_ENGINE = stringPreferencesKey("stt_engine")
        val KEY_HAPTICS = booleanPreferencesKey("haptics_enabled")
        val KEY_SOUND_EFFECTS = booleanPreferencesKey("sound_effects_enabled")
        val KEY_STREAK_FREEZE = booleanPreferencesKey("streak_freeze_available")
        val KEY_STREAK_FREEZE_USED_DAYS = stringPreferencesKey("streak_freeze_used_days")
        val KEY_DAILY_REMINDER_ENABLED = booleanPreferencesKey("daily_reminder_enabled")
        val KEY_DAILY_REMINDER_HOUR = intPreferencesKey("daily_reminder_hour")
    }
}
