package com.deutschpath.core.speech

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer as AndroidSpeechRecognizer
import android.util.Log
import com.deutschpath.core.domain.repository.LocalAudioShadowRecorder
import com.deutschpath.core.domain.repository.LocalModelAdmissionGate
import com.deutschpath.core.domain.repository.SpeechRecognizerEngine
import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.domain.repository.currentOrDefault
import com.deutschpath.core.model.LocalSttModelPaths
import com.deutschpath.core.model.SttEnginePreference
import com.deutschpath.core.model.SttState
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.audio.AudioSource
import com.google.mlkit.genai.speechrecognition.SpeechRecognition
import com.google.mlkit.genai.speechrecognition.SpeechRecognizer
import com.google.mlkit.genai.speechrecognition.SpeechRecognizerOptions
import com.google.mlkit.genai.speechrecognition.SpeechRecognizerRequest
import com.google.mlkit.genai.speechrecognition.SpeechRecognizerResponse
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal interface MlKitSttBackend {
    suspend fun isAvailable(): Boolean
    fun resolvedEngineName(): String = "ML Kit GenAI STT (de-DE)"
    suspend fun startListening(onState: (SttState) -> Unit): Boolean
    suspend fun finishListening() = Unit
    suspend fun stopListening()
    fun release()
}

internal interface SystemSttBackend {
    fun startListening(onState: (SttState) -> Unit)
    fun finishListening() = Unit
    fun stopListening()
    fun release()
}

internal suspend fun probeMlKitMode(
    tryMode: suspend (Int) -> Boolean,
): Int? {
    if (tryMode(SpeechRecognizerOptions.Mode.MODE_ADVANCED)) {
        return SpeechRecognizerOptions.Mode.MODE_ADVANCED
    }
    if (tryMode(SpeechRecognizerOptions.Mode.MODE_BASIC)) {
        return SpeechRecognizerOptions.Mode.MODE_BASIC
    }
    return null
}

@Singleton
class SpeechRecognizerEngineImpl internal constructor(
    private val preferencesRepository: UserPreferencesRepository,
    private val tinyAsrAdapter: TinyAsrSttBackend,
    private val mlKitAdapter: MlKitSttBackend,
    private val androidAdapter: SystemSttBackend,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) : SpeechRecognizerEngine {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        preferencesRepository: UserPreferencesRepository,
        shadowRecorder: LocalAudioShadowRecorder,
        admissionGate: LocalModelAdmissionGate,
    ) : this(
        preferencesRepository = preferencesRepository,
        tinyAsrAdapter = TinyAsrSttAdapter(
            modelStore = TinyAsrModelStore(
                modelsRoot = File(context.applicationContext.filesDir, LocalSttModelPaths.MODELS_ROOT_DIR),
                tempCacheDir = context.applicationContext.cacheDir,
            ),
            runtime = JniTinyAsrNativeRuntime(),
            audioCapture = AndroidTinyAsrAudioCapture(context.applicationContext),
            shadowRecorder = shadowRecorder,
            admissionGate = admissionGate,
            onWarning = { message, error -> Log.w("TinyAsr", message, error) },
        ),
        mlKitAdapter = MlKitGenAiSttAdapter(),
        androidAdapter = AndroidOfflineSttAdapter(context.applicationContext),
    )

    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val mainScope = CoroutineScope(SupervisorJob() + mainDispatcher)

    private val _state = MutableStateFlow<SttState>(SttState.Idle)
    override val state: StateFlow<SttState> = _state.asStateFlow()

    private val _activeEngineName = MutableStateFlow(ANDROID_ENGINE_NAME)
    override val activeEngineName: StateFlow<String> = _activeEngineName.asStateFlow()

    private val sessionSeq = AtomicLong(0L)
    private val finishedSessionSeq = AtomicLong(0L)
    private val activeTinyAsrSessionSeq = AtomicLong(0L)
    private val availabilitySeq = AtomicLong(0L)
    private val sessionMutex = Mutex()
    private val jobLock = Any()
    private var listenJob: Job? = null
    private var availabilityJob: Job? = null

    init {
        refreshAvailability()
    }

    override fun refreshAvailability() {
        val mySeq = availabilitySeq.incrementAndGet()
        val prevJob = synchronized(jobLock) {
            availabilityJob.also { availabilityJob = null }
        }
        prevJob?.cancel()
        val job = scope.launch {
            val preference = preferencesRepository.currentOrDefault().sttEnginePreference
            val resolved = resolvePreferredEngineName(preference)
            if (availabilitySeq.get() == mySeq) {
                _activeEngineName.value = resolved
            }
        }
        synchronized(jobLock) {
            if (availabilitySeq.get() == mySeq) {
                availabilityJob = job
            } else {
                job.cancel()
            }
        }
    }

    override fun unloadLocalModel() {
        val activeTinySession = activeTinyAsrSessionSeq.get()
        val nextSeq = activeTinySession + 1L
        if (activeTinySession != 0L && sessionSeq.compareAndSet(activeTinySession, nextSeq)) {
            activeTinyAsrSessionSeq.compareAndSet(activeTinySession, 0L)
            val prevJob = synchronized(jobLock) {
                if (sessionSeq.get() == nextSeq) {
                    listenJob.also { listenJob = null }
                } else {
                    null
                }
            }
            prevJob?.cancel()
            if (sessionSeq.get() == nextSeq && _state.value is SttState.Listening) {
                _state.value = SttState.Error("Local speech model unloaded. Tap the mic to retry.")
            }
        }
        tinyAsrAdapter.unloadModel()
        refreshAvailability()
    }

    private suspend fun resolvePreferredEngineName(preference: SttEnginePreference): String = when (preference) {
        SttEnginePreference.AUTO, SttEnginePreference.TINY_ASR -> when {
            tinyAsrAdapter.isAvailable() -> TinyAsrSttAdapter.ENGINE_NAME
            mlKitAdapter.isAvailable() -> mlKitAdapter.resolvedEngineName()
            else -> ANDROID_ENGINE_NAME
        }
        SttEnginePreference.MLKIT_GENAI ->
            if (mlKitAdapter.isAvailable()) mlKitAdapter.resolvedEngineName() else ANDROID_ENGINE_NAME
        SttEnginePreference.ANDROID_OFFLINE -> ANDROID_ENGINE_NAME
    }

    override fun startListening() {
        val mySession = sessionSeq.incrementAndGet()
        val prevJob = synchronized(jobLock) {
            listenJob.also { listenJob = null }
        }
        _state.value = SttState.Listening(partialText = "", engineName = _activeEngineName.value)
        val emitState: (SttState) -> Unit = { newState ->
            synchronized(jobLock) {
                if (sessionSeq.get() == mySession) {
                    _state.value = newState
                }
            }
        }
        // A tap on Stop while a recognizer is still being picked ends the take, so that no mic opens after it.
        fun isOver(): Boolean {
            if (finishedSessionSeq.get() == mySession) settleIfStillListening(mySession)
            return sessionSeq.get() != mySession
        }
        val job = scope.launch {
            prevJob?.cancelAndJoin()
            stopAllAdaptersLocked()
            if (isOver()) return@launch
            val preference = preferencesRepository.currentOrDefault().sttEnginePreference
            if (isOver()) return@launch
            if ((preference == SttEnginePreference.AUTO || preference == SttEnginePreference.TINY_ASR) &&
                tinyAsrAdapter.isAvailable()
            ) {
                if (isOver()) return@launch
                _activeEngineName.value = TinyAsrSttAdapter.ENGINE_NAME
                activeTinyAsrSessionSeq.set(mySession)
                val succeeded = try {
                    if (isOver()) return@launch
                    tinyAsrAdapter.startListening(emitState)
                } finally {
                    activeTinyAsrSessionSeq.compareAndSet(mySession, 0L)
                }
                if (succeeded) {
                    settleIfStillListening(mySession)
                    return@launch
                }
            }
            if (isOver()) return@launch
            if (preference != SttEnginePreference.ANDROID_OFFLINE && mlKitAdapter.isAvailable()) {
                if (isOver()) return@launch
                _activeEngineName.value = mlKitAdapter.resolvedEngineName()
                val succeeded = mlKitAdapter.startListening(emitState)
                if (succeeded) {
                    settleIfStillListening(mySession)
                    return@launch
                }
            }
            if (isOver()) return@launch
            _activeEngineName.value = ANDROID_ENGINE_NAME
            withContext(mainDispatcher) {
                if (!isOver()) androidAdapter.startListening(emitState)
            }
        }
        synchronized(jobLock) {
            if (sessionSeq.get() == mySession) {
                listenJob = job
            } else {
                job.cancel()
            }
        }
    }

    override fun finishListening() {
        val mySession = sessionSeq.get()
        if (_state.value !is SttState.Listening) return
        finishedSessionSeq.set(mySession)
        scope.launch {
            sessionMutex.withLock {
                if (sessionSeq.get() != mySession) return@launch
                tinyAsrAdapter.finishListening()
                mlKitAdapter.finishListening()
                withContext(mainDispatcher) { androidAdapter.finishListening() }
            }
            delay(if (activeTinyAsrSessionSeq.get() == mySession) TINY_ASR_FINALIZE_TIMEOUT_MS else FINALIZE_TIMEOUT_MS)
            settleIfStillListening(mySession)
        }
    }

    /** A recognizer may end without a final result. Use the last partial then, so the mic never sticks on. */
    private fun settleIfStillListening(session: Long) {
        synchronized(jobLock) {
            val last = _state.value
            if (last !is SttState.Listening || !sessionSeq.compareAndSet(session, session + 1L)) return
            _state.value = if (last.partialText.isNotBlank()) {
                SttState.Result(transcript = last.partialText.trim(), engineName = last.engineName)
            } else {
                SttState.Error("No speech detected.")
            }
        }
        scope.launch { stopAllAdaptersLocked(expectedSeq = session + 1L) }
    }

    override fun stopListening() {
        val stopSeq: Long
        val prevJob = synchronized(jobLock) {
            stopSeq = sessionSeq.incrementAndGet()
            if (_state.value is SttState.Listening) {
                _state.value = SttState.Idle
            }
            listenJob.also { listenJob = null }
        }
        prevJob?.cancel()
        scope.launch {
            stopAllAdaptersLocked(expectedSeq = stopSeq)
        }
    }

    private suspend fun stopAllAdaptersLocked(expectedSeq: Long? = null) {
        sessionMutex.withLock {
            if (expectedSeq != null && sessionSeq.get() != expectedSeq) return
            tinyAsrAdapter.stopListening()
            mlKitAdapter.stopListening()
            withContext(mainDispatcher) { androidAdapter.stopListening() }
        }
    }

    override fun reset() {
        stopListening()
        _state.value = SttState.Idle
    }

    override fun release() {
        stopListening()
        tinyAsrAdapter.release()
        mlKitAdapter.release()
        mainScope.launch { androidAdapter.release() }
    }

    private companion object {
        const val ANDROID_ENGINE_NAME = "Android Offline STT (de-DE)"
        const val FINALIZE_TIMEOUT_MS = 2_500L

        /** TinyASR may still be loading its model when the learner taps done. */
        const val TINY_ASR_FINALIZE_TIMEOUT_MS = 10_000L
    }
}

private class MlKitGenAiSttAdapter : MlKitSttBackend {
    private val executor = Executors.newSingleThreadExecutor()
    private val initMutex = Mutex()

    @Volatile
    private var recognizer: SpeechRecognizer? = null

    @Volatile
    private var activeMode: Int? = null

    @Volatile
    private var lastUnavailableAtMs: Long = 0L

    @Volatile
    private var released: Boolean = false

    private fun engineLabel(): String =
        if (activeMode == SpeechRecognizerOptions.Mode.MODE_BASIC) {
            "ML Kit GenAI STT · Basic"
        } else {
            "ML Kit GenAI STT"
        }

    override fun resolvedEngineName(): String = "${engineLabel()} (de-DE)"

    override suspend fun isAvailable(): Boolean = initMutex.withLock {
        if (released) return@withLock false
        if (recognizer != null) return@withLock true
        val now = System.currentTimeMillis()
        if (lastUnavailableAtMs != 0L && (now - lastUnavailableAtMs) < UNAVAILABLE_COOLDOWN_MS) {
            return@withLock false
        }
        val selectedMode = probeMlKitMode { mode ->
            if (released) return@probeMlKitMode false
            var client: SpeechRecognizer? = null
            var assigned = false
            try {
                val options = SpeechRecognizerOptions.Builder().apply {
                    executor = this@MlKitGenAiSttAdapter.executor
                    locale = Locale.GERMANY
                    preferredMode = mode
                }.build()
                client = SpeechRecognition.getClient(options)
                val status = withTimeoutOrNull(STATUS_TIMEOUT_MS) { client.checkStatus() }
                if (status == FeatureStatus.AVAILABLE && !released) {
                    recognizer = client
                    activeMode = mode
                    assigned = true
                    true
                } else {
                    false
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w("MlKitStt", "ML Kit STT availability probe failed for mode $mode", e)
                false
            } catch (e: LinkageError) {
                Log.w("MlKitStt", "ML Kit STT class unavailable for mode $mode", e)
                false
            } finally {
                if (!assigned) {
                    runCatching { client?.close() }
                }
            }
        }
        val available = selectedMode != null
        lastUnavailableAtMs = if (available) 0L else now
        available
    }

    override suspend fun startListening(onState: (SttState) -> Unit): Boolean {
        val client = recognizer ?: return false
        val label = engineLabel()
        return try {
            var latestPartial = ""
            val request = SpeechRecognizerRequest.Builder().apply {
                audioSource = AudioSource.fromMic()
            }.build()
            client.startRecognition(request).transformWhile { response ->
                emit(response)
                response !is SpeechRecognizerResponse.FinalTextResponse
            }.collect { response ->
                when (response) {
                    is SpeechRecognizerResponse.PartialTextResponse -> {
                        latestPartial = response.text
                        onState(SttState.Listening(partialText = latestPartial, engineName = label))
                    }
                    is SpeechRecognizerResponse.AudioLevelResponse -> {
                        onState(
                            SttState.Listening(
                                partialText = latestPartial,
                                rmsDb = response.audioLevel.toFloat(),
                                engineName = label,
                            ),
                        )
                    }
                    is SpeechRecognizerResponse.FinalTextResponse -> {
                        onState(SttState.Result(transcript = response.text, engineName = label))
                    }
                    is SpeechRecognizerResponse.ErrorResponse -> {
                        throw response.e
                    }
                    else -> Unit
                }
            }
            runCatching { client.stopRecognition() }
            true
        } catch (ce: CancellationException) {
            runCatching { client.stopRecognition() }
            throw ce
        } catch (_: Throwable) {
            false
        }
    }

    override suspend fun finishListening() = stopListening()

    override suspend fun stopListening() {
        runCatching { recognizer?.stopRecognition() }
    }

    override fun release() {
        released = true
        runCatching { recognizer?.close() }
        recognizer = null
        activeMode = null
        executor.shutdown()
    }

    private companion object {
        const val UNAVAILABLE_COOLDOWN_MS = 30_000L
        const val STATUS_TIMEOUT_MS = 6_000L
    }
}

private class AndroidOfflineSttAdapter(
    private val context: Context,
) : SystemSttBackend {
    private var recognizer: AndroidSpeechRecognizer? = null
    private var latestPartial = ""
    private var activeCallback: ((SttState) -> Unit)? = null
    private var onDeviceLacksGerman = false

    /** The on-device recognizer never sends audio away. The default one only prefers to stay offline. */
    private fun createRecognizer(): AndroidSpeechRecognizer =
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            !onDeviceLacksGerman &&
            AndroidSpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        ) {
            AndroidSpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        } else {
            AndroidSpeechRecognizer.createSpeechRecognizer(context)
        }

    override fun startListening(onState: (SttState) -> Unit) {
        activeCallback = onState
        if (!AndroidSpeechRecognizer.isRecognitionAvailable(context)) {
            onState(SttState.Error("Speech recognition service unavailable on this device. You can type your response instead."))
            return
        }
        val client = recognizer ?: createRecognizer().also {
            recognizer = it
            it.setRecognitionListener(listener)
        }
        latestPartial = ""
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "de-DE")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "de-DE")
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, "de-DE")
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        onState(SttState.Listening(engineName = "Android Offline STT"))
        runCatching { client.startListening(intent) }
            .onFailure {
                Log.w("AndroidStt", "The recognizer did not start", it)
                onState(SttState.Error("The microphone did not start. Tap the mic and try again."))
            }
    }

    override fun finishListening() {
        runCatching { recognizer?.stopListening() }
    }

    override fun stopListening() {
        activeCallback = null
        runCatching { recognizer?.cancel() }
    }

    override fun release() {
        activeCallback = null
        runCatching { recognizer?.destroy() }
        recognizer = null
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            activeCallback?.invoke(SttState.Listening(partialText = latestPartial, engineName = "Android Offline STT"))
        }

        override fun onBeginningOfSpeech() = Unit

        override fun onRmsChanged(rmsdB: Float) {
            activeCallback?.invoke(
                SttState.Listening(
                    partialText = latestPartial,
                    rmsDb = rmsdB.coerceIn(0f, 12f),
                    engineName = "Android Offline STT",
                ),
            )
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit

        override fun onError(error: Int) {
            val languageMissing = error == ERROR_LANGUAGE_NOT_SUPPORTED || error == ERROR_LANGUAGE_UNAVAILABLE
            val callback = activeCallback
            if (languageMissing && !onDeviceLacksGerman && callback != null) {
                onDeviceLacksGerman = true
                runCatching { recognizer?.destroy() }
                recognizer = null
                startListening(callback)
                return
            }
            Log.w("AndroidStt", "Recognition failed with code $error")
            activeCallback?.invoke(SttState.Error(recognitionErrorMessage(error)))
        }

        override fun onResults(results: Bundle?) {
            val transcript = results
                ?.getStringArrayList(AndroidSpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (transcript.isNotEmpty()) {
                activeCallback?.invoke(SttState.Result(transcript = transcript, engineName = "Android Offline STT"))
            } else {
                activeCallback?.invoke(SttState.Error(recognitionErrorMessage(AndroidSpeechRecognizer.ERROR_NO_MATCH)))
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val text = partialResults
                ?.getStringArrayList(AndroidSpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                .orEmpty()
            if (text.isNotBlank()) {
                latestPartial = text
                activeCallback?.invoke(SttState.Listening(partialText = text, engineName = "Android Offline STT"))
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }
}

/** SpeechRecognizer constants from API 31, inlined because minSdk is 26. */
private const val ERROR_LANGUAGE_NOT_SUPPORTED = 12
private const val ERROR_LANGUAGE_UNAVAILABLE = 13

internal fun recognitionErrorMessage(error: Int): String = when (error) {
    AndroidSpeechRecognizer.ERROR_AUDIO -> "The microphone did not record. Close other apps that use it and try again."
    AndroidSpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
    AndroidSpeechRecognizer.ERROR_NETWORK,
    AndroidSpeechRecognizer.ERROR_NETWORK_TIMEOUT,
    ERROR_LANGUAGE_NOT_SUPPORTED,
    ERROR_LANGUAGE_UNAVAILABLE,
    -> "Offline German pack not installed. Enable offline speech in Android Settings."
    AndroidSpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that. Tap the mic and try again."
    AndroidSpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected."
    AndroidSpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "The speech recognizer is busy. Try again in a moment."
    else -> "Listening did not work. Tap the mic and try again."
}
