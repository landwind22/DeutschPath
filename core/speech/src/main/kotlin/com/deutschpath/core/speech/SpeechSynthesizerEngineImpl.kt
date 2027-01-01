package com.deutschpath.core.speech

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import com.deutschpath.core.domain.repository.SpeechSynthesizerEngine
import com.deutschpath.core.model.TtsEvent
import com.deutschpath.core.model.TtsSpeed
import com.deutschpath.core.model.TtsState
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.texttospeech.SpeechSynthesis
import com.google.mlkit.genai.texttospeech.SpeechSynthesizer
import com.google.mlkit.genai.texttospeech.SpeechSynthesizerOptions
import com.google.mlkit.genai.texttospeech.SpeechSynthesizerRequest
import com.google.mlkit.genai.texttospeech.SpeechSynthesizerResponse
import com.google.mlkit.genai.texttospeech.VoiceInfo
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The message of a line that ended because another app took the audio. The call screen pauses Hands-Free on it. */
const val AUDIO_TAKEN_MESSAGE = "Another app is using the sound right now. Try again in a moment."

internal fun bestGermanVoice(voices: Collection<Voice>): Voice? = voices
    .filter {
        it.locale.language == Locale.GERMAN.language &&
            !it.isNetworkConnectionRequired &&
            TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
    }
    .maxByOrNull { it.quality }

private const val VOICE_MISSING_MESSAGE =
    "This phone has no German voice yet. Add German in the text-to-speech settings of Android."

internal fun systemTtsErrorMessage(errorCode: Int): String = when (errorCode) {
    TextToSpeech.ERROR_NOT_INSTALLED_YET,
    TextToSpeech.ERROR_NETWORK,
    TextToSpeech.ERROR_NETWORK_TIMEOUT,
    -> VOICE_MISSING_MESSAGE
    else -> "The voice could not play this. Tap again to retry."
}

internal interface MlKitTtsBackend {
    suspend fun probeGermanVoiceAvailability(): Boolean
    suspend fun trySpeak(text: String, onState: (TtsState) -> Unit): Boolean
    fun stop()
    fun release()
}

internal interface SystemTtsBackend {
    fun speak(text: String, speed: TtsSpeed, onState: (TtsState) -> Unit)
    fun stop()
    fun release()
}

@Singleton
class SpeechSynthesizerEngineImpl internal constructor(
    private val mlKitTts: MlKitTtsBackend,
    private val systemTts: SystemTtsBackend,
    private val audioFocus: SpeechAudioFocus,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : SpeechSynthesizerEngine {

    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : this(
        mlKitTts = MlKitGenAiTtsAdapter(),
        systemTts = AndroidSystemTtsAdapter(context),
        audioFocus = AndroidSpeechAudioFocus(context, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK),
    )

    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val _state = MutableStateFlow<TtsState>(TtsState.Idle)
    override val state: StateFlow<TtsState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<TtsEvent>(extraBufferCapacity = 8)
    override val events: SharedFlow<TtsEvent> = _events.asSharedFlow()

    private val _activeEngineName = MutableStateFlow("Android Offline TTS (de-DE)")
    override val activeEngineName: StateFlow<String> = _activeEngineName.asStateFlow()

    private val sessionSeq = AtomicLong(0L)
    private val playbackMutex = Mutex()
    private val jobLock = Any()
    private var speakJob: Job? = null

    init {
        scope.launch {
            _activeEngineName.value = if (mlKitTts.probeGermanVoiceAvailability()) {
                "ML Kit GenAI TTS (de-DE)"
            } else {
                "Android Offline TTS (de-DE)"
            }
        }
    }

    override fun speak(text: String, speed: TtsSpeed) {
        speakTracked(text, speed)
    }

    override fun speakTracked(text: String, speed: TtsSpeed): Long {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return 0L

        val mySession: Long
        val prevJob = synchronized(jobLock) {
            mySession = sessionSeq.incrementAndGet()
            speakJob.also { speakJob = null }
        }
        val ended = AtomicBoolean(false)
        fun isOver() = ended.get() || sessionSeq.get() != mySession
        // The first end counts: a voice can still call back after its line was cut off.
        val emitState: (TtsState) -> Unit = emit@{ newState ->
            synchronized(jobLock) {
                if (isOver()) return@emit
                ended.set(newState !is TtsState.Speaking)
                _state.value = newState
                when (newState) {
                    TtsState.Idle -> _events.tryEmit(TtsEvent.Completed(mySession))
                    is TtsState.Error -> _events.tryEmit(TtsEvent.Failed(mySession, newState.message))
                    is TtsState.Speaking -> Unit
                }
            }
            if (newState !is TtsState.Speaking) releaseFocusAfterPause(mySession)
        }
        val job = scope.launch {
            prevJob?.cancelAndJoin()
            playbackMutex.withLock {
                if (sessionSeq.get() != mySession) return@withLock
                mlKitTts.stop()
                systemTts.stop()
                if (sessionSeq.get() != mySession) return@withLock
            }
            if (sessionSeq.get() != mySession) return@launch
            val hasFocus = audioFocus.acquire(
                onLost = {
                    // The focus outlives the line by a moment. Losing it then changes nothing, because the line has ended.
                    emitState(TtsState.Error(AUDIO_TAKEN_MESSAGE))
                    cancel()
                    mlKitTts.stop()
                    systemTts.stop()
                },
            )
            if (sessionSeq.get() != mySession) {
                // stop() came while the focus was being acquired, so nothing else would release it.
                audioFocus.release()
                return@launch
            }
            if (!hasFocus) {
                emitState(TtsState.Error(AUDIO_TAKEN_MESSAGE))
                return@launch
            }
            if (speed == TtsSpeed.NORMAL && mlKitTts.trySpeak(cleaned, emitState)) {
                if (sessionSeq.get() == mySession) {
                    _activeEngineName.value = "ML Kit GenAI TTS (de-DE)"
                }
                return@launch
            }
            // Under the lock the next line cannot start before the late stop of this one.
            playbackMutex.withLock {
                if (isOver()) return@launch
                _activeEngineName.value = "Android Offline TTS (de-DE)"
                systemTts.speak(cleaned, speed, emitState)
                // When the line ended between the check and this call, its stop came too early.
                if (isOver()) systemTts.stop()
            }
        }
        synchronized(jobLock) {
            if (sessionSeq.get() == mySession) {
                speakJob = job
            } else {
                job.cancel()
            }
        }
        return mySession
    }

    override fun stop() {
        val prevJob = synchronized(jobLock) {
            sessionSeq.incrementAndGet()
            _state.value = TtsState.Idle
            speakJob.also { speakJob = null }
        }
        prevJob?.cancel()
        mlKitTts.stop()
        systemTts.stop()
        audioFocus.release()
    }

    /** Lines read back to back keep the focus, so background music does not pump up and down between them. */
    private fun releaseFocusAfterPause(session: Long) {
        scope.launch {
            delay(FOCUS_LINGER_MS)
            // Under the lock no new line can start and take the focus between the check and the release.
            synchronized(jobLock) { if (sessionSeq.get() == session) audioFocus.release() }
        }
    }

    override fun release() {
        stop()
        mlKitTts.release()
        systemTts.release()
    }

    private companion object {
        const val FOCUS_LINGER_MS = 700L
    }
}

private class MlKitGenAiTtsAdapter : MlKitTtsBackend {
    private val executor = Executors.newSingleThreadExecutor()
    private val probeMutex = Mutex()
    private val trackLock = Any()

    @Volatile
    private var synthesizer: SpeechSynthesizer? = null

    @Volatile
    private var germanVoice: VoiceInfo? = null

    @Volatile
    private var audioTrack: AudioTrack? = null

    @Volatile
    private var availabilityProbed = false

    @Volatile
    private var released = false

    override suspend fun probeGermanVoiceAvailability(): Boolean = probeMutex.withLock {
        if (availabilityProbed) return@withLock germanVoice != null
        availabilityProbed = true
        if (released) return@withLock false
        return@withLock try {
            val options = SpeechSynthesizerOptions.builder(Locale.GERMANY)
                .setExecutor(executor)
                .setVoiceFallbackEnabled(true)
                .build()
            val client = SpeechSynthesis.getClient(options)
            val voices = client.getSupportedVoices(Locale.GERMANY)
            val chosen = voices.firstOrNull { it.locale.language == Locale.GERMAN.language }
            if (chosen == null) {
                client.close()
                false
            } else {
                val status = client.checkStatus(chosen)
                if (status.status == FeatureStatus.AVAILABLE && !released) {
                    synthesizer = client
                    germanVoice = chosen
                    true
                } else {
                    client.close()
                    false
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            false
        }
    }

    override suspend fun trySpeak(text: String, onState: (TtsState) -> Unit): Boolean {
        val client = synthesizer ?: return false
        val voice = germanVoice ?: return false
        if (released) return false
        return try {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            val request = SpeechSynthesizerRequest(
                SpeechSynthesizerRequest.Input.Text(text, voice),
                attrs,
                0,
            )
            onState(TtsState.Speaking(text = text, engineName = "ML Kit GenAI TTS"))
            val track = ensureAudioTrack() ?: return false
            client.synthesize(request).collect { response ->
                when (response) {
                    is SpeechSynthesizerResponse.AudioAvailable -> {
                        val bytes = response.audio
                        var offset = 0
                        while (offset < bytes.size && !released) {
                            val written = synchronized(trackLock) {
                                if (released || audioTrack !== track) {
                                    -1
                                } else {
                                    track.write(bytes, offset, bytes.size - offset, AudioTrack.WRITE_NON_BLOCKING)
                                }
                            }
                            if (written < 0) break
                            offset += written
                            if (written == 0 && offset < bytes.size) {
                                kotlinx.coroutines.delay(5L)
                            }
                        }
                    }
                    is SpeechSynthesizerResponse.RangeStart -> {
                        onState(
                            TtsState.Speaking(
                                text = text,
                                activeStart = response.start,
                                activeEnd = response.end,
                                engineName = "ML Kit GenAI TTS",
                            ),
                        )
                    }
                    is SpeechSynthesizerResponse.Error -> throw IllegalStateException("TTS error ${response.errorCode}")
                    else -> Unit
                }
            }
            onState(TtsState.Idle)
            true
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            stop()
            false
        }
    }

    private fun ensureAudioTrack(): AudioTrack? = synchronized(trackLock) {
        if (released) return@synchronized null
        audioTrack?.let {
            if (it.state == AudioTrack.STATE_INITIALIZED) {
                it.play()
                return@synchronized it
            }
        }
        val minBuf = AudioTrack.getMinBufferSize(
            24_000,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(4096)
        val created = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(24_000)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setBufferSizeInBytes(minBuf)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        if (created.state != AudioTrack.STATE_INITIALIZED) {
            runCatching { created.release() }
            return@synchronized null
        }
        created.play()
        audioTrack = created
        created
    }

    override fun stop() {
        runCatching { synthesizer?.stop() }
        synchronized(trackLock) {
            runCatching {
                audioTrack?.pause()
                audioTrack?.flush()
            }
        }
    }

    override fun release() {
        released = true
        stop()
        synchronized(trackLock) {
            runCatching { audioTrack?.release() }
            audioTrack = null
        }
        runCatching { synthesizer?.close() }
        synthesizer = null
        executor.shutdown()
    }
}

private class AndroidSystemTtsAdapter(
    context: Context,
) : SystemTtsBackend, TextToSpeech.OnInitListener {

    private class Request(val text: String, val speed: TtsSpeed, val onState: (TtsState) -> Unit)

    private val appContext = context.applicationContext
    private val stateLock = Any()
    private var ready = false
    private var initError: String? = null
    private var pending: Request? = null
    private var active: Request? = null
    private var activeUtteranceId: String? = null
    private var tts: TextToSpeech? = null

    override fun onInit(status: Int) {
        val engine = synchronized(stateLock) { tts }
        val error = when {
            status != TextToSpeech.SUCCESS || engine == null -> "This phone has no app that can speak. Install one, for example Speech Services by Google."
            engine.setLanguage(Locale.GERMANY) < TextToSpeech.LANG_AVAILABLE -> VOICE_MISSING_MESSAGE
            else -> null
        }
        if (error != null) {
            val waiting = synchronized(stateLock) {
                ready = false
                initError = error
                pending.also { pending = null }
            }
            waiting?.onState?.invoke(TtsState.Error(error))
            return
        }
        checkNotNull(engine)
        bestGermanVoice(engine.voices.orEmpty())?.let { engine.voice = it }
        engine.setAudioAttributes(AndroidSpeechAudioFocus.SPEECH_ATTRIBUTES)
        engine.setOnUtteranceProgressListener(progressListener)
        val waiting = synchronized(stateLock) {
            ready = true
            initError = null
            pending.also { pending = null }
        }
        waiting?.let { speak(it.text, it.speed, it.onState) }
    }

    private val progressListener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) {
            val request = activeRequest(utteranceId) ?: return
            request.onState(TtsState.Speaking(text = request.text, engineName = ENGINE_LABEL))
        }

        override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
            val request = activeRequest(utteranceId) ?: return
            request.onState(
                TtsState.Speaking(
                    text = request.text,
                    activeStart = start,
                    activeEnd = end,
                    engineName = ENGINE_LABEL,
                ),
            )
        }

        override fun onDone(utteranceId: String?) {
            activeRequest(utteranceId, clear = true)?.onState?.invoke(TtsState.Idle)
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) {
            onError(utteranceId, TextToSpeech.ERROR)
        }

        override fun onError(utteranceId: String?, errorCode: Int) {
            Log.w("SystemTts", "Speaking failed with code $errorCode")
            activeRequest(utteranceId, clear = true)
                ?.onState
                ?.invoke(TtsState.Error(systemTtsErrorMessage(errorCode)))
        }
    }

    // After every field: TextToSpeech may call onInit from inside its own constructor.
    init {
        createEngine()
    }

    /** Holds the lock so an onInit on another thread cannot run before [tts] is set. */
    private fun createEngine() = synchronized(stateLock) {
        tts = TextToSpeech(appContext, this)
    }

    private fun activeRequest(utteranceId: String?, clear: Boolean = false): Request? =
        synchronized(stateLock) {
            if (utteranceId == null || utteranceId != activeUtteranceId) return@synchronized null
            active.also {
                if (clear) {
                    activeUtteranceId = null
                    active = null
                }
            }
        }

    override fun speak(text: String, speed: TtsSpeed, onState: (TtsState) -> Unit) {
        val request = Request(text, speed, onState)
        val utteranceId = UUID.randomUUID().toString()
        var retryInit = false
        val engine = synchronized(stateLock) {
            if (!ready) {
                pending = request
                retryInit = initError != null
                initError = null
                null
            } else {
                active = request
                activeUtteranceId = utteranceId
                tts
            }
        }
        if (retryInit) {
            // The learner may have installed the voice since the last failure.
            val old = synchronized(stateLock) { tts.also { tts = null } }
            runCatching { old?.shutdown() }
            createEngine()
            return
        }
        if (engine == null) return
        engine.setSpeechRate(speed.multiplier)
        if (engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId) != TextToSpeech.SUCCESS) {
            synchronized(stateLock) {
                ready = false
                initError = "speak failed"
            }
            activeRequest(utteranceId, clear = true)
                ?.onState
                ?.invoke(TtsState.Error(systemTtsErrorMessage(TextToSpeech.ERROR)))
        }
    }

    override fun stop() {
        val engine = synchronized(stateLock) {
            pending = null
            active = null
            activeUtteranceId = null
            tts
        }
        runCatching { engine?.stop() }
    }

    override fun release() {
        val engine = synchronized(stateLock) {
            ready = false
            pending = null
            active = null
            activeUtteranceId = null
            tts.also { tts = null }
        }
        runCatching {
            engine?.stop()
            engine?.shutdown()
        }
    }

    private companion object {
        const val ENGINE_LABEL = "Android Offline TTS"
    }
}
