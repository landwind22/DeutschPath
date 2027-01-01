package com.deutschpath.core.domain.repository

import com.deutschpath.core.model.Achievement
import com.deutschpath.core.model.AchievementId
import com.deutschpath.core.model.AiModelSpec
import com.deutschpath.core.model.AnswerExplanation
import com.deutschpath.core.model.BackupImport
import com.deutschpath.core.model.BackupPreview
import com.deutschpath.core.model.CallPersona
import com.deutschpath.core.model.CallSessionRecord
import com.deutschpath.core.model.CallTurn
import com.deutschpath.core.model.ContentPack
import com.deutschpath.core.model.DailyActivity
import com.deutschpath.core.model.DeutschPathBackup
import com.deutschpath.core.model.DeviceAiCapabilities
import com.deutschpath.core.model.Exercise
import com.deutschpath.core.model.GrammarGuide
import com.deutschpath.core.model.LearnerMemoryFact
import com.deutschpath.core.model.LearningUnit
import com.deutschpath.core.model.Lesson
import com.deutschpath.core.model.ModelImportResult
import com.deutschpath.core.model.ModelRamFit
import com.deutschpath.core.model.RadioEpisode
import com.deutschpath.core.model.RoleplayMessage
import com.deutschpath.core.model.RoleplayScenario
import com.deutschpath.core.model.Section
import com.deutschpath.core.model.SrsCard
import com.deutschpath.core.model.StoryDialogue
import com.deutschpath.core.model.SttState
import com.deutschpath.core.model.TtsEvent
import com.deutschpath.core.model.TtsSpeed
import com.deutschpath.core.model.TtsState
import com.deutschpath.core.model.TutorCorrectionResult
import com.deutschpath.core.model.UserPreferences
import com.deutschpath.core.model.UserProgress
import com.deutschpath.core.model.VideoLesson
import com.deutschpath.core.model.VocabEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first

data class RoadmapData(
    val sections: List<Section>,
    val units: List<LearningUnit>,
    val packs: List<ContentPack>,
)

interface CurriculumRepository {
    fun observeRoadmap(): Flow<RoadmapData>
    fun observeUnit(unitId: String): Flow<LearningUnit?>
    fun observeLesson(lessonId: String): Flow<Lesson?>
    fun observeGrammarGuide(unitId: String): Flow<GrammarGuide?>
    fun observeStory(storyId: String): Flow<StoryDialogue?>
    fun observeStories(): Flow<List<StoryDialogue>>
    fun observeRadioEpisodes(): Flow<List<RadioEpisode>>
    fun observeRadioEpisode(episodeId: String): Flow<RadioEpisode?>
    fun observeVideoLessons(): Flow<List<VideoLesson>>
    fun observeVideoLesson(videoId: String): Flow<VideoLesson?>
    fun observeVocabForUnit(unitId: String): Flow<List<VocabEntry>>
    fun observeAllVocab(): Flow<List<VocabEntry>>
    suspend fun ensureSeeded()
}

interface ProgressRepository {
    fun observeUserProgress(): Flow<UserProgress>
    fun observeDailyActivities(): Flow<List<DailyActivity>>
    fun observeAchievements(): Flow<List<Achievement>>
    fun observeCompletedStoryIds(): Flow<Set<String>>
    fun observeCompletedRadioIds(): Flow<Set<String>>
    fun observeCompletedVideoIds(): Flow<Set<String>>
    fun observeCompletedRoleplayIds(): Flow<Set<String>>
    fun observeClaimedQuestIds(epochDay: Long): Flow<Set<String>>
    fun observeAllClaimedQuestIds(): Flow<Set<String>>

    /** How often the lesson was completed so far. Read it when the lesson opens and pass it when the lesson ends. */
    suspend fun lessonCompletedCount(lessonId: String): Int

    /**
     * With [completedCountAtStart], a lesson that was already recorded since it was opened is not recorded again.
     * Without it, every call records a completion.
     */
    suspend fun recordLessonCompletion(
        lessonId: String,
        unitId: String,
        scorePercent: Int,
        xpEarned: Int,
        epochDay: Long,
        completedCountAtStart: Int? = null,
    )
    /** These three return the XP that was really added, which is less for a repeat. */
    suspend fun recordStoryCompletion(
        storyId: String,
        xpEarned: Int,
        epochDay: Long,
    ): Int
    suspend fun recordRadioCompletion(
        episodeId: String,
        xpEarned: Int,
        epochDay: Long,
        usedBlindListening: Boolean = false,
    ): Int
    suspend fun recordVideoCompletion(
        videoId: String,
        xpEarned: Int,
        epochDay: Long,
    ): Int
    suspend fun recordMatchBlitzResult(
        matchedPairs: Int,
        xpEarned: Int,
        epochDay: Long,
    )
    /** Practice with no graded result, such as the free tutor or a self-check. Counts towards the day and its quests. */
    suspend fun recordPractice(xpEarned: Int, epochDay: Long)

    /** How often the roleplay was finished so far. Read it when the roleplay opens and pass it when it is finished. */
    suspend fun roleplayCompletedCount(scenarioId: String): Int

    /**
     * Counts a finished roleplay, and for the day the same as [recordPractice], both or neither. With
     * [completedCountAtStart], a session that was already recorded since it was opened is not recorded or paid again.
     */
    suspend fun recordRoleplayCompletion(
        scenarioId: String,
        xpEarned: Int,
        epochDay: Long,
        completedCountAtStart: Int? = null,
    )
    suspend fun claimDailyQuest(
        questId: String,
        rewardXp: Int,
        epochDay: Long,
    ): Boolean

    /** Saves the new schedule of [card] and counts the review, both or neither. */
    suspend fun recordSrsReview(card: SrsCard, epochDay: Long, xpEarned: Int)
    suspend fun recordSpeakingAttempt(scorePercent: Int, epochDay: Long)
    suspend fun decrementHeart(): Int
    suspend fun refillHearts()
    suspend fun unlockAchievement(id: com.deutschpath.core.model.AchievementId, epochDay: Long)
    suspend fun resetAllProgress()

    companion object {
        const val REPLAY_LESSON_XP = 5
        const val REPLAY_STORY_XP = 5
        const val REPLAY_MEDIA_XP = 5
    }
}

interface SrsRepository {
    fun observeDueCards(todayEpochDay: Long): Flow<List<SrsCard>>
    fun observeAllCards(): Flow<List<SrsCard>>
    /** Adds a card for each word that has none yet. Words that share a headword share one card. */
    suspend fun upsertCardsForVocab(vocabEntries: List<VocabEntry>, firstDueEpochDay: Long)

    /** Makes these words due today: adds missing cards and lapses the existing ones. */
    suspend fun markMissed(vocabIds: Collection<String>, todayEpochDay: Long)
    suspend fun insertCardIgnore(card: SrsCard)
    suspend fun saveCard(card: SrsCard)
}

interface ContentPackRepository {
    fun observePacks(): Flow<List<ContentPack>>
    suspend fun installPack(packId: String)
    suspend fun removePack(packId: String)
}

interface UserPreferencesRepository {
    /** Shows defaults while the settings cannot be read, so that the app stays usable. */
    fun observePreferences(): Flow<UserPreferences>

    /** The settings as they are stored. Fails when they cannot be read, for work that defaults would harm. */
    suspend fun savedPreferences(): UserPreferences = observePreferences().first()
    suspend fun update(transform: (UserPreferences) -> UserPreferences)
}

interface StudyReminderScheduler {
    fun sync(preferences: UserPreferences)
    fun syncOnStartup(preferences: UserPreferences)
    suspend fun syncLatest(readPreferences: suspend () -> UserPreferences): UserPreferences =
        readPreferences().also(::sync)
    suspend fun syncOnStartupLatest(readPreferences: suspend () -> UserPreferences) {
        syncOnStartup(readPreferences())
    }
    suspend fun syncOnZoneChange(preferences: UserPreferences) = sync(preferences)
    suspend fun syncOnZoneChangeLatest(readPreferences: suspend () -> UserPreferences) {
        syncOnZoneChange(readPreferences())
    }
    fun scheduleNextAfterRun(preferences: UserPreferences)
    fun cancel()
}

suspend fun UserPreferencesRepository.currentOrDefault(): UserPreferences = try {
    observePreferences().first()
} catch (ce: CancellationException) {
    throw ce
} catch (_: Exception) {
    UserPreferences()
}

interface ProgressBackupRepository {
    suspend fun exportBackupJson(): String
    suspend fun exportBackup(): DeutschPathBackup
    /** Reads the file without changing anything. */
    suspend fun previewBackupJson(rawJson: String): Result<BackupPreview>
    suspend fun importBackupJson(rawJson: String): Result<BackupImport>

    companion object {
        const val MAX_BACKUP_BYTES = 5 * 1024 * 1024
    }
}

interface SpeechSynthesizerEngine {
    val state: StateFlow<TtsState>
    val events: SharedFlow<TtsEvent>
    val activeEngineName: StateFlow<String>
    fun speak(text: String, speed: TtsSpeed = TtsSpeed.NORMAL)
    fun speakTracked(text: String, speed: TtsSpeed = TtsSpeed.NORMAL): Long
    fun stop()
    fun release()
}

enum class FeedbackSound { CORRECT, INCORRECT, LESSON_COMPLETE }

interface FeedbackSoundPlayer {
    fun play(sound: FeedbackSound)
}

interface SpeechRecognizerEngine {
    val state: StateFlow<SttState>
    val activeEngineName: StateFlow<String>
    fun startListening()

    /** The learner is done talking: stop capturing and deliver what was heard as a [SttState.Result]. */
    fun finishListening()

    /** Abandon the attempt: nothing that was heard is delivered. */
    fun stopListening()
    fun reset()
    fun refreshAvailability() = Unit
    fun unloadLocalModel() = Unit
    fun release()
}

interface LocalAudioShadowRecorder {
    val isRecording: StateFlow<Boolean>
    val rmsLevel: StateFlow<Float>

    /** The take that is kept, or null. All screens share one recorder, so a screen offers only a take whose id it knows. */
    val takeId: StateFlow<Long?>

    /** Returns the id that the take will have, or null if the microphone could not be opened. */
    fun startRecording(): Long?
    fun stopRecording()

    /** Keeps what another part of the app recorded. Returns the id of that take, or null if it was not kept. */
    fun ingestExternalPcm16k(pcmBytes: ByteArray): Long? = null
    fun playLastRecording(onComplete: () -> Unit = {})
    fun stopPlayback()
    fun release()
}

fun interface LocalModelAdmissionGate {
    fun canLoadModel(modelId: String): Boolean
}

interface VoiceCallRepository {
    fun observeCallSessions(): Flow<List<CallSessionRecord>>
    fun observeMemoryFacts(): Flow<List<LearnerMemoryFact>>

    /**
     * A call can be saved again under the same id while it goes on: its day then gets only what is new, and the call
     * stays on the day of its first save. A save with fewer turns than the stored one is out of date and leaves the
     * call as it is. Returns only the achievements that this save unlocked, so a recap adds up what each save returned.
     */
    suspend fun recordCallSession(
        session: CallSessionRecord,
        newFacts: List<LearnerMemoryFact>,
    ): List<AchievementId>
    suspend fun deleteMemoryFact(factId: String)
    suspend fun clearMemoryFacts()
}

interface LocalAiTutorEngine {
    val capabilities: StateFlow<DeviceAiCapabilities>
    val modelCatalog: StateFlow<List<AiModelSpec>>
    suspend fun correctSentence(input: String): TutorCorrectionResult
    suspend fun generateExample(vocab: VocabEntry): String
    suspend fun replyToRoleplay(
        scenario: RoleplayScenario,
        userMessage: String,
        history: List<RoleplayMessage>,
    ): RoleplayMessage
    suspend fun generateCallReply(
        persona: CallPersona,
        topicId: String,
        userMessage: String,
        history: List<CallTurn>,
        memoryFacts: List<LearnerMemoryFact>,
    ): CallTurn?
    suspend fun explainAnswer(
        exercise: Exercise,
        userAnswer: String,
        isCorrect: Boolean,
    ): AnswerExplanation?
    fun roleplayScenarios(): List<RoleplayScenario>
    suspend fun unloadActiveModel(reason: String = "Manual unload")
    suspend fun refreshCapabilities()
    fun evaluateModelRamFit(
        modelId: String,
        capabilities: DeviceAiCapabilities? = null,
    ): ModelRamFit = ModelRamFit(fits = true)
    suspend fun importLocalModel(
        modelId: String,
        sourceFileName: String?,
        openInputStream: () -> java.io.InputStream?,
        expectedSha256: String? = null,
    ): Result<ModelImportResult> =
        Result.failure(UnsupportedOperationException("Local model import is not supported."))
    suspend fun verifyLocalModelIntegrity(modelId: String): Result<String> =
        Result.failure(UnsupportedOperationException("Local model verification is not supported."))
    suspend fun removeLocalModel(modelId: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("Local model removal is not supported."))
}
