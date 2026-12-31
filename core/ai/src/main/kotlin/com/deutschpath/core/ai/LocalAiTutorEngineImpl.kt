package com.deutschpath.core.ai

import android.content.Context
import com.deutschpath.core.domain.ai.RuleBasedGermanTutor
import com.deutschpath.core.domain.call.CallTopicCatalog
import com.deutschpath.core.domain.call.ExplainMyAnswerUseCase
import com.deutschpath.core.domain.repository.LocalAiTutorEngine
import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.domain.repository.currentOrDefault
import com.deutschpath.core.model.AiBackendType
import com.deutschpath.core.model.AiEnginePreference
import com.deutschpath.core.model.AiModelKind
import com.deutschpath.core.model.AiModelSpec
import com.deutschpath.core.model.AnswerExplanation
import com.deutschpath.core.model.CallPersona
import com.deutschpath.core.model.CallTurn
import com.deutschpath.core.model.DeviceAiCapabilities
import com.deutschpath.core.model.Exercise
import com.deutschpath.core.model.LearnerMemoryFact
import com.deutschpath.core.model.LocalSttModelPaths
import com.deutschpath.core.model.ModelImportResult
import com.deutschpath.core.model.ModelRamFit
import com.deutschpath.core.model.RoleplayMessage
import com.deutschpath.core.model.RoleplayScenario
import com.deutschpath.core.model.TutorCorrectionResult
import com.deutschpath.core.model.VocabEntry
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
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
        val available = withTimeoutOrNull(AICORE_TIMEOUT_MS) {
            getOrCreateClient().checkStatus() == FeatureStatus.AVAILABLE
        }
        if (available == null) {
            close()
            false
        } else {
            available
        }
    } catch (ce: CancellationException) {
        throw ce
    } catch (_: Exception) {
        false
    }

    override suspend fun generate(prompt: String): String? = try {
        var timedOut = true
        val result = withTimeoutOrNull(AICORE_TIMEOUT_MS) {
            val client = getOrCreateClient()
            val text = if (client.checkStatus() != FeatureStatus.AVAILABLE) {
                null
            } else {
                val response = client.generateContent(prompt)
                response.candidates.firstOrNull()?.text?.trim()?.takeIf { it.isNotEmpty() }
            }
            timedOut = false
            text
        }
        if (timedOut) {
            close()
        }
        result
    } catch (ce: CancellationException) {
        throw ce
    } catch (_: Exception) {
        null
    }

    override fun close() {
        val toClose = synchronized(clientLock) {
            model.also { model = null }
        }
        toClose?.close()
    }

    private companion object {
        const val AICORE_TIMEOUT_MS = 6_000L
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

private fun moveFileAtomically(source: File, target: File) {
    try {
        Files.move(
            source.toPath(),
            target.toPath(),
            StandardCopyOption.REPLACE_EXISTING,
            StandardCopyOption.ATOMIC_MOVE,
        )
    } catch (_: AtomicMoveNotSupportedException) {
        Files.move(
            source.toPath(),
            target.toPath(),
            StandardCopyOption.REPLACE_EXISTING,
        )
    }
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
    private val maxModelImportBytes: Long = DEFAULT_MAX_MODEL_IMPORT_BYTES,
    private val moveFile: (File, File) -> Unit = ::moveFileAtomically,
) : LocalAiTutorEngine {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        governor: ModelMemoryGovernor,
        promptProvider: OnDevicePromptProvider,
        liteRtAdapter: LiteRtLocalModelAdapter,
        preferencesRepository: UserPreferencesRepository,
    ) : this(
        modelsRoot = File(context.filesDir, LocalSttModelPaths.MODELS_ROOT_DIR),
        governor = governor,
        promptProvider = promptProvider,
        liteRtAdapter = liteRtAdapter,
        preferencesRepository = preferencesRepository,
    )

    private val ruleTutor = RuleBasedGermanTutor()
    private val explainAnswerUseCase = ExplainMyAnswerUseCase(ruleTutor)
    private val modelStorageMutex = Mutex()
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
                    flushPendingUnloadLocked()
                }
            }
        }
        scope.launch {
            recoverAllInterruptedBackupsSafely()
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

    private suspend fun isPromptAvailableSafely(): Boolean = try {
        promptProvider.isAvailable()
    } catch (ce: CancellationException) {
        throw ce
    } catch (_: Exception) {
        false
    }

    private suspend fun refreshCapabilitiesLocked(preference: AiEnginePreference) {
        if (!flushPendingUnloadLocked()) return
        val startEpoch = governor.unloadEpoch
        val aiCoreReady = isPromptAvailableSafely()
        val hadLiteRtModel = governor.activeModelId != null
        val backend = when (preference) {
            AiEnginePreference.RULE_BASED -> {
                val unloadEpoch = governor.unloadActive(
                    reason = "Switched to offline rule-based mode",
                    notifyCallback = false,
                    onlyIfActive = true,
                ) ?: governor.unloadEpoch
                closeAllProvidersLocked(unloadEpoch)
                governor.refresh(
                    aiCoreAvailable = aiCoreReady,
                    activeBackend = AiBackendType.OFFLINE_RULE_BASED,
                    activeModelId = null,
                )
                syncCatalogLocked()
                return
            }
            AiEnginePreference.MLKIT_GEMINI_NANO ->
                if (aiCoreReady) AiBackendType.MLKIT_GEMINI_NANO else AiBackendType.OFFLINE_RULE_BASED
            AiEnginePreference.LITERT_LOCAL ->
                if (hadLiteRtModel) AiBackendType.LITERT_LOCAL else AiBackendType.OFFLINE_RULE_BASED
            AiEnginePreference.AUTO -> when {
                aiCoreReady -> AiBackendType.MLKIT_GEMINI_NANO
                hadLiteRtModel -> AiBackendType.LITERT_LOCAL
                else -> AiBackendType.OFFLINE_RULE_BASED
            }
        }
        val activeModelId = when (backend) {
            AiBackendType.MLKIT_GEMINI_NANO -> "gemini_nano_aicore"
            AiBackendType.LITERT_LOCAL -> governor.activeModelId
            AiBackendType.OFFLINE_RULE_BASED -> null
        }
        val applied = governor.refresh(
            aiCoreAvailable = aiCoreReady,
            activeBackend = backend,
            activeModelId = activeModelId,
            expectedUnloadEpoch = startEpoch,
        )
        if (!applied) {
            closeAllProvidersLocked()
        } else {
            if (backend != AiBackendType.MLKIT_GEMINI_NANO) {
                closePromptProviderLocked()
            }
            if (hadLiteRtModel && backend != AiBackendType.LITERT_LOCAL) {
                unloadLiteRtLocked()
            }
        }
        syncCatalogLocked()
    }

    private fun closePromptProviderLocked(): Boolean = try {
        promptProvider.close()
        true
    } catch (ce: CancellationException) {
        throw ce
    } catch (_: Exception) {
        false
    }

    private fun unloadLiteRtLocked(): Boolean = try {
        liteRtAdapter.unload()
        true
    } catch (ce: CancellationException) {
        throw ce
    } catch (_: Exception) {
        false
    }

    private fun closeAllProvidersLocked(epoch: Long = governor.unloadEpoch): Boolean {
        var promptClosed = false
        var liteRtUnloaded: Boolean
        try {
            promptClosed = closePromptProviderLocked()
        } finally {
            liteRtUnloaded = unloadLiteRtLocked()
        }
        val closed = promptClosed && liteRtUnloaded
        if (closed) {
            handledUnloadEpoch = maxOf(handledUnloadEpoch, epoch)
        }
        return closed
    }

    private fun flushPendingUnloadLocked(): Boolean {
        val pendingEpoch = governor.unloadEpoch
        if (pendingEpoch <= handledUnloadEpoch) return true
        val closed = closeAllProvidersLocked(pendingEpoch)
        syncCatalogLocked()
        return closed && governor.unloadEpoch <= handledUnloadEpoch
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
        // The reply stands above what the rules found, so the model must know it.
        val task = if (baseline.issues.isEmpty()) {
            "Check it for grammar, case, gender, capitalization, and V2 word order. A rule check found no mistake, but it " +
                "knows only common patterns. Name a mistake only if you are sure. Otherwise say that you see no mistake. " +
                "Never call the sentence perfect."
        } else {
            "A rule check found: ${baseline.issues.joinToString(" ") { "${it.rule}: ${it.explanation}" }} " +
                "The corrected sentence is \"${baseline.corrected}\". Explain this to the learner and do not praise the sentence."
        }
        val nanoReply = tryGenerate(
            prompt = """
                You are a concise German A1/A2 tutor for English speakers.
                A learner wrote this German sentence: "$input"
                $task
                Reply in ONE short English sentence starting with "Tip:".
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

    override suspend fun generateCallReply(
        persona: CallPersona,
        topicId: String,
        userMessage: String,
        history: List<CallTurn>,
        memoryFacts: List<LearnerMemoryFact>,
    ): CallTurn? = withContext(ioDispatcher) {
        val topic = CallTopicCatalog.findOrDefault(topicId)
        val userTurns = history.count { it.isUser }
        val factsText = memoryFacts.take(5).joinToString("; ") { "${it.factKey}: ${it.factValue}" }
        val tone = if (persona == CallPersona.KLARA) {
            "dry-witted, concise Berlin local (like Duolingo's Lily)"
        } else {
            "warm, encouraging Munich coach (like Duolingo's Falstaff)"
        }
        val closerNote = if (userTurns >= persona.targetTurns) {
            "Wrap up the call warmly in character right now."
        } else {
            "Ask one short natural follow-up question."
        }
        val generated = tryGenerate(
            prompt = """
                Live voice call in ${topic.cefrLevel.code} German as ${persona.displayName}, a $tone.
                Setting: ${topic.setting}. Known learner facts: ${factsText.ifBlank { "none yet" }}.
                Learner said: "$userMessage".
                $closerNote
                Reply with ONE short German sentence followed by " || " and its English translation.
            """.trimIndent(),
        ) ?: return@withContext null
        val parts = generated.first.split("||", limit = 2)
        if (parts.size < 2) return@withContext null
        val de = parts[0].trim()
        val en = parts[1].trim()
        if (de.isEmpty() || en.isEmpty()) return@withContext null
        CallTurn(
            id = "call_ai_${persona.name.lowercase()}_$userTurns",
            isUser = false,
            german = de,
            english = en,
        )
    }

    override suspend fun explainAnswer(
        exercise: Exercise,
        userAnswer: String,
        isCorrect: Boolean,
    ): AnswerExplanation = withContext(ioDispatcher) {
        val baseline = explainAnswerUseCase(exercise, userAnswer, isCorrect)
        val generated = tryGenerate(
            prompt = """
                Explain concisely in English why the learner's German exercise answer is ${if (isCorrect) "correct" else "incorrect"}.
                Prompt: "${exercise.prompt}". User answer: "$userAnswer". Hint: "${exercise.grammarHint}".
                Reply in 1–2 short sentences focusing on the German grammar rule.
            """.trimIndent(),
        )
        if (generated != null) {
            baseline.copy(
                whyRuleApplies = generated.first,
                backendUsed = generated.second,
            )
        } else {
            baseline
        }
    }

    override fun roleplayScenarios(): List<RoleplayScenario> = ruleTutor.roleplayScenarios()

    override suspend fun unloadActiveModel(reason: String) = withContext(ioDispatcher) {
        inferenceMutex.withLock {
            val epoch = governor.unloadActive(reason, notifyCallback = false) ?: governor.unloadEpoch
            closeAllProvidersLocked(epoch)
            syncCatalogLocked()
        }
    }

    override fun evaluateModelRamFit(
        modelId: String,
        capabilities: DeviceAiCapabilities?,
    ): ModelRamFit {
        val spec = _modelCatalog.value.firstOrNull { it.id == modelId }
            ?: return ModelRamFit(fits = false, reason = "Unknown model: $modelId")
        val decision = if (capabilities != null) {
            governor.evaluateLoad(spec, capabilities)
        } else {
            governor.evaluateLoad(spec)
        }
        return when (decision) {
            is LoadDecision.Allowed -> ModelRamFit(fits = true)
            is LoadDecision.Rejected -> ModelRamFit(fits = false, reason = decision.reason)
        }
    }

    override suspend fun importLocalModel(
        modelId: String,
        sourceFileName: String?,
        openInputStream: () -> InputStream?,
        expectedSha256: String?,
    ): Result<ModelImportResult> = withContext(ioDispatcher) {
        val entry = ModelCatalog.findEntry(modelId)
            ?: return@withContext Result.failure(IllegalArgumentException("Unknown model slot: $modelId"))
        if (entry.isBuiltInSystemService) {
            return@withContext Result.failure(
                IllegalArgumentException("${entry.name} is a built-in system service and cannot be imported."),
            )
        }
        val normalizedExpected = expectedSha256?.trim()?.takeIf { it.isNotEmpty() }?.lowercase(Locale.ROOT)
        if (normalizedExpected != null && !ModelCatalog.SHA256_REGEX.matches(normalizedExpected)) {
            return@withContext Result.failure(
                IllegalArgumentException("Expected SHA-256 must be a 64-character hexadecimal string."),
            )
        }
        if (!sourceFileName.isNullOrBlank()) {
            val normalizedName = sourceFileName.trim().lowercase(Locale.ROOT)
            val matchesAccepted = entry.acceptedExtensions.any { ext ->
                val suffix = ".${ext.lowercase(Locale.ROOT)}"
                normalizedName.endsWith(suffix) && normalizedName.length > suffix.length
            }
            if (!matchesAccepted) {
                val allowed = entry.acceptedExtensions.joinToString(", ") { ".$it" }
                return@withContext Result.failure(
                    IllegalArgumentException("Unsupported file format for ${entry.name}. Allowed: $allowed."),
                )
            }
        }
        val targetFile = ModelCatalog.canonicalFile(modelsRoot, entry)
            ?: return@withContext Result.failure(IllegalStateException("No storage path configured for $modelId."))

        modelStorageMutex.withLock {
            val parentDir = targetFile.parentFile
                ?: return@withLock Result.failure(IllegalStateException("Invalid storage directory for $modelId."))
            if (!parentDir.mkdirs() && !parentDir.isDirectory) {
                return@withLock Result.failure(IOException("Could not create model directory: ${parentDir.name}"))
            }
            val sidecarFile = ModelCatalog.sha256SidecarFile(targetFile)
            val backupFile = backupFileFor(targetFile)
            val tempFile = try {
                sweepStaleTempFiles(parentDir, targetFile.name)
                File.createTempFile("${targetFile.name}.", ".tmp", parentDir)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                return@withLock Result.failure(e)
            }
            var tempSidecar: File? = null
            var committed = false
            try {
                val inputStream = openInputStream()
                    ?: return@withLock Result.failure(IllegalStateException("Could not open selected model file."))
                val digest = MessageDigest.getInstance("SHA-256")
                val buffer = ByteArray(STREAM_BUFFER_BYTES)
                var totalBytes = 0L
                inputStream.use { input ->
                    FileOutputStream(tempFile).use { output ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            totalBytes += read
                            if (totalBytes > maxModelImportBytes) {
                                return@withLock Result.failure(
                                    IllegalArgumentException(
                                        "Model file exceeds maximum allowed size of ${maxModelImportBytes / (1024L * 1024L)} MB.",
                                    ),
                                )
                            }
                            digest.update(buffer, 0, read)
                            output.write(buffer, 0, read)
                        }
                        output.flush()
                        output.fd.sync()
                    }
                }
                if (totalBytes == 0L) {
                    return@withLock Result.failure(IllegalArgumentException("Selected model file is empty."))
                }
                val computedSha = digest.digest().toHexStringLower()
                if (normalizedExpected != null && computedSha != normalizedExpected) {
                    return@withLock Result.failure(
                        IllegalArgumentException(
                            "SHA-256 mismatch: expected ${normalizedExpected.take(12)}…, got ${computedSha.take(12)}….",
                        ),
                    )
                }

                val stagedSidecar = writeTempSha256Sidecar(sidecarFile, computedSha)
                tempSidecar = stagedSidecar
                val recoveryAction = if (backupFile.exists()) {
                    planBackupRecovery(targetFile, deleteBackupIfUnmatched = true)
                } else {
                    BackupRecoveryAction.None
                }
                val updatedSpec = inferenceMutex.withLock {
                    if (!ensureModelUnloadedLocked(modelId, "Replacing local model $modelId")) {
                        return@withLock null
                    }
                    if (recoveryAction != BackupRecoveryAction.None) {
                        applyBackupRecoveryLocked(modelId, targetFile, recoveryAction)
                    }
                    val hadExisting = targetFile.exists()
                    if (hadExisting) {
                        moveFile(targetFile, backupFile)
                    }
                    try {
                        moveFile(tempFile, targetFile)
                        moveFile(stagedSidecar, sidecarFile)
                    } catch (e: Exception) {
                        try {
                            if (backupFile.exists()) {
                                moveFile(backupFile, targetFile)
                            } else {
                                targetFile.delete()
                            }
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (rollbackError: Exception) {
                            e.addSuppressed(rollbackError)
                        }
                        syncCatalogLocked()
                        throw e
                    }
                    committed = true
                    backupFile.delete()
                    val legacy = ModelCatalog.legacyFile(modelsRoot, entry)
                    if (legacy != null && legacy != targetFile && legacy.exists()) {
                        deletePathAndSidecar(legacy)
                    }
                    syncCatalogLocked()
                    _modelCatalog.value.first { it.id == modelId }
                } ?: return@withLock Result.failure(
                    IllegalStateException("Could not unload active model $modelId before modifying storage."),
                )

                val ramWarning = (governor.evaluateLoad(updatedSpec) as? LoadDecision.Rejected)?.reason
                Result.success(
                    ModelImportResult(
                        spec = updatedSpec,
                        sha256 = computedSha,
                        bytesWritten = totalBytes,
                        ramCheckWarning = ramWarning,
                    ),
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                if (committed) {
                    inferenceMutex.withLock { syncCatalogLocked() }
                }
                Result.failure(e)
            } finally {
                tempFile.delete()
                tempSidecar?.delete()
            }
        }
    }

    override suspend fun verifyLocalModelIntegrity(modelId: String): Result<String> = withContext(ioDispatcher) {
        val entry = ModelCatalog.findEntry(modelId)
            ?: return@withContext Result.failure(IllegalArgumentException("Unknown model slot: $modelId"))
        if (entry.isBuiltInSystemService) {
            return@withContext Result.failure(
                IllegalArgumentException("${entry.name} is a built-in system service and cannot be verified on disk."),
            )
        }
        modelStorageMutex.withLock {
            try {
                val canonical = ModelCatalog.canonicalFile(modelsRoot, entry)
                if (canonical != null && backupFileFor(canonical).exists()) {
                    val recoveryAction = planBackupRecovery(canonical, deleteBackupIfUnmatched = false)
                    if (recoveryAction != BackupRecoveryAction.None) {
                        inferenceMutex.withLock {
                            applyBackupRecoveryLocked(modelId, canonical, recoveryAction)
                        }
                    }
                }
                val installed = ModelCatalog.resolveInstalledFile(modelsRoot, entry)
                    ?: return@withLock Result.failure(IllegalStateException("${entry.name} is not installed locally."))
                if (!installed.isFile) {
                    return@withLock Result.failure(
                        IllegalStateException("${entry.name} uses a legacy directory layout; re-import it as a single file."),
                    )
                }
                val computed = sha256OfFile(installed)
                when (val sidecarState = ModelCatalog.inspectSha256Sidecar(installed)) {
                    is ModelCatalog.SidecarReadResult.Corrupt -> {
                        unloadModelIfActive(modelId, "Corrupt checksum sidecar for $modelId")
                        Result.failure(
                            IllegalStateException(
                                "Integrity check failed: stored checksum sidecar for ${entry.name} is corrupted or unreadable. Re-import the model file.",
                            ),
                        )
                    }
                    is ModelCatalog.SidecarReadResult.Valid -> {
                        if (sidecarState.sha256 != computed) {
                            unloadModelIfActive(modelId, "Integrity check failed for $modelId")
                            Result.failure(
                                IllegalStateException(
                                    "Integrity check failed: stored SHA-256 ${sidecarState.sha256.take(12)}… does not match on-disk ${computed.take(12)}…. Re-import the model file.",
                                ),
                            )
                        } else {
                            Result.success(computed)
                        }
                    }
                    is ModelCatalog.SidecarReadResult.Missing -> {
                        writeSha256SidecarAtomically(installed, computed)
                        inferenceMutex.withLock { syncCatalogLocked() }
                        Result.success(computed)
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    private fun ensureModelUnloadedLocked(modelId: String, reason: String): Boolean {
        if (!flushPendingUnloadLocked()) return false
        if (governor.activeModelId == modelId) {
            val epoch = governor.unloadActive(
                reason = reason,
                notifyCallback = false,
            )!!
            val closed = closeAllProvidersLocked(epoch)
            syncCatalogLocked()
            if (!closed) return false
        }
        return flushPendingUnloadLocked()
    }

    private suspend fun unloadModelIfActive(modelId: String, reason: String) {
        inferenceMutex.withLock {
            ensureModelUnloadedLocked(modelId, reason)
        }
    }

    override suspend fun removeLocalModel(modelId: String): Result<Unit> = withContext(ioDispatcher) {
        val entry = ModelCatalog.findEntry(modelId)
            ?: return@withContext Result.failure(IllegalArgumentException("Unknown model slot: $modelId"))
        if (entry.isBuiltInSystemService) {
            return@withContext Result.failure(
                IllegalArgumentException("${entry.name} is a built-in system service and cannot be removed."),
            )
        }
        modelStorageMutex.withLock {
            inferenceMutex.withLock {
                try {
                    if (!ensureModelUnloadedLocked(modelId, "Removed local model $modelId")) {
                        return@withLock Result.failure(
                            IllegalStateException("Could not unload active model $modelId before modifying storage."),
                        )
                    }
                    val canonical = ModelCatalog.canonicalFile(modelsRoot, entry)
                    if (canonical != null) {
                        deleteBackupOrThrow(backupFileFor(canonical))
                        deletePathAndSidecar(canonical)
                    }
                    val legacy = ModelCatalog.legacyFile(modelsRoot, entry)
                    if (legacy != null && legacy != canonical) {
                        deletePathAndSidecar(legacy)
                    }
                    syncCatalogLocked()
                    Result.success(Unit)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    syncCatalogLocked()
                    Result.failure(e)
                }
            }
        }
    }

    private fun backupFileFor(targetFile: File): File =
        File(targetFile.parentFile, "${targetFile.name}.bak")

    private sealed interface BackupRecoveryAction {
        data object None : BackupRecoveryAction
        data object DeleteBackup : BackupRecoveryAction
        data object RestoreBackup : BackupRecoveryAction
        data class Fail(val error: IOException) : BackupRecoveryAction
    }

    private suspend fun recoverAllInterruptedBackupsSafely() {
        modelStorageMutex.withLock {
            ModelCatalog.cleanupRetiredModels(modelsRoot)
            ModelCatalog.canonicalModelEntries(modelsRoot).forEach { (modelId, targetFile) ->
                targetFile.parentFile?.let { sweepStaleTempFiles(it, targetFile.name) }
                if (!backupFileFor(targetFile).exists()) return@forEach
                try {
                    val action = planBackupRecovery(targetFile, deleteBackupIfUnmatched = false)
                    if (action != BackupRecoveryAction.None) {
                        inferenceMutex.withLock {
                            applyBackupRecoveryLocked(modelId, targetFile, action)
                        }
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: IOException) {
                }
            }
        }
    }

    private suspend fun planBackupRecovery(
        targetFile: File,
        deleteBackupIfUnmatched: Boolean,
    ): BackupRecoveryAction {
        val backup = backupFileFor(targetFile)
        if (!backup.exists()) return BackupRecoveryAction.None
        val sidecarState = ModelCatalog.inspectSha256Sidecar(targetFile)
        if (!targetFile.exists()) {
            return when (sidecarState) {
                is ModelCatalog.SidecarReadResult.Valid -> {
                    when {
                        backup.isFile && sha256OfFile(backup) == sidecarState.sha256 ->
                            BackupRecoveryAction.RestoreBackup
                        deleteBackupIfUnmatched -> BackupRecoveryAction.DeleteBackup
                        else -> BackupRecoveryAction.Fail(
                            IOException("Interrupted model backup for ${targetFile.name} does not match stored checksum; re-import the model file."),
                        )
                    }
                }
                is ModelCatalog.SidecarReadResult.Missing -> {
                    when {
                        backup.isFile -> BackupRecoveryAction.RestoreBackup
                        deleteBackupIfUnmatched -> BackupRecoveryAction.DeleteBackup
                        else -> BackupRecoveryAction.Fail(
                            IOException("Interrupted model backup for ${targetFile.name} is not a regular file; re-import the model file."),
                        )
                    }
                }
                is ModelCatalog.SidecarReadResult.Corrupt -> {
                    if (deleteBackupIfUnmatched) {
                        BackupRecoveryAction.DeleteBackup
                    } else {
                        BackupRecoveryAction.Fail(
                            IOException("Corrupt checksum sidecar found during backup recovery for ${targetFile.name}; re-import the model file."),
                        )
                    }
                }
            }
        }
        if (sidecarState is ModelCatalog.SidecarReadResult.Valid) {
            if (targetFile.isFile && sha256OfFile(targetFile) == sidecarState.sha256) {
                return BackupRecoveryAction.DeleteBackup
            }
            if (backup.isFile && sha256OfFile(backup) == sidecarState.sha256) {
                return BackupRecoveryAction.RestoreBackup
            }
        }
        return if (deleteBackupIfUnmatched) {
            BackupRecoveryAction.DeleteBackup
        } else {
            BackupRecoveryAction.Fail(
                IOException("Interrupted model replacement detected for ${targetFile.name}; re-import the model file."),
            )
        }
    }

    private fun applyBackupRecoveryLocked(
        modelId: String,
        targetFile: File,
        action: BackupRecoveryAction,
    ) {
        val backup = backupFileFor(targetFile)
        when (action) {
            BackupRecoveryAction.None -> return
            BackupRecoveryAction.DeleteBackup -> deleteBackupOrThrow(backup)
            BackupRecoveryAction.RestoreBackup -> {
                if (!ensureModelUnloadedLocked(modelId, "Recovering interrupted backup for $modelId")) {
                    throw IOException("Could not unload active model $modelId before recovering backup.")
                }
                moveFile(backup, targetFile)
                syncCatalogLocked()
            }
            is BackupRecoveryAction.Fail -> throw action.error
        }
    }

    private fun deleteBackupOrThrow(backup: File) {
        if (!backup.delete() && backup.exists()) {
            throw IOException("Failed to delete model backup: ${backup.name}")
        }
    }

    private suspend fun sha256OfFile(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(STREAM_BUFFER_BYTES)
        FileInputStream(file).use { input ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = input.read(buffer)
                if (read == -1) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().toHexStringLower()
    }

    private fun writeTempSha256Sidecar(sidecar: File, sha256: String): File {
        val parentDir = sidecar.parentFile
            ?: throw IOException("Missing sidecar parent directory for ${sidecar.name}")
        val tempSidecar = File.createTempFile("${sidecar.name}.", ".tmp", parentDir)
        try {
            FileOutputStream(tempSidecar).use { output ->
                output.write(sha256.toByteArray(Charsets.UTF_8))
                output.flush()
                output.fd.sync()
            }
            return tempSidecar
        } catch (e: Exception) {
            tempSidecar.delete()
            throw e
        }
    }

    private fun writeSha256SidecarAtomically(targetFile: File, sha256: String) {
        val sidecar = ModelCatalog.sha256SidecarFile(targetFile)
        val tempSidecar = writeTempSha256Sidecar(sidecar, sha256)
        try {
            moveFileAtomically(tempSidecar, sidecar)
        } finally {
            tempSidecar.delete()
        }
    }

    private fun sweepStaleTempFiles(parentDir: File, baseName: String) {
        val prefix = "$baseName."
        parentDir.listFiles()?.forEach { candidate ->
            if (candidate.isFile && candidate.name.endsWith(".tmp") && candidate.name.startsWith(prefix)) {
                candidate.delete()
            }
        }
    }

    private fun deletePathAndSidecar(path: File) {
        if (path.exists()) {
            val deleted = if (path.isDirectory) path.deleteRecursively() else path.delete()
            if (!deleted) {
                throw IOException("Failed to delete model file: ${path.name}")
            }
        }
        val sidecar = ModelCatalog.sha256SidecarFile(path)
        if (sidecar.exists() && !sidecar.delete()) {
            throw IOException("Failed to delete checksum sidecar: ${sidecar.name}")
        }
    }

    private fun ByteArray.toHexStringLower(): String {
        val hex = CharArray(size * 2)
        for (i in indices) {
            val v = this[i].toInt() and 0xFF
            hex[i * 2] = HEX_CHARS[v ushr 4]
            hex[i * 2 + 1] = HEX_CHARS[v and 0x0F]
        }
        return String(hex)
    }

    private companion object {
        const val STREAM_BUFFER_BYTES = 64 * 1024
        const val DEFAULT_MAX_MODEL_IMPORT_BYTES = 4L * 1024L * 1024L * 1024L
        val HEX_CHARS = "0123456789abcdef".toCharArray()
    }

    private fun abortIfTrimmedLocked(expectedEpoch: Long): Boolean {
        if (governor.unloadEpoch == expectedEpoch) return false
        closeAllProvidersLocked()
        syncCatalogLocked()
        return true
    }

    private suspend fun tryGenerate(prompt: String): Pair<String, AiBackendType>? = inferenceMutex.withLock {
        if (!flushPendingUnloadLocked()) return@withLock null
        val preference = preferencesRepository.currentOrDefault().aiEnginePreference
        if (preference == AiEnginePreference.RULE_BASED) return@withLock null

        val entryEpoch = governor.unloadEpoch
        val tryNano = preference == AiEnginePreference.AUTO || preference == AiEnginePreference.MLKIT_GEMINI_NANO
        if (tryNano) {
            val nanoAvailable = isPromptAvailableSafely()
            if (abortIfTrimmedLocked(entryEpoch)) return@withLock null
            if (nanoAvailable) {
                val text = promptProvider.generate(prompt)
                if (abortIfTrimmedLocked(entryEpoch)) return@withLock null
                if (text != null) {
                    return@withLock text to AiBackendType.MLKIT_GEMINI_NANO
                }
            }
        }
        val tryLiteRt = preference == AiEnginePreference.AUTO || preference == AiEnginePreference.LITERT_LOCAL
        if (!tryLiteRt) return@withLock null
        val localSpec = liteRtAdapter.findDownloadedModel(_modelCatalog.value) ?: return@withLock null
        if (governor.evaluateLoad(localSpec) is LoadDecision.Allowed) {
            val currentActiveModelId = governor.activeModelId
            if (abortIfTrimmedLocked(entryEpoch)) return@withLock null
            val startEpoch = if (currentActiveModelId != null && currentActiveModelId != localSpec.id) {
                val switchEpoch = governor.unloadActive(
                    reason = "Switched local model",
                    notifyCallback = false,
                    expectedUnloadEpoch = entryEpoch,
                )
                if (switchEpoch == null) {
                    closeAllProvidersLocked()
                    syncCatalogLocked()
                    return@withLock null
                }
                if (!closeAllProvidersLocked(switchEpoch)) {
                    syncCatalogLocked()
                    return@withLock null
                }
                syncCatalogLocked()
                if (abortIfTrimmedLocked(switchEpoch)) return@withLock null
                switchEpoch
            } else {
                entryEpoch
            }
            val text = liteRtAdapter.generate(localSpec, prompt)
            if (abortIfTrimmedLocked(startEpoch)) return@withLock null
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
