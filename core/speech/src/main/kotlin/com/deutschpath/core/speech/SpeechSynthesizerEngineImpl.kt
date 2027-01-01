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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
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

    /**
     * Takes the voice of a line that hung out of use, so that the next [speak] gets a new one. It must not wait for the
     * voice app. What it returns stops the old voice only, and may wait as long as it takes.
     */
    fun giveUp(): () -> Unit {
        stop()
        return {}
    }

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

    /** A line that hung keeps the lock that it may hold, and the lines after it get a new one. */
    @Volatile
    private var playbackMutex = Mutex()
    private val jobLock = Any()
    private var speakJob: Job? = null

    /** Ends the line when its voice does not answer in time. Cancelled under [jobLock] as soon as the line is over. */
    private var limitJob: Job? = null

    /** Calls of ML Kit that have not come back. */
    private val mlKitCalls = MutableStateFlow(0)

    /** ML Kit hung in an earlier line. Only the system voice is asked from then on, until that one fails too. */
    private var skipsMlKit = false

    /** Runs until ML Kit has come back after it hung. One blocked call blocks the next ones, so none may follow before. */
    private var hungMlKitJob: Job? = null

    /** Read it under [jobLock], like [isMlKitHanging]. */
    private val isMlKitInUse get() = !skipsMlKit && hungMlKitJob?.isActive != true

    /** Whether a line that gets no further now is waiting for ML Kit. No line waits for a call from before an earlier limit. */
    private val isMlKitHanging get() = isMlKitInUse && mlKitCalls.value > 0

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
        val mutex: Mutex
        val prevJob = synchronized(jobLock) {
            mySession = sessionSeq.incrementAndGet()
            mutex = playbackMutex
            limitJob?.cancel()
            speakJob.also { speakJob = null }
        }
        val ended = AtomicBoolean(false)
        fun isOver() = ended.get() || sessionSeq.get() != mySession
        var hasStarted = false
        // The first end counts: a voice can still call back after its line was cut off.
        fun emitState(newState: TtsState) {
            synchronized(jobLock) {
                if (isOver()) return
                if (newState !is TtsState.Speaking) {
                    ended.set(true)
                    limitJob?.cancel()
                }
                if (newState is TtsState.Error && newState.message != AUDIO_TAKEN_MESSAGE) skipsMlKit = isMlKitHanging
                _state.value = newState
                when (newState) {
                    TtsState.Idle -> _events.tryEmit(TtsEvent.Completed(mySession))
                    is TtsState.Error -> _events.tryEmit(TtsEvent.Failed(mySession, newState.message))
                    is TtsState.Speaking -> if (!hasStarted) {
                        hasStarted = true
                        val readingMs = (READING_LIMIT_PER_CHARACTER_MS * cleaned.length / speed.multiplier).toLong()
                        limitLine(ANSWER_LIMIT_MS + readingMs, ::emitState)
                    }
                }
            }
            if (newState !is TtsState.Speaking) releaseFocusAfterPause(mySession)
        }
        // Each voice that is asked has the full time to start and to end the line. False when it must not be asked.
        fun awaitStart(ofMlKit: Boolean): Boolean = synchronized(jobLock) {
            if (isOver() || (ofMlKit && !isMlKitInUse)) return@synchronized false
            hasStarted = false
            limitLine(ANSWER_LIMIT_MS, ::emitState)
            true
        }
        awaitStart(ofMlKit = false)
        val job = scope.launch {
            prevJob?.cancelAndJoin()
            mutex.withLock {
                if (isOver()) return@withLock
                stopMlKit()
                if (isOver()) return@withLock
                systemTts.stop()
            }
            if (isOver()) return@launch
            val hasFocus = audioFocus.acquire(
                holder = mySession,
                onLost = {
                    // The focus outlives the line by a moment. Losing it then changes nothing, because the line has ended.
                    emitState(TtsState.Error(AUDIO_TAKEN_MESSAGE))
                    cancel()
                    stopMlKit()
                    systemTts.stop()
                },
            )
            if (isOver()) {
                // The line ended while the focus was being acquired, so nothing else would release it. The next line may
                // already have its own.
                audioFocus.release(holder = mySession)
                return@launch
            }
            if (!hasFocus) {
                emitState(TtsState.Error(AUDIO_TAKEN_MESSAGE))
                return@launch
            }
            if (speed == TtsSpeed.NORMAL && awaitStart(ofMlKit = true) && callMlKit { mlKitTts.trySpeak(cleaned, ::emitState) }) {
                if (sessionSeq.get() == mySession) {
                    _activeEngineName.value = "ML Kit GenAI TTS (de-DE)"
                }
                return@launch
            }
            if (!awaitStart(ofMlKit = false)) return@launch
            // Under the lock the next line cannot start before the late stop of this one.
            mutex.withLock {
                if (isOver()) return@launch
                _activeEngineName.value = "Android Offline TTS (de-DE)"
                systemTts.speak(cleaned, speed, ::emitState)
                // When the line ended between the check and this call, its stop came too early. After a limit, a stop would
                // be too late instead: the voice was given up, and the next line may be using the new one.
                if (isOver() && mutex === playbackMutex) systemTts.stop()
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

    private inline fun <T> callMlKit(call: () -> T): T {
        mlKitCalls.update { it + 1 }
        return try {
            call()
        } finally {
            mlKitCalls.update { it - 1 }
        }
    }

    private fun stopMlKit() {
        if (synchronized(jobLock) { isMlKitInUse }) callMlKit { mlKitTts.stop() }
    }

    /** Replaces the limit that the line had before. Call it under [jobLock] and only while the line is not over. */
    private fun limitLine(millis: Long, emitState: (TtsState) -> Unit) {
        limitJob?.cancel()
        limitJob = scope.launch {
            delay(millis)
            val stopSystemVoice = synchronized(jobLock) {
                if (!isActive) return@launch
                // The end of a line cancels its limit, and this one still has the voice to stop.
                limitJob = null
                // A blocked call may never return, so nothing of this line may be waited for, neither here nor by the next line.
                val hungJob = speakJob
                speakJob = null
                playbackMutex = Mutex()
                val isMlKitHung = isMlKitHanging
                // Before the error, because the learner may answer that with a tap, which needs the new voice.
                val stopHungVoice = if (isMlKitHung) ({}) else systemTts.giveUp()
                emitState(TtsState.Error(systemTtsErrorMessage(TextToSpeech.ERROR)))
                // Only now, because a call of ML Kit that ends with its line no longer shows that it hung.
                hungJob?.cancel()
                if (isMlKitHung) {
                    hungMlKitJob = scope.launch {
                        mlKitTts.stop()
                        mlKitCalls.first { it == 0 }
                    }
                }
                stopHungVoice
            }
            stopSystemVoice()
        }
    }

    override fun stop() {
        val prevJob = synchronized(jobLock) {
            sessionSeq.incrementAndGet()
            limitJob?.cancel()
            _state.value = TtsState.Idle
            speakJob.also { speakJob = null }
        }
        prevJob?.cancel()
        stopMlKit()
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

        /** For a voice to start a line, and again on top of the reading time for it to end the line. */
        const val ANSWER_LIMIT_MS = 15_000L

        /** At normal speed. It is generous, because cutting off a slow voice is worse than a late error. */
        const val READING_LIMIT_PER_CHARACTER_MS = 250L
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
            val track = ensureAudioTrack() ?: return false
            var hasSound = false
            client.synthesize(request).collect { response ->
                when (response) {
                    is SpeechSynthesizerResponse.AudioAvailable -> {
                        if (!hasSound) {
                            hasSound = true
                            onState(TtsState.Speaking(text = text, engineName = "ML Kit GenAI TTS"))
                        }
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
                                delay(5L)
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
            if (!hasSound) return false
            // All of the line is written now, but the end of it is still in the buffer.
            delay(track.bufferSizeInFrames * 1_000L / track.sampleRate)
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

internal class AndroidSystemTtsAdapter(
    private val newTextToSpeech: (TextToSpeech.OnInitListener) -> TextToSpeech,
) : SystemTtsBackend {

    constructor(context: Context) : this({ listener ->
        TextToSpeech(context.applicationContext, listener).apply { setAudioAttributes(AndroidSpeechAudioFocus.SPEECH_ATTRIBUTES) }
    })

    private class Request(val text: String, val speed: TtsSpeed, val onState: (TtsState) -> Unit)

    /** Never held during a call to [TextToSpeech] or to a line, because [giveUp] must not wait for either. */
    private val stateLock = Any()
    private var ready = false

    /** The engine failed or was given up, so the next line creates it again. A [stop] leaves this as it is. */
    private var needsNewEngine = false
    private var pending: Request? = null
    private var active: Request? = null
    private var activeUtteranceId: String? = null
    private var tts: TextToSpeech? = null

    /** The engine that counts. One that was given up can still call onInit long after. */
    private var engineNumber = 0
    private var earlyInitStatus: Int? = null

    private fun onInit(number: Int, status: Int) {
        val engine = synchronized(stateLock) {
            if (number != engineNumber) return
            if (tts == null) earlyInitStatus = status
            tts
        } ?: return
        val error = when {
            // Android also reports a voice app that is installed but does not answer.
            status != TextToSpeech.SUCCESS && engine.engines.isNotEmpty() -> systemTtsErrorMessage(status)
            status != TextToSpeech.SUCCESS -> "This phone has no app that can speak. Install one, for example Speech Services by Google."
            engine.setLanguage(Locale.GERMANY) < TextToSpeech.LANG_AVAILABLE -> VOICE_MISSING_MESSAGE
            else -> null
        }
        if (error != null) {
            val waiting = synchronized(stateLock) {
                if (number != engineNumber) return
                ready = false
                needsNewEngine = true
                pending.also { pending = null }
            }
            waiting?.onState?.invoke(TtsState.Error(error))
            return
        }
        bestGermanVoice(engine.voices.orEmpty())?.let { engine.voice = it }
        engine.setOnUtteranceProgressListener(progressListener)
        val waiting = synchronized(stateLock) {
            if (number != engineNumber) return
            ready = true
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
        createEngine(engineNumber)
    }

    private fun createEngine(number: Int) {
        val created = newTextToSpeech { status -> onInit(number, status) }
        val isCurrent: Boolean
        val earlyStatus = synchronized(stateLock) {
            isCurrent = number == engineNumber
            if (isCurrent) {
                tts = created
                earlyInitStatus
            } else {
                null
            }
        }
        if (!isCurrent) runCatching { created.shutdown() }
        if (earlyStatus != null) onInit(number, earlyStatus)
    }

    /** Call it under [stateLock], and shut down what it returns outside. */
    private fun detachEngine(): TextToSpeech? {
        engineNumber += 1
        earlyInitStatus = null
        ready = false
        return tts.also { tts = null }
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
        var newEngineNumber: Int? = null
        var failed: TextToSpeech? = null
        val engine = synchronized(stateLock) {
            if (!ready) {
                pending = request
                if (needsNewEngine) {
                    needsNewEngine = false
                    failed = detachEngine()
                    newEngineNumber = engineNumber
                }
                null
            } else {
                active = request
                activeUtteranceId = utteranceId
                tts
            }
        }
        newEngineNumber?.let { number ->
            // The learner may have installed the voice since the last failure.
            runCatching { failed?.shutdown() }
            createEngine(number)
            return
        }
        if (engine == null) return
        engine.setSpeechRate(speed.multiplier)
        if (engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId) != TextToSpeech.SUCCESS) {
            synchronized(stateLock) {
                // A blocked call can fail after its engine was given up, which says nothing about the new one.
                if (tts === engine) {
                    ready = false
                    needsNewEngine = true
                }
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

    override fun giveUp(): () -> Unit {
        val engine = synchronized(stateLock) {
            needsNewEngine = true
            pending = null
            active = null
            activeUtteranceId = null
            detachEngine()
        }
        return {
            runCatching {
                engine?.stop()
                engine?.shutdown()
            }
        }
    }

    override fun release() = giveUp().invoke()

    private companion object {
        const val ENGINE_LABEL = "Android Offline TTS"
    }
}
