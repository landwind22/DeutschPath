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
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
            val availablePrompt = object : OnDevicePromptProvider {
                override suspend fun isAvailable(): Boolean = true
                override suspend fun generate(prompt: String): String = "Tip: ok"
                override fun close() {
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
            assertEquals(AiBackendType.OFFLINE_RULE_BASED, engine.capabilities.value.activeBackend)
            assertEquals(null, engine.capabilities.value.activeModelId)
            assertTrue(engine.modelCatalog.value.none { it.isActive })

            prefsRepo.update { it.copy(aiEnginePreference = AiEnginePreference.AUTO) }
            runCurrent()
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
                override fun unload() = Unit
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
            assertEquals(AiBackendType.MLKIT_GEMINI_NANO, engine.capabilities.value.activeBackend)
            assertEquals(0, closeCalls)

            engine.refreshCapabilities()
            runCurrent()
            assertEquals(AiBackendType.OFFLINE_RULE_BASED, engine.capabilities.value.activeBackend)
            assertEquals(null, engine.capabilities.value.activeModelId)
            assertTrue(engine.modelCatalog.value.none { it.isActive })
            assertTrue("Expected trim unload callback to close client", closeCalls > 0)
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
                id = "qwen_15b_q4",
                name = "Qwen 1.5B",
                kind = AiModelKind.LLM,
                quantization = "Q4_K_M",
                estimatedSizeMb = 950,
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
            val engine = LocalAiTutorEngineImpl(
                modelsRoot = tempRoot,
                governor = governor,
                promptProvider = availablePrompt,
                liteRtAdapter = racingLiteRt,
                preferencesRepository = prefsRepo,
                ioDispatcher = StandardTestDispatcher(testScheduler),
                scope = backgroundScope,
            )

            runCurrent()
            val result = engine.correctSentence("Ich ist müde.")
            runCurrent()
            assertEquals(AiBackendType.OFFLINE_RULE_BASED, result.backendUsed)
            assertEquals(AiBackendType.OFFLINE_RULE_BASED, engine.capabilities.value.activeBackend)
            assertEquals(null, engine.capabilities.value.activeModelId)
            assertTrue("Expected Gemini Nano client to close", closeCalls > 0)
            assertTrue("Expected LiteRT adapter to unload", unloadCalls > 0)
        } finally {
            tempRoot.deleteRecursively()
        }
    }
}
