package com.deutschpath.core.ai

import android.content.ComponentCallbacks2
import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.model.AiBackendType
import com.deutschpath.core.model.AiEnginePreference
import com.deutschpath.core.model.AiModelKind
import com.deutschpath.core.model.AiModelSpec
import com.deutschpath.core.model.GrammaticalGender
import com.deutschpath.core.model.UserPreferences
import com.deutschpath.core.model.VocabEntry
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LocalAiTutorEngineFallbackTest {
    @Test
    fun `falls back seamlessly to rule based German tutor when AICore and LiteRT are absent`() = runTest {
        val tempRoot = Files.createTempDirectory("dp-models-test").toFile()
        try {
            val unavailablePrompt = object : OnDevicePromptProvider {
                override suspend fun isAvailable(): Boolean = false
                override suspend fun generate(prompt: String): String? = null
                override fun close() = Unit
            }
            val noLocalAdapter = object : LiteRtLocalModelAdapter {
                override fun findDownloadedModel(specs: List<AiModelSpec>): AiModelSpec? = null
                override suspend fun generate(spec: AiModelSpec, prompt: String): String? = null
                override fun unload() = Unit
            }
            val probe = object : DeviceMemoryProbe {
                override fun snapshot() = MemorySnapshot(6144, 3000, false)
            }
            val governor = ModelMemoryGovernor(probe)
            val prefsRepo = object : UserPreferencesRepository {
                private val state = MutableStateFlow(UserPreferences())
                override fun observePreferences(): Flow<UserPreferences> = state
                override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
                    state.value = transform(state.value)
                }
            }
            val engine = LocalAiTutorEngineImpl(
                modelsRoot = tempRoot,
                governor = governor,
                promptProvider = unavailablePrompt,
                liteRtAdapter = noLocalAdapter,
                preferencesRepository = prefsRepo,
                ioDispatcher = StandardTestDispatcher(testScheduler),
                scope = backgroundScope,
            )

            engine.refreshCapabilities()
            assertEquals(AiBackendType.OFFLINE_RULE_BASED, engine.capabilities.value.activeBackend)
            assertFalse(engine.capabilities.value.aiCoreAvailable)

            val correction = engine.correctSentence("Ich habe nicht ein Apfel.")
            assertFalse(correction.isCorrect)
            assertTrue(correction.corrected.contains("keinen"))
            assertEquals(AiBackendType.OFFLINE_RULE_BASED, correction.backendUsed)

            val example = engine.generateExample(
                VocabEntry(
                    id = "v1",
                    unitId = "u1",
                    german = "Kaffee",
                    article = GrammaticalGender.DER,
                    english = "coffee",
                    ipa = "[ˈkafe]",
                    partOfSpeech = "noun",
                    exampleGerman = "",
                    exampleEnglish = "",
                ),
            )
            assertTrue(example.contains("Kaffee"))

            val cafe = engine.roleplayScenarios().first { it.id == "cafe_order" }
            val reply = engine.replyToRoleplay(cafe, "Ich möchte ein Kaffee, bitte.", emptyList())
            assertFalse(reply.isUser)
            assertTrue(reply.text.isNotBlank())
            assertEquals(AiBackendType.OFFLINE_RULE_BASED, reply.backendUsed)
            assertTrue(reply.correction?.corrected?.contains("einen Kaffee") == true)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `rule based preference bypasses available Gemini Nano provider`() = runTest {
        val tempRoot = Files.createTempDirectory("dp-pref-test").toFile()
        try {
            var nanoCalls = 0
            val availablePrompt = object : OnDevicePromptProvider {
                override suspend fun isAvailable(): Boolean = true
                override suspend fun generate(prompt: String): String {
                    nanoCalls++
                    return "Tip: from Gemini Nano"
                }
                override fun close() = Unit
            }
            val noLocalAdapter = object : LiteRtLocalModelAdapter {
                override fun findDownloadedModel(specs: List<AiModelSpec>): AiModelSpec? = null
                override suspend fun generate(spec: AiModelSpec, prompt: String): String? = null
                override fun unload() = Unit
            }
            val prefsFlow = MutableStateFlow(UserPreferences(aiEnginePreference = AiEnginePreference.RULE_BASED))
            val prefsRepo = object : UserPreferencesRepository {
                override fun observePreferences(): Flow<UserPreferences> = prefsFlow
                override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
                    prefsFlow.value = transform(prefsFlow.value)
                }
            }
            val governor = ModelMemoryGovernor(
                object : DeviceMemoryProbe {
                    override fun snapshot() = MemorySnapshot(6144, 3000, false)
                },
            )
            val engine = LocalAiTutorEngineImpl(
                modelsRoot = tempRoot,
                governor = governor,
                promptProvider = availablePrompt,
                liteRtAdapter = noLocalAdapter,
                preferencesRepository = prefsRepo,
                ioDispatcher = StandardTestDispatcher(testScheduler),
                scope = backgroundScope,
            )

            val result = engine.correctSentence("Ich ist müde.")
            assertEquals(0, nanoCalls)
            assertEquals(AiBackendType.OFFLINE_RULE_BASED, result.backendUsed)
            assertTrue(result.corrected.contains("Ich bin"))
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `reactive preference observer updates capabilities and model catalog without manual refresh`() = runTest {
        val tempRoot = Files.createTempDirectory("dp-caps-pref-test").toFile()
        try {
            var closeCalls = 0
            var clientOpen = false
            val availablePrompt = object : OnDevicePromptProvider {
                override suspend fun isAvailable(): Boolean {
                    clientOpen = true
                    return true
                }
                override suspend fun generate(prompt: String): String = "Tip: ok"
                override fun close() {
                    clientOpen = false
                    closeCalls++
                }
            }
            val noLocalAdapter = object : LiteRtLocalModelAdapter {
                override fun findDownloadedModel(specs: List<AiModelSpec>): AiModelSpec? = null
                override suspend fun generate(spec: AiModelSpec, prompt: String): String? = null
                override fun unload() = Unit
            }
            val prefsFlow = MutableStateFlow(UserPreferences(aiEnginePreference = AiEnginePreference.RULE_BASED))
            val prefsRepo = object : UserPreferencesRepository {
                override fun observePreferences(): Flow<UserPreferences> = prefsFlow
                override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
                    prefsFlow.value = transform(prefsFlow.value)
                }
            }
            val governor = ModelMemoryGovernor(
                object : DeviceMemoryProbe {
                    override fun snapshot() = MemorySnapshot(6144, 3000, false)
                },
            )
            val engine = LocalAiTutorEngineImpl(
                modelsRoot = tempRoot,
                governor = governor,
                promptProvider = availablePrompt,
                liteRtAdapter = noLocalAdapter,
                preferencesRepository = prefsRepo,
                ioDispatcher = StandardTestDispatcher(testScheduler),
                scope = backgroundScope,
            )

            runCurrent()
            assertTrue("Expected init collector to refresh aiCoreAvailable", engine.capabilities.value.aiCoreAvailable)
            assertFalse("Expected Gemini Nano client to be closed in RULE_BASED mode", clientOpen)
            assertEquals(AiBackendType.OFFLINE_RULE_BASED, engine.capabilities.value.activeBackend)
            assertEquals(null, engine.capabilities.value.activeModelId)
            assertTrue(engine.modelCatalog.value.none { it.isActive })

            prefsRepo.update { it.copy(aiEnginePreference = AiEnginePreference.AUTO) }
            runCurrent()
            assertTrue("Expected Gemini Nano client to stay open in AUTO mode", clientOpen)
            assertEquals(AiBackendType.MLKIT_GEMINI_NANO, engine.capabilities.value.activeBackend)
            assertEquals("gemini_nano_aicore", engine.capabilities.value.activeModelId)
            assertTrue(engine.modelCatalog.value.any { it.id == "gemini_nano_aicore" && it.isActive })

            val closeCallsBeforeSwitch = closeCalls
            prefsRepo.update { it.copy(aiEnginePreference = AiEnginePreference.RULE_BASED) }
            runCurrent()
            assertTrue(
                "Expected Gemini Nano client to close on AUTO -> RULE_BASED",
                closeCalls > closeCallsBeforeSwitch,
            )
            assertFalse("Expected Gemini Nano client to stay closed after AUTO -> RULE_BASED", clientOpen)
            assertEquals(AiBackendType.OFFLINE_RULE_BASED, engine.capabilities.value.activeBackend)
            assertEquals(null, engine.capabilities.value.activeModelId)
            assertTrue(engine.modelCatalog.value.none { it.isActive })
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `reactive preference observer recovers after post-emission IOException and keeps observing`() = runTest {
        val tempRoot = Files.createTempDirectory("dp-caps-retry-test").toFile()
        try {
            val availablePrompt = object : OnDevicePromptProvider {
                override suspend fun isAvailable(): Boolean = true
                override suspend fun generate(prompt: String): String = "Tip: ok"
                override fun close() = Unit
            }
            val noLocalAdapter = object : LiteRtLocalModelAdapter {
                override fun findDownloadedModel(specs: List<AiModelSpec>): AiModelSpec? = null
                override suspend fun generate(spec: AiModelSpec, prompt: String): String? = null
                override fun unload() = Unit
            }
            val prefsFlow = MutableStateFlow(UserPreferences(aiEnginePreference = AiEnginePreference.RULE_BASED))
            var subscriptions = 0
            val flakyPrefsRepo = object : UserPreferencesRepository {
                override fun observePreferences(): Flow<UserPreferences> = flow {
                    subscriptions++
                    if (subscriptions == 1) {
                        emit(prefsFlow.value)
                        throw IOException("transient")
                    }
                    prefsFlow.collect { emit(it) }
                }

                override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
                    prefsFlow.value = transform(prefsFlow.value)
                }
            }
            val governor = ModelMemoryGovernor(
                object : DeviceMemoryProbe {
                    override fun snapshot() = MemorySnapshot(6144, 3000, false)
                },
            )
            val engine = LocalAiTutorEngineImpl(
                modelsRoot = tempRoot,
                governor = governor,
                promptProvider = availablePrompt,
                liteRtAdapter = noLocalAdapter,
                preferencesRepository = flakyPrefsRepo,
                ioDispatcher = StandardTestDispatcher(testScheduler),
                scope = backgroundScope,
            )

            runCurrent()
            assertEquals(1, subscriptions)
            assertEquals(AiBackendType.MLKIT_GEMINI_NANO, engine.capabilities.value.activeBackend)
            assertTrue(engine.modelCatalog.value.any { it.id == "gemini_nano_aicore" && it.isActive })

            advanceTimeBy(1_000L)
            runCurrent()
            assertEquals(2, subscriptions)
            assertEquals(AiBackendType.OFFLINE_RULE_BASED, engine.capabilities.value.activeBackend)
            assertEquals(null, engine.capabilities.value.activeModelId)
            assertTrue(engine.modelCatalog.value.none { it.isActive })

            prefsFlow.value = UserPreferences(aiEnginePreference = AiEnginePreference.AUTO)
            runCurrent()
            assertEquals(AiBackendType.MLKIT_GEMINI_NANO, engine.capabilities.value.activeBackend)
            assertEquals("gemini_nano_aicore", engine.capabilities.value.activeModelId)
            assertTrue(engine.modelCatalog.value.any { it.id == "gemini_nano_aicore" && it.isActive })
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `concurrent trim unload during refreshCapabilities is not overwritten and closes client`() = runTest {
        val tempRoot = Files.createTempDirectory("dp-caps-trim-race-test").toFile()
        try {
            var isAvailableCalls = 0
            var closeCalls = 0
            var unloadCalls = 0
            lateinit var governor: ModelMemoryGovernor
            val availablePrompt = object : OnDevicePromptProvider {
                override suspend fun isAvailable(): Boolean {
                    isAvailableCalls++
                    if (isAvailableCalls == 2) {
                        governor.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
                    }
                    return true
                }

                override suspend fun generate(prompt: String): String = "Tip: ok"
                override fun close() {
                    closeCalls++
                }
            }
            val noLocalAdapter = object : LiteRtLocalModelAdapter {
                override fun findDownloadedModel(specs: List<AiModelSpec>): AiModelSpec? = null
                override suspend fun generate(spec: AiModelSpec, prompt: String): String? = null
                override fun unload() {
                    unloadCalls++
                }
            }
            val prefsFlow = MutableStateFlow(UserPreferences(aiEnginePreference = AiEnginePreference.AUTO))
            val prefsRepo = object : UserPreferencesRepository {
                override fun observePreferences(): Flow<UserPreferences> = prefsFlow
                override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
                    prefsFlow.value = transform(prefsFlow.value)
                }
            }
            governor = ModelMemoryGovernor(
                object : DeviceMemoryProbe {
                    override fun snapshot() = MemorySnapshot(6144, 3000, false)
                },
            )
            val callbackDispatcher = StandardTestDispatcher()
            val callbackScope = CoroutineScope(SupervisorJob() + callbackDispatcher)
            val engine = LocalAiTutorEngineImpl(
                modelsRoot = tempRoot,
                governor = governor,
                promptProvider = availablePrompt,
                liteRtAdapter = noLocalAdapter,
                preferencesRepository = prefsRepo,
                ioDispatcher = StandardTestDispatcher(testScheduler),
                scope = callbackScope,
            )

            try {
                callbackDispatcher.scheduler.runCurrent()
                assertEquals(AiBackendType.MLKIT_GEMINI_NANO, engine.capabilities.value.activeBackend)
                assertEquals("gemini_nano_aicore", engine.capabilities.value.activeModelId)
                assertTrue(engine.modelCatalog.value.any { it.id == "gemini_nano_aicore" && it.isActive })
                assertEquals(null, engine.capabilities.value.lastMemoryTrimReason)
                assertEquals(0, closeCalls)
                assertEquals(0, unloadCalls)

                engine.refreshCapabilities()
                assertEquals(AiBackendType.OFFLINE_RULE_BASED, engine.capabilities.value.activeBackend)
                assertEquals(null, engine.capabilities.value.activeModelId)
                assertTrue(engine.modelCatalog.value.none { it.isActive })
                assertEquals("System memory pressure (trim level 20)", engine.capabilities.value.lastMemoryTrimReason)
                assertEquals(1, closeCalls)
                assertEquals(1, unloadCalls)

                callbackDispatcher.scheduler.runCurrent()
                assertEquals(AiBackendType.OFFLINE_RULE_BASED, engine.capabilities.value.activeBackend)
                assertEquals(null, engine.capabilities.value.activeModelId)
                assertTrue(engine.modelCatalog.value.none { it.isActive })
                assertEquals("System memory pressure (trim level 20)", engine.capabilities.value.lastMemoryTrimReason)
                assertEquals(1, closeCalls)
                assertEquals(1, unloadCalls)
            } finally {
                callbackScope.cancel()
            }
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `trim unload during LiteRT generate closes both providers and falls back cleanly`() = runTest {
        val tempRoot = Files.createTempDirectory("dp-litert-trim-race-test").toFile()
        try {
            var closeCalls = 0
            var unloadCalls = 0
            lateinit var governor: ModelMemoryGovernor
            val availablePrompt = object : OnDevicePromptProvider {
                override suspend fun isAvailable(): Boolean = true
                override suspend fun generate(prompt: String): String? = null
                override fun close() {
                    closeCalls++
                }
            }
            val localSpec = AiModelSpec(
                id = "qwen25_15b_q4",
                name = "Qwen 2.5 1.5B",
                kind = AiModelKind.LLM,
                quantization = "Q4_K_M",
                estimatedSizeMb = 980,
                estimatedPeakRamMb = 1420,
                minRecommendedDeviceRamMb = 6144,
                notes = "",
                isDownloaded = true,
            )
            val racingLiteRt = object : LiteRtLocalModelAdapter {
                override fun findDownloadedModel(specs: List<AiModelSpec>): AiModelSpec = localSpec
                override suspend fun generate(spec: AiModelSpec, prompt: String): String {
                    governor.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
                    return "Tip: from LiteRT"
                }

                override fun unload() {
                    unloadCalls++
                }
            }
            val prefsFlow = MutableStateFlow(UserPreferences(aiEnginePreference = AiEnginePreference.AUTO))
            val prefsRepo = object : UserPreferencesRepository {
                override fun observePreferences(): Flow<UserPreferences> = prefsFlow
                override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
                    prefsFlow.value = transform(prefsFlow.value)
                }
            }
            governor = ModelMemoryGovernor(
                object : DeviceMemoryProbe {
                    override fun snapshot() = MemorySnapshot(6144, 3000, false)
                },
            )
            val callbackDispatcher = StandardTestDispatcher()
            val callbackScope = CoroutineScope(SupervisorJob() + callbackDispatcher)
            val engine = LocalAiTutorEngineImpl(
                modelsRoot = tempRoot,
                governor = governor,
                promptProvider = availablePrompt,
                liteRtAdapter = racingLiteRt,
                preferencesRepository = prefsRepo,
                ioDispatcher = StandardTestDispatcher(testScheduler),
                scope = callbackScope,
            )

            try {
                callbackDispatcher.scheduler.runCurrent()
                assertEquals(AiBackendType.MLKIT_GEMINI_NANO, engine.capabilities.value.activeBackend)
                assertEquals("gemini_nano_aicore", engine.capabilities.value.activeModelId)
                assertTrue(engine.modelCatalog.value.any { it.id == "gemini_nano_aicore" && it.isActive })
                assertEquals(null, engine.capabilities.value.lastMemoryTrimReason)
                assertEquals(0, closeCalls)
                assertEquals(0, unloadCalls)

                val result = engine.correctSentence("Ich ist müde.")
                assertEquals(AiBackendType.OFFLINE_RULE_BASED, result.backendUsed)
                assertEquals(AiBackendType.OFFLINE_RULE_BASED, engine.capabilities.value.activeBackend)
                assertEquals(null, engine.capabilities.value.activeModelId)
                assertTrue(engine.modelCatalog.value.none { it.isActive })
                assertEquals("System memory pressure (trim level 20)", engine.capabilities.value.lastMemoryTrimReason)
                assertEquals(1, closeCalls)
                assertEquals(1, unloadCalls)

                callbackDispatcher.scheduler.runCurrent()
                assertEquals(AiBackendType.OFFLINE_RULE_BASED, engine.capabilities.value.activeBackend)
                assertEquals(null, engine.capabilities.value.activeModelId)
                assertTrue(engine.modelCatalog.value.none { it.isActive })
                assertEquals("System memory pressure (trim level 20)", engine.capabilities.value.lastMemoryTrimReason)
                assertEquals(1, closeCalls)
                assertEquals(1, unloadCalls)
            } finally {
                callbackScope.cancel()
            }
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `trim unload during Gemini Nano generate aborts LiteRT fallthrough and closes both providers`() = runTest {
        val tempRoot = Files.createTempDirectory("dp-nano-trim-race-test").toFile()
        try {
            var closeCalls = 0
            var unloadCalls = 0
            var liteRtGenerateCalls = 0
            lateinit var governor: ModelMemoryGovernor
            val availablePrompt = object : OnDevicePromptProvider {
                override suspend fun isAvailable(): Boolean = true
                override suspend fun generate(prompt: String): String? {
                    governor.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
                    return null
                }

                override fun close() {
                    closeCalls++
                }
            }
            val localSpec = AiModelSpec(
                id = "qwen25_15b_q4",
                name = "Qwen 2.5 1.5B",
                kind = AiModelKind.LLM,
                quantization = "Q4_K_M",
                estimatedSizeMb = 980,
                estimatedPeakRamMb = 1420,
                minRecommendedDeviceRamMb = 6144,
                notes = "",
                isDownloaded = true,
            )
            val liteRtAdapter = object : LiteRtLocalModelAdapter {
                override fun findDownloadedModel(specs: List<AiModelSpec>): AiModelSpec = localSpec
                override suspend fun generate(spec: AiModelSpec, prompt: String): String {
                    liteRtGenerateCalls++
                    return "Tip: from LiteRT"
                }

                override fun unload() {
                    unloadCalls++
                }
            }
            val prefsFlow = MutableStateFlow(UserPreferences(aiEnginePreference = AiEnginePreference.AUTO))
            val prefsRepo = object : UserPreferencesRepository {
                override fun observePreferences(): Flow<UserPreferences> = prefsFlow
                override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
                    prefsFlow.value = transform(prefsFlow.value)
                }
            }
            governor = ModelMemoryGovernor(
                object : DeviceMemoryProbe {
                    override fun snapshot() = MemorySnapshot(6144, 3000, false)
                },
            )
            val callbackDispatcher = StandardTestDispatcher()
            val callbackScope = CoroutineScope(SupervisorJob() + callbackDispatcher)
            val engine = LocalAiTutorEngineImpl(
                modelsRoot = tempRoot,
                governor = governor,
                promptProvider = availablePrompt,
                liteRtAdapter = liteRtAdapter,
                preferencesRepository = prefsRepo,
                ioDispatcher = StandardTestDispatcher(testScheduler),
                scope = callbackScope,
            )

            try {
                callbackDispatcher.scheduler.runCurrent()
                assertEquals(AiBackendType.MLKIT_GEMINI_NANO, engine.capabilities.value.activeBackend)
                assertEquals("gemini_nano_aicore", engine.capabilities.value.activeModelId)
                assertTrue(engine.modelCatalog.value.any { it.id == "gemini_nano_aicore" && it.isActive })
                assertEquals(null, engine.capabilities.value.lastMemoryTrimReason)
                assertEquals(0, closeCalls)
                assertEquals(0, unloadCalls)
                assertEquals(0, liteRtGenerateCalls)

                val result = engine.correctSentence("Ich ist müde.")
                assertEquals(AiBackendType.OFFLINE_RULE_BASED, result.backendUsed)
                assertEquals(0, liteRtGenerateCalls)
                assertEquals(AiBackendType.OFFLINE_RULE_BASED, engine.capabilities.value.activeBackend)
                assertEquals(null, engine.capabilities.value.activeModelId)
                assertTrue(engine.modelCatalog.value.none { it.isActive })
                assertEquals("System memory pressure (trim level 20)", engine.capabilities.value.lastMemoryTrimReason)
                assertEquals(1, closeCalls)
                assertEquals(1, unloadCalls)

                callbackDispatcher.scheduler.runCurrent()
                assertEquals(AiBackendType.OFFLINE_RULE_BASED, engine.capabilities.value.activeBackend)
                assertEquals(null, engine.capabilities.value.activeModelId)
                assertTrue(engine.modelCatalog.value.none { it.isActive })
                assertEquals("System memory pressure (trim level 20)", engine.capabilities.value.lastMemoryTrimReason)
                assertEquals(1, closeCalls)
                assertEquals(1, unloadCalls)
            } finally {
                callbackScope.cancel()
            }
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `unloadActiveModel still unloads LiteRT and clears catalog when promptProvider close throws`() = runTest {
        val tempRoot = Files.createTempDirectory("dp-close-throws-test").toFile()
        try {
            var unloadCalls = 0
            val throwingPrompt = object : OnDevicePromptProvider {
                override suspend fun isAvailable(): Boolean = true
                override suspend fun generate(prompt: String): String = "Tip: ok"
                override fun close() {
                    throw IllegalStateException("IPC dead")
                }
            }
            val liteRtAdapter = object : LiteRtLocalModelAdapter {
                override fun findDownloadedModel(specs: List<AiModelSpec>): AiModelSpec? = null
                override suspend fun generate(spec: AiModelSpec, prompt: String): String? = null
                override fun unload() {
                    unloadCalls++
                }
            }
            val prefsFlow = MutableStateFlow(UserPreferences(aiEnginePreference = AiEnginePreference.AUTO))
            val prefsRepo = object : UserPreferencesRepository {
                override fun observePreferences(): Flow<UserPreferences> = prefsFlow
                override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
                    prefsFlow.value = transform(prefsFlow.value)
                }
            }
            val governor = ModelMemoryGovernor(
                object : DeviceMemoryProbe {
                    override fun snapshot() = MemorySnapshot(6144, 3000, false)
                },
            )
            val engine = LocalAiTutorEngineImpl(
                modelsRoot = tempRoot,
                governor = governor,
                promptProvider = throwingPrompt,
                liteRtAdapter = liteRtAdapter,
                preferencesRepository = prefsRepo,
                ioDispatcher = StandardTestDispatcher(testScheduler),
                scope = backgroundScope,
            )

            runCurrent()
            assertEquals(AiBackendType.MLKIT_GEMINI_NANO, engine.capabilities.value.activeBackend)

            engine.unloadActiveModel("Manual release")
            assertEquals(1, unloadCalls)
            assertEquals(AiBackendType.OFFLINE_RULE_BASED, engine.capabilities.value.activeBackend)
            assertEquals(null, engine.capabilities.value.activeModelId)
            assertTrue(engine.modelCatalog.value.none { it.isActive })
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `trim unload during null LiteRT generate from rule-based state still closes both providers`() = runTest {
        val tempRoot = Files.createTempDirectory("dp-litert-null-trim-test").toFile()
        try {
            var closeCalls = 0
            var unloadCalls = 0
            lateinit var governor: ModelMemoryGovernor
            val availablePrompt = object : OnDevicePromptProvider {
                override suspend fun isAvailable(): Boolean = true
                override suspend fun generate(prompt: String): String? = null
                override fun close() {
                    closeCalls++
                }
            }
            val localSpec = AiModelSpec(
                id = "qwen25_15b_q4",
                name = "Qwen 2.5 1.5B",
                kind = AiModelKind.LLM,
                quantization = "Q4_K_M",
                estimatedSizeMb = 980,
                estimatedPeakRamMb = 1420,
                minRecommendedDeviceRamMb = 6144,
                notes = "",
                isDownloaded = true,
            )
            val racingLiteRt = object : LiteRtLocalModelAdapter {
                override fun findDownloadedModel(specs: List<AiModelSpec>): AiModelSpec = localSpec
                override suspend fun generate(spec: AiModelSpec, prompt: String): String? {
                    governor.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
                    return null
                }

                override fun unload() {
                    unloadCalls++
                }
            }
            val prefsFlow = MutableStateFlow(UserPreferences(aiEnginePreference = AiEnginePreference.LITERT_LOCAL))
            val prefsRepo = object : UserPreferencesRepository {
                override fun observePreferences(): Flow<UserPreferences> = prefsFlow
                override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
                    prefsFlow.value = transform(prefsFlow.value)
                }
            }
            governor = ModelMemoryGovernor(
                object : DeviceMemoryProbe {
                    override fun snapshot() = MemorySnapshot(6144, 3000, false)
                },
            )
            val callbackDispatcher = StandardTestDispatcher()
            val callbackScope = CoroutineScope(SupervisorJob() + callbackDispatcher)
            val engine = LocalAiTutorEngineImpl(
                modelsRoot = tempRoot,
                governor = governor,
                promptProvider = availablePrompt,
                liteRtAdapter = racingLiteRt,
                preferencesRepository = prefsRepo,
                ioDispatcher = StandardTestDispatcher(testScheduler),
                scope = callbackScope,
            )

            try {
                callbackDispatcher.scheduler.runCurrent()
                assertEquals(AiBackendType.OFFLINE_RULE_BASED, engine.capabilities.value.activeBackend)
                assertEquals(null, engine.capabilities.value.activeModelId)
                assertTrue(engine.modelCatalog.value.none { it.isActive })
                assertEquals(null, engine.capabilities.value.lastMemoryTrimReason)
                assertEquals(1, closeCalls)
                assertEquals(0, unloadCalls)

                val result = engine.correctSentence("Ich ist müde.")
                assertEquals(AiBackendType.OFFLINE_RULE_BASED, result.backendUsed)
                assertEquals(AiBackendType.OFFLINE_RULE_BASED, engine.capabilities.value.activeBackend)
                assertEquals(null, engine.capabilities.value.activeModelId)
                assertTrue(engine.modelCatalog.value.none { it.isActive })
                assertEquals("System memory pressure (trim level 20)", engine.capabilities.value.lastMemoryTrimReason)
                assertEquals(2, closeCalls)
                assertEquals(1, unloadCalls)

                callbackDispatcher.scheduler.runCurrent()
                assertEquals(AiBackendType.OFFLINE_RULE_BASED, engine.capabilities.value.activeBackend)
                assertEquals(null, engine.capabilities.value.activeModelId)
                assertTrue(engine.modelCatalog.value.none { it.isActive })
                assertEquals("System memory pressure (trim level 20)", engine.capabilities.value.lastMemoryTrimReason)
                assertEquals(2, closeCalls)
                assertEquals(1, unloadCalls)
            } finally {
                callbackScope.cancel()
            }
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `failed promptProvider close leaves handledUnloadEpoch open for queued trim retry`() = runTest {
        val tempRoot = Files.createTempDirectory("dp-close-retry-test").toFile()
        try {
            var closeAttempts = 0
            var unloadCalls = 0
            var shouldThrow = true
            lateinit var governor: ModelMemoryGovernor
            val flakyPrompt = object : OnDevicePromptProvider {
                override suspend fun isAvailable(): Boolean = true
                override suspend fun generate(prompt: String): String? {
                    governor.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
                    return null
                }

                override fun close() {
                    closeAttempts++
                    if (shouldThrow) {
                        throw IllegalStateException("IPC dead")
                    }
                }
            }
            val liteRtAdapter = object : LiteRtLocalModelAdapter {
                override fun findDownloadedModel(specs: List<AiModelSpec>): AiModelSpec? = null
                override suspend fun generate(spec: AiModelSpec, prompt: String): String? = null
                override fun unload() {
                    unloadCalls++
                }
            }
            val prefsFlow = MutableStateFlow(UserPreferences(aiEnginePreference = AiEnginePreference.AUTO))
            val prefsRepo = object : UserPreferencesRepository {
                override fun observePreferences(): Flow<UserPreferences> = prefsFlow
                override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
                    prefsFlow.value = transform(prefsFlow.value)
                }
            }
            governor = ModelMemoryGovernor(
                object : DeviceMemoryProbe {
                    override fun snapshot() = MemorySnapshot(6144, 3000, false)
                },
            )
            val callbackDispatcher = StandardTestDispatcher()
            val callbackScope = CoroutineScope(SupervisorJob() + callbackDispatcher)
            val engine = LocalAiTutorEngineImpl(
                modelsRoot = tempRoot,
                governor = governor,
                promptProvider = flakyPrompt,
                liteRtAdapter = liteRtAdapter,
                preferencesRepository = prefsRepo,
                ioDispatcher = StandardTestDispatcher(testScheduler),
                scope = callbackScope,
            )

            try {
                callbackDispatcher.scheduler.runCurrent()
                assertEquals(AiBackendType.MLKIT_GEMINI_NANO, engine.capabilities.value.activeBackend)
                assertEquals("gemini_nano_aicore", engine.capabilities.value.activeModelId)
                assertTrue(engine.modelCatalog.value.any { it.id == "gemini_nano_aicore" && it.isActive })
                assertEquals(null, engine.capabilities.value.lastMemoryTrimReason)
                assertEquals(0, closeAttempts)
                assertEquals(0, unloadCalls)

                val result = engine.correctSentence("Ich ist müde.")
                assertEquals(AiBackendType.OFFLINE_RULE_BASED, result.backendUsed)
                assertEquals(1, closeAttempts)
                assertEquals(1, unloadCalls)
                assertEquals(AiBackendType.OFFLINE_RULE_BASED, engine.capabilities.value.activeBackend)
                assertEquals(null, engine.capabilities.value.activeModelId)
                assertTrue(engine.modelCatalog.value.none { it.isActive })
                assertEquals("System memory pressure (trim level 20)", engine.capabilities.value.lastMemoryTrimReason)

                shouldThrow = false
                callbackDispatcher.scheduler.runCurrent()
                assertEquals(2, closeAttempts)
                assertEquals(2, unloadCalls)
                assertEquals(AiBackendType.OFFLINE_RULE_BASED, engine.capabilities.value.activeBackend)
                assertEquals(null, engine.capabilities.value.activeModelId)
                assertTrue(engine.modelCatalog.value.none { it.isActive })
                assertEquals("System memory pressure (trim level 20)", engine.capabilities.value.lastMemoryTrimReason)
            } finally {
                callbackScope.cancel()
            }
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `switching local LiteRT models succeeds normally and aborts when trim races during switch`() = runTest {
        val tempRoot = Files.createTempDirectory("dp-litert-switch-test").toFile()
        try {
            val specA = AiModelSpec(
                id = "llama32_1b_q4",
                name = "Llama 3.2 1B",
                kind = AiModelKind.LLM,
                quantization = "Q4_K_M",
                estimatedSizeMb = 760,
                estimatedPeakRamMb = 1150,
                minRecommendedDeviceRamMb = 4096,
                notes = "",
                isDownloaded = true,
            )
            val specB = AiModelSpec(
                id = "qwen25_15b_q4",
                name = "Qwen 2.5 1.5B",
                kind = AiModelKind.LLM,
                quantization = "Q4_K_M",
                estimatedSizeMb = 980,
                estimatedPeakRamMb = 1420,
                minRecommendedDeviceRamMb = 6144,
                notes = "",
                isDownloaded = true,
            )
            val specC = AiModelSpec(
                id = "gemma4_e2b_q4",
                name = "Gemma 4 E2B",
                kind = AiModelKind.LLM,
                quantization = "Q4_K_M / LiteRT",
                estimatedSizeMb = 1480,
                estimatedPeakRamMb = 1850,
                minRecommendedDeviceRamMb = 6144,
                notes = "",
                isDownloaded = true,
            )
            var selectedSpec = specA
            var unloadCalls = 0
            var specCGenerateCalls = 0
            var triggerTrimOnUnload = false
            lateinit var governor: ModelMemoryGovernor
            val unavailablePrompt = object : OnDevicePromptProvider {
                override suspend fun isAvailable(): Boolean = false
                override suspend fun generate(prompt: String): String? = null
                override fun close() = Unit
            }
            val switchingAdapter = object : LiteRtLocalModelAdapter {
                override fun findDownloadedModel(specs: List<AiModelSpec>): AiModelSpec = selectedSpec
                override suspend fun generate(spec: AiModelSpec, prompt: String): String {
                    if (spec.id == specC.id) {
                        specCGenerateCalls++
                    }
                    return "Tip: from ${spec.id}"
                }

                override fun unload() {
                    unloadCalls++
                    if (triggerTrimOnUnload) {
                        triggerTrimOnUnload = false
                        governor.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
                    }
                }
            }
            val prefsFlow = MutableStateFlow(UserPreferences(aiEnginePreference = AiEnginePreference.LITERT_LOCAL))
            val prefsRepo = object : UserPreferencesRepository {
                override fun observePreferences(): Flow<UserPreferences> = prefsFlow
                override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
                    prefsFlow.value = transform(prefsFlow.value)
                }
            }
            governor = ModelMemoryGovernor(
                object : DeviceMemoryProbe {
                    override fun snapshot() = MemorySnapshot(6144, 3000, false)
                },
            )
            val callbackDispatcher = StandardTestDispatcher()
            val callbackScope = CoroutineScope(SupervisorJob() + callbackDispatcher)
            val engine = LocalAiTutorEngineImpl(
                modelsRoot = tempRoot,
                governor = governor,
                promptProvider = unavailablePrompt,
                liteRtAdapter = switchingAdapter,
                preferencesRepository = prefsRepo,
                ioDispatcher = StandardTestDispatcher(testScheduler),
                scope = callbackScope,
            )

            try {
                callbackDispatcher.scheduler.runCurrent()
                assertEquals(AiBackendType.OFFLINE_RULE_BASED, engine.capabilities.value.activeBackend)
                assertEquals(null, engine.capabilities.value.activeModelId)
                assertTrue(engine.modelCatalog.value.none { it.isActive })
                assertEquals(null, engine.capabilities.value.lastMemoryTrimReason)
                assertEquals(0, unloadCalls)

                val first = engine.correctSentence("Ich ist müde.")
                assertEquals(AiBackendType.LITERT_LOCAL, first.backendUsed)
                assertEquals(AiBackendType.LITERT_LOCAL, engine.capabilities.value.activeBackend)
                assertEquals("llama32_1b_q4", engine.capabilities.value.activeModelId)
                assertTrue(engine.modelCatalog.value.any { it.id == "llama32_1b_q4" && it.isActive })
                assertEquals(null, engine.capabilities.value.lastMemoryTrimReason)
                assertEquals(0, unloadCalls)

                selectedSpec = specB
                val second = engine.correctSentence("Ich ist müde.")
                assertEquals(1, unloadCalls)
                assertEquals(AiBackendType.LITERT_LOCAL, second.backendUsed)
                assertEquals(AiBackendType.LITERT_LOCAL, engine.capabilities.value.activeBackend)
                assertEquals("qwen25_15b_q4", engine.capabilities.value.activeModelId)
                assertTrue(engine.modelCatalog.value.any { it.id == "qwen25_15b_q4" && it.isActive })
                assertEquals(null, engine.capabilities.value.lastMemoryTrimReason)

                selectedSpec = specC
                triggerTrimOnUnload = true
                val third = engine.correctSentence("Ich ist müde.")
                assertEquals(0, specCGenerateCalls)
                assertEquals(AiBackendType.OFFLINE_RULE_BASED, third.backendUsed)
                assertEquals(AiBackendType.OFFLINE_RULE_BASED, engine.capabilities.value.activeBackend)
                assertEquals(null, engine.capabilities.value.activeModelId)
                assertTrue(engine.modelCatalog.value.none { it.isActive })
                assertEquals("System memory pressure (trim level 20)", engine.capabilities.value.lastMemoryTrimReason)
                assertEquals(3, unloadCalls)

                callbackDispatcher.scheduler.runCurrent()
                assertEquals(3, unloadCalls)
                assertEquals(AiBackendType.OFFLINE_RULE_BASED, engine.capabilities.value.activeBackend)
                assertEquals(null, engine.capabilities.value.activeModelId)
                assertTrue(engine.modelCatalog.value.none { it.isActive })
                assertEquals("System memory pressure (trim level 20)", engine.capabilities.value.lastMemoryTrimReason)
            } finally {
                callbackScope.cancel()
            }
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `trim racing between evaluateLoad and switch unloadActive aborts switch without overwriting trim reason`() = runTest {
        val tempRoot = Files.createTempDirectory("dp-switch-toctou-test").toFile()
        try {
            val specA = AiModelSpec(
                id = "llama32_1b_q4",
                name = "Llama 3.2 1B",
                kind = AiModelKind.LLM,
                quantization = "Q4_K_M",
                estimatedSizeMb = 760,
                estimatedPeakRamMb = 1150,
                minRecommendedDeviceRamMb = 4096,
                notes = "",
                isDownloaded = true,
            )
            val specB = AiModelSpec(
                id = "qwen25_15b_q4",
                name = "Qwen 2.5 1.5B",
                kind = AiModelKind.LLM,
                quantization = "Q4_K_M",
                estimatedSizeMb = 980,
                estimatedPeakRamMb = 1420,
                minRecommendedDeviceRamMb = 6144,
                notes = "",
                isDownloaded = true,
            )
            var selectedSpec = specA
            var unloadCalls = 0
            var specBGenerateCalls = 0
            var armed = false
            var snapshotsDuringSwitch = 0
            lateinit var governor: ModelMemoryGovernor
            val unavailablePrompt = object : OnDevicePromptProvider {
                override suspend fun isAvailable(): Boolean = false
                override suspend fun generate(prompt: String): String? = null
                override fun close() = Unit
            }
            val switchingAdapter = object : LiteRtLocalModelAdapter {
                override fun findDownloadedModel(specs: List<AiModelSpec>): AiModelSpec = selectedSpec
                override suspend fun generate(spec: AiModelSpec, prompt: String): String {
                    if (spec.id == specB.id) {
                        specBGenerateCalls++
                    }
                    return "Tip: from ${spec.id}"
                }

                override fun unload() {
                    unloadCalls++
                }
            }
            val prefsFlow = MutableStateFlow(UserPreferences(aiEnginePreference = AiEnginePreference.LITERT_LOCAL))
            val prefsRepo = object : UserPreferencesRepository {
                override fun observePreferences(): Flow<UserPreferences> = prefsFlow
                override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
                    prefsFlow.value = transform(prefsFlow.value)
                }
            }
            governor = ModelMemoryGovernor(
                object : DeviceMemoryProbe {
                    override fun snapshot(): MemorySnapshot {
                        if (armed) {
                            snapshotsDuringSwitch++
                            if (snapshotsDuringSwitch == 2) {
                                armed = false
                                governor.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
                            }
                        }
                        return MemorySnapshot(6144, 3000, false)
                    }
                },
            )
            val callbackDispatcher = StandardTestDispatcher()
            val callbackScope = CoroutineScope(SupervisorJob() + callbackDispatcher)
            val engine = LocalAiTutorEngineImpl(
                modelsRoot = tempRoot,
                governor = governor,
                promptProvider = unavailablePrompt,
                liteRtAdapter = switchingAdapter,
                preferencesRepository = prefsRepo,
                ioDispatcher = StandardTestDispatcher(testScheduler),
                scope = callbackScope,
            )

            try {
                callbackDispatcher.scheduler.runCurrent()
                assertEquals(AiBackendType.OFFLINE_RULE_BASED, engine.capabilities.value.activeBackend)
                assertEquals(null, engine.capabilities.value.activeModelId)
                assertTrue(engine.modelCatalog.value.none { it.isActive })
                assertEquals(null, engine.capabilities.value.lastMemoryTrimReason)
                assertEquals(0, unloadCalls)

                val first = engine.correctSentence("Ich ist müde.")
                assertEquals(AiBackendType.LITERT_LOCAL, first.backendUsed)
                assertEquals(AiBackendType.LITERT_LOCAL, engine.capabilities.value.activeBackend)
                assertEquals("llama32_1b_q4", engine.capabilities.value.activeModelId)
                assertTrue(engine.modelCatalog.value.any { it.id == "llama32_1b_q4" && it.isActive })
                assertEquals(null, engine.capabilities.value.lastMemoryTrimReason)
                assertEquals(0, unloadCalls)

                selectedSpec = specB
                armed = true
                val second = engine.correctSentence("Ich ist müde.")
                assertEquals(0, specBGenerateCalls)
                assertEquals(AiBackendType.OFFLINE_RULE_BASED, second.backendUsed)
                assertEquals(AiBackendType.OFFLINE_RULE_BASED, engine.capabilities.value.activeBackend)
                assertEquals(null, engine.capabilities.value.activeModelId)
                assertTrue(engine.modelCatalog.value.none { it.isActive })
                assertEquals("System memory pressure (trim level 20)", engine.capabilities.value.lastMemoryTrimReason)
                assertEquals(1L, governor.unloadEpoch)
                assertEquals(1, unloadCalls)

                callbackDispatcher.scheduler.runCurrent()
                assertEquals(0, specBGenerateCalls)
                assertEquals(AiBackendType.OFFLINE_RULE_BASED, engine.capabilities.value.activeBackend)
                assertEquals(null, engine.capabilities.value.activeModelId)
                assertTrue(engine.modelCatalog.value.none { it.isActive })
                assertEquals("System memory pressure (trim level 20)", engine.capabilities.value.lastMemoryTrimReason)
                assertEquals(1L, governor.unloadEpoch)
                assertEquals(1, unloadCalls)
            } finally {
                callbackScope.cancel()
            }
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `queued trim callback losing mutex race does not tear down newly activated model`() = runTest {
        val tempRoot = Files.createTempDirectory("dp-queued-callback-race-test").toFile()
        try {
            var closeCalls = 0
            var unloadCalls = 0
            var clientOpen = false
            val availablePrompt = object : OnDevicePromptProvider {
                override suspend fun isAvailable(): Boolean {
                    clientOpen = true
                    return true
                }

                override suspend fun generate(prompt: String): String = "Tip: ok"
                override fun close() {
                    clientOpen = false
                    closeCalls++
                }
            }
            val liteRtAdapter = object : LiteRtLocalModelAdapter {
                override fun findDownloadedModel(specs: List<AiModelSpec>): AiModelSpec? = null
                override suspend fun generate(spec: AiModelSpec, prompt: String): String? = null
                override fun unload() {
                    unloadCalls++
                }
            }
            val prefsFlow = MutableStateFlow(UserPreferences(aiEnginePreference = AiEnginePreference.AUTO))
            val prefsRepo = object : UserPreferencesRepository {
                override fun observePreferences(): Flow<UserPreferences> = prefsFlow
                override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
                    prefsFlow.value = transform(prefsFlow.value)
                }
            }
            val governor = ModelMemoryGovernor(
                object : DeviceMemoryProbe {
                    override fun snapshot() = MemorySnapshot(6144, 3000, false)
                },
            )
            val callbackDispatcher = StandardTestDispatcher()
            val callbackScope = CoroutineScope(SupervisorJob() + callbackDispatcher)
            val engine = LocalAiTutorEngineImpl(
                modelsRoot = tempRoot,
                governor = governor,
                promptProvider = availablePrompt,
                liteRtAdapter = liteRtAdapter,
                preferencesRepository = prefsRepo,
                ioDispatcher = StandardTestDispatcher(testScheduler),
                scope = callbackScope,
            )

            try {
                callbackDispatcher.scheduler.runCurrent()
                assertEquals(AiBackendType.MLKIT_GEMINI_NANO, engine.capabilities.value.activeBackend)
                assertEquals("gemini_nano_aicore", engine.capabilities.value.activeModelId)
                assertTrue(engine.modelCatalog.value.any { it.id == "gemini_nano_aicore" && it.isActive })
                assertEquals(null, engine.capabilities.value.lastMemoryTrimReason)
                assertTrue(clientOpen)
                assertEquals(0, closeCalls)
                assertEquals(0, unloadCalls)

                governor.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
                engine.refreshCapabilities()
                assertEquals(1, closeCalls)
                assertEquals(1, unloadCalls)
                assertTrue(clientOpen)
                assertEquals(AiBackendType.MLKIT_GEMINI_NANO, engine.capabilities.value.activeBackend)
                assertEquals("gemini_nano_aicore", engine.capabilities.value.activeModelId)
                assertEquals(null, engine.capabilities.value.lastMemoryTrimReason)
                assertTrue(engine.modelCatalog.value.any { it.id == "gemini_nano_aicore" && it.isActive })

                callbackDispatcher.scheduler.runCurrent()
                assertEquals(1, closeCalls)
                assertEquals(1, unloadCalls)
                assertTrue(clientOpen)
                assertEquals(AiBackendType.MLKIT_GEMINI_NANO, engine.capabilities.value.activeBackend)
                assertEquals("gemini_nano_aicore", engine.capabilities.value.activeModelId)
                assertEquals(null, engine.capabilities.value.lastMemoryTrimReason)
                assertTrue(engine.modelCatalog.value.any { it.id == "gemini_nano_aicore" && it.isActive })
            } finally {
                callbackScope.cancel()
            }
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `failed unload during LiteRT model switch aborts generation and blocks activation until flush succeeds`() = runTest {
        val tempRoot = Files.createTempDirectory("dp-switch-unload-fail-test").toFile()
        try {
            val specA = AiModelSpec(
                id = "llama32_1b_q4",
                name = "Llama 3.2 1B",
                kind = AiModelKind.LLM,
                quantization = "Q4_K_M",
                estimatedSizeMb = 760,
                estimatedPeakRamMb = 1150,
                minRecommendedDeviceRamMb = 4096,
                notes = "",
                isDownloaded = true,
            )
            val specB = AiModelSpec(
                id = "qwen25_15b_q4",
                name = "Qwen 2.5 1.5B",
                kind = AiModelKind.LLM,
                quantization = "Q4_K_M",
                estimatedSizeMb = 980,
                estimatedPeakRamMb = 1420,
                minRecommendedDeviceRamMb = 6144,
                notes = "",
                isDownloaded = true,
            )
            var selectedSpec = specA
            var unloadAttempts = 0
            var throwOnUnload = false
            var specBGenerateCalls = 0
            val unavailablePrompt = object : OnDevicePromptProvider {
                override suspend fun isAvailable(): Boolean = false
                override suspend fun generate(prompt: String): String? = null
                override fun close() = Unit
            }
            val flakySwitchAdapter = object : LiteRtLocalModelAdapter {
                override fun findDownloadedModel(specs: List<AiModelSpec>): AiModelSpec = selectedSpec
                override suspend fun generate(spec: AiModelSpec, prompt: String): String {
                    if (spec.id == specB.id) {
                        specBGenerateCalls++
                    }
                    return "Tip: from ${spec.id}"
                }

                override fun unload() {
                    unloadAttempts++
                    if (throwOnUnload) {
                        throw IllegalStateException("native unload failed")
                    }
                }
            }
            val prefsFlow = MutableStateFlow(UserPreferences(aiEnginePreference = AiEnginePreference.LITERT_LOCAL))
            val prefsRepo = object : UserPreferencesRepository {
                override fun observePreferences(): Flow<UserPreferences> = prefsFlow
                override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
                    prefsFlow.value = transform(prefsFlow.value)
                }
            }
            val governor = ModelMemoryGovernor(
                object : DeviceMemoryProbe {
                    override fun snapshot() = MemorySnapshot(6144, 3000, false)
                },
            )
            val callbackDispatcher = StandardTestDispatcher()
            val callbackScope = CoroutineScope(SupervisorJob() + callbackDispatcher)
            val engine = LocalAiTutorEngineImpl(
                modelsRoot = tempRoot,
                governor = governor,
                promptProvider = unavailablePrompt,
                liteRtAdapter = flakySwitchAdapter,
                preferencesRepository = prefsRepo,
                ioDispatcher = StandardTestDispatcher(testScheduler),
                scope = callbackScope,
            )

            try {
                callbackDispatcher.scheduler.runCurrent()
                val first = engine.correctSentence("Ich ist müde.")
                assertEquals(AiBackendType.LITERT_LOCAL, first.backendUsed)
                assertEquals("llama32_1b_q4", engine.capabilities.value.activeModelId)
                assertEquals(0, unloadAttempts)

                selectedSpec = specB
                throwOnUnload = true
                val second = engine.correctSentence("Ich ist müde.")
                assertEquals(0, specBGenerateCalls)
                assertEquals(AiBackendType.OFFLINE_RULE_BASED, second.backendUsed)
                assertEquals(AiBackendType.OFFLINE_RULE_BASED, engine.capabilities.value.activeBackend)
                assertEquals(null, engine.capabilities.value.activeModelId)
                assertTrue(engine.modelCatalog.value.none { it.isActive })
                assertEquals(1, unloadAttempts)

                val third = engine.correctSentence("Ich ist müde.")
                assertEquals(0, specBGenerateCalls)
                assertEquals(AiBackendType.OFFLINE_RULE_BASED, third.backendUsed)
                assertEquals(AiBackendType.OFFLINE_RULE_BASED, engine.capabilities.value.activeBackend)
                assertEquals(null, engine.capabilities.value.activeModelId)
                assertTrue(engine.modelCatalog.value.none { it.isActive })
                assertEquals(2, unloadAttempts)

                throwOnUnload = false
                val fourth = engine.correctSentence("Ich ist müde.")
                assertEquals(AiBackendType.LITERT_LOCAL, fourth.backendUsed)
                assertEquals(1, specBGenerateCalls)
                assertEquals(3, unloadAttempts)
                assertEquals(AiBackendType.LITERT_LOCAL, engine.capabilities.value.activeBackend)
                assertEquals("qwen25_15b_q4", engine.capabilities.value.activeModelId)
                assertTrue(engine.modelCatalog.value.any { it.id == "qwen25_15b_q4" && it.isActive })
                assertEquals(null, engine.capabilities.value.lastMemoryTrimReason)
            } finally {
                callbackScope.cancel()
            }
        } finally {
            tempRoot.deleteRecursively()
        }
    }
}
