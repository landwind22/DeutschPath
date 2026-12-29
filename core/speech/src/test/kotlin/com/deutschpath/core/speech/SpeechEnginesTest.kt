package com.deutschpath.core.speech

import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.model.SttEnginePreference
import com.deutschpath.core.model.SttState
import com.deutschpath.core.model.TtsSpeed
import com.deutschpath.core.model.TtsState
import com.deutschpath.core.model.UserPreferences
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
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

        val engine = SpeechSynthesizerEngineImpl(mlKit, system, dispatcher)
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

        val engine = SpeechSynthesizerEngineImpl(mlKit, system, dispatcher)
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

        val engine = SpeechSynthesizerEngineImpl(mlKit, system, dispatcher)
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

        val engine = SpeechRecognizerEngineImpl(prefs, mlKit, system, dispatcher, dispatcher)
        advanceUntilIdle()
        engine.startListening()
        advanceUntilIdle()

        assertEquals(0, mlKitStarts)
        assertEquals(1, systemStarts)
        assertEquals("Android Offline STT (de-DE)", engine.activeEngineName.value)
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

        val engine = SpeechRecognizerEngineImpl(prefs, mlKit, system, dispatcher, dispatcher)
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

    private fun readLeInt(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xff) or
            ((bytes[offset + 1].toInt() and 0xff) shl 8) or
            ((bytes[offset + 2].toInt() and 0xff) shl 16) or
            ((bytes[offset + 3].toInt() and 0xff) shl 24)

    private class FakePrefsRepo(initial: UserPreferences) : UserPreferencesRepository {
        private val flow = MutableStateFlow(initial)
        override fun observePreferences(): Flow<UserPreferences> = flow
        override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
            flow.value = transform(flow.value)
        }
    }
}
