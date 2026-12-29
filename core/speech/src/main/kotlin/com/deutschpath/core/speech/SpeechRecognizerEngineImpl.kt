package com.deutschpath.core.speech

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer as AndroidSpeechRecognizer
import com.deutschpath.core.domain.repository.SpeechRecognizerEngine
import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.domain.repository.currentOrDefault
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal interface MlKitSttBackend {
    suspend fun isAvailable(): Boolean
    suspend fun startListening(onState: (SttState) -> Unit): Boolean
    suspend fun stopListening()
    fun release()
}

internal interface SystemSttBackend {
    fun startListening(onState: (SttState) -> Unit)
    fun stopListening()
    fun release()
}

@Singleton
class SpeechRecognizerEngineImpl internal constructor(
    private val preferencesRepository: UserPreferencesRepository,
    private val mlKitAdapter: MlKitSttBackend,
    private val androidAdapter: SystemSttBackend,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) : SpeechRecognizerEngine {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        preferencesRepository: UserPreferencesRepository,
    ) : this(
        preferencesRepository = preferencesRepository,
        mlKitAdapter = MlKitGenAiSttAdapter(),
        androidAdapter = AndroidOfflineSttAdapter(context),
    )

    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val mainScope = CoroutineScope(SupervisorJob() + mainDispatcher)

    private val _state = MutableStateFlow<SttState>(SttState.Idle)
    override val state: StateFlow<SttState> = _state.asStateFlow()

    private val _activeEngineName = MutableStateFlow("Android Offline STT (de-DE)")
    override val activeEngineName: StateFlow<String> = _activeEngineName.asStateFlow()

    private val sessionSeq = AtomicLong(0L)
    private val sessionMutex = Mutex()
    private val jobLock = Any()
    private var listenJob: Job? = null

    init {
        scope.launch {
            if (mlKitAdapter.isAvailable()) {
                _activeEngineName.value = "ML Kit GenAI STT (de-DE)"
            }
        }
    }

    override fun startListening() {
        val mySession = sessionSeq.incrementAndGet()
        val prevJob = synchronized(jobLock) {
            listenJob.also { listenJob = null }
        }
        _state.value = SttState.Listening(partialText = "", engineName = _activeEngineName.value)
        val emitState: (SttState) -> Unit = { newState ->
            if (sessionSeq.get() == mySession) {
                _state.value = newState
            }
        }
        val job = scope.launch {
            prevJob?.cancelAndJoin()
            sessionMutex.withLock {
                mlKitAdapter.stopListening()
                withContext(mainDispatcher) { androidAdapter.stopListening() }
                if (sessionSeq.get() != mySession) return@launch
            }
            val preference = preferencesRepository.currentOrDefault().sttEnginePreference
            if (sessionSeq.get() != mySession) return@launch
            if (preference != SttEnginePreference.ANDROID_OFFLINE && mlKitAdapter.isAvailable()) {
                if (sessionSeq.get() != mySession) return@launch
                _activeEngineName.value = "ML Kit GenAI STT (de-DE)"
                val succeeded = mlKitAdapter.startListening(emitState)
                if (succeeded) return@launch
            }
            if (sessionSeq.get() != mySession) return@launch
            _activeEngineName.value = "Android Offline STT (de-DE)"
            withContext(mainDispatcher) {
                if (sessionSeq.get() == mySession) {
                    androidAdapter.startListening(emitState)
                }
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

    override fun stopListening() {
        sessionSeq.incrementAndGet()
        val prevJob = synchronized(jobLock) {
            listenJob.also { listenJob = null }
        }
        prevJob?.cancel()
        if (_state.value is SttState.Listening) {
            _state.value = SttState.Idle
        }
        scope.launch {
            sessionMutex.withLock {
                mlKitAdapter.stopListening()
                withContext(mainDispatcher) { androidAdapter.stopListening() }
            }
        }
    }

    override fun reset() {
        stopListening()
        _state.value = SttState.Idle
    }

    override fun release() {
        stopListening()
        mlKitAdapter.release()
        mainScope.launch { androidAdapter.release() }
    }
}

private class MlKitGenAiSttAdapter : MlKitSttBackend {
    private val executor = Executors.newSingleThreadExecutor()
    private val initMutex = Mutex()

    @Volatile
    private var recognizer: SpeechRecognizer? = null

    @Volatile
    private var lastUnavailableAtMs: Long = 0L

    @Volatile
    private var released: Boolean = false

    override suspend fun isAvailable(): Boolean = initMutex.withLock {
        if (released) return@withLock false
        if (recognizer != null) return@withLock true
        val now = System.currentTimeMillis()
        if (lastUnavailableAtMs != 0L && (now - lastUnavailableAtMs) < UNAVAILABLE_COOLDOWN_MS) {
            return@withLock false
        }
        val result = try {
            val options = SpeechRecognizerOptions.Builder().apply {
                executor = this@MlKitGenAiSttAdapter.executor
                locale = Locale.GERMANY
                preferredMode = SpeechRecognizerOptions.Mode.MODE_ADVANCED
            }.build()
            val client = SpeechRecognition.getClient(options)
            val status = client.checkStatus()
            if (status == FeatureStatus.AVAILABLE && !released) {
                recognizer = client
                true
            } else {
                client.close()
                false
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            false
        }
        lastUnavailableAtMs = if (result) 0L else now
        result
    }

    override suspend fun startListening(onState: (SttState) -> Unit): Boolean {
        val client = recognizer ?: return false
        return try {
            var latestPartial = ""
            val request = SpeechRecognizerRequest.Builder().apply {
                audioSource = AudioSource.fromMic()
            }.build()
            client.startRecognition(request).collect { response ->
                when (response) {
                    is SpeechRecognizerResponse.PartialTextResponse -> {
                        latestPartial = response.text
                        onState(SttState.Listening(partialText = latestPartial, engineName = "ML Kit GenAI STT"))
                    }
                    is SpeechRecognizerResponse.AudioLevelResponse -> {
                        onState(
                            SttState.Listening(
                                partialText = latestPartial,
                                rmsDb = response.audioLevel.toFloat(),
                                engineName = "ML Kit GenAI STT",
                            ),
                        )
                    }
                    is SpeechRecognizerResponse.FinalTextResponse -> {
                        onState(SttState.Result(transcript = response.text, engineName = "ML Kit GenAI STT"))
                    }
                    is SpeechRecognizerResponse.ErrorResponse -> {
                        throw response.e
                    }
                    else -> Unit
                }
            }
            true
        } catch (ce: CancellationException) {
            runCatching { client.stopRecognition() }
            throw ce
        } catch (_: Throwable) {
            false
        }
    }

    override suspend fun stopListening() {
        runCatching { recognizer?.stopRecognition() }
    }

    override fun release() {
        released = true
        runCatching { recognizer?.close() }
        recognizer = null
        executor.shutdown()
    }

    private companion object {
        const val UNAVAILABLE_COOLDOWN_MS = 30_000L
    }
}

private class AndroidOfflineSttAdapter(
    private val context: Context,
) : SystemSttBackend {
    private var recognizer: AndroidSpeechRecognizer? = null
    private var latestPartial = ""
    private var activeCallback: ((SttState) -> Unit)? = null

    override fun startListening(onState: (SttState) -> Unit) {
        activeCallback = onState
        if (!AndroidSpeechRecognizer.isRecognitionAvailable(context)) {
            onState(SttState.Error("Speech recognition service unavailable on this device. You can type your response instead."))
            return
        }
        val client = recognizer ?: AndroidSpeechRecognizer.createSpeechRecognizer(context).also {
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
                onState(SttState.Error(it.message ?: "Could not start microphone listener."))
            }
    }

    override fun stopListening() {
        activeCallback = null
        runCatching { recognizer?.stopListening() }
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
            val message = when (error) {
                AndroidSpeechRecognizer.ERROR_AUDIO -> "Audio recording error."
                AndroidSpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
                AndroidSpeechRecognizer.ERROR_NETWORK,
                AndroidSpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                -> "Offline German pack not installed. Enable offline speech in Android Settings."
                AndroidSpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that. Tap the mic and try again."
                AndroidSpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected."
                else -> "Speech recognition error ($error)."
            }
            activeCallback?.invoke(SttState.Error(message))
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
                activeCallback?.invoke(SttState.Error("No transcript returned."))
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
