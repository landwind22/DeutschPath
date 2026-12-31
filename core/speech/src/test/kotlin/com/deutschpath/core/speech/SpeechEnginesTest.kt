package com.deutschpath.core.speech

import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.model.SttEnginePreference
import com.deutschpath.core.model.SttState
import com.deutschpath.core.model.TtsSpeed
import com.deutschpath.core.model.TtsState
import com.deutschpath.core.model.UserPreferences
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SpeechEnginesTest {

    @Test
    fun `tts prefers ML Kit on normal speed and falls back to system on failure`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val systemTexts = mutableListOf<Pair<String, TtsSpeed>>()
        var mlKitShouldSucceed = true
        val mlKit = object : MlKitTtsBackend {
            override suspend fun probeGermanVoiceAvailability() = true
            override suspend fun trySpeak(text: String, onState: (TtsState) -> Unit): Boolean {
                if (!mlKitShouldSucceed) return false
                onState(TtsState.Speaking(text = text, engineName = "ML Kit GenAI TTS"))
                return true
            }
            override fun stop() = Unit
            override fun release() = Unit
        }
        val system = object : SystemTtsBackend {
            override fun speak(text: String, speed: TtsSpeed, onState: (TtsState) -> Unit) {
                systemTexts += text to speed
                onState(TtsState.Speaking(text = text, engineName = "Android Offline TTS"))
            }
            override fun stop() = Unit
            override fun release() = Unit
        }

        val engine = SpeechSynthesizerEngineImpl(mlKit, system, FakeAudioFocus(), dispatcher)
        advanceUntilIdle()
        assertEquals("ML Kit GenAI TTS (de-DE)", engine.activeEngineName.value)

        engine.speak("Guten Tag", TtsSpeed.NORMAL)
        advanceUntilIdle()
        assertEquals(TtsState.Speaking("Guten Tag", engineName = "ML Kit GenAI TTS"), engine.state.value)
        assertTrue(systemTexts.isEmpty())

        mlKitShouldSucceed = false
        engine.speak("Danke", TtsSpeed.NORMAL)
        advanceUntilIdle()
        assertEquals(listOf("Danke" to TtsSpeed.NORMAL), systemTexts)
        assertEquals("Android Offline TTS (de-DE)", engine.activeEngineName.value)

        engine.speak("Langsam", TtsSpeed.SLOW)
        advanceUntilIdle()
        assertEquals("Langsam" to TtsSpeed.SLOW, systemTexts.last())

        engine.stop()
        assertEquals(TtsState.Idle, engine.state.value)
    }

    @Test
    fun `tts rapid speak ignores stale callback from superseded session`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var firstCallback: ((TtsState) -> Unit)? = null
        val mlKit = object : MlKitTtsBackend {
            override suspend fun probeGermanVoiceAvailability() = false
            override suspend fun trySpeak(text: String, onState: (TtsState) -> Unit) = false
            override fun stop() = Unit
            override fun release() = Unit
        }
        val system = object : SystemTtsBackend {
            override fun speak(text: String, speed: TtsSpeed, onState: (TtsState) -> Unit) {
                if (text == "Erster") {
                    firstCallback = onState
                }
                onState(TtsState.Speaking(text = text, engineName = "Android Offline TTS"))
            }
            override fun stop() = Unit
            override fun release() = Unit
        }

        val engine = SpeechSynthesizerEngineImpl(mlKit, system, FakeAudioFocus(), dispatcher)
        advanceUntilIdle()

        engine.speak("Erster", TtsSpeed.NORMAL)
        advanceUntilIdle()
        engine.speak("Zweiter", TtsSpeed.NORMAL)
        advanceUntilIdle()

        firstCallback?.invoke(TtsState.Idle)
        assertEquals(TtsState.Speaking("Zweiter", engineName = "Android Offline TTS"), engine.state.value)
    }

    @Test
    fun `tts emits Completed and Failed events and suppresses Completed after stop`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val callbacks = mutableMapOf<String, (TtsState) -> Unit>()
        val mlKit = object : MlKitTtsBackend {
            override suspend fun probeGermanVoiceAvailability() = false
            override suspend fun trySpeak(text: String, onState: (TtsState) -> Unit) = false
            override fun stop() = Unit
            override fun release() = Unit
        }
        val system = object : SystemTtsBackend {
            override fun speak(text: String, speed: TtsSpeed, onState: (TtsState) -> Unit) {
                callbacks[text] = onState
                onState(TtsState.Speaking(text = text, engineName = "Android Offline TTS"))
            }
            override fun stop() = Unit
            override fun release() = Unit
        }

        val engine = SpeechSynthesizerEngineImpl(mlKit, system, FakeAudioFocus(), dispatcher)
        val received = mutableListOf<com.deutschpath.core.model.TtsEvent>()
        val collector = launch(UnconfinedTestDispatcher(testScheduler)) {
            engine.events.collect { received += it }
        }
        try {
            advanceUntilIdle()
            engine.speak("Hallo", TtsSpeed.NORMAL)
            advanceUntilIdle()
            callbacks.getValue("Hallo").invoke(TtsState.Idle)
            assertEquals(1, received.size)
            assertTrue(received[0] is com.deutschpath.core.model.TtsEvent.Completed)

            engine.speak("Fehler", TtsSpeed.NORMAL)
            advanceUntilIdle()
            callbacks.getValue("Fehler").invoke(TtsState.Error("No voice"))
            assertEquals(2, received.size)
            assertTrue(received[1] is com.deutschpath.core.model.TtsEvent.Failed)

            engine.speak("Abgebrochen", TtsSpeed.NORMAL)
            advanceUntilIdle()
            engine.stop()
            callbacks.getValue("Abgebrochen").invoke(TtsState.Idle)
            assertEquals(2, received.size)
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun `stt ANDROID_OFFLINE preference bypasses available ML Kit`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var mlKitStarts = 0
        var systemStarts = 0
        val prefs = FakePrefsRepo(UserPreferences(sttEnginePreference = SttEnginePreference.ANDROID_OFFLINE))
        val mlKit = object : MlKitSttBackend {
            override suspend fun isAvailable() = true
            override suspend fun startListening(onState: (SttState) -> Unit): Boolean {
                mlKitStarts++
                return true
            }
            override suspend fun stopListening() = Unit
            override fun release() = Unit
        }
        val system = object : SystemSttBackend {
            override fun startListening(onState: (SttState) -> Unit) {
                systemStarts++
                onState(SttState.Listening(engineName = "Android Offline STT"))
            }
            override fun stopListening() = Unit
            override fun release() = Unit
        }

        val engine = SpeechRecognizerEngineImpl(prefs, FakeTinyAsrBackend(available = false), mlKit, system, dispatcher, dispatcher)
        advanceUntilIdle()
        engine.startListening()
        advanceUntilIdle()

        assertEquals(0, mlKitStarts)
        assertEquals(1, systemStarts)
        assertEquals("Android Offline STT (de-DE)", engine.activeEngineName.value)
    }

    @Test
    fun `stt AUTO prefers TinyASR when installed and falls back cleanly when missing`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val prefs = FakePrefsRepo(UserPreferences(sttEnginePreference = SttEnginePreference.AUTO))
        val tinyAsr = FakeTinyAsrBackend(available = true)
        val mlKit = FakeMlKitSttBackend()

        val engine = SpeechRecognizerEngineImpl(prefs, tinyAsr, mlKit, NoOpSystemSttBackend, dispatcher, dispatcher)
        advanceUntilIdle()
        assertEquals(TinyAsrSttAdapter.ENGINE_NAME, engine.activeEngineName.value)

        engine.startListening()
        advanceUntilIdle()
        assertEquals(1, tinyAsr.startCalls)
        assertEquals(0, mlKit.startCalls)

        tinyAsr.available = false
        engine.unloadLocalModel()
        advanceUntilIdle()
        assertEquals(1, tinyAsr.unloadCalls)
        assertEquals("ML Kit GenAI STT (de-DE)", engine.activeEngineName.value)

        engine.startListening()
        advanceUntilIdle()
        assertEquals(1, mlKit.startCalls)
    }

    @Test
    fun `stt refreshAvailability drops stale slower probe and falls back when TinyASR start fails`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val prefs = FakePrefsRepo(UserPreferences(sttEnginePreference = SttEnginePreference.AUTO))
        val firstProbeGate = CompletableDeferred<Boolean>()
        var probeCall = 0
        val tinyAsr = object : TinyAsrSttBackend {
            override suspend fun isAvailable(): Boolean {
                probeCall++
                return if (probeCall == 1) firstProbeGate.await() else false
            }
            override suspend fun startListening(onState: (SttState) -> Unit): Boolean = false
            override suspend fun stopListening() = Unit
            override fun unloadModel() = Unit
            override fun release() = Unit
        }
        val mlKit = FakeMlKitSttBackend()

        val engine = SpeechRecognizerEngineImpl(prefs, tinyAsr, mlKit, NoOpSystemSttBackend, dispatcher, dispatcher)
        dispatcher.scheduler.runCurrent()
        engine.refreshAvailability()
        advanceUntilIdle()
        assertEquals("ML Kit GenAI STT (de-DE)", engine.activeEngineName.value)

        firstProbeGate.complete(true)
        advanceUntilIdle()
        assertEquals("ML Kit GenAI STT (de-DE)", engine.activeEngineName.value)

        val fallbackTiny = FakeTinyAsrBackend(available = true, startSucceeds = false)
        val fallbackEngine = SpeechRecognizerEngineImpl(prefs, fallbackTiny, mlKit, NoOpSystemSttBackend, dispatcher, dispatcher)
        advanceUntilIdle()
        fallbackEngine.startListening()
        advanceUntilIdle()
        assertEquals(1, fallbackTiny.startCalls)
        assertEquals(1, mlKit.startCalls)
    }

    @Test
    fun `stt unloadLocalModel mid-capture exits Listening without falling through to ML Kit`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val prefs = FakePrefsRepo(UserPreferences(sttEnginePreference = SttEnginePreference.AUTO))
        val enteredStart = CompletableDeferred<Unit>()
        val releaseStart = CompletableDeferred<Boolean>()
        var unloadCalls = 0
        val suspendingTiny = object : TinyAsrSttBackend {
            override suspend fun isAvailable(): Boolean = true
            override suspend fun startListening(onState: (SttState) -> Unit): Boolean {
                onState(SttState.Listening(engineName = TinyAsrSttAdapter.ENGINE_LABEL))
                enteredStart.complete(Unit)
                return releaseStart.await()
            }
            override suspend fun stopListening() = Unit
            override fun unloadModel() {
                unloadCalls++
            }
            override fun release() = Unit
        }
        val mlKit = FakeMlKitSttBackend()
        val engine = SpeechRecognizerEngineImpl(prefs, suspendingTiny, mlKit, NoOpSystemSttBackend, dispatcher, dispatcher)
        advanceUntilIdle()

        engine.startListening()
        dispatcher.scheduler.runCurrent()
        assertTrue(enteredStart.isCompleted)
        assertTrue(engine.state.value is SttState.Listening)

        engine.unloadLocalModel()
        assertEquals(1, unloadCalls)
        assertTrue("Expected Error state after unloadLocalModel, got ${engine.state.value}", engine.state.value is SttState.Error)

        releaseStart.complete(false)
        advanceUntilIdle()
        assertEquals(0, mlKit.startCalls)

        val systemPrefs = FakePrefsRepo(UserPreferences(sttEnginePreference = SttEnginePreference.ANDROID_OFFLINE))
        val activeSystem = object : SystemSttBackend {
            override fun startListening(onState: (SttState) -> Unit) {
                onState(SttState.Listening(engineName = "Android Offline STT"))
            }
            override fun stopListening() = Unit
            override fun release() = Unit
        }
        val systemEngine = SpeechRecognizerEngineImpl(systemPrefs, FakeTinyAsrBackend(available = false), mlKit, activeSystem, dispatcher, dispatcher)
        advanceUntilIdle()
        systemEngine.startListening()
        advanceUntilIdle()
        assertTrue(systemEngine.state.value is SttState.Listening)
        systemEngine.unloadLocalModel()
        advanceUntilIdle()
        assertTrue(systemEngine.state.value is SttState.Listening)
    }

    @Test
    fun `stt queued stopListening does not stop a newer startListening session`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val prefs = FakePrefsRepo(UserPreferences(sttEnginePreference = SttEnginePreference.AUTO))
        var stopCalls = 0
        var startCalls = 0
        val tinyAsr = object : TinyAsrSttBackend {
            override suspend fun isAvailable(): Boolean = true
            override suspend fun startListening(onState: (SttState) -> Unit): Boolean {
                startCalls++
                onState(SttState.Listening(engineName = TinyAsrSttAdapter.ENGINE_LABEL))
                awaitCancellation()
            }
            override suspend fun stopListening() {
                stopCalls++
            }
            override fun unloadModel() = Unit
            override fun release() = Unit
        }
        val engine = SpeechRecognizerEngineImpl(prefs, tinyAsr, FakeMlKitSttBackend(), NoOpSystemSttBackend, dispatcher, dispatcher)
        advanceUntilIdle()

        engine.stopListening()
        engine.startListening()
        advanceUntilIdle()
        assertEquals(1, startCalls)
        assertEquals(1, stopCalls)
    }

    @Test
    fun `stt TINY_ASR falls back to ML Kit when unavailable and MLKIT_GENAI bypasses TinyASR`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val prefs = FakePrefsRepo(UserPreferences(sttEnginePreference = SttEnginePreference.TINY_ASR))
        val tinyAsr = FakeTinyAsrBackend(available = false)
        val mlKit = FakeMlKitSttBackend(engineName = "ML Kit GenAI STT · Basic (de-DE)")

        val engine = SpeechRecognizerEngineImpl(prefs, tinyAsr, mlKit, NoOpSystemSttBackend, dispatcher, dispatcher)
        advanceUntilIdle()
        assertEquals("ML Kit GenAI STT · Basic (de-DE)", engine.activeEngineName.value)
        engine.startListening()
        advanceUntilIdle()
        assertEquals(0, tinyAsr.startCalls)
        assertEquals(1, mlKit.startCalls)

        tinyAsr.available = true
        prefs.update { it.copy(sttEnginePreference = SttEnginePreference.MLKIT_GENAI) }
        engine.refreshAvailability()
        advanceUntilIdle()
        assertEquals("ML Kit GenAI STT · Basic (de-DE)", engine.activeEngineName.value)
        engine.startListening()
        advanceUntilIdle()
        assertEquals(0, tinyAsr.startCalls)
        assertEquals(2, mlKit.startCalls)
    }

    @Test
    fun `stt rapid restart stops prior session before starting new one and drops stale results`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val events = mutableListOf<String>()
        var staleCallback: ((SttState) -> Unit)? = null
        val prefs = FakePrefsRepo(UserPreferences(sttEnginePreference = SttEnginePreference.ANDROID_OFFLINE))
        val mlKit = object : MlKitSttBackend {
            override suspend fun isAvailable() = false
            override suspend fun startListening(onState: (SttState) -> Unit) = false
            override suspend fun stopListening() {
                events += "stop_mlkit"
            }
            override fun release() = Unit
        }
        var callCount = 0
        val system = object : SystemSttBackend {
            override fun startListening(onState: (SttState) -> Unit) {
                callCount++
                events += "start_$callCount"
                if (callCount == 1) staleCallback = onState
                onState(SttState.Listening(partialText = "s$callCount", engineName = "Android Offline STT"))
            }
            override fun stopListening() {
                events += "stop_system"
            }
            override fun release() = Unit
        }

        val engine = SpeechRecognizerEngineImpl(prefs, FakeTinyAsrBackend(available = false), mlKit, system, dispatcher, dispatcher)
        advanceUntilIdle()
        engine.startListening()
        advanceUntilIdle()
        engine.startListening()
        advanceUntilIdle()

        val firstStart = events.indexOf("start_1")
        val secondStart = events.indexOf("start_2")
        val stopBetween = events.subList(firstStart + 1, secondStart).contains("stop_system")
        assertTrue("Expected stop_system between start_1 and start_2, got $events", stopBetween)

        staleCallback?.invoke(SttState.Result("stale", engineName = "Android Offline STT"))
        assertEquals(SttState.Listening(partialText = "s2", engineName = "Android Offline STT"), engine.state.value)

        engine.reset()
        advanceUntilIdle()
        assertEquals(SttState.Idle, engine.state.value)
        staleCallback?.invoke(SttState.Result("late", engineName = "Android Offline STT"))
        assertEquals(SttState.Idle, engine.state.value)
    }

    @Test
    fun `buildWavHeader produces valid 16kHz mono 16bit PCM RIFF header`() {
        val audioBytes = 32_000L
        val header = buildWavHeader(audioBytes, sampleRate = 16_000, channels = 1, bitsPerSample = 16)
        assertEquals(44, header.size)
        assertEquals("RIFF", String(header, 0, 4))
        assertEquals("WAVE", String(header, 8, 4))
        assertEquals("fmt ", String(header, 12, 4))
        assertEquals("data", String(header, 36, 4))
        assertEquals(audioBytes + 36L, readLeInt(header, 4).toLong())
        assertEquals(16_000, readLeInt(header, 24))
        assertEquals(32_000, readLeInt(header, 28))
        assertEquals(audioBytes, readLeInt(header, 40).toLong())
    }

    private fun silentMlKitTts() = object : MlKitTtsBackend {
        override suspend fun probeGermanVoiceAvailability() = false
        override suspend fun trySpeak(text: String, onState: (TtsState) -> Unit) = false
        override fun stop() = Unit
        override fun release() = Unit
    }

    @Test
    fun `tts holds audio focus while speaking and gives it back after a short pause`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var callback: ((TtsState) -> Unit)? = null
        val system = object : SystemTtsBackend {
            override fun speak(text: String, speed: TtsSpeed, onState: (TtsState) -> Unit) {
                callback = onState
            }
            override fun stop() = Unit
            override fun release() = Unit
        }
        val focus = FakeAudioFocus()
        val engine = SpeechSynthesizerEngineImpl(silentMlKitTts(), system, focus, dispatcher)
        engine.speak("Hallo")
        advanceUntilIdle()
        assertTrue(focus.held)

        callback!!.invoke(TtsState.Idle)
        runCurrent()
        assertTrue("focus is kept between back-to-back lines", focus.held)
        focus.onLost!!.invoke()
        assertEquals("the line had already ended", TtsState.Idle, engine.state.value)
        advanceUntilIdle()
        assertFalse(focus.held)

        engine.speak("Tschüss")
        advanceUntilIdle()
        engine.stop()
        assertFalse(focus.held)

        focus.onAcquire = { engine.stop() }
        engine.speak("Bis morgen")
        advanceUntilIdle()
        assertFalse("stopped while the focus was being acquired", focus.held)
    }

    @Test
    fun `tts reports an error instead of talking over a phone call or after losing focus`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val spoken = mutableListOf<String>()
        val system = object : SystemTtsBackend {
            override fun speak(text: String, speed: TtsSpeed, onState: (TtsState) -> Unit) {
                spoken += text
                onState(TtsState.Speaking(text = text, engineName = "Android Offline TTS"))
            }
            override fun stop() = Unit
            override fun release() = Unit
        }
        val focus = FakeAudioFocus(granted = false)
        val engine = SpeechSynthesizerEngineImpl(silentMlKitTts(), system, focus, dispatcher)
        engine.speak("Hallo")
        advanceUntilIdle()
        assertTrue(engine.state.value is TtsState.Error)
        assertTrue(spoken.isEmpty())

        focus.granted = true
        engine.speak("Hallo")
        advanceUntilIdle()
        assertTrue(engine.state.value is TtsState.Speaking)
        focus.onLost!!.invoke()
        assertTrue(engine.state.value is TtsState.Error)
    }

    @Test
    fun `finishListening delivers the final transcript of the running session`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val prefs = FakePrefsRepo(UserPreferences(sttEnginePreference = SttEnginePreference.ANDROID_OFFLINE))
        val system = object : SystemSttBackend {
            var callback: ((SttState) -> Unit)? = null
            override fun startListening(onState: (SttState) -> Unit) {
                callback = onState
                onState(SttState.Listening(partialText = "Guten", engineName = "Android Offline STT"))
            }
            override fun finishListening() {
                callback?.invoke(SttState.Result("Guten Tag", engineName = "Android Offline STT"))
            }
            override fun stopListening() {
                callback = null
            }
            override fun release() = Unit
        }
        val engine = SpeechRecognizerEngineImpl(prefs, FakeTinyAsrBackend(available = false), FakeMlKitSttBackend(), system, dispatcher, dispatcher)
        engine.startListening()
        advanceUntilIdle()
        engine.finishListening()
        advanceUntilIdle()
        assertEquals("Guten Tag", (engine.state.value as SttState.Result).transcript)
    }

    @Test
    fun `finishListening falls back to the last partial or an error when the recognizer stays silent`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val prefs = FakePrefsRepo(UserPreferences(sttEnginePreference = SttEnginePreference.ANDROID_OFFLINE))
        var partial = "Guten Tag "
        val system = object : SystemSttBackend {
            override fun startListening(onState: (SttState) -> Unit) {
                onState(SttState.Listening(partialText = partial, engineName = "Android Offline STT"))
            }
            override fun stopListening() = Unit
            override fun release() = Unit
        }
        val engine = SpeechRecognizerEngineImpl(prefs, FakeTinyAsrBackend(available = false), FakeMlKitSttBackend(), system, dispatcher, dispatcher)
        engine.startListening()
        advanceUntilIdle()
        engine.finishListening()
        advanceUntilIdle()
        assertEquals("Guten Tag", (engine.state.value as SttState.Result).transcript)

        partial = ""
        engine.startListening()
        advanceUntilIdle()
        engine.finishListening()
        advanceUntilIdle()
        assertTrue(engine.state.value is SttState.Error)
    }

    private fun readLeInt(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xff) or
            ((bytes[offset + 1].toInt() and 0xff) shl 8) or
            ((bytes[offset + 2].toInt() and 0xff) shl 16) or
            ((bytes[offset + 3].toInt() and 0xff) shl 24)

    private class FakeAudioFocus(var granted: Boolean = true) : SpeechAudioFocus {
        var held = false
        var onLost: (() -> Unit)? = null
        var onAcquire: () -> Unit = {}
        override fun acquire(onLost: () -> Unit): Boolean {
            onAcquire()
            this.onLost = onLost
            held = granted
            return granted
        }
        override fun release() {
            held = false
        }
    }

    private class FakeMlKitSttBackend(
        private val engineName: String = "ML Kit GenAI STT (de-DE)",
    ) : MlKitSttBackend {
        var startCalls = 0
        override suspend fun isAvailable(): Boolean = true
        override fun resolvedEngineName(): String = engineName
        override suspend fun startListening(onState: (SttState) -> Unit): Boolean {
            startCalls++
            return true
        }
        override suspend fun stopListening() = Unit
        override fun release() = Unit
    }

    private object NoOpSystemSttBackend : SystemSttBackend {
        override fun startListening(onState: (SttState) -> Unit) = Unit
        override fun stopListening() = Unit
        override fun release() = Unit
    }

    private class FakeTinyAsrBackend(
        var available: Boolean,
        var startSucceeds: Boolean = true,
    ) : TinyAsrSttBackend {
        var startCalls = 0
        var unloadCalls = 0
        override suspend fun isAvailable(): Boolean = available
        override suspend fun startListening(onState: (SttState) -> Unit): Boolean {
            startCalls++
            return available && startSucceeds
        }
        override suspend fun stopListening() = Unit
        override fun unloadModel() {
            unloadCalls++
        }
        override fun release() = Unit
    }

    private class FakePrefsRepo(initial: UserPreferences) : UserPreferencesRepository {
        private val flow = MutableStateFlow(initial)
        override fun observePreferences(): Flow<UserPreferences> = flow
        override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
            flow.value = transform(flow.value)
        }
    }
}
