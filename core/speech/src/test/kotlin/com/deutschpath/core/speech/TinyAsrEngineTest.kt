package com.deutschpath.core.speech

import com.deutschpath.core.domain.repository.LocalAudioShadowRecorder
import com.deutschpath.core.model.SpokenWordTimestamp
import com.deutschpath.core.model.SttState
import com.google.mlkit.genai.speechrecognition.SpeechRecognizerOptions
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TinyAsrEngineTest {

    @Test
    fun `event parser handles partial commit eou malformed json and invalid timestamps`() {
        val parser = TinyAsrEventParser()

        val partial = parser.consume("""[{"type":"partial","text":"Guten Mo"}]""")
        assertEquals("Guten Mo", partial.displayText)
        assertFalse(partial.endOfUtterance)

        val commit = parser.consume(
            """
            [
              {"type":"commit","words":[
                {"text":"Guten","start":0.10,"end":0.42},
                {"text":"Morgen","start":-0.5,"end":0.9},
                {"text":"Anna","start":1.2,"end":0.8},
                {"text":"bitte","start":0.95,"end":1.35}
              ]},
              {"type":"eou"}
            ]
            """.trimIndent(),
        )
        assertEquals("Guten Morgen Anna bitte", commit.displayText)
        assertTrue(commit.endOfUtterance)
        assertEquals(
            listOf(
                SpokenWordTimestamp("Guten", 0.10, 0.42),
                SpokenWordTimestamp("bitte", 0.95, 1.35),
            ),
            commit.wordTimestamps,
        )

        val afterMalformed = parser.consume("{not json")
        assertEquals("Guten Morgen Anna bitte", afterMalformed.displayText)
        assertFalse(afterMalformed.endOfUtterance)

        val nonPrimitives = parser.consume(
            """[{"type":{}},{"type":"partial","text":{"nested":1}},{"type":"commit","words":[{"text":"Neu","start":[0.1],"end":{"bad":true}}]}]""",
        )
        assertEquals("Guten Morgen Anna bitte Neu", nonPrimitives.displayText)
        assertFalse(nonPrimitives.endOfUtterance)
        assertEquals(2, nonPrimitives.wordTimestamps.size)

        val topLevelObject = parser.consume("""{"type":"eou"}""")
        assertEquals("Guten Morgen Anna bitte Neu", topLevelObject.displayText)
        assertFalse(topLevelObject.endOfUtterance)
    }

    @Test
    fun `event parser supports tinyasr v10 partial open tail replace join and eou probability`() {
        val parser = TinyAsrEventParser()

        val partial = parser.consume(
            """
            [
              {"type":"partial",
               "open":[{"text":"Ich","start":0.10,"end":0.25}],
               "tail":[{"text":"hei","start":0.25,"end":0.40},{"text":"ße","start":0.40,"end":0.55,"join":true}]}
            ]
            """.trimIndent(),
        )
        assertEquals("Ich heiße", partial.displayText)
        assertFalse(partial.endOfUtterance)

        val openPause = parser.consume("""[{"type":"eou","at":0.80,"p":0.25}]""")
        assertFalse(openPause.endOfUtterance)

        val closedTurn = parser.consume(
            """
            [
              {"type":"commit","words":[{"text":"Ich","start":0.10,"end":0.25},{"text":"heiße","start":0.25,"end":0.55}]},
              {"type":"eou","at":1.10,"p":0.85}
            ]
            """.trimIndent(),
        )
        assertEquals("Ich heiße", closedTurn.displayText)
        assertTrue(closedTurn.endOfUtterance)
        assertEquals(2, closedTurn.wordTimestamps.size)

        val replaced = parser.consume(
            """[{"type":"replace","words":[{"text":"Hallo","start":0.05,"end":0.30},{"text":"!", "start":0.30,"end":0.35,"join":true}]}]""",
        )
        assertEquals("Hallo!", replaced.displayText)
        assertFalse(replaced.endOfUtterance)
        assertEquals(
            listOf(
                SpokenWordTimestamp("Hallo", 0.05, 0.30),
                SpokenWordTimestamp("!", 0.30, 0.35),
            ),
            replaced.wordTimestamps,
        )

        assertFalse(parser.consume("""[{"type":"eou","at":1.20,"p":null}]""").endOfUtterance)
        assertFalse(parser.consume("""[{"type":"eou","at":1.20,"p":"bad"}]""").endOfUtterance)
        assertFalse(parser.consume("""[{"type":"eou","at":1.20,"p":0.5}]""").endOfUtterance)
        assertTrue(parser.consume("""[{"type":"eou","at":1.20,"p":0.51}]""").endOfUtterance)

        val joinedPartial = parser.consume(
            """[{"type":"partial","open":[{"text":"?","join":true}],"tail":[]}]""",
        )
        assertEquals("Hallo!?", joinedPartial.displayText)

        val emptyPartial = parser.consume("""[{"type":"partial","open":[],"tail":[]}]""")
        assertEquals("Hallo!", emptyPartial.displayText)

        val emptyReplace = parser.consume("""[{"type":"replace","words":[]}]""")
        assertEquals("", emptyReplace.displayText)
        assertTrue(emptyReplace.wordTimestamps.isEmpty())
    }

    @Test
    fun `model store withUncompressedModelPaths handles raw gzip bomb and cleanup`() = withTempModelRoot(seedDefaults = false) { root ->
        val sttDir = File(root, "stt").apply { mkdirs() }
        val cacheDir = File(root, "cache").apply { mkdirs() }
        val store = TinyAsrModelStore(root, tempCacheDir = cacheDir)
        val rawAsr = File(sttDir, "fr-de.tzf").apply { writeBytes("raw-asr".toByteArray()) }
        val gzAsr = File(sttDir, "fr-de.tzf.gz").apply { writeBytes(gzip("gz-asr".toByteArray())) }
        val vad = File(sttDir, "silero_vad.onnx").apply { writeBytes("vad-raw".toByteArray()) }

        store.withUncompressedModelPaths(rawAsr, vad) { asrPath, vadPath ->
            assertEquals(rawAsr.absolutePath, asrPath)
            assertEquals(vad.absolutePath, vadPath)
        }

        var observedAsrPath = ""
        store.withUncompressedModelPaths(gzAsr, vad) { asrPath, vadPath ->
            observedAsrPath = asrPath
            assertEquals("gz-asr", File(asrPath).readText())
            assertEquals(vad.absolutePath, vadPath)
        }
        assertFalse(File(observedAsrPath).exists())

        var thrownPath = ""
        var threw = false
        try {
            store.withUncompressedModelPaths(gzAsr, vad) { asrPath, _ ->
                thrownPath = asrPath
                throw IllegalStateException("boom")
            }
        } catch (_: IllegalStateException) {
            threw = true
            assertFalse(File(thrownPath).exists())
        }
        assertTrue(threw)
        assertTrue(cacheDir.listFiles().orEmpty().isEmpty())

        var bombRejected = false
        val bombAsr = File(sttDir, "bomb.tzf.gz").apply { writeBytes(gzip(ByteArray(2 * 1024 * 1024) { 1 })) }
        val bombVad = File(sttDir, "bomb_vad.onnx.gz").apply { writeBytes(gzip(ByteArray(17 * 1024 * 1024) { 2 })) }
        try {
            store.withUncompressedModelPaths(bombAsr, bombVad) { _, _ -> }
        } catch (_: IllegalArgumentException) {
            bombRejected = true
        }
        assertTrue(bombRejected)
        assertTrue(cacheDir.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `adapter uses file loading path when runtime supports it`() = runTest {
        withTempModelRoot { root ->
            val cacheDir = File(root, "cache").apply { mkdirs() }
            var loadedFromFiles = false
            var loadedFromBytes = false
            val runtime = object : TinyAsrNativeRuntime by FakeNativeRuntime() {
                override fun supportsFileLoading(): Boolean = true
                override fun loadModels(asrBytes: ByteArray, vadBytes: ByteArray): Long {
                    loadedFromBytes = true
                    return 0L
                }
                override fun loadModelsFromFiles(asrPath: String, vadPath: String): Long {
                    loadedFromFiles = File(asrPath).readText() == "asr-v1" && File(vadPath).readText() == "vad-v1"
                    return 77L
                }
            }
            val adapter = TinyAsrSttAdapter(
                modelStore = TinyAsrModelStore(root, tempCacheDir = cacheDir),
                runtime = runtime,
                audioCapture = FakeAudioCapture(listOf(ShortArray(1600) { 600 })),
                shadowRecorder = FakeShadowRecorder(),
                nativeDispatcher = StandardTestDispatcher(testScheduler),
            )
            assertTrue(adapter.startListening {})
            assertTrue(loadedFromFiles)
            assertFalse(loadedFromBytes)
            assertTrue(cacheDir.listFiles().orEmpty().isEmpty())
        }
    }

    @Test
    fun `model store and adapter startup sweep orphaned tinyasr temp files only`() = runTest {
        withTempModelRoot { root ->
            val cacheDir = File(root, "cache").apply { mkdirs() }
            val stale1 = File(cacheDir, "tinyasr_orphan1.bin").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            val stale2 = File(cacheDir, "tinyasr_orphan2.bin").apply { writeBytes(byteArrayOf(4, 5)) }
            val keepFile = File(cacheDir, "shadow_attempt_1.wav").apply { writeBytes(byteArrayOf(6, 7)) }
            val keepDir = File(cacheDir, "tinyasr_dir.bin").apply { mkdirs() }

            TinyAsrSttAdapter(
                modelStore = TinyAsrModelStore(root, tempCacheDir = cacheDir),
                runtime = FakeNativeRuntime(),
                audioCapture = FakeAudioCapture(emptyList()),
                shadowRecorder = FakeShadowRecorder(),
                nativeDispatcher = StandardTestDispatcher(testScheduler),
            )
            advanceUntilIdle()

            assertFalse(stale1.exists())
            assertFalse(stale2.exists())
            assertTrue(keepFile.exists())
            assertTrue(keepDir.exists())

            val stale3 = File(cacheDir, "tinyasr_orphan3.bin").apply { writeBytes(byteArrayOf(8)) }
            TinyAsrModelStore(root, tempCacheDir = cacheDir).cleanupStaleTempFiles()
            assertFalse(stale3.exists())
            assertTrue(keepFile.exists())
        }
    }

    @Test
    fun `model store reads raw and gzipped files and rejects empty or oversized files`() = withTempModelRoot(seedDefaults = false) { root ->
        val sttDir = File(root, "stt").apply { mkdirs() }
        val store = TinyAsrModelStore(root)
        assertFalse(store.areModelsInstalled())

        val rawAsr = File(sttDir, "fr-de.tzf").apply { writeBytes("raw-asr".toByteArray()) }
        val vadFile = File(sttDir, "silero_vad.onnx").apply { writeBytes("vad-bytes".toByteArray()) }
        assertTrue(store.areModelsInstalled())
        assertEquals(rawAsr, store.resolveAsrFile())
        assertEquals("raw-asr", store.readAsrBytes(rawAsr).decodeToString())

        val gzAsr = File(sttDir, "fr-de.tzf.gz")
        gzAsr.writeBytes(gzip("compressed-asr".toByteArray()))
        assertEquals(gzAsr, store.resolveAsrFile())
        assertEquals("compressed-asr", store.readAsrBytes(gzAsr).decodeToString())

        val bombFile = File(sttDir, "bomb.gz").apply { writeBytes(gzip(ByteArray(4096) { 1 })) }
        var bombRejected = false
        try {
            store.readModelBytes(bombFile, maxDecompressedBytes = 1024L)
        } catch (_: IllegalArgumentException) {
            bombRejected = true
        }
        assertTrue(bombRejected)

        val oversizedRaw = File(sttDir, "raw-big.tzf").apply { writeBytes(ByteArray(2048) { 2 }) }
        var rawOversizedRejected = false
        try {
            store.readModelBytes(oversizedRaw, maxDecompressedBytes = 1024L)
        } catch (_: IllegalArgumentException) {
            rawOversizedRejected = true
        }
        assertTrue(rawOversizedRejected)

        val emptyGz = File(sttDir, "empty.gz").apply { writeBytes(gzip(ByteArray(0))) }
        var emptyRejected = false
        try {
            store.readModelBytes(emptyGz, maxDecompressedBytes = 1024L)
        } catch (_: IllegalArgumentException) {
            emptyRejected = true
        }
        assertTrue(emptyRejected)
        assertEquals(vadFile, store.resolveVadFile())
    }

    @Test
    fun `adapter streams partials stops on eou ingests shadow pcm reloads changed file and unloads`() = runTest {
        withTempModelRoot { root ->
            val asrFile = File(root, "stt/fr-de.tzf.gz")

            val runtime = FakeNativeRuntime()
            val shadow = FakeShadowRecorder()
            val capture = FakeAudioCapture(
                frames = listOf(
                    ShortArray(1600) { 1200 },
                    ShortArray(1600) { 900 },
                ),
            )
            val dispatcher = StandardTestDispatcher(testScheduler)
            val adapter = TinyAsrSttAdapter(
                modelStore = TinyAsrModelStore(root),
                runtime = runtime,
                audioCapture = capture,
                shadowRecorder = shadow,
                nativeDispatcher = dispatcher,
            )

            assertTrue(adapter.isAvailable())
            val states = mutableListOf<SttState>()
            val ok = adapter.startListening { states += it }
            assertTrue(ok)
            assertEquals(1, runtime.loadCalls)
            assertEquals(1, runtime.freeSessionCalls)
            assertTrue(capture.closed)
            assertEquals(6400, shadow.ingestedBytes?.size)
            assertTrue(states.any { it is SttState.Listening && it.partialText == "Guten" })
            val result = states.filterIsInstance<SttState.Result>().single()
            assertEquals("Guten Tag", result.transcript)
            assertEquals(
                listOf(
                    SpokenWordTimestamp("Guten", 0.1, 0.4),
                    SpokenWordTimestamp("Tag", 0.45, 0.8),
                ),
                result.wordTimestamps,
            )

            asrFile.writeBytes(gzip("asr-v2-longer".toByteArray()))
            asrFile.setLastModified(asrFile.lastModified() + 2_000L)
            assertTrue(adapter.startListening {})
            assertEquals(2, runtime.loadCalls)
            assertEquals(1, runtime.freeModelsCalls)

            adapter.unloadModel()
            advanceUntilIdle()
            assertEquals(2, runtime.freeModelsCalls)
        }
    }

    @Test
    fun `adapter breaks on sustained zero reads and handles load OOM gracefully`() = runTest {
        withTempModelRoot { root ->
            val dispatcher = StandardTestDispatcher(testScheduler)
            val runtime = FakeNativeRuntime()
            val zeroCapture = object : TinyAsrAudioCapture {
                var reads = 0
                override fun openSession(): TinyAsrAudioSession = object : TinyAsrAudioSession {
                    override val startedAtNanos = System.nanoTime()
                    override fun read(buffer: ShortArray): Int {
                        reads++
                        return 0
                    }
                    override fun readBuffered(buffer: ShortArray): Int = 0
                    override fun close() = Unit
                }
            }
            val adapter = TinyAsrSttAdapter(
                modelStore = TinyAsrModelStore(root),
                runtime = runtime,
                audioCapture = zeroCapture,
                shadowRecorder = FakeShadowRecorder(),
                nativeDispatcher = dispatcher,
            )
            assertTrue(adapter.startListening {})
            assertEquals(100, zeroCapture.reads)

            val warnings = mutableListOf<String>()
            val oomRuntime = object : TinyAsrNativeRuntime by FakeNativeRuntime() {
                override fun loadModels(asrBytes: ByteArray, vadBytes: ByteArray): Long =
                    throw OutOfMemoryError("simulated OOM")
            }
            val oomAdapter = TinyAsrSttAdapter(
                modelStore = TinyAsrModelStore(root),
                runtime = oomRuntime,
                audioCapture = FakeAudioCapture(emptyList()),
                shadowRecorder = FakeShadowRecorder(),
                nativeDispatcher = dispatcher,
                onWarning = { msg, _ -> warnings += msg },
            )
            assertFalse(oomAdapter.startListening {})
            assertTrue(warnings.any { it.contains("memory") })

            val admissionWarnings = mutableListOf<String>()
            val gatedRuntime = FakeNativeRuntime()
            val gatedAdapter = TinyAsrSttAdapter(
                modelStore = TinyAsrModelStore(root),
                runtime = gatedRuntime,
                audioCapture = FakeAudioCapture(emptyList()),
                shadowRecorder = FakeShadowRecorder(),
                nativeDispatcher = dispatcher,
                admissionGate = { false },
                onWarning = { msg, _ -> admissionWarnings += msg },
            )
            assertFalse(gatedAdapter.startListening {})
            assertEquals(0, gatedRuntime.loadCalls)
            assertTrue(admissionWarnings.any { it.contains("RAM admission") })
        }
    }

    @Test
    fun `adapter closes mic drains pending unload and warns when createSession throws UnsatisfiedLinkError`() = runTest {
        withTempModelRoot { root ->
            val dispatcher = StandardTestDispatcher(testScheduler)
            val warnings = mutableListOf<String>()
            val capture = FakeAudioCapture(listOf(ShortArray(1600) { 100 }))
            lateinit var adapter: TinyAsrSttAdapter
            val runtime = object : TinyAsrNativeRuntime {
                var freeModelsCalls = 0
                override fun isNativeLibraryAvailable(): Boolean = true
                override fun loadModels(asrBytes: ByteArray, vadBytes: ByteArray): Long = 7L
                override fun freeModels(modelsPtr: Long) {
                    freeModelsCalls++
                }
                override fun createSession(modelsPtr: Long, langs: String, beam: Int, lowCpu: Int): Long {
                    adapter.unloadModel()
                    throw UnsatisfiedLinkError("missing createSession")
                }
                override fun pushAudio(sessionPtr: Long, pcmFloat32: FloatArray, sampleCount: Int): String? = null
                override fun finishSession(sessionPtr: Long): String? = null
                override fun freeSession(sessionPtr: Long) = Unit
            }
            adapter = TinyAsrSttAdapter(
                modelStore = TinyAsrModelStore(root),
                runtime = runtime,
                audioCapture = capture,
                shadowRecorder = FakeShadowRecorder(),
                nativeDispatcher = dispatcher,
                onWarning = { msg, _ -> warnings += msg },
            )

            assertFalse(adapter.startListening {})
            assertTrue(capture.closed)
            assertEquals(1, runtime.freeModelsCalls)
            assertTrue(warnings.any { it.contains("native symbol missing") })
        }
    }

    @Test
    fun `adapter skips shadow ingestion when cancelled during finishSession`() = runTest {
        withTempModelRoot { root ->
            var sessionJob: Job? = null
            val runtime = object : TinyAsrNativeRuntime by FakeNativeRuntime() {
                override fun finishSession(sessionPtr: Long): String {
                    sessionJob?.cancel()
                    return """[{"type":"commit","words":[{"text":"Tag","start":0.1,"end":0.4}]}]"""
                }
            }
            val shadow = FakeShadowRecorder()
            val dispatcher = StandardTestDispatcher(testScheduler)
            val adapter = TinyAsrSttAdapter(
                modelStore = TinyAsrModelStore(root),
                runtime = runtime,
                audioCapture = FakeAudioCapture(listOf(ShortArray(1600) { 500 })),
                shadowRecorder = shadow,
                nativeDispatcher = dispatcher,
            )

            var cancelled = false
            sessionJob = launch(dispatcher) {
                try {
                    adapter.startListening {}
                } catch (_: CancellationException) {
                    cancelled = true
                }
            }
            advanceUntilIdle()
            assertTrue(cancelled)
            assertNull(shadow.ingestedBytes)
        }
    }

    @Test
    fun `adapter keeps single-thread native affinity across unloadModel and release`() = runTest {
        withTempModelRoot { root ->
            val enteredRead = CountDownLatch(1)
            val allowReadExit = CountDownLatch(1)
            val freedModels = CountDownLatch(1)
            val threadNames = Collections.synchronizedList(mutableListOf<String>())
            val runtime = object : TinyAsrNativeRuntime {
                var freeModelsCalls = 0
                var freeSessionCalls = 0
                private fun recordThread() {
                    threadNames += Thread.currentThread().name
                }
                override fun isNativeLibraryAvailable(): Boolean = true
                override fun loadModels(asrBytes: ByteArray, vadBytes: ByteArray): Long {
                    recordThread()
                    return 42L
                }
                override fun freeModels(modelsPtr: Long) {
                    recordThread()
                    freeModelsCalls++
                    freedModels.countDown()
                }
                override fun createSession(modelsPtr: Long, langs: String, beam: Int, lowCpu: Int): Long {
                    recordThread()
                    return 99L
                }
                override fun pushAudio(sessionPtr: Long, pcmFloat32: FloatArray, sampleCount: Int): String? {
                    recordThread()
                    return null
                }
                override fun finishSession(sessionPtr: Long): String {
                    recordThread()
                    return "[]"
                }
                override fun freeSession(sessionPtr: Long) {
                    recordThread()
                    freeSessionCalls++
                }
            }
            val blockingCapture = object : TinyAsrAudioCapture {
                override fun openSession(): TinyAsrAudioSession = object : TinyAsrAudioSession {
                    override val startedAtNanos = System.nanoTime()
                    override fun read(buffer: ShortArray): Int {
                        enteredRead.countDown()
                        allowReadExit.await(5, TimeUnit.SECONDS)
                        return -1
                    }
                    override fun readBuffered(buffer: ShortArray): Int = 0
                    override fun close() = Unit
                }
            }
            val adapter = TinyAsrSttAdapter(
                modelStore = TinyAsrModelStore(root),
                runtime = runtime,
                audioCapture = blockingCapture,
                shadowRecorder = FakeShadowRecorder(),
            )
            val worker = Thread {
                runBlocking {
                    adapter.startListening {}
                }
            }
            worker.start()
            assertTrue(enteredRead.await(5, TimeUnit.SECONDS))
            adapter.unloadModel()
            adapter.release()
            allowReadExit.countDown()
            worker.join(5_000L)
            assertTrue(freedModels.await(5, TimeUnit.SECONDS))
            assertEquals(1, runtime.freeSessionCalls)
            assertEquals(1, runtime.freeModelsCalls)
            assertTrue(threadNames.isNotEmpty())
            assertEquals(1, threadNames.toSet().size)
            assertFalse(adapter.isAvailable())
            assertFalse(adapter.startListening {})
        }
    }

    @Test
    fun `adapter ends the take after sustained silence when the model commits without an eou event`() = runTest {
        withTempModelRoot { root ->
            val runtime = object : TinyAsrNativeRuntime by FakeNativeRuntime() {
                var pushes = 0
                override fun pushAudio(sessionPtr: Long, pcmFloat32: FloatArray, sampleCount: Int): String? {
                    pushes++
                    return if (pushes == 1) "[{\"type\":\"commit\",\"words\":[{\"text\":\"Tisch\",\"start\":0.1,\"end\":0.4}]}]" else "[]"
                }
                override fun finishSession(sessionPtr: Long): String = "[]"
            }
            val capture = FakeAudioCapture(List(200) { ShortArray(1600) { 10 } })
            val adapter = TinyAsrSttAdapter(
                modelStore = TinyAsrModelStore(root),
                runtime = runtime,
                audioCapture = capture,
                shadowRecorder = FakeShadowRecorder(),
                nativeDispatcher = StandardTestDispatcher(testScheduler),
            )
            val states = mutableListOf<SttState>()
            assertTrue(adapter.startListening { states += it })
            assertEquals("Tisch", states.filterIsInstance<SttState.Result>().single().transcript)
            assertEquals("3.2 s of 0.1 s frames after the word", 33, runtime.pushes)
        }
    }

    @Test
    fun `finishListening stops capture and still returns what was heard`() = runTest {
        withTempModelRoot { root ->
            lateinit var adapter: TinyAsrSttAdapter
            val runtime = object : TinyAsrNativeRuntime by FakeNativeRuntime() {
                var pushes = 0
                override fun pushAudio(sessionPtr: Long, pcmFloat32: FloatArray, sampleCount: Int): String? {
                    pushes++
                    if (pushes == 2) runBlocking { adapter.finishListening() }
                    return "[{\"type\":\"partial\",\"text\":\"Guten\"}]"
                }
            }
            adapter = TinyAsrSttAdapter(
                modelStore = TinyAsrModelStore(root),
                runtime = runtime,
                audioCapture = FakeAudioCapture(List(50) { ShortArray(1600) { 10 } }),
                shadowRecorder = FakeShadowRecorder(),
                nativeDispatcher = StandardTestDispatcher(testScheduler),
            )
            val states = mutableListOf<SttState>()
            assertTrue(adapter.startListening { states += it })
            assertEquals(2, runtime.pushes)
            assertEquals("Tag", states.filterIsInstance<SttState.Result>().single().transcript)
        }
    }

    @Test
    fun `a take holds what was said while the mic opened and the model loaded, but nothing from after the tap on Stop`() = runTest {
        withTempModelRoot { root ->
            var now = 0L
            lateinit var adapter: TinyAsrSttAdapter
            val runtime = object : TinyAsrNativeRuntime by FakeNativeRuntime() {
                var pushes = 0
                override fun loadModels(asrBytes: ByteArray, vadBytes: ByteArray): Long {
                    now += 200_000_000L
                    runBlocking { adapter.finishListening() }
                    return 1L
                }
                override fun pushAudio(sessionPtr: Long, pcmFloat32: FloatArray, sampleCount: Int): String? {
                    pushes++
                    return "[{\"type\":\"partial\",\"text\":\"Tisch\"}]"
                }
                override fun finishSession(sessionPtr: Long): String =
                    if (pushes == 0) "[]" else "[{\"type\":\"commit\",\"words\":[{\"text\":\"Tisch\",\"start\":0.1,\"end\":0.4}]}]"
            }
            val recorder = FakeShadowRecorder()
            adapter = TinyAsrSttAdapter(
                modelStore = TinyAsrModelStore(root),
                runtime = runtime,
                audioCapture = FakeAudioCapture(
                    frames = emptyList(),
                    buffered = List(8) { ShortArray(1600) { 10 } },
                    beginRecording = { now.also { now += 100_000_000L } },
                ),
                shadowRecorder = recorder,
                nativeDispatcher = StandardTestDispatcher(testScheduler),
                nanoTime = { now },
            )
            val states = mutableListOf<SttState>()
            assertTrue(adapter.startListening { states += it })
            val result = states.filterIsInstance<SttState.Result>().single()
            assertEquals("Tisch", result.transcript)
            assertEquals("the result names the take that was kept", 7L, result.takeId)
            assertEquals(3 * 1600 * 2, recorder.ingestedBytes?.size)
        }
    }

    @Test
    fun `a take ends at the first tap on Stop, to the sample`() = runTest {
        withTempModelRoot { root ->
            var now = 0L
            lateinit var adapter: TinyAsrSttAdapter
            fun tapStopAt(ms: Long) {
                now = ms * 1_000_000L
                runBlocking { adapter.finishListening() }
            }
            suspend fun keptMs(duringLoad: () -> Unit, duringRead: (Int) -> Unit): Int {
                now = 0L
                var reads = 0
                val recorder = FakeShadowRecorder()
                val frames = List(8) { ShortArray(1600) { 10 } }
                adapter = TinyAsrSttAdapter(
                    modelStore = TinyAsrModelStore(root),
                    runtime = object : TinyAsrNativeRuntime by FakeNativeRuntime() {
                        override fun loadModels(asrBytes: ByteArray, vadBytes: ByteArray): Long = 1L.also { duringLoad() }
                        override fun pushAudio(sessionPtr: Long, pcmFloat32: FloatArray, sampleCount: Int): String = "[]"
                    },
                    audioCapture = FakeAudioCapture(frames, buffered = frames, beginRecording = { 0L }, onRead = { duringRead(++reads) }),
                    shadowRecorder = recorder,
                    nativeDispatcher = StandardTestDispatcher(testScheduler),
                    nanoTime = { now },
                )
                assertTrue(adapter.startListening {})
                return (recorder.ingestedBytes?.size ?: 0) / 2 / 16
            }

            assertEquals("between two frames", 350, keptMs(duringLoad = { tapStopAt(350) }, duringRead = {}))
            assertEquals("tapped twice", 350, keptMs(duringLoad = { tapStopAt(350); tapStopAt(700) }, duringRead = {}))
            assertEquals("during a read", 250, keptMs(duringLoad = {}, duringRead = { if (it == 3) tapStopAt(250) }))
        }
    }

    @Test
    fun `a tap on Stop while the take is starting keeps the recorder closed`() = runTest {
        withTempModelRoot { root ->
            lateinit var adapter: TinyAsrSttAdapter
            var tapsStop = true
            val runtime = object : TinyAsrNativeRuntime by FakeNativeRuntime() {
                override fun isNativeLibraryAvailable(): Boolean {
                    if (tapsStop) runBlocking { adapter.finishListening() }
                    return true
                }
            }
            var opened = 0
            val capture = FakeAudioCapture(listOf(ShortArray(1600) { 10 }))
            adapter = TinyAsrSttAdapter(
                modelStore = TinyAsrModelStore(root),
                runtime = runtime,
                audioCapture = object : TinyAsrAudioCapture {
                    override fun openSession(): TinyAsrAudioSession {
                        opened++
                        return capture.openSession()
                    }
                },
                shadowRecorder = FakeShadowRecorder(),
                nativeDispatcher = StandardTestDispatcher(testScheduler),
            )
            adapter.stopListening()
            assertFalse(adapter.startListening {})
            assertEquals(0, opened)

            tapsStop = false
            adapter.stopListening()
            assertTrue("the next take starts as usual", adapter.startListening {})
            assertEquals(1, opened)
        }
    }

    @Test
    fun `adapter frees the model after two idle minutes but not before`() = runTest {
        withTempModelRoot { root ->
            val runtime = FakeNativeRuntime()
            val adapter = TinyAsrSttAdapter(
                modelStore = TinyAsrModelStore(root),
                runtime = runtime,
                audioCapture = FakeAudioCapture(List(2) { ShortArray(1600) { 10 } }),
                shadowRecorder = FakeShadowRecorder(),
                nativeDispatcher = StandardTestDispatcher(testScheduler),
            )
            assertTrue(adapter.startListening {})
            adapter.stopListening()
            advanceTimeBy(119_000L)
            assertEquals(0, runtime.freeModelsCalls)
            advanceTimeBy(2_000L)
            assertEquals(1, runtime.freeModelsCalls)
        }
    }

    private inline fun withTempModelRoot(
        seedDefaults: Boolean = true,
        block: (File) -> Unit,
    ) {
        val root = Files.createTempDirectory("dp-tinyasr-test").toFile()
        try {
            if (seedDefaults) {
                val sttDir = File(root, "stt").apply { mkdirs() }
                File(sttDir, "fr-de.tzf.gz").apply { writeBytes(gzip("asr-v1".toByteArray())) }
                File(sttDir, "silero_vad.onnx").apply { writeBytes("vad-v1".toByteArray()) }
            }
            block(root)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `probeMlKitMode falls back from MODE_ADVANCED to MODE_BASIC and returns null when both fail`() = runTest {
        val tried = mutableListOf<Int>()
        val basicMode = probeMlKitMode { mode ->
            tried += mode
            mode == SpeechRecognizerOptions.Mode.MODE_BASIC
        }
        assertEquals(SpeechRecognizerOptions.Mode.MODE_BASIC, basicMode)
        assertEquals(
            listOf(
                SpeechRecognizerOptions.Mode.MODE_ADVANCED,
                SpeechRecognizerOptions.Mode.MODE_BASIC,
            ),
            tried,
        )

        val none = probeMlKitMode { false }
        assertNull(none)
    }

    private fun gzip(bytes: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(bytes) }
        return out.toByteArray()
    }

    private class FakeNativeRuntime : TinyAsrNativeRuntime {
        var loadCalls = 0
        var freeModelsCalls = 0
        var freeSessionCalls = 0
        private var pushCalls = 0
        override fun isNativeLibraryAvailable(): Boolean = true
        override fun loadModels(asrBytes: ByteArray, vadBytes: ByteArray): Long = (++loadCalls).toLong()
        override fun freeModels(modelsPtr: Long) {
            freeModelsCalls++
        }
        override fun createSession(modelsPtr: Long, langs: String, beam: Int, lowCpu: Int): Long {
            pushCalls = 0
            return 100L
        }
        override fun pushAudio(sessionPtr: Long, pcmFloat32: FloatArray, sampleCount: Int): String? {
            pushCalls++
            return if (pushCalls == 1) {
                """[{"type":"partial","text":"Guten"}]"""
            } else {
                """[{"type":"commit","words":[{"text":"Guten","start":0.1,"end":0.4}]},{"type":"eou"}]"""
            }
        }
        override fun finishSession(sessionPtr: Long): String =
            """[{"type":"commit","words":[{"text":"Tag","start":0.45,"end":0.8}]}]"""
        override fun freeSession(sessionPtr: Long) {
            freeSessionCalls++
        }
    }

    private class FakeAudioCapture(
        private val frames: List<ShortArray>,
        private val buffered: List<ShortArray> = emptyList(),
        private val beginRecording: () -> Long = System::nanoTime,
        private val onRead: () -> Unit = {},
    ) : TinyAsrAudioCapture {
        var closed = false
        override fun openSession(): TinyAsrAudioSession {
            var index = 0
            val waiting = buffered.toMutableList()
            return object : TinyAsrAudioSession {
                override val startedAtNanos = beginRecording()
                override fun readBuffered(buffer: ShortArray): Int =
                    waiting.removeFirstOrNull()?.also { it.copyInto(buffer) }?.size ?: 0
                override fun read(buffer: ShortArray): Int {
                    onRead()
                    if (index >= frames.size) return -1
                    val src = frames[index++]
                    src.copyInto(buffer)
                    return src.size
                }
                override fun close() {
                    closed = true
                }
            }
        }
    }

    private class FakeShadowRecorder : LocalAudioShadowRecorder {
        var ingestedBytes: ByteArray? = null
        override val isRecording: StateFlow<Boolean> = MutableStateFlow(false)
        override val rmsLevel: StateFlow<Float> = MutableStateFlow(0f)
        override val takeId: StateFlow<Long?> = MutableStateFlow(null)
        override fun startRecording(): Long? = null
        override fun stopRecording() = Unit
        override fun ingestExternalPcm16k(pcmBytes: ByteArray): Long? {
            ingestedBytes = pcmBytes
            return 7L
        }
        override fun playLastRecording(onComplete: () -> Unit) = Unit
        override fun stopPlayback() = Unit
        override fun release() = Unit
    }
}
