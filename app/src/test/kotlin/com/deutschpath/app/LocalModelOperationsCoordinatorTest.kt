package com.deutschpath.app

import android.net.Uri
import com.deutschpath.app.ui.profile.LocalModelOperationsCoordinator
import com.deutschpath.core.domain.repository.LocalAiTutorEngine
import com.deutschpath.core.model.AiBackendType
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
import com.deutschpath.core.model.RoleplayMessage
import com.deutschpath.core.model.RoleplayScenario
import com.deutschpath.core.model.TutorCorrectionResult
import com.deutschpath.core.model.VocabEntry
import java.io.ByteArrayInputStream
import java.io.InputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LocalModelOperationsCoordinatorTest {

    private class FakeLocalModelEngine : LocalAiTutorEngine {
        var importCalls = 0
        var verifyCalls = 0
        var removeCalls = 0
        var importGate: CompletableDeferred<Result<ModelImportResult>>? = null
        var verifyResult: Result<String> = Result.success("a".repeat(64))
        var removeException: RuntimeException? = null

        override val capabilities: StateFlow<DeviceAiCapabilities> = MutableStateFlow(
            DeviceAiCapabilities(
                totalRamMb = 6144,
                availableRamMb = 3000,
                safeModelBudgetMb = 2048,
                isLowRamDevice = false,
                aiCoreAvailable = false,
                activeBackend = AiBackendType.OFFLINE_RULE_BASED,
            ),
        )
        override val modelCatalog: StateFlow<List<AiModelSpec>> = MutableStateFlow(emptyList())

        override suspend fun importLocalModel(
            modelId: String,
            sourceFileName: String?,
            openInputStream: () -> InputStream?,
            expectedSha256: String?,
        ): Result<ModelImportResult> {
            importCalls++
            openInputStream()?.close()
            return importGate?.await() ?: Result.success(
                ModelImportResult(
                    spec = AiModelSpec(
                        id = modelId,
                        name = "Test Model",
                        kind = AiModelKind.LLM,
                        quantization = "Q4_K_M",
                        estimatedSizeMb = 760,
                        estimatedPeakRamMb = 1150,
                        minRecommendedDeviceRamMb = 4096,
                        notes = "test",
                        isDownloaded = true,
                    ),
                    sha256 = "b".repeat(64),
                    bytesWritten = 128L,
                ),
            )
        }

        override suspend fun verifyLocalModelIntegrity(modelId: String): Result<String> {
            verifyCalls++
            return verifyResult
        }

        override suspend fun removeLocalModel(modelId: String): Result<Unit> {
            removeCalls++
            removeException?.let { throw it }
            return Result.success(Unit)
        }

        override suspend fun correctSentence(input: String): TutorCorrectionResult =
            error("unused")
        override suspend fun generateExample(vocab: VocabEntry): String = error("unused")
        override suspend fun replyToRoleplay(
            scenario: RoleplayScenario,
            userMessage: String,
            history: List<RoleplayMessage>,
        ): RoleplayMessage = error("unused")
        override suspend fun generateCallReply(
            persona: CallPersona,
            topicId: String,
            userMessage: String,
            history: List<CallTurn>,
            memoryFacts: List<LearnerMemoryFact>,
        ): CallTurn? = null
        override suspend fun explainAnswer(
            exercise: Exercise,
            userAnswer: String,
            isCorrect: Boolean,
        ): AnswerExplanation? = null
        override fun roleplayScenarios(): List<RoleplayScenario> = emptyList()
        override suspend fun unloadActiveModel(reason: String) = Unit
        override suspend fun refreshCapabilities() = Unit
    }

    @Test
    fun `compareAndSet drops overlapping operations and resets busyModelId on completion`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val engine = FakeLocalModelEngine()
        val gate = CompletableDeferred<Result<ModelImportResult>>()
        engine.importGate = gate
        val coordinator = LocalModelOperationsCoordinator.createForTest(
            aiTutorEngine = engine,
            openInputStream = { ByteArrayInputStream("abc".toByteArray()) },
            resolveDisplayName = { "model.gguf" },
            dispatcher = dispatcher,
        )

        coordinator.importModelFromUri("llama32_1b_q4", Uri.parse("content://test/model.gguf"))
        assertEquals("llama32_1b_q4", coordinator.busyModelId.value)

        coordinator.verifyModel("gemma4_e2b_q4")
        coordinator.removeModel("qwen25_15b_q4")
        assertEquals("llama32_1b_q4", coordinator.busyModelId.value)

        dispatcher.scheduler.runCurrent()
        assertEquals("llama32_1b_q4", coordinator.busyModelId.value)
        assertEquals(1, engine.importCalls)
        assertEquals(0, engine.verifyCalls)
        assertEquals(0, engine.removeCalls)

        coordinator.verifyModel("gemma4_e2b_q4")
        coordinator.removeModel("qwen25_15b_q4")
        dispatcher.scheduler.runCurrent()
        assertEquals("llama32_1b_q4", coordinator.busyModelId.value)
        assertEquals(0, engine.verifyCalls)
        assertEquals(0, engine.removeCalls)

        gate.complete(
            Result.success(
                ModelImportResult(
                    spec = AiModelSpec(
                        id = "llama32_1b_q4",
                        name = "Llama 3.2 1B",
                        kind = AiModelKind.LLM,
                        quantization = "Q4_K_M",
                        estimatedSizeMb = 760,
                        estimatedPeakRamMb = 1150,
                        minRecommendedDeviceRamMb = 4096,
                        notes = "test",
                        isDownloaded = true,
                    ),
                    sha256 = "c".repeat(64),
                    bytesWritten = 3L,
                ),
            ),
        )
        advanceUntilIdle()

        assertNull(coordinator.busyModelId.value)
        assertTrue(coordinator.status.value!!.message.contains("Imported Llama 3.2 1B"))
    }

    @Test
    fun `busyModelId resets on failure and uncaught exceptions`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val engine = FakeLocalModelEngine()
        engine.verifyResult = Result.failure(IllegalStateException("checksum mismatch"))
        val coordinator = LocalModelOperationsCoordinator.createForTest(
            aiTutorEngine = engine,
            openInputStream = { throw IllegalStateException("stream exploded") },
            resolveDisplayName = { "broken.gguf" },
            dispatcher = dispatcher,
        )

        coordinator.verifyModel("llama32_1b_q4")
        advanceUntilIdle()
        assertNull(coordinator.busyModelId.value)
        assertEquals("The model file did not pass the check. Import it again.", coordinator.status.value!!.message)
        assertFalse(coordinator.status.value!!.message.contains("checksum mismatch"))

        coordinator.importModelFromUri("llama32_1b_q4", Uri.parse("content://test/broken.gguf"))
        advanceUntilIdle()
        assertNull(coordinator.busyModelId.value)
        assertEquals("The model was not imported. Try again.", coordinator.status.value!!.message)
        assertFalse(coordinator.status.value!!.message.contains("stream exploded"))

        engine.removeException = IllegalStateException("disk busy")
        coordinator.removeModel("llama32_1b_q4")
        advanceUntilIdle()
        assertNull(coordinator.busyModelId.value)
        assertEquals("The model was not removed. Close anything that uses it, then try again.", coordinator.status.value!!.message)
        assertFalse(coordinator.status.value!!.message.contains("disk busy"))
    }

    @Test
    fun `nextStatusEvent produces strictly monotonic sequence numbers across sources`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val engine = FakeLocalModelEngine()
        val coordinator = LocalModelOperationsCoordinator.createForTest(
            aiTutorEngine = engine,
            dispatcher = dispatcher,
        )

        val localFirst = coordinator.nextStatusEvent("local-first")
        coordinator.verifyModel("llama32_1b_q4")
        advanceUntilIdle()
        val modelDone = coordinator.status.value!!
        val localLast = coordinator.nextStatusEvent("local-last")

        assertTrue(localFirst.seq < modelDone.seq)
        assertTrue(modelDone.seq < localLast.seq)
        assertEquals(localLast, listOf(localFirst, modelDone, localLast).maxByOrNull { it.seq })
    }

    @Test
    fun `verifyModel failure on local STT model triggers onLocalSttModelChanged`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val engine = FakeLocalModelEngine()
        engine.verifyResult = Result.failure(IllegalStateException("corrupt"))
        var sttChangedCalls = 0
        val coordinator = LocalModelOperationsCoordinator.createForTest(
            aiTutorEngine = engine,
            onLocalSttModelChanged = { sttChangedCalls++ },
            dispatcher = dispatcher,
        )

        coordinator.verifyModel(LocalSttModelPaths.TINY_ASR_MODEL_ID)
        advanceUntilIdle()
        assertEquals(1, sttChangedCalls)
        assertEquals("The model file did not pass the check. Import it again.", coordinator.status.value!!.message)
        assertFalse(coordinator.status.value!!.message.contains("corrupt"))

        engine.removeException = IllegalStateException("sidecar delete failed")
        coordinator.removeModel(LocalSttModelPaths.TINY_ASR_MODEL_ID)
        advanceUntilIdle()
        assertEquals(2, sttChangedCalls)
    }
}
