package com.deutschpath.core.ai

import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.model.AiBackendType
import com.deutschpath.core.model.AiModelSpec
import com.deutschpath.core.model.TutorCorrectionResult
import com.deutschpath.core.model.UserPreferences
import java.nio.file.Files
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The model's sentence stands above the rules' result, so the prompt must keep the two from contradicting each other. */
class TutorPromptTest {
    private val prompts = mutableListOf<String>()

    private suspend fun TestScope.correct(sentence: String): TutorCorrectionResult {
        val modelsRoot = Files.createTempDirectory("dp-prompt-test").toFile()
        val engine = LocalAiTutorEngineImpl(
            modelsRoot = modelsRoot,
            governor = ModelMemoryGovernor(
                object : DeviceMemoryProbe {
                    override fun snapshot() = MemorySnapshot(6144, 3000, false)
                },
            ),
            promptProvider = object : OnDevicePromptProvider {
                override suspend fun isAvailable(): Boolean = true
                override suspend fun generate(prompt: String): String {
                    prompts += prompt
                    return "Tip: ok"
                }
                override fun close() = Unit
            },
            liteRtAdapter = object : LiteRtLocalModelAdapter {
                override fun findDownloadedModel(specs: List<AiModelSpec>): AiModelSpec? = null
                override suspend fun generate(spec: AiModelSpec, prompt: String): String? = null
                override fun unload() = Unit
            },
            preferencesRepository = object : UserPreferencesRepository {
                override fun observePreferences(): Flow<UserPreferences> = flowOf(UserPreferences())
                override suspend fun update(transform: (UserPreferences) -> UserPreferences) = Unit
            },
            ioDispatcher = StandardTestDispatcher(testScheduler),
            scope = backgroundScope,
        )
        return try {
            engine.correctSentence(sentence)
        } finally {
            modelsRoot.deleteRecursively()
        }
    }

    @Test
    fun `the model hears what the rules found and is asked to explain it`() = runTest {
        val result = correct("Ich ist müde.")

        assertEquals(AiBackendType.MLKIT_GEMINI_NANO, result.backendUsed)
        val prompt = prompts.single()
        assertTrue(prompt, result.issues.single().explanation in prompt)
        assertTrue(prompt, "\"Ich bin müde.\"" in prompt)
        assertTrue(prompt, "do not praise" in prompt)
    }

    @Test
    fun `the model may name another mistake only when it is sure, and never calls a sentence perfect`() = runTest {
        val result = correct("Ich bin müde.")

        assertTrue(result.isCorrect)
        val prompt = prompts.single()
        assertTrue(prompt, "only if you are sure" in prompt)
        assertTrue(prompt, "Never call the sentence perfect" in prompt)
        assertFalse(prompt, "praising" in prompt)
    }
}
