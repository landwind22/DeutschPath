package com.deutschpath.core.speech

import android.content.Context
import android.media.AudioManager
import android.media.AudioRecord
import com.deutschpath.core.domain.repository.LocalAudioShadowRecorder
import com.deutschpath.core.domain.repository.LocalModelAdmissionGate
import com.deutschpath.core.model.LocalSttModelPaths
import com.deutschpath.core.model.SpokenWordTimestamp
import com.deutschpath.core.model.SttState
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

internal interface TinyAsrSttBackend {
    suspend fun isAvailable(): Boolean
    suspend fun startListening(onState: (SttState) -> Unit): Boolean
    suspend fun finishListening() = Unit
    suspend fun stopListening()
    fun unloadModel()
    fun release()
}

internal interface TinyAsrNativeRuntime {
    fun isNativeLibraryAvailable(): Boolean
    fun supportsFileLoading(): Boolean = false
    fun loadModels(asrBytes: ByteArray, vadBytes: ByteArray): Long
    fun loadModelsFromFiles(asrPath: String, vadPath: String): Long = 0L
    fun freeModels(modelsPtr: Long)
    fun createSession(modelsPtr: Long, langs: String, beam: Int, lowCpu: Int): Long
    fun pushAudio(sessionPtr: Long, pcmFloat32: FloatArray, sampleCount: Int): String?
    fun finishSession(sessionPtr: Long): String?
    fun freeSession(sessionPtr: Long)
}

internal interface TinyAsrAudioSession {
    /** When the recording began, on the clock of [System.nanoTime]. */
    val startedAtNanos: Long

    /** Waits for the next samples. */
    fun read(buffer: ShortArray): Int

    /** Takes samples that are already recorded and returns 0 when there are none. */
    fun readBuffered(buffer: ShortArray): Int
    fun close()
}

internal interface TinyAsrAudioCapture {
    fun openSession(): TinyAsrAudioSession?
}

internal object TinyAsrJniBridge {
    private const val EXPECTED_NATIVE_VERSION = 10

    @Volatile
    private var loadAttempted: Boolean = false

    @Volatile
    private var libraryLoaded: Boolean = false

    fun ensureLoaded(): Boolean {
        if (loadAttempted) return libraryLoaded
        synchronized(this) {
            if (!loadAttempted) {
                libraryLoaded = try {
                    System.loadLibrary("tinyasr_jni")
                    nativeVersion() == EXPECTED_NATIVE_VERSION
                } catch (_: UnsatisfiedLinkError) {
                    false
                } catch (_: SecurityException) {
                    false
                }
                loadAttempted = true
            }
            return libraryLoaded
        }
    }

    external fun nativeVersion(): Int
    external fun nativeLoadModels(asrBytes: ByteArray, vadBytes: ByteArray): Long
    external fun nativeLoadModelsFromFiles(asrPath: String, vadPath: String): Long
    external fun nativeFreeModels(modelsPtr: Long)
    external fun nativeCreateSession(modelsPtr: Long, langs: String, beam: Int, lowCpu: Int): Long
    external fun nativePushAudio(sessionPtr: Long, pcmFloat32: FloatArray, sampleCount: Int): String?
    external fun nativeFinishSession(sessionPtr: Long): String?
    external fun nativeFreeSession(sessionPtr: Long)
}

internal class JniTinyAsrNativeRuntime : TinyAsrNativeRuntime {
    override fun isNativeLibraryAvailable(): Boolean = TinyAsrJniBridge.ensureLoaded()
    override fun supportsFileLoading(): Boolean = true
    override fun loadModels(asrBytes: ByteArray, vadBytes: ByteArray): Long =
        TinyAsrJniBridge.nativeLoadModels(asrBytes, vadBytes)
    override fun loadModelsFromFiles(asrPath: String, vadPath: String): Long =
        TinyAsrJniBridge.nativeLoadModelsFromFiles(asrPath, vadPath)
    override fun freeModels(modelsPtr: Long) = TinyAsrJniBridge.nativeFreeModels(modelsPtr)
    override fun createSession(modelsPtr: Long, langs: String, beam: Int, lowCpu: Int): Long =
        TinyAsrJniBridge.nativeCreateSession(modelsPtr, langs, beam, lowCpu)
    override fun pushAudio(sessionPtr: Long, pcmFloat32: FloatArray, sampleCount: Int): String? =
        TinyAsrJniBridge.nativePushAudio(sessionPtr, pcmFloat32, sampleCount)
    override fun finishSession(sessionPtr: Long): String? =
        TinyAsrJniBridge.nativeFinishSession(sessionPtr)
    override fun freeSession(sessionPtr: Long) = TinyAsrJniBridge.nativeFreeSession(sessionPtr)
}

internal class TinyAsrModelStore(
    private val modelsRoot: File,
    private val tempCacheDir: File? = null,
) {
    fun resolveAsrFile(): File? =
        listOf(
            File(modelsRoot, LocalSttModelPaths.TINY_ASR_RELATIVE_PATH),
            File(modelsRoot, LocalSttModelPaths.TINY_ASR_RAW_RELATIVE_PATH),
        ).firstOrNull { it.isFile && it.length() > 0L }

    fun resolveVadFile(): File? =
        File(modelsRoot, LocalSttModelPaths.SILERO_VAD_RELATIVE_PATH)
            .takeIf { it.isFile && it.length() > 0L }

    fun areModelsInstalled(): Boolean = resolveAsrFile() != null && resolveVadFile() != null

    fun readAsrBytes(file: File): ByteArray = readModelBytes(file, MAX_ASR_DECOMPRESSED_BYTES)

    fun readVadBytes(file: File): ByteArray = readModelBytes(file, MAX_VAD_DECOMPRESSED_BYTES)

    fun cleanupStaleTempFiles() {
        val dir = tempCacheDir ?: return
        val files = runCatching {
            if (!dir.isDirectory) return
            dir.listFiles { file ->
                file.isFile && file.name.startsWith(TEMP_FILE_PREFIX) && file.name.endsWith(TEMP_FILE_SUFFIX)
            }
        }.getOrNull() ?: return
        files.forEach { file -> runCatching { file.delete() } }
    }

    fun <T> withUncompressedModelPaths(
        asrFile: File,
        vadFile: File,
        block: (asrPath: String, vadPath: String) -> T,
    ): T {
        val tempFiles = mutableListOf<File>()
        try {
            val asrPath = materializeUncompressedPath(asrFile, MAX_ASR_DECOMPRESSED_BYTES, tempFiles)
            val vadPath = materializeUncompressedPath(vadFile, MAX_VAD_DECOMPRESSED_BYTES, tempFiles)
            return block(asrPath, vadPath)
        } finally {
            tempFiles.forEach { file -> runCatching { file.delete() } }
        }
    }

    private fun materializeUncompressedPath(
        file: File,
        maxDecompressedBytes: Long,
        tempFiles: MutableList<File>,
    ): String {
        val (stream, gzip) = openModelStream(file)
        return stream.use { input ->
            if (!gzip) {
                val len = file.length()
                if (len == 0L) {
                    throw IllegalArgumentException("Model file ${file.name} is empty.")
                }
                if (len > maxDecompressedBytes) {
                    throwOversized(file, maxDecompressedBytes)
                }
                return@use file.absolutePath
            }
            val parent = (tempCacheDir ?: file.parentFile)?.apply { mkdirs() }
                ?: throw IllegalStateException("No temp directory available for ${file.name}.")
            val tempFile = File.createTempFile(TEMP_FILE_PREFIX, TEMP_FILE_SUFFIX, parent)
            tempFiles += tempFile
            FileOutputStream(tempFile).use { output ->
                copyBounded(input, output, file, maxDecompressedBytes)
            }
            tempFile.absolutePath
        }
    }

    fun readModelBytes(file: File, maxDecompressedBytes: Long): ByteArray {
        val (input, gzip) = openModelStream(file)
        return input.use { stream ->
            if (!gzip && file.length() > maxDecompressedBytes) {
                throwOversized(file, maxDecompressedBytes)
            }
            val initialCapacity = if (gzip) {
                STREAM_BUFFER_BYTES
            } else {
                file.length().coerceIn(0L, maxDecompressedBytes).toInt()
            }
            val out = ByteArrayOutputStream(initialCapacity)
            copyBounded(stream, out, file, maxDecompressedBytes)
            out.toByteArray()
        }
    }

    private fun copyBounded(
        input: InputStream,
        output: OutputStream,
        file: File,
        maxDecompressedBytes: Long,
    ) {
        val buffer = ByteArray(STREAM_BUFFER_BYTES)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            total += read
            if (total > maxDecompressedBytes) {
                throwOversized(file, maxDecompressedBytes)
            }
            output.write(buffer, 0, read)
        }
        if (total == 0L) {
            throw IllegalArgumentException("Model file ${file.name} is empty.")
        }
    }

    private fun openModelStream(file: File): Pair<InputStream, Boolean> {
        val buffered = BufferedInputStream(FileInputStream(file))
        return try {
            buffered.mark(2)
            val b0 = buffered.read()
            val b1 = buffered.read()
            buffered.reset()
            val gzip = b0 == 0x1F && b1 == 0x8B
            val stream: InputStream = if (gzip) GZIPInputStream(buffered) else buffered
            stream to gzip
        } catch (e: Exception) {
            runCatching { buffered.close() }
            throw e
        }
    }

    private fun throwOversized(file: File, maxDecompressedBytes: Long): Nothing {
        val limitText = if (maxDecompressedBytes >= 1024L * 1024L) {
            "${maxDecompressedBytes / (1024L * 1024L)} MB"
        } else {
            "$maxDecompressedBytes bytes"
        }
        throw IllegalArgumentException("Model ${file.name} exceeds max decompressed size of $limitText.")
    }

    companion object {
        const val MAX_ASR_DECOMPRESSED_BYTES = 128L * 1024L * 1024L
        const val MAX_VAD_DECOMPRESSED_BYTES = 16L * 1024L * 1024L
        private const val STREAM_BUFFER_BYTES = 16 * 1024
        private const val TEMP_FILE_PREFIX = "tinyasr_"
        private const val TEMP_FILE_SUFFIX = ".bin"
    }
}

internal class TinyAsrEventParser(
    private val json: Json = Json { ignoreUnknownKeys = true },
) {
    data class ParseUpdate(
        val displayText: String,
        val endOfUtterance: Boolean,
        val wordTimestamps: List<SpokenWordTimestamp>,
    )

    private data class WordToken(
        val text: String,
        val join: Boolean = false,
    )

    private val committedWords = mutableListOf<WordToken>()
    private val committedTimestamps = mutableListOf<SpokenWordTimestamp>()
    private var partialTokens: List<WordToken> = emptyList()
    private var lastPartialText: String = ""

    fun consume(rawJson: String?): ParseUpdate {
        if (rawJson.isNullOrBlank()) return snapshot(endOfUtterance = false)
        val events = try {
            json.parseToJsonElement(rawJson) as? JsonArray
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } ?: return snapshot(endOfUtterance = false)
        var eou = false
        events.forEach { element ->
            val obj = element as? JsonObject ?: return@forEach
            val type = (obj["type"] as? JsonPrimitive)?.contentOrNull?.lowercase(Locale.ROOT).orEmpty()
            when (type) {
                "commit", "replace" -> {
                    if (type == "replace") {
                        committedWords.clear()
                        committedTimestamps.clear()
                    }
                    val words = obj["words"] as? JsonArray
                    if (words != null) {
                        parseWordEntries(words).forEach { (token, timestamp) ->
                            committedWords += token
                            if (timestamp != null) {
                                committedTimestamps += timestamp
                            }
                        }
                    } else {
                        (obj["text"] as? JsonPrimitive)?.contentOrNull?.trim()
                            ?.takeIf { it.isNotEmpty() }
                            ?.let { committedWords += WordToken(it) }
                    }
                    partialTokens = emptyList()
                    lastPartialText = ""
                }
                "partial" -> {
                    val open = obj["open"] as? JsonArray
                    val tail = obj["tail"] as? JsonArray
                    if (open != null || tail != null) {
                        partialTokens = buildList {
                            open?.let { array -> addAll(parseWordTokens(array)) }
                            tail?.let { array -> addAll(parseWordTokens(array)) }
                        }
                        lastPartialText = ""
                    } else {
                        partialTokens = emptyList()
                        lastPartialText = (obj["text"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                    }
                }
                "eou", "end_of_utterance" -> {
                    val hasProbability = obj.containsKey("p")
                    val probability = (obj["p"] as? JsonPrimitive)?.doubleOrNull
                    if (!hasProbability || (probability != null && probability.isFinite() && probability > EOU_THRESHOLD)) {
                        eou = true
                    }
                }
            }
        }
        return snapshot(endOfUtterance = eou)
    }

    private fun parseWordToken(wordObj: JsonObject): WordToken? {
        val text = (wordObj["text"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        if (text.isEmpty()) return null
        val join = (wordObj["join"] as? JsonPrimitive)?.booleanOrNull == true
        return WordToken(text = text, join = join)
    }

    private fun parseWordTokens(words: JsonArray): List<WordToken> =
        words.mapNotNull { wordElement ->
            val wordObj = wordElement as? JsonObject ?: return@mapNotNull null
            parseWordToken(wordObj)
        }

    private fun parseWordEntries(words: JsonArray): List<Pair<WordToken, SpokenWordTimestamp?>> =
        words.mapNotNull { wordElement ->
            val wordObj = wordElement as? JsonObject ?: return@mapNotNull null
            val token = parseWordToken(wordObj) ?: return@mapNotNull null
            val start = (wordObj["start"] as? JsonPrimitive)?.doubleOrNull
            val end = (wordObj["end"] as? JsonPrimitive)?.doubleOrNull
            val timestamp = if (start != null && end != null && start.isFinite() && end.isFinite() && start >= 0.0 && end >= start) {
                SpokenWordTimestamp(
                    word = token.text,
                    startSeconds = start,
                    endSeconds = end,
                )
            } else {
                null
            }
            token to timestamp
        }

    private fun formatTokens(tokens: List<WordToken>): String = buildString {
        tokens.forEachIndexed { index, token ->
            if (index > 0 && !token.join) {
                append(' ')
            }
            append(token.text)
        }
    }

    private fun snapshot(endOfUtterance: Boolean): ParseUpdate {
        val display = when {
            partialTokens.isNotEmpty() -> formatTokens(committedWords + partialTokens)
            lastPartialText.isNotEmpty() -> {
                val prefix = formatTokens(committedWords)
                if (prefix.isEmpty()) lastPartialText else "$prefix $lastPartialText"
            }
            else -> formatTokens(committedWords)
        }
        return ParseUpdate(
            displayText = display,
            endOfUtterance = endOfUtterance,
            wordTimestamps = committedTimestamps.toList(),
        )
    }

    private companion object {
        const val EOU_THRESHOLD = 0.5
    }
}

internal class AndroidTinyAsrAudioCapture(
    context: Context,
) : TinyAsrAudioCapture {
    private val appContext = context.applicationContext

    override fun openSession(): TinyAsrAudioSession? {
        val (recorder, _) = openPcm16kAudioRecord(
            context = appContext,
            minBufferFloorBytes = SAMPLE_RATE * 2 * BUFFER_SECONDS,
        ) ?: return null
        return try {
            val startedAt = System.nanoTime()
            recorder.startRecording()
            val focus = AndroidSpeechAudioFocus(appContext, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            focus.acquire(onLost = {})
            object : TinyAsrAudioSession {
                override val startedAtNanos = startedAt
                override fun read(buffer: ShortArray): Int = recorder.read(buffer, 0, buffer.size)
                override fun readBuffered(buffer: ShortArray): Int =
                    recorder.read(buffer, 0, buffer.size, AudioRecord.READ_NON_BLOCKING)
                override fun close() {
                    focus.release()
                    runCatching { recorder.stop() }
                    runCatching { recorder.release() }
                }
            }
        } catch (_: IllegalStateException) {
            recorder.release()
            null
        }
    }

    companion object {
        const val SAMPLE_RATE = 16_000
        const val FRAME_SAMPLES = 1_600

        /** Holds the speech that arrives while the model loads or a slow decode blocks the reader. */
        private const val BUFFER_SECONDS = 4
        const val BUFFER_SAMPLES = SAMPLE_RATE * BUFFER_SECONDS
    }
}

internal class TinyAsrSttAdapter(
    private val modelStore: TinyAsrModelStore,
    private val runtime: TinyAsrNativeRuntime,
    private val audioCapture: TinyAsrAudioCapture,
    private val shadowRecorder: LocalAudioShadowRecorder,
    nativeDispatcher: CoroutineDispatcher? = null,
    private val admissionGate: LocalModelAdmissionGate = LocalModelAdmissionGate { true },
    private val nanoTime: () -> Long = System::nanoTime,
    private val onWarning: (String, Throwable?) -> Unit = { _, _ -> },
) : TinyAsrSttBackend {

    private data class ModelFingerprint(
        val asrPath: String,
        val asrLastModified: Long,
        val asrSize: Long,
        val vadPath: String,
        val vadLastModified: Long,
        val vadSize: Long,
    )

    private val ownedExecutor: ExecutorService? = if (nativeDispatcher == null) {
        Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "tinyasr-jni").apply { isDaemon = true }
        }
    } else {
        null
    }
    private val activeDispatcher: CoroutineDispatcher =
        nativeDispatcher ?: ownedExecutor!!.asCoroutineDispatcher()
    private val nativeScope = CoroutineScope(SupervisorJob() + activeDispatcher)
    private val engineMutex = Mutex()
    private val stateLock = Any()
    private val listening = AtomicBoolean(false)

    /** When the learner tapped Stop, or null while they talk. [stopListening] clears it, and runs before every take. */
    @Volatile
    private var finishedAtNanos: Long? = null

    private var idleUnloadJob: Job? = null
    private var loadedModelsPtr: Long = 0L
    private var loadedFingerprint: ModelFingerprint? = null
    private var pendingUnload: Boolean = false
    private var released: Boolean = false
    private var unloadEpoch: Long = 0L
    private var sessionSeq: Long = 0L

    init {
        try {
            nativeScope.launch {
                engineMutex.withLock {
                    modelStore.cleanupStaleTempFiles()
                }
            }
        } catch (e: RejectedExecutionException) {
            onWarning("TinyASR startup temp cleanup skipped", e)
        }
    }

    override suspend fun isAvailable(): Boolean {
        if (synchronized(stateLock) { released }) return false
        return modelStore.areModelsInstalled() && runtime.isNativeLibraryAvailable()
    }

    override suspend fun startListening(onState: (SttState) -> Unit): Boolean {
        if (!isAvailable()) return false
        val mySession = synchronized(stateLock) {
            if (released) return false
            idleUnloadJob?.cancel()
            idleUnloadJob = null
            ++sessionSeq
        }
        return try {
            withContext(activeDispatcher) {
                engineMutex.withLock {
                    drainPendingUnloadLocked()
                    val epochBeforeLoad = synchronized(stateLock) {
                        if (released || sessionSeq != mySession || finishedAtNanos != null) return@withLock false
                        unloadEpoch
                    }
                    val audioSession = audioCapture.openSession() ?: run {
                        drainPendingUnloadLocked()
                        return@withLock false
                    }
                    val modelsPtr = ensureModelsLoadedLocked()
                    if (modelsPtr == null || isSessionAbortedLocked(mySession, epochBeforeLoad)) {
                        audioSession.close()
                        drainPendingUnloadLocked()
                        return@withLock false
                    }
                    val sessionPtr = runNativeOrFallback("TinyASR session creation", 0L) {
                        runtime.createSession(
                            modelsPtr = modelsPtr,
                            langs = "de",
                            beam = DEFAULT_BEAM,
                            lowCpu = 1,
                        )
                    }
                    if (sessionPtr == 0L) {
                        audioSession.close()
                        drainPendingUnloadLocked()
                        return@withLock false
                    }
                    val abortedBeforeStart = synchronized(stateLock) {
                        val abort = isSessionAbortedLocked(mySession, epochBeforeLoad)
                        if (!abort) {
                            listening.set(true)
                        }
                        abort
                    }
                    if (abortedBeforeStart) {
                        audioSession.close()
                        freeSessionSafely(sessionPtr)
                        drainPendingUnloadLocked()
                        return@withLock false
                    }
                    val parser = TinyAsrEventParser()
                    val shortBuf = ShortArray(AndroidTinyAsrAudioCapture.FRAME_SAMPLES)
                    val floatBuf = FloatArray(AndroidTinyAsrAudioCapture.FRAME_SAMPLES)
                    val pcmOut = ByteArrayOutputStream()
                    var totalPcmBytes = 0L
                    var sawSpeech = false
                    var zeroReads = 0
                    var lastText = ""
                    var samplesSinceNewText = 0
                    var samplesAfterFinish = 0

                    /** The recorder runs on while the model loads or decodes. What came after the tap on Stop is not part of the take. */
                    fun samplesLeft(): Long {
                        val kept = totalPcmBytes / 2
                        val cap = MAX_CAPTURE_PCM_BYTES / 2 - kept
                        val finishedAt = finishedAtNanos ?: return cap
                        val beforeStop = (finishedAt - audioSession.startedAtNanos) * AndroidTinyAsrAudioCapture.SAMPLE_RATE / 1_000_000_000L
                        return minOf(cap, beforeStop - kept)
                    }
                    onState(SttState.Listening(engineName = ENGINE_LABEL))
                    try {
                        while (listening.get() && samplesLeft() > 0) {
                            currentCoroutineContext().ensureActive()
                            // Speech from before the tap can still wait in the buffer, so it is read before the take ends.
                            val finishing = finishedAtNanos != null
                            if (finishing && samplesAfterFinish >= AndroidTinyAsrAudioCapture.BUFFER_SAMPLES) break
                            val read = if (finishing) audioSession.readBuffered(shortBuf) else audioSession.read(shortBuf)
                            if (read < 0) break
                            if (finishing) samplesAfterFinish += read
                            if (read == 0) {
                                if (finishing) break
                                zeroReads++
                                if (zeroReads >= MAX_CONSECUTIVE_ZERO_READS) break
                                delay(ZERO_READ_BACKOFF_MS)
                                continue
                            }
                            zeroReads = 0

                            // Asked again, because the tap can come during the read.
                            val samplesToKeep = minOf(read.toLong(), samplesLeft()).toInt()
                            if (samplesToKeep <= 0) break
                            val (byteBuf, rms) = packPcm16LeAndRms(shortBuf, samplesToKeep, floatBuf)
                            pcmOut.write(byteBuf)
                            totalPcmBytes += byteBuf.size
                            val rmsDb = (rms * 12.0).toFloat().coerceIn(0f, 12f)
                            val eventsJson = runtime.pushAudio(sessionPtr, floatBuf, samplesToKeep)
                            val update = parser.consume(eventsJson)
                            if (update.displayText.isNotBlank()) sawSpeech = true
                            onState(
                                SttState.Listening(
                                    partialText = update.displayText,
                                    rmsDb = rmsDb,
                                    engineName = ENGINE_LABEL,
                                ),
                            )
                            if (update.displayText == lastText) {
                                samplesSinceNewText += samplesToKeep
                            } else {
                                lastText = update.displayText
                                samplesSinceNewText = 0
                            }
                            // The model's own silence cutoff commits text without an "eou" event.
                            if (sawSpeech && (update.endOfUtterance || samplesSinceNewText >= SILENCE_CUTOFF_SAMPLES)) break
                        }
                        if (listening.get()) {
                            val finalUpdate = parser.consume(runtime.finishSession(sessionPtr))
                            currentCoroutineContext().ensureActive()
                            val capturedPcm = pcmOut.toByteArray()
                            var ingestFailed = false
                            val stillActive = synchronized(stateLock) {
                                if (released || sessionSeq != mySession) {
                                    false
                                } else {
                                    if (capturedPcm.isNotEmpty() && !shadowRecorder.ingestExternalPcm16k(capturedPcm)) {
                                        ingestFailed = true
                                    }
                                    true
                                }
                            }
                            if (stillActive) {
                                if (ingestFailed) {
                                    onWarning("TinyASR shadow audio ingestion failed", null)
                                }
                                if (finalUpdate.displayText.isNotBlank()) {
                                    onState(
                                        SttState.Result(
                                            transcript = finalUpdate.displayText,
                                            engineName = ENGINE_LABEL,
                                            wordTimestamps = finalUpdate.wordTimestamps,
                                        ),
                                    )
                                } else {
                                    onState(SttState.Error("No speech detected."))
                                }
                            }
                        }
                        true
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        onWarning("TinyASR session failed; falling back", e)
                        false
                    } catch (e: OutOfMemoryError) {
                        onWarning("TinyASR session ran out of memory; falling back", e)
                        false
                    } catch (e: UnsatisfiedLinkError) {
                        onWarning("TinyASR native link error; falling back", e)
                        false
                    } finally {
                        listening.set(false)
                        audioSession.close()
                        freeSessionSafely(sessionPtr)
                        drainPendingUnloadLocked()
                        scheduleIdleUnload()
                    }
                }
            }
        } catch (_: RejectedExecutionException) {
            false
        }
    }

    private fun scheduleIdleUnload() = synchronized(stateLock) {
        if (released) return@synchronized
        idleUnloadJob?.cancel()
        idleUnloadJob = nativeScope.launch {
            delay(IDLE_UNLOAD_MS)
            // startListening() replaces this job under the same lock, so a new take never loses its model.
            synchronized(stateLock) { if (idleUnloadJob === coroutineContext.job) unloadModel() }
        }
    }

    /** Another tap on Stop while the model loads does not move the end of the take. */
    override suspend fun finishListening() = synchronized(stateLock) {
        if (finishedAtNanos == null) finishedAtNanos = nanoTime()
    }

    override suspend fun stopListening() {
        synchronized(stateLock) {
            sessionSeq++
            finishedAtNanos = null
        }
        listening.set(false)
    }

    override fun unloadModel() {
        scheduleModelUnload(shutdownAfter = false)
    }

    override fun release() {
        scheduleModelUnload(shutdownAfter = true)
    }

    private fun scheduleModelUnload(shutdownAfter: Boolean) {
        synchronized(stateLock) {
            if (released) return
            if (shutdownAfter) {
                released = true
            }
            unloadEpoch++
            sessionSeq++
            pendingUnload = true
        }
        listening.set(false)
        try {
            nativeScope.launch {
                try {
                    engineMutex.withLock {
                        drainPendingUnloadLocked()
                    }
                } finally {
                    if (shutdownAfter) {
                        ownedExecutor?.shutdown()
                    }
                }
            }
        } catch (_: RejectedExecutionException) {
            if (shutdownAfter) {
                ownedExecutor?.shutdown()
            }
        }
    }

    private fun drainPendingUnloadLocked() {
        while (true) {
            synchronized(stateLock) {
                if (!pendingUnload) return
                pendingUnload = false
            }
            freeLoadedModelsLocked()
        }
    }

    private fun isSessionAbortedLocked(mySession: Long, epochBeforeLoad: Long): Boolean =
        synchronized(stateLock) {
            released || pendingUnload || unloadEpoch != epochBeforeLoad || sessionSeq != mySession
        }

    private inline fun <T> runNativeOrFallback(
        operation: String,
        fallback: T,
        block: () -> T,
    ): T = try {
        block()
    } catch (ce: CancellationException) {
        throw ce
    } catch (e: Exception) {
        onWarning("$operation failed; falling back", e)
        fallback
    } catch (e: OutOfMemoryError) {
        onWarning("$operation ran out of memory; falling back", e)
        fallback
    } catch (e: UnsatisfiedLinkError) {
        onWarning("$operation native symbol missing; falling back", e)
        fallback
    }

    private fun freeSessionSafely(sessionPtr: Long) {
        runCatching { runtime.freeSession(sessionPtr) }
            .onFailure { onWarning("TinyASR session free failed", it) }
    }

    private fun ensureModelsLoadedLocked(): Long? {
        val asrFile = modelStore.resolveAsrFile() ?: return null
        val vadFile = modelStore.resolveVadFile() ?: return null
        val fingerprint = ModelFingerprint(
            asrPath = asrFile.absolutePath,
            asrLastModified = asrFile.lastModified(),
            asrSize = asrFile.length(),
            vadPath = vadFile.absolutePath,
            vadLastModified = vadFile.lastModified(),
            vadSize = vadFile.length(),
        )
        if (loadedModelsPtr != 0L && loadedFingerprint == fingerprint) {
            return loadedModelsPtr
        }
        if (!admissionGate.canLoadModel(LocalSttModelPaths.TINY_ASR_MODEL_ID)) {
            onWarning("TinyASR load skipped due to live RAM admission limit; falling back", null)
            return null
        }
        freeLoadedModelsLocked()
        return runNativeOrFallback("TinyASR model load", null) {
            val ptr = if (runtime.supportsFileLoading()) {
                modelStore.withUncompressedModelPaths(asrFile, vadFile) { asrPath, vadPath ->
                    runtime.loadModelsFromFiles(asrPath, vadPath)
                }
            } else {
                val asrBytes = modelStore.readAsrBytes(asrFile)
                val vadBytes = modelStore.readVadBytes(vadFile)
                runtime.loadModels(asrBytes, vadBytes)
            }
            if (ptr == 0L) {
                null
            } else {
                loadedModelsPtr = ptr
                loadedFingerprint = fingerprint
                ptr
            }
        }
    }

    private fun freeLoadedModelsLocked() {
        val ptr = loadedModelsPtr
        loadedModelsPtr = 0L
        loadedFingerprint = null
        if (ptr != 0L) {
            runCatching { runtime.freeModels(ptr) }
                .onFailure { onWarning("TinyASR model free failed", it) }
        }
    }

    companion object {
        const val ENGINE_LABEL = "TinyASR Local"
        const val ENGINE_NAME = "TinyASR Local (de-DE)"
        private const val DEFAULT_BEAM = 4
        private const val MAX_CAPTURE_SECONDS = 30L
        private const val MAX_CAPTURE_PCM_BYTES =
            AndroidTinyAsrAudioCapture.SAMPLE_RATE.toLong() * 2L * MAX_CAPTURE_SECONDS
        private const val MAX_CONSECUTIVE_ZERO_READS = 100
        private const val SILENCE_CUTOFF_SAMPLES = AndroidTinyAsrAudioCapture.SAMPLE_RATE * 32 / 10
        private const val IDLE_UNLOAD_MS = 120_000L
        private const val ZERO_READ_BACKOFF_MS = 5L
    }
}
