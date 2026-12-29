package com.deutschpath.core.ai

import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.model.AiBackendType
import com.deutschpath.core.model.AiEnginePreference
import com.deutschpath.core.model.AiModelSpec
import com.deutschpath.core.model.GrammaticalGender
import com.deutschpath.core.model.UserPreferences
import com.deutschpath.core.model.VocabEntry
import java.nio.file.Files
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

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
            )

            val result = engine.correctSentence("Ich ist müde.")
            assertEquals(0, nanoCalls)
            assertEquals(AiBackendType.OFFLINE_RULE_BASED, result.backendUsed)
            assertTrue(result.corrected.contains("Ich bin"))
        } finally {
            tempRoot.deleteRecursively()
        }
    }
}
