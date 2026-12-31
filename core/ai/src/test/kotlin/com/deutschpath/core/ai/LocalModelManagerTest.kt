package com.deutschpath.core.ai

import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.model.AiBackendType
import com.deutschpath.core.model.AiEnginePreference
import com.deutschpath.core.model.AiModelKind
import com.deutschpath.core.model.AiModelSpec
import com.deutschpath.core.model.DeviceAiCapabilities
import com.deutschpath.core.model.LocalSttModelPaths
import com.deutschpath.core.model.UserPreferences
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalModelManagerTest {

    private class InMemoryPrefsRepo(
        initial: UserPreferences = UserPreferences(),
    ) : UserPreferencesRepository {
        private val state = MutableStateFlow(initial)
        override fun observePreferences(): Flow<UserPreferences> = state
        override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
            state.value = transform(state.value)
        }
    }

    private class UnavailablePromptProvider : OnDevicePromptProvider {
        override suspend fun isAvailable(): Boolean = false
        override suspend fun generate(prompt: String): String? = null
        override fun close() = Unit
    }

    private class TrackingLiteRtAdapter : LiteRtLocalModelAdapter {
        var unloadCount: Int = 0
        var failUnload: Boolean = false

        override fun findDownloadedModel(specs: List<AiModelSpec>): AiModelSpec? =
            specs.firstOrNull { !it.isBuiltInSystemService && it.isDownloaded && it.kind == AiModelKind.LLM }

        override suspend fun generate(spec: AiModelSpec, prompt: String): String? = "Tip: Das sieht gut aus."

        override fun unload() {
            unloadCount++
            if (failUnload) {
                throw IOException("simulated unload failure")
            }
        }
    }

    private fun TestScope.createEngine(
        modelsRoot: File,
        memoryProbe: DeviceMemoryProbe = object : DeviceMemoryProbe {
            override fun snapshot() = MemorySnapshot(totalRamMb = 6144, availableRamMb = 3200, isLowRamDevice = false)
        },
        adapter: LiteRtLocalModelAdapter = TrackingLiteRtAdapter(),
        prefs: UserPreferences = UserPreferences(aiEnginePreference = AiEnginePreference.AUTO),
        maxModelImportBytes: Long = 4L * 1024L * 1024L * 1024L,
        moveFile: (File, File) -> Unit = { source, target ->
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        },
    ): LocalAiTutorEngineImpl {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val governor = ModelMemoryGovernor(memoryProbe = memoryProbe, dispatcher = dispatcher)
        return LocalAiTutorEngineImpl(
            modelsRoot = modelsRoot,
            governor = governor,
            promptProvider = UnavailablePromptProvider(),
            liteRtAdapter = adapter,
            preferencesRepository = InMemoryPrefsRepo(prefs),
            ioDispatcher = dispatcher,
            scope = backgroundScope,
            maxModelImportBytes = maxModelImportBytes,
            moveFile = moveFile,
        )
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun listTempFiles(root: File): List<File> =
        root.walkTopDown().filter { it.isFile && it.name.endsWith(".tmp") }.toList()

    @Test
    fun `an import killed halfway gives its space back on the next start`() = runTest {
        val tempRoot = Files.createTempDirectory("dp-model-mgr-sweep").toFile()
        try {
            val staleDir = File(tempRoot, "llm").apply { mkdirs() }
            File(staleDir, "gemma4_e2b_q4.litertlm.stale123.tmp").writeText("orphan")
            createEngine(tempRoot)
            testScheduler.runCurrent()
            assertTrue(listTempFiles(tempRoot).isEmpty())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `importLocalModel copies file atomically writes sidecar sweeps stale tmp and updates modelCatalog`() = runTest {
        val tempRoot = Files.createTempDirectory("dp-model-mgr-happy").toFile()
        try {
            val staleDir = File(tempRoot, "llm").apply { mkdirs() }
            File(staleDir, "gemma4_e2b_q4.litertlm.stale123.tmp").writeText("orphan")
            File(staleDir, "gemma4_e2b_q4.litertlm.sha256.stale456.tmp").writeText("orphan")

            val engine = createEngine(tempRoot)
            val payload = "gemma4-fake-weights-payload".toByteArray()
            val expectedSha = sha256Hex(payload)

            val result = engine.importLocalModel(
                modelId = "gemma4_e2b_q4",
                sourceFileName = "Gemma4.LITERTLM",
                openInputStream = { ByteArrayInputStream(payload) },
                expectedSha256 = expectedSha.uppercase(),
            )

            assertTrue(result.isSuccess)
            val imported = result.getOrThrow()
            assertEquals(expectedSha, imported.sha256)
            assertEquals(payload.size.toLong(), imported.bytesWritten)
            assertNull(imported.ramCheckWarning)

            val canonical = File(tempRoot, "llm/gemma4_e2b_q4.litertlm")
            val sidecar = File(tempRoot, "llm/gemma4_e2b_q4.litertlm.sha256")
            assertTrue(canonical.isFile)
            assertEquals(expectedSha, sidecar.readText().trim())
            assertTrue(listTempFiles(tempRoot).isEmpty())

            val catalogEntry = engine.modelCatalog.value.first { it.id == "gemma4_e2b_q4" }
            assertTrue(catalogEntry.isDownloaded)
            assertEquals(payload.size.toLong(), catalogEntry.installedSizeBytes)
            assertEquals(expectedSha, catalogEntry.installedSha256)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `importLocalModel rejects invalid or missing extensions without writing files`() = runTest {
        val tempRoot = Files.createTempDirectory("dp-model-mgr-ext").toFile()
        try {
            val engine = createEngine(tempRoot)
            val payload = "abc".toByteArray()

            assertTrue(
                engine.importLocalModel(
                    modelId = "gemma4_e2b_q4",
                    sourceFileName = "notes.txt",
                    openInputStream = { ByteArrayInputStream(payload) },
                ).isFailure,
            )
            assertTrue(
                engine.importLocalModel(
                    modelId = "piper_de_thorsten",
                    sourceFileName = "voice.gguf",
                    openInputStream = { ByteArrayInputStream(payload) },
                ).isFailure,
            )
            assertTrue(
                engine.importLocalModel(
                    modelId = "llama32_1b_q4",
                    sourceFileName = "weights",
                    openInputStream = { ByteArrayInputStream(payload) },
                ).isFailure,
            )

            assertFalse(File(tempRoot, "llm/gemma4_e2b_q4.litertlm").exists())
            assertFalse(File(tempRoot, "tts/de_DE-thorsten.onnx").exists())
            assertFalse(File(tempRoot, "llm/llama32_1b_q4.gguf").exists())
            assertTrue(listTempFiles(tempRoot).isEmpty())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `importLocalModel rejects empty stream and oversize stream cleanly`() = runTest {
        val tempRoot = Files.createTempDirectory("dp-model-mgr-size").toFile()
        try {
            val engine = createEngine(tempRoot, maxModelImportBytes = 1024L)

            val emptyResult = engine.importLocalModel(
                modelId = "llama32_1b_q4",
                sourceFileName = "model.gguf",
                openInputStream = { ByteArrayInputStream(ByteArray(0)) },
            )
            assertTrue(emptyResult.isFailure)
            assertTrue(emptyResult.exceptionOrNull()?.message?.contains("empty") == true)

            val oversizeResult = engine.importLocalModel(
                modelId = "llama32_1b_q4",
                sourceFileName = "model.gguf",
                openInputStream = { ByteArrayInputStream(ByteArray(2048) { 7 }) },
            )
            assertTrue(oversizeResult.isFailure)
            assertTrue(oversizeResult.exceptionOrNull()?.message?.contains("exceeds") == true)

            assertFalse(File(tempRoot, "llm/llama32_1b_q4.gguf").exists())
            assertTrue(listTempFiles(tempRoot).isEmpty())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `importLocalModel rejects malformed and mismatched sha256 without overwriting existing file`() = runTest {
        val tempRoot = Files.createTempDirectory("dp-model-mgr-sha").toFile()
        try {
            val engine = createEngine(tempRoot)
            val original = "original-valid-model".toByteArray()
            val originalSha = sha256Hex(original)
            assertTrue(
                engine.importLocalModel(
                    modelId = "qwen25_15b_q4",
                    sourceFileName = "qwen.gguf",
                    openInputStream = { ByteArrayInputStream(original) },
                    expectedSha256 = originalSha,
                ).isSuccess,
            )

            assertTrue(
                engine.importLocalModel(
                    modelId = "qwen25_15b_q4",
                    sourceFileName = "qwen.gguf",
                    openInputStream = { ByteArrayInputStream("new-data".toByteArray()) },
                    expectedSha256 = "not-a-valid-sha",
                ).isFailure,
            )

            val mismatched = engine.importLocalModel(
                modelId = "qwen25_15b_q4",
                sourceFileName = "qwen.gguf",
                openInputStream = { ByteArrayInputStream("new-data".toByteArray()) },
                expectedSha256 = "0".repeat(64),
            )
            assertTrue(mismatched.isFailure)
            assertTrue(mismatched.exceptionOrNull()?.message?.contains("mismatch") == true)

            val target = File(tempRoot, "llm/qwen25_15b_q4.gguf")
            assertEquals(original.toList(), target.readBytes().toList())
            assertEquals(originalSha, File(tempRoot, "llm/qwen25_15b_q4.gguf.sha256").readText().trim())
            assertTrue(listTempFiles(tempRoot).isEmpty())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `importLocalModel rethrows CancellationException and removes temp file`() = runTest {
        val tempRoot = Files.createTempDirectory("dp-model-mgr-cancel").toFile()
        try {
            val engine = createEngine(tempRoot)
            val cancellingStream = object : InputStream() {
                private var reads = 0
                override fun read(): Int = throw UnsupportedOperationException()
                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    reads++
                    if (reads == 1) {
                        b[off] = 42
                        return 1
                    }
                    throw CancellationException("caller cancelled")
                }
            }

            var caughtCancel = false
            try {
                engine.importLocalModel(
                    modelId = "llama32_1b_q4",
                    sourceFileName = "llama.gguf",
                    openInputStream = { cancellingStream },
                )
            } catch (_: CancellationException) {
                caughtCancel = true
            }

            assertTrue(caughtCancel)
            assertFalse(File(tempRoot, "llm/llama32_1b_q4.gguf").exists())
            assertTrue(listTempFiles(tempRoot).isEmpty())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `verifyLocalModelIntegrity detects intact, missing sidecar, tampered file, and corrupt sidecar`() = runTest {
        val tempRoot = Files.createTempDirectory("dp-model-mgr-verify").toFile()
        try {
            val adapter = TrackingLiteRtAdapter()
            val engine = createEngine(tempRoot, adapter = adapter)
            val manualFile = File(tempRoot, "llm/gemma4_e2b_q4.litertlm")
            val sidecar = File(tempRoot, "llm/gemma4_e2b_q4.litertlm.sha256")
            manualFile.parentFile?.mkdirs()
            val payload = "manually-placed-weights".toByteArray()
            manualFile.writeBytes(payload)
            val expectedSha = sha256Hex(payload)

            val firstVerify = engine.verifyLocalModelIntegrity("gemma4_e2b_q4")
            assertTrue(firstVerify.isSuccess)
            assertEquals(expectedSha, firstVerify.getOrThrow())
            assertEquals(expectedSha, sidecar.readText().trim())
            assertEquals(expectedSha, engine.modelCatalog.value.first { it.id == "gemma4_e2b_q4" }.installedSha256)

            engine.refreshCapabilities()
            engine.correctSentence("Ich trinke Kaffee.")
            assertEquals(AiBackendType.LITERT_LOCAL, engine.capabilities.value.activeBackend)
            assertEquals("gemma4_e2b_q4", engine.capabilities.value.activeModelId)

            val unloadsBeforeCorrupt = adapter.unloadCount
            sidecar.writeText("corrupted-not-hex")
            val corruptVerify = engine.verifyLocalModelIntegrity("gemma4_e2b_q4")
            assertTrue(corruptVerify.isFailure)
            assertTrue(corruptVerify.exceptionOrNull()?.message?.contains("corrupted") == true)
            assertEquals("corrupted-not-hex", sidecar.readText())
            assertEquals(AiBackendType.OFFLINE_RULE_BASED, engine.capabilities.value.activeBackend)
            assertNull(engine.capabilities.value.activeModelId)
            assertTrue(adapter.unloadCount > unloadsBeforeCorrupt)

            sidecar.writeText("a".repeat(300))
            assertTrue(engine.verifyLocalModelIntegrity("gemma4_e2b_q4").isFailure)

            sidecar.writeText(expectedSha)
            engine.correctSentence("Ich trinke Tee.")
            assertEquals("gemma4_e2b_q4", engine.capabilities.value.activeModelId)

            val unloadsBeforeTamper = adapter.unloadCount
            manualFile.writeBytes("corrupted-weights".toByteArray())
            val tamperedVerify = engine.verifyLocalModelIntegrity("gemma4_e2b_q4")
            assertTrue(tamperedVerify.isFailure)
            assertTrue(tamperedVerify.exceptionOrNull()?.message?.contains("Integrity check failed") == true)
            assertEquals(AiBackendType.OFFLINE_RULE_BASED, engine.capabilities.value.activeBackend)
            assertNull(engine.capabilities.value.activeModelId)
            assertTrue(adapter.unloadCount > unloadsBeforeTamper)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `replacing and removing active local model unloads adapter and updates catalog`() = runTest {
        val tempRoot = Files.createTempDirectory("dp-model-mgr-active").toFile()
        try {
            val adapter = TrackingLiteRtAdapter()
            val engine = createEngine(tempRoot, adapter = adapter)

            val v1 = "version-one-weights".toByteArray()
            assertTrue(
                engine.importLocalModel(
                    modelId = "gemma4_e2b_q4",
                    sourceFileName = "gemma-v1.litertlm",
                    openInputStream = { ByteArrayInputStream(v1) },
                ).isSuccess,
            )
            engine.correctSentence("Guten Tag!")
            assertEquals("gemma4_e2b_q4", engine.capabilities.value.activeModelId)

            val unloadsBeforeReplace = adapter.unloadCount
            val v2 = "version-two-weights-larger".toByteArray()
            val replaceResult = engine.importLocalModel(
                modelId = "gemma4_e2b_q4",
                sourceFileName = "gemma-v2.task",
                openInputStream = { ByteArrayInputStream(v2) },
            )
            assertTrue(replaceResult.isSuccess)
            assertTrue(adapter.unloadCount > unloadsBeforeReplace)
            assertNull(engine.capabilities.value.activeModelId)
            assertEquals(AiBackendType.OFFLINE_RULE_BASED, engine.capabilities.value.activeBackend)
            assertEquals(v2.size.toLong(), engine.modelCatalog.value.first { it.id == "gemma4_e2b_q4" }.installedSizeBytes)

            engine.correctSentence("Guten Abend!")
            assertEquals("gemma4_e2b_q4", engine.capabilities.value.activeModelId)

            val unloadsBeforeRemove = adapter.unloadCount
            val removeResult = engine.removeLocalModel("gemma4_e2b_q4")
            assertTrue(removeResult.isSuccess)
            assertTrue(adapter.unloadCount > unloadsBeforeRemove)
            assertNull(engine.capabilities.value.activeModelId)
            assertEquals(AiBackendType.OFFLINE_RULE_BASED, engine.capabilities.value.activeBackend)

            val spec = engine.modelCatalog.value.first { it.id == "gemma4_e2b_q4" }
            assertFalse(spec.isDownloaded)
            assertEquals(0L, spec.installedSizeBytes)
            assertNull(spec.installedSha256)
            assertFalse(File(tempRoot, "llm/gemma4_e2b_q4.litertlm").exists())
            assertFalse(File(tempRoot, "llm/gemma4_e2b_q4.litertlm.sha256").exists())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `built-in gemini nano rejects import verify and remove`() = runTest {
        val tempRoot = Files.createTempDirectory("dp-model-mgr-builtin").toFile()
        try {
            val engine = createEngine(tempRoot)
            assertTrue(
                engine.importLocalModel(
                    modelId = "gemini_nano_aicore",
                    sourceFileName = "nano.bin",
                    openInputStream = { ByteArrayInputStream("x".toByteArray()) },
                ).isFailure,
            )
            assertTrue(engine.verifyLocalModelIntegrity("gemini_nano_aicore").isFailure)
            assertTrue(engine.removeLocalModel("gemini_nano_aicore").isFailure)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `tinyasr_fr_de detects raw tzf imports tzf_gz rejects bad suffixes and removes cleanly`() = runTest {
        val tempRoot = Files.createTempDirectory("dp-model-mgr-tinyasr").toFile()
        try {
            val raw = File(tempRoot, "stt/fr-de.tzf")
            raw.parentFile?.mkdirs()
            raw.writeBytes("raw-tinyasr".toByteArray())
            val engine = createEngine(tempRoot)
            engine.refreshCapabilities()

            val initial = engine.modelCatalog.value.first { it.id == LocalSttModelPaths.TINY_ASR_MODEL_ID }
            assertTrue(initial.isDownloaded)
            assertEquals("raw-tinyasr".toByteArray().size.toLong(), initial.installedSizeBytes)

            assertTrue(
                engine.importLocalModel(
                    modelId = LocalSttModelPaths.TINY_ASR_MODEL_ID,
                    sourceFileName = "wrong.gz",
                    openInputStream = { ByteArrayInputStream("bad".toByteArray()) },
                ).isFailure,
            )
            assertTrue(
                engine.importLocalModel(
                    modelId = LocalSttModelPaths.TINY_ASR_MODEL_ID,
                    sourceFileName = ".tzf.gz",
                    openInputStream = { ByteArrayInputStream("bad".toByteArray()) },
                ).isFailure,
            )

            val replacement = "gz-tinyasr-weights".toByteArray()
            val imported = engine.importLocalModel(
                modelId = LocalSttModelPaths.TINY_ASR_MODEL_ID,
                sourceFileName = "fr-de.tzf.gz",
                openInputStream = { ByteArrayInputStream(replacement) },
            )
            assertTrue(imported.isSuccess)
            assertFalse(raw.exists())
            assertTrue(File(tempRoot, "stt/fr-de.tzf.gz").isFile)

            assertTrue(engine.removeLocalModel(LocalSttModelPaths.TINY_ASR_MODEL_ID).isSuccess)
            assertFalse(File(tempRoot, "stt/fr-de.tzf.gz").exists())
            assertFalse(engine.modelCatalog.value.first { it.id == LocalSttModelPaths.TINY_ASR_MODEL_ID }.isDownloaded)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `tinyasr_silero_vad imports onnx and onnx_gz and verifies sha256`() = runTest {
        val tempRoot = Files.createTempDirectory("dp-model-mgr-vad").toFile()
        try {
            val engine = createEngine(tempRoot)
            val vadPayload = "silero-vad-onnx".toByteArray()
            val vadSha = sha256Hex(vadPayload)
            assertTrue(
                engine.importLocalModel(
                    modelId = LocalSttModelPaths.SILERO_VAD_MODEL_ID,
                    sourceFileName = "silero_vad.onnx.gz",
                    openInputStream = { ByteArrayInputStream(vadPayload) },
                    expectedSha256 = vadSha,
                ).isSuccess,
            )
            assertEquals(vadSha, engine.verifyLocalModelIntegrity(LocalSttModelPaths.SILERO_VAD_MODEL_ID).getOrThrow())
            assertTrue(
                engine.importLocalModel(
                    modelId = LocalSttModelPaths.SILERO_VAD_MODEL_ID,
                    sourceFileName = "silero_vad.onnx",
                    openInputStream = { ByteArrayInputStream("silero-vad-raw".toByteArray()) },
                ).isSuccess,
            )
            assertTrue(engine.removeLocalModel(LocalSttModelPaths.SILERO_VAD_MODEL_ID).isSuccess)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `cleanupRetiredModels deletes legacy sherpa files and sidecars without touching tinyasr`() {
        val tempRoot = Files.createTempDirectory("dp-retired-sherpa").toFile()
        try {
            val sttDir = File(tempRoot, "stt").apply { mkdirs() }
            val legacyOnnx = File(sttDir, "sherpa_de.onnx").apply { writeBytes("old".toByteArray()) }
            val legacyOnnxSha = File(sttDir, "sherpa_de.onnx.sha256").apply { writeText("a".repeat(64)) }
            val legacyDir = File(sttDir, "sherpa_de").apply { mkdirs() }
            val legacyNested = File(legacyDir, "tokens.txt").apply { writeText("t") }
            val legacyDirSha = File(sttDir, "sherpa_de.sha256").apply { writeText("b".repeat(64)) }
            val activeTiny = File(sttDir, "fr-de.tzf.gz").apply { writeBytes("keep".toByteArray()) }

            ModelCatalog.cleanupRetiredModels(tempRoot)

            assertFalse(legacyOnnx.exists())
            assertFalse(legacyOnnxSha.exists())
            assertFalse(legacyDir.exists())
            assertFalse(legacyNested.exists())
            assertFalse(legacyDirSha.exists())
            assertTrue(activeTiny.exists())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `evaluateModelRamFit uses live probe or passed capabilities without redundant IPC`() = runTest {
        val tempRoot = Files.createTempDirectory("dp-model-mgr-ram").toFile()
        try {
            var probeCalls = 0
            val countingProbe = object : DeviceMemoryProbe {
                override fun snapshot(): MemorySnapshot {
                    probeCalls++
                    return MemorySnapshot(totalRamMb = 6144, availableRamMb = 3000, isLowRamDevice = false)
                }
            }
            val engine = createEngine(tempRoot, memoryProbe = countingProbe)
            val callsAfterInit = probeCalls

            val lowCaps = DeviceAiCapabilities(
                totalRamMb = 4096,
                availableRamMb = 1200,
                safeModelBudgetMb = 1024,
                isLowRamDevice = true,
                aiCoreAvailable = false,
                activeBackend = AiBackendType.OFFLINE_RULE_BASED,
            )
            val lowFit = engine.evaluateModelRamFit("gemma4_e2b_q4", lowCaps)
            assertFalse(lowFit.fits)
            assertNotNull(lowFit.reason)
            assertTrue(lowFit.reason!!.contains("budget") || lowFit.reason!!.contains("free"))
            assertEquals(callsAfterInit, probeCalls)

            assertTrue(engine.evaluateModelRamFit("gemma4_e2b_q4").fits)
            assertTrue(engine.evaluateModelRamFit("llama32_1b_q4").fits)
            assertEquals(callsAfterInit + 2, probeCalls)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `replace and remove fail closed when provider unload throws and succeed on retry`() = runTest {
        val tempRoot = Files.createTempDirectory("dp-model-mgr-unload-fail").toFile()
        try {
            val adapter = TrackingLiteRtAdapter()
            val engine = createEngine(tempRoot, adapter = adapter)
            val original = "stable-v1".toByteArray()
            val originalSha = sha256Hex(original)
            assertTrue(
                engine.importLocalModel(
                    modelId = "gemma4_e2b_q4",
                    sourceFileName = "gemma.litertlm",
                    openInputStream = { ByteArrayInputStream(original) },
                ).isSuccess,
            )
            engine.correctSentence("Guten Morgen!")
            assertEquals("gemma4_e2b_q4", engine.capabilities.value.activeModelId)

            adapter.failUnload = true
            val replaceBlocked = engine.importLocalModel(
                modelId = "gemma4_e2b_q4",
                sourceFileName = "gemma-v2.litertlm",
                openInputStream = { ByteArrayInputStream("new-v2".toByteArray()) },
            )
            assertTrue(replaceBlocked.isFailure)
            val modelFile = File(tempRoot, "llm/gemma4_e2b_q4.litertlm")
            val sidecarFile = File(tempRoot, "llm/gemma4_e2b_q4.litertlm.sha256")
            assertEquals(original.toList(), modelFile.readBytes().toList())
            assertEquals(originalSha, sidecarFile.readText().trim())

            val removeBlocked = engine.removeLocalModel("gemma4_e2b_q4")
            assertTrue(removeBlocked.isFailure)
            assertTrue(modelFile.isFile)
            assertTrue(sidecarFile.isFile)

            adapter.failUnload = false
            assertTrue(
                engine.importLocalModel(
                    modelId = "gemma4_e2b_q4",
                    sourceFileName = "gemma-v2.litertlm",
                    openInputStream = { ByteArrayInputStream("new-v2".toByteArray()) },
                ).isSuccess,
            )
            assertEquals("new-v2".toByteArray().toList(), modelFile.readBytes().toList())
            assertTrue(engine.removeLocalModel("gemma4_e2b_q4").isSuccess)
            assertFalse(modelFile.exists())
            assertFalse(sidecarFile.exists())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `sidecar move failure rolls back target model from backup preserving valid pair`() = runTest {
        val tempRoot = Files.createTempDirectory("dp-model-mgr-rollback").toFile()
        try {
            var failSidecarMove = false
            var failRollback = false
            val engine = createEngine(
                tempRoot,
                moveFile = { source, target ->
                    if (failSidecarMove && target.name.endsWith(".sha256")) {
                        throw IOException("simulated sidecar move failure")
                    }
                    if (failRollback && source.name.endsWith(".bak")) {
                        throw IOException("simulated rollback failure")
                    }
                    Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                },
            )
            val v1 = "model-version-one".toByteArray()
            val v1Sha = sha256Hex(v1)
            assertTrue(
                engine.importLocalModel(
                    modelId = "qwen25_15b_q4",
                    sourceFileName = "qwen-v1.gguf",
                    openInputStream = { ByteArrayInputStream(v1) },
                ).isSuccess,
            )

            failSidecarMove = true
            val failedReplace = engine.importLocalModel(
                modelId = "qwen25_15b_q4",
                sourceFileName = "qwen-v2.gguf",
                openInputStream = { ByteArrayInputStream("model-version-two-longer".toByteArray()) },
            )
            assertTrue(failedReplace.isFailure)

            val modelFile = File(tempRoot, "llm/qwen25_15b_q4.gguf")
            val backupFile = File(tempRoot, "llm/qwen25_15b_q4.gguf.bak")
            assertEquals(v1.toList(), modelFile.readBytes().toList())
            assertFalse(backupFile.exists())
            assertEquals(v1Sha, engine.verifyLocalModelIntegrity("qwen25_15b_q4").getOrThrow())
            assertEquals(v1.size.toLong(), engine.modelCatalog.value.first { it.id == "qwen25_15b_q4" }.installedSizeBytes)
            assertEquals(v1Sha, engine.modelCatalog.value.first { it.id == "qwen25_15b_q4" }.installedSha256)

            failRollback = true
            val failedBoth = engine.importLocalModel(
                modelId = "qwen25_15b_q4",
                sourceFileName = "qwen-v3.gguf",
                openInputStream = { ByteArrayInputStream("model-version-three".toByteArray()) },
            )
            assertTrue(failedBoth.isFailure)
            assertTrue(failedBoth.exceptionOrNull()!!.suppressed.isNotEmpty())
            assertTrue(backupFile.exists())

            failSidecarMove = false
            failRollback = false
            assertEquals(v1Sha, engine.verifyLocalModelIntegrity("qwen25_15b_q4").getOrThrow())
            assertEquals(v1.toList(), modelFile.readBytes().toList())
            assertFalse(backupFile.exists())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `interrupted backup without target file is restored automatically on verify`() = runTest {
        val tempRoot = Files.createTempDirectory("dp-model-mgr-recover").toFile()
        try {
            val engine = createEngine(tempRoot)
            val payload = "interrupted-backup-weights".toByteArray()
            val expectedSha = sha256Hex(payload)
            val dir = File(tempRoot, "llm").apply { mkdirs() }
            val target = File(dir, "llama32_1b_q4.gguf")
            val backup = File(dir, "llama32_1b_q4.gguf.bak")
            val sidecar = File(dir, "llama32_1b_q4.gguf.sha256")
            backup.writeBytes(payload)
            sidecar.writeText(expectedSha)

            val verify = engine.verifyLocalModelIntegrity("llama32_1b_q4")
            assertTrue(verify.isSuccess)
            assertEquals(expectedSha, verify.getOrThrow())
            assertTrue(target.isFile)
            assertFalse(backup.exists())
            assertEquals(payload.toList(), target.readBytes().toList())
            assertTrue(engine.modelCatalog.value.first { it.id == "llama32_1b_q4" }.isDownloaded)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `startup recovers backup-only installation into modelCatalog automatically`() = runTest {
        val tempRoot = Files.createTempDirectory("dp-model-mgr-startup-recover").toFile()
        try {
            val payload = "startup-recovered-weights".toByteArray()
            val expectedSha = sha256Hex(payload)
            val dir = File(tempRoot, "llm").apply { mkdirs() }
            val target = File(dir, "llama32_1b_q4.gguf")
            val backup = File(dir, "llama32_1b_q4.gguf.bak")
            val sidecar = File(dir, "llama32_1b_q4.gguf.sha256")
            backup.writeBytes(payload)
            sidecar.writeText(expectedSha)

            val engine = createEngine(tempRoot)
            testScheduler.runCurrent()

            assertTrue(target.isFile)
            assertFalse(backup.exists())
            assertEquals(payload.toList(), target.readBytes().toList())
            val spec = engine.modelCatalog.value.first { it.id == "llama32_1b_q4" }
            assertTrue(spec.isDownloaded)
            assertEquals(expectedSha, spec.installedSha256)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `corrupted backup without target file is rejected and preserved when valid sidecar exists`() = runTest {
        val tempRoot = Files.createTempDirectory("dp-model-mgr-corrupt-bak").toFile()
        try {
            val expectedPayload = "authentic-weights".toByteArray()
            val expectedSha = sha256Hex(expectedPayload)
            val dir = File(tempRoot, "llm").apply { mkdirs() }
            val target = File(dir, "llama32_1b_q4.gguf")
            val backup = File(dir, "llama32_1b_q4.gguf.bak")
            val sidecar = File(dir, "llama32_1b_q4.gguf.sha256")
            backup.writeBytes("corrupted-backup-bytes".toByteArray())
            sidecar.writeText(expectedSha)

            val engine = createEngine(tempRoot)
            testScheduler.runCurrent()

            assertFalse(target.exists())
            assertTrue(backup.isFile)
            assertFalse(engine.modelCatalog.value.first { it.id == "llama32_1b_q4" }.isDownloaded)

            val verify = engine.verifyLocalModelIntegrity("llama32_1b_q4")
            assertTrue(verify.isFailure)
            assertTrue(verify.exceptionOrNull()?.message?.contains("checksum") == true)
            assertFalse(target.exists())
            assertTrue(backup.isFile)
            assertEquals(expectedSha, sidecar.readText().trim())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `sidecar-free legacy backup without target file still recovers automatically on verify`() = runTest {
        val tempRoot = Files.createTempDirectory("dp-model-mgr-legacy-bak").toFile()
        try {
            val payload = "legacy-sidecar-free-weights".toByteArray()
            val expectedSha = sha256Hex(payload)
            val dir = File(tempRoot, "llm").apply { mkdirs() }
            val target = File(dir, "llama32_1b_q4.gguf")
            val backup = File(dir, "llama32_1b_q4.gguf.bak")
            backup.writeBytes(payload)

            val engine = createEngine(tempRoot)
            val verify = engine.verifyLocalModelIntegrity("llama32_1b_q4")
            assertTrue(verify.isSuccess)
            assertEquals(expectedSha, verify.getOrThrow())
            assertTrue(target.isFile)
            assertFalse(backup.exists())
            assertEquals(payload.toList(), target.readBytes().toList())
            assertEquals(expectedSha, File(dir, "llama32_1b_q4.gguf.sha256").readText().trim())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `failed import stream preserves pre-existing unmatched backup file until valid import succeeds`() = runTest {
        val tempRoot = Files.createTempDirectory("dp-model-mgr-preserve-bak").toFile()
        try {
            val dir = File(tempRoot, "llm").apply { mkdirs() }
            val target = File(dir, "llama32_1b_q4.gguf")
            val backup = File(dir, "llama32_1b_q4.gguf.bak")
            val sidecar = File(dir, "llama32_1b_q4.gguf.sha256")
            backup.writeBytes("unmatched-old-backup".toByteArray())
            sidecar.writeText("f".repeat(64))

            val engine = createEngine(tempRoot, maxModelImportBytes = 512L)
            testScheduler.runCurrent()

            val oversize = engine.importLocalModel(
                modelId = "llama32_1b_q4",
                sourceFileName = "big.gguf",
                openInputStream = { ByteArrayInputStream(ByteArray(1024) { 1 }) },
            )
            assertTrue(oversize.isFailure)
            assertTrue(backup.isFile)

            val mismatch = engine.importLocalModel(
                modelId = "llama32_1b_q4",
                sourceFileName = "wrong.gguf",
                openInputStream = { ByteArrayInputStream("short-payload".toByteArray()) },
                expectedSha256 = "0".repeat(64),
            )
            assertTrue(mismatch.isFailure)
            assertTrue(backup.isFile)

            val goodPayload = "valid-replacement".toByteArray()
            val goodSha = sha256Hex(goodPayload)
            val success = engine.importLocalModel(
                modelId = "llama32_1b_q4",
                sourceFileName = "good.gguf",
                openInputStream = { ByteArrayInputStream(goodPayload) },
                expectedSha256 = goodSha,
            )
            assertTrue(success.isSuccess)
            assertFalse(backup.exists())
            assertEquals(goodPayload.toList(), target.readBytes().toList())
            assertEquals(goodSha, sidecar.readText().trim())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `verifyLocalModelIntegrity unloads active model before restoring valid backup over tampered target`() = runTest {
        val tempRoot = Files.createTempDirectory("dp-model-mgr-unload-recover").toFile()
        try {
            val adapter = TrackingLiteRtAdapter()
            val engine = createEngine(tempRoot, adapter = adapter)
            val original = "verified-original-weights".toByteArray()
            val originalSha = sha256Hex(original)
            assertTrue(
                engine.importLocalModel(
                    modelId = "gemma4_e2b_q4",
                    sourceFileName = "gemma.litertlm",
                    openInputStream = { ByteArrayInputStream(original) },
                ).isSuccess,
            )
            engine.correctSentence("Guten Tag!")
            assertEquals("gemma4_e2b_q4", engine.capabilities.value.activeModelId)

            val target = File(tempRoot, "llm/gemma4_e2b_q4.litertlm")
            val backup = File(tempRoot, "llm/gemma4_e2b_q4.litertlm.bak")
            backup.writeBytes(original)
            target.writeBytes("tampered-partial-file".toByteArray())

            val unloadsBeforeVerify = adapter.unloadCount
            val verify = engine.verifyLocalModelIntegrity("gemma4_e2b_q4")
            assertTrue(verify.isSuccess)
            assertEquals(originalSha, verify.getOrThrow())
            assertTrue(adapter.unloadCount > unloadsBeforeVerify)
            assertNull(engine.capabilities.value.activeModelId)
            assertEquals(AiBackendType.OFFLINE_RULE_BASED, engine.capabilities.value.activeBackend)
            assertEquals(original.toList(), target.readBytes().toList())
            assertFalse(backup.exists())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `corrupt sidecar with missing target rejects recovery and preserves backup`() = runTest {
        val tempRoot = Files.createTempDirectory("dp-model-mgr-corrupt-sidecar-missing").toFile()
        try {
            val dir = File(tempRoot, "llm").apply { mkdirs() }
            val target = File(dir, "llama32_1b_q4.gguf")
            val backup = File(dir, "llama32_1b_q4.gguf.bak")
            val sidecar = File(dir, "llama32_1b_q4.gguf.sha256")
            backup.writeBytes("maybe-valid-weights".toByteArray())
            sidecar.writeText("not-valid-hex")

            val engine = createEngine(tempRoot)
            testScheduler.runCurrent()

            assertFalse(target.exists())
            assertTrue(backup.isFile)
            assertFalse(engine.modelCatalog.value.first { it.id == "llama32_1b_q4" }.isDownloaded)

            val verify = engine.verifyLocalModelIntegrity("llama32_1b_q4")
            assertTrue(verify.isFailure)
            assertTrue(verify.exceptionOrNull()?.message?.contains("Corrupt checksum sidecar") == true)
            assertFalse(target.exists())
            assertTrue(backup.isFile)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `importLocalModel promotes valid backup over tampered target before replacing`() = runTest {
        val tempRoot = Files.createTempDirectory("dp-model-mgr-promote-before-replace").toFile()
        try {
            var failNewMove = false
            val engine = createEngine(
                tempRoot,
                moveFile = { source, target ->
                    if (failNewMove && source.name.endsWith(".tmp") && target.name == "qwen25_15b_q4.gguf") {
                        throw IOException("simulated replacement move failure")
                    }
                    Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                },
            )
            testScheduler.runCurrent()
            val authentic = "authentic-v1-weights".toByteArray()
            val authenticSha = sha256Hex(authentic)
            val dir = File(tempRoot, "llm").apply { mkdirs() }
            val target = File(dir, "qwen25_15b_q4.gguf")
            val backup = File(dir, "qwen25_15b_q4.gguf.bak")
            val sidecar = File(dir, "qwen25_15b_q4.gguf.sha256")
            target.writeBytes("tampered-bytes".toByteArray())
            backup.writeBytes(authentic)
            sidecar.writeText(authenticSha)

            failNewMove = true
            val failedImport = engine.importLocalModel(
                modelId = "qwen25_15b_q4",
                sourceFileName = "qwen-v2.gguf",
                openInputStream = { ByteArrayInputStream("new-v2-bytes".toByteArray()) },
            )
            assertTrue(failedImport.isFailure)
            assertEquals(authentic.toList(), target.readBytes().toList())
            assertEquals(authenticSha, sidecar.readText().trim())
            assertFalse(backup.exists())
        } finally {
            tempRoot.deleteRecursively()
        }
    }
}
