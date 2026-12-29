package com.deutschpath.core.ai

import android.content.Context
import com.deutschpath.core.domain.ai.RuleBasedGermanTutor
import com.deutschpath.core.domain.repository.LocalAiTutorEngine
import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.domain.repository.currentOrDefault
import com.deutschpath.core.model.AiBackendType
import com.deutschpath.core.model.AiEnginePreference
import com.deutschpath.core.model.AiModelKind
import com.deutschpath.core.model.AiModelSpec
import com.deutschpath.core.model.DeviceAiCapabilities
import com.deutschpath.core.model.RoleplayMessage
import com.deutschpath.core.model.RoleplayScenario
import com.deutschpath.core.model.TutorCorrectionResult
import com.deutschpath.core.model.VocabEntry
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

interface OnDevicePromptProvider {
    suspend fun isAvailable(): Boolean
    suspend fun generate(prompt: String): String?
    fun close()
}

class MlKitGeminiNanoPromptAdapter : OnDevicePromptProvider {
    private val clientLock = Any()

    @Volatile
    private var model: GenerativeModel? = null

    private fun getOrCreateClient(): GenerativeModel = synchronized(clientLock) {
        model ?: Generation.getClient().also { model = it }
    }

    override suspend fun isAvailable(): Boolean = try {
        val client = getOrCreateClient()
        client.checkStatus() == FeatureStatus.AVAILABLE
    } catch (ce: CancellationException) {
        throw ce
    } catch (_: Throwable) {
        false
    }

    override suspend fun generate(prompt: String): String? = try {
        val client = getOrCreateClient()
        withTimeoutOrNull(6_000L) {
            if (client.checkStatus() != FeatureStatus.AVAILABLE) {
                null
            } else {
                val response = client.generateContent(prompt)
                response.candidates.firstOrNull()?.text?.trim()?.takeIf { it.isNotEmpty() }
            }
        }
    } catch (ce: CancellationException) {
        throw ce
    } catch (_: Throwable) {
        null
    }

    override fun close() {
        val toClose = synchronized(clientLock) {
            model.also { model = null }
        }
        runCatching { toClose?.close() }
    }
}

interface LiteRtLocalModelAdapter {
    fun findDownloadedModel(specs: List<AiModelSpec>): AiModelSpec?
    suspend fun generate(spec: AiModelSpec, prompt: String): String?
    fun unload()
}

class DefaultLiteRtAdapter : LiteRtLocalModelAdapter {
    override fun findDownloadedModel(specs: List<AiModelSpec>): AiModelSpec? =
        specs.firstOrNull { !it.isBuiltInSystemService && it.isDownloaded && it.kind == AiModelKind.LLM }

    override suspend fun generate(spec: AiModelSpec, prompt: String): String? = null

    override fun unload() = Unit
}

@Singleton
class LocalAiTutorEngineImpl internal constructor(
    private val modelsRoot: File,
    val governor: ModelMemoryGovernor,
    private val promptProvider: OnDevicePromptProvider,
    private val liteRtAdapter: LiteRtLocalModelAdapter,
    private val preferencesRepository: UserPreferencesRepository,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + ioDispatcher),
) : LocalAiTutorEngine {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        governor: ModelMemoryGovernor,
        promptProvider: OnDevicePromptProvider,
        liteRtAdapter: LiteRtLocalModelAdapter,
        preferencesRepository: UserPreferencesRepository,
    ) : this(
        modelsRoot = File(context.filesDir, "models"),
        governor = governor,
        promptProvider = promptProvider,
        liteRtAdapter = liteRtAdapter,
        preferencesRepository = preferencesRepository,
    )

    private val ruleTutor = RuleBasedGermanTutor()
    private val inferenceMutex = Mutex()
    private var handledUnloadEpoch: Long = 0L

    override val capabilities: StateFlow<DeviceAiCapabilities> = governor.capabilities

    private val _modelCatalog = MutableStateFlow(
        ModelCatalog.defaultSpecs(modelsRoot, aiCoreAvailable = false, activeModelId = null),
    )
    override val modelCatalog: StateFlow<List<AiModelSpec>> = _modelCatalog.asStateFlow()

    init {
        governor.setUnloadCallback {
            scope.launch {
                inferenceMutex.withLock {
                    val currentEpoch = governor.unloadEpoch
                    if (currentEpoch > handledUnloadEpoch) {
                        closeAllProvidersLocked(currentEpoch)
                        syncCatalogLocked()
                    }
                }
            }
        }
        scope.launch {
            preferencesRepository.observePreferences()
                .map { it.aiEnginePreference }
                .distinctUntilChanged()
                .retryWhen { cause, attempt ->
                    if (cause is IOException) {
                        inferenceMutex.withLock {
                            refreshCapabilitiesLocked(AiEnginePreference.AUTO)
                        }
                        delay((attempt + 1).coerceAtMost(5) * 1_000L)
                        true
                    } else {
                        false
                    }
                }
                .collect { preference ->
                    inferenceMutex.withLock {
                        refreshCapabilitiesLocked(preference)
                    }
                }
        }
    }

    override suspend fun refreshCapabilities() = withContext(ioDispatcher) {
        inferenceMutex.withLock {
            val preference = preferencesRepository.currentOrDefault().aiEnginePreference
            refreshCapabilitiesLocked(preference)
        }
    }

    private suspend fun refreshCapabilitiesLocked(preference: AiEnginePreference) {
        if (preference == AiEnginePreference.RULE_BASED) {
            if (governor.activeModelId != null) {
                governor.unloadActive("Switched to offline rule-based mode", notifyCallback = false)
                closeAllProvidersLocked()
            } else {
                promptProvider.close()
            }
        }
        val startEpoch = governor.unloadEpoch
        val aiCoreReady = try {
            promptProvider.isAvailable()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            false
        }
        val backend = when (preference) {
            AiEnginePreference.RULE_BASED -> AiBackendType.OFFLINE_RULE_BASED
            AiEnginePreference.MLKIT_GEMINI_NANO ->
                if (aiCoreReady) AiBackendType.MLKIT_GEMINI_NANO else AiBackendType.OFFLINE_RULE_BASED
            AiEnginePreference.LITERT_LOCAL ->
                if (governor.activeModelId != null) AiBackendType.LITERT_LOCAL else AiBackendType.OFFLINE_RULE_BASED
            AiEnginePreference.AUTO -> when {
                aiCoreReady -> AiBackendType.MLKIT_GEMINI_NANO
                governor.activeModelId != null -> AiBackendType.LITERT_LOCAL
                else -> AiBackendType.OFFLINE_RULE_BASED
            }
        }
        val activeModelId = when (backend) {
            AiBackendType.MLKIT_GEMINI_NANO -> "gemini_nano_aicore"
            AiBackendType.LITERT_LOCAL -> governor.activeModelId
            AiBackendType.OFFLINE_RULE_BASED -> null
        }
        governor.refresh(
            aiCoreAvailable = aiCoreReady,
            activeBackend = backend,
            activeModelId = activeModelId,
            expectedUnloadEpoch = startEpoch,
        )
        syncCatalogLocked()
    }

    private fun closeAllProvidersLocked(epoch: Long = governor.unloadEpoch) {
        promptProvider.close()
        liteRtAdapter.unload()
        handledUnloadEpoch = maxOf(handledUnloadEpoch, epoch)
    }

    private fun syncCatalogLocked() {
        val caps = governor.capabilities.value
        _modelCatalog.value = ModelCatalog.defaultSpecs(
            modelsRoot = modelsRoot,
            aiCoreAvailable = caps.aiCoreAvailable,
            activeModelId = caps.activeModelId,
        )
    }

    override suspend fun correctSentence(input: String): TutorCorrectionResult = withContext(ioDispatcher) {
        val baseline = ruleTutor.correctSentence(input)
        val nanoReply = tryGenerate(
            prompt = """
                You are a concise German A1/A2 tutor for English speakers.
                Check this German sentence for grammar, case, gender, capitalization, and V2 word order.
                Reply in ONE short English sentence starting with "Tip:" explaining the key fix or praising it.
                Sentence: "$input"
            """.trimIndent(),
        )
        if (nanoReply != null) {
            baseline.copy(
                summary = nanoReply.first,
                backendUsed = nanoReply.second,
            )
        } else {
            baseline
        }
    }

    override suspend fun generateExample(vocab: VocabEntry): String = withContext(ioDispatcher) {
        val nanoReply = tryGenerate(
            prompt = "Write ONE very simple German A1 example sentence using '${vocab.displayGerman}' (${vocab.english}) followed by its English translation in parentheses.",
        )
        nanoReply?.first ?: ruleTutor.generateExample(vocab)
    }

    override suspend fun replyToRoleplay(
        scenario: RoleplayScenario,
        userMessage: String,
        history: List<RoleplayMessage>,
    ): RoleplayMessage = withContext(ioDispatcher) {
        val turnCount = history.count { it.isUser } + 1
        val correction = ruleTutor.correctSentence(userMessage)
        val generated = tryGenerate(
            prompt = """
                Roleplay in simple A1 German. Setting: ${scenario.setting}.
                Learner said: "$userMessage".
                Reply naturally in ONE short German sentence, then put the English translation after " || ".
            """.trimIndent(),
        )
        if (generated != null && "||" in generated.first) {
            val parts = generated.first.split("||", limit = 2)
            RoleplayMessage(
                id = "ai_${scenario.id}_$turnCount",
                isUser = false,
                text = parts[0].trim(),
                englishTranslation = parts[1].trim(),
                correction = correction.takeIf { !it.isCorrect },
                backendUsed = generated.second,
            )
        } else {
            ruleTutor.replyToRoleplay(scenario, userMessage, turnCount)
        }
    }

    override fun roleplayScenarios(): List<RoleplayScenario> = ruleTutor.roleplayScenarios()

    override suspend fun unloadActiveModel(reason: String) = inferenceMutex.withLock {
        governor.unloadActive(reason, notifyCallback = false)
        closeAllProvidersLocked()
        syncCatalogLocked()
    }

    private suspend fun tryGenerate(prompt: String): Pair<String, AiBackendType>? = inferenceMutex.withLock {
        val preference = preferencesRepository.currentOrDefault().aiEnginePreference
        if (preference == AiEnginePreference.RULE_BASED) return@withLock null

        val tryNano = preference == AiEnginePreference.AUTO || preference == AiEnginePreference.MLKIT_GEMINI_NANO
        if (tryNano && promptProvider.isAvailable()) {
            val text = promptProvider.generate(prompt)
            if (text != null) {
                governor.touchActivity()
                return@withLock text to AiBackendType.MLKIT_GEMINI_NANO
            }
        }
        val tryLiteRt = preference == AiEnginePreference.AUTO || preference == AiEnginePreference.LITERT_LOCAL
        if (!tryLiteRt) return@withLock null
        val localSpec = liteRtAdapter.findDownloadedModel(_modelCatalog.value) ?: return@withLock null
        if (governor.evaluateLoad(localSpec) is LoadDecision.Allowed) {
            if (governor.activeModelId != null && governor.activeModelId != localSpec.id) {
                governor.unloadActive("Switched local model", notifyCallback = false)
                closeAllProvidersLocked()
                syncCatalogLocked()
            }
            val startEpoch = governor.unloadEpoch
            val text = liteRtAdapter.generate(localSpec, prompt)
            if (text != null) {
                val loaded = governor.markModelLoaded(
                    localSpec,
                    AiBackendType.LITERT_LOCAL,
                    notifyPreviousUnload = false,
                    expectedUnloadEpoch = startEpoch,
                )
                if (!loaded) {
                    closeAllProvidersLocked()
                    syncCatalogLocked()
                    return@withLock null
                }
                syncCatalogLocked()
                return@withLock text to AiBackendType.LITERT_LOCAL
            }
        }
        null
    }
}
