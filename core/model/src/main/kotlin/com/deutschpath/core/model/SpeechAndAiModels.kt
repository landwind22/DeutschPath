package com.deutschpath.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class TtsSpeed(val label: String, val multiplier: Float) {
    SLOW("0.7x", 0.7f),
    NORMAL("1.0x", 1.0f),
    FAST("1.15x", 1.15f),
}

sealed interface TtsState {
    data object Idle : TtsState
    data class Speaking(
        val text: String,
        val activeStart: Int = -1,
        val activeEnd: Int = -1,
        val engineName: String = "System TTS",
    ) : TtsState
    data class Error(val message: String) : TtsState
}

sealed interface TtsEvent {
    data class Completed(val sessionId: Long) : TtsEvent
    data class Failed(val sessionId: Long, val message: String) : TtsEvent
}

object LocalSttModelPaths {
    const val MODELS_ROOT_DIR = "models"
    const val TINY_ASR_MODEL_ID = "tinyasr_fr_de"
    const val TINY_ASR_RELATIVE_PATH = "stt/fr-de.tzf.gz"
    const val TINY_ASR_RAW_RELATIVE_PATH = "stt/fr-de.tzf"
    const val SILERO_VAD_MODEL_ID = "tinyasr_silero_vad"
    const val SILERO_VAD_RELATIVE_PATH = "stt/silero_vad.onnx"
}

@Serializable
data class SpokenWordTimestamp(
    val word: String,
    val startSeconds: Double,
    val endSeconds: Double,
)

sealed interface SttState {
    data object Idle : SttState
    data class Listening(
        val partialText: String = "",
        val rmsDb: Float = 0f,
        val engineName: String = "Offline STT",
    ) : SttState
    data class Result(
        val transcript: String,
        val engineName: String = "Offline STT",
        val wordTimestamps: List<SpokenWordTimestamp> = emptyList(),
        /** The recording of this attempt, if the recognizer kept one. */
        val takeId: Long? = null,
    ) : SttState
    data class Error(val message: String) : SttState
}

@Serializable
enum class WordMatchStatus {
    MATCH,
    CLOSE_PHONETIC,
    MISSED,
    EXTRA,
}

@Serializable
data class WordPronunciationFeedback(
    val expected: String,
    val spoken: String?,
    val status: WordMatchStatus,
    val similarity: Float,
)

@Serializable
data class PronunciationResult(
    val targetText: String,
    val transcript: String,
    val score: Int,
    val wordFeedback: List<WordPronunciationFeedback>,
    val tips: List<String>,
    val wordTimestamps: List<SpokenWordTimestamp> = emptyList(),
)

@Serializable
enum class AiBackendType(val label: String) {
    MLKIT_GEMINI_NANO("Gemini Nano (AICore)"),
    LITERT_LOCAL("LiteRT Local LLM"),
    OFFLINE_RULE_BASED("Offline German Tutor"),
}

@Serializable
enum class AiModelKind(val label: String) {
    LLM("On-Device LLM"),
    TTS("Neural TTS Voice"),
    STT("Streaming STT"),
}

@Serializable
data class AiModelSpec(
    val id: String,
    val name: String,
    val kind: AiModelKind,
    val quantization: String,
    val estimatedSizeMb: Int,
    val estimatedPeakRamMb: Int,
    val minRecommendedDeviceRamMb: Int,
    val notes: String,
    val isBuiltInSystemService: Boolean = false,
    val isDownloaded: Boolean = false,
    val isActive: Boolean = false,
    val acceptedExtensions: List<String> = emptyList(),
    val installedSizeBytes: Long = 0L,
    val installedSha256: String? = null,
)

@Serializable
data class ModelImportResult(
    val spec: AiModelSpec,
    val sha256: String,
    val bytesWritten: Long,
    val ramCheckWarning: String? = null,
)

@Serializable
data class ModelRamFit(
    val fits: Boolean,
    val reason: String? = null,
)

@Serializable
data class DeviceAiCapabilities(
    val totalRamMb: Int,
    val availableRamMb: Int,
    val safeModelBudgetMb: Int,
    val isLowRamDevice: Boolean,
    val aiCoreAvailable: Boolean,
    val activeBackend: AiBackendType,
    val activeModelId: String? = null,
    val lastMemoryTrimReason: String? = null,
    val previousOomDetected: Boolean = false,
)

@Serializable
data class GrammarIssue(
    val span: String,
    val rule: String,
    val suggestion: String,
    val explanation: String,
)

@Serializable
data class TutorCorrectionResult(
    val original: String,
    val corrected: String,
    val isCorrect: Boolean,
    val issues: List<GrammarIssue>,
    val summary: String,
    val backendUsed: AiBackendType,
)

@Serializable
data class RoleplayScenario(
    val id: String,
    val unitId: String,
    val title: String,
    val titleGerman: String,
    val setting: String,
    val cefrLevel: CefrLevel,
    val openingGerman: String,
    val openingEnglish: String,
    val suggestedReplies: List<String>,
)

@Serializable
data class RoleplayMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val englishTranslation: String? = null,
    val correction: TutorCorrectionResult? = null,
    val backendUsed: AiBackendType? = null,
)

@Serializable
enum class PackInstallState {
    AVAILABLE,
    DOWNLOADING,
    INSTALLED,
    FAILED,
}

@Serializable
data class ContentPack(
    val id: String,
    val title: String,
    val description: String,
    val cefrLevel: CefrLevel,
    val version: Int,
    val assetFileName: String,
    val sizeKb: Int,
    val isBundledCore: Boolean,
    val installState: PackInstallState = PackInstallState.AVAILABLE,
    val progressPercent: Int = 0,
    val sha256: String? = null,
)

@Serializable
data class ContentPackPayload(
    val packId: String,
    val version: Int,
    val title: String,
    val description: String,
    val cefrLevel: CefrLevel,
    val sections: List<Section>,
    val units: List<LearningUnit>,
    val lessons: List<Lesson>,
    val exercises: List<Exercise>,
    val vocabulary: List<VocabEntry>,
    val grammarGuides: List<GrammarGuide>,
    val stories: List<StoryDialogue>,
    val radioEpisodes: List<RadioEpisode> = emptyList(),
    val videoLessons: List<VideoLesson> = emptyList(),
)
