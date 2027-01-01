package com.deutschpath.core.speech

import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.deutschpath.core.model.TtsEvent
import com.deutschpath.core.model.TtsSpeed
import com.deutschpath.core.model.TtsState
import java.util.Locale
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val HUNG_MESSAGE = "The voice could not play this. Tap again to retry."

/** Twenty characters, so five seconds on top of the fifteen at normal speed. */
private const val LINE = "Guten Morgen, Klara!"

@OptIn(ExperimentalCoroutinesApi::class)
private fun TestScope.pass(millis: Long) {
    advanceTimeBy(millis)
    runCurrent()
}

private class HeldFocus : SpeechAudioFocus {
    var held = false
    var requests = 0
    var onLost: () -> Unit = {}
    var onAcquire: () -> Unit = {}
    var onAcquired: () -> Unit = {}
    private var holder: Any? = null
    override fun acquire(holder: Any?, onLost: () -> Unit): Boolean {
        requests += 1
        onAcquire()
        this.onLost = onLost
        held = true
        this.holder = holder
        onAcquired()
        return true
    }
    override fun release(holder: Any?) {
        if (holder != null && holder != this.holder) return
        held = false
    }
}

private open class SilentMlKit : MlKitTtsBackend {
    var playing: String? = null
    override suspend fun probeGermanVoiceAvailability() = false
    override suspend fun trySpeak(text: String, onState: (TtsState) -> Unit) = false
    override fun stop() {
        playing = null
    }
    override fun release() = Unit
}

private class HungMlKit(private val startsLines: Boolean = true) : SilentMlKit() {
    val asked = mutableListOf<String>()
    override suspend fun trySpeak(text: String, onState: (TtsState) -> Unit): Boolean {
        asked += text
        playing = text
        if (startsLines) onState(TtsState.Speaking(text))
        awaitCancellation()
    }
}

/**
 * The real client holds one lock during each of its calls. While one is blocked, each further call blocks as well, and with it
 * whoever made that call.
 */
private class BlockedMlKit : SilentMlKit() {
    val asked = mutableListOf<String>()
    var stops = 0
    var onSpeak: () -> Unit = {}
    var onStop: () -> Unit = {}

    override suspend fun trySpeak(text: String, onState: (TtsState) -> Unit): Boolean {
        asked += text
        onState(TtsState.Speaking(text))
        onSpeak()
        return false
    }

    override fun stop() {
        stops += 1
        onStop()
    }
}

/** What the learner gets when a voice never starts a line or never ends it. */
@OptIn(ExperimentalCoroutinesApi::class)
class SpeechTimeLimitTest {
    private val focus = HeldFocus()
    private val voice = FakeSystemVoice()
    private val events = mutableListOf<TtsEvent>()
    private var onEvent: (TtsEvent) -> Unit = {}

    private fun TestScope.startEngine(
        mlKit: MlKitTtsBackend = SilentMlKit(),
        dispatcher: CoroutineDispatcher = StandardTestDispatcher(testScheduler),
    ): SpeechSynthesizerEngineImpl {
        val engine = SpeechSynthesizerEngineImpl(mlKit, voice, focus, dispatcher)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            engine.events.collect {
                events += it
                onEvent(it)
            }
        }
        runCurrent()
        return engine
    }

    /** The focus lingers for a moment after a line. Nothing else may wait. */
    private fun TestScope.assertNoTimerLeft(message: String) {
        val before = currentTime
        advanceUntilIdle()
        assertTrue("$message: something waited for ${currentTime - before} ms", currentTime - before <= 700L)
    }

    @Test
    fun `a line that the voice never starts ends with an error`() = runTest {
        val engine = startEngine()
        val session = engine.speakTracked(LINE)
        pass(14_999L)
        assertEquals(TtsState.Idle, engine.state.value)
        assertEquals(emptyList<TtsEvent>(), events)

        pass(1L)
        assertEquals(TtsState.Error(HUNG_MESSAGE), engine.state.value)
        assertEquals(listOf<TtsEvent>(TtsEvent.Failed(session, HUNG_MESSAGE)), events)
        assertEquals("the voice is stopped", emptyList<String>(), voice.playing)
        assertEquals("the next line must not get the voice that hung", 1, voice.givenUp)

        assertTrue("the focus lingers as after any line", focus.held)
        assertNoTimerLeft("after the limit")
        assertFalse(focus.held)
        assertEquals(1, events.size)
    }

    @Test
    fun `a line that started and never ends is cut off after the time that its length allows`() = runTest {
        val engine = startEngine()
        mapOf(TtsSpeed.NORMAL to 20_000L, TtsSpeed.SLOW to 22_142L, TtsSpeed.FAST to 19_347L).forEach { (speed, limit) ->
            val session = engine.speakTracked(LINE, speed)
            pass(3_000L)
            voice.say(TtsState.Speaking(LINE))
            pass(10_000L)
            voice.say(TtsState.Speaking(LINE, activeStart = 0, activeEnd = 5))
            pass(limit - 10_000L - 1L)
            assertTrue("$speed: still inside its limit", engine.state.value is TtsState.Speaking)

            pass(1L)
            assertEquals("$speed", TtsState.Error(HUNG_MESSAGE), engine.state.value)
            assertEquals(TtsEvent.Failed(session, HUNG_MESSAGE), events.last())
            assertEquals(emptyList<String>(), voice.playing)
        }
        assertEquals(3, events.size)
    }

    @Test
    fun `a long slow line that ends just inside its limit is read to its end`() = runTest {
        val engine = startEngine()
        val long = LINE.repeat(7)
        val session = engine.speakTracked(long, TtsSpeed.SLOW)
        pass(14_999L)
        voice.say(TtsState.Speaking(long))
        pass(64_999L)
        voice.say(TtsState.Idle)

        assertNoTimerLeft("after the end")
        assertEquals(TtsState.Idle, engine.state.value)
        assertEquals(listOf<TtsEvent>(TtsEvent.Completed(session)), events)
        assertEquals(0, voice.givenUp)
    }

    @Test
    fun `a voice that starts the line at the last moment may read it`() = runTest {
        val engine = startEngine()
        val testThread = Thread.currentThread()
        val isStarting = CountDownLatch(1)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            engine.state.first { it is TtsState.Speaking }
            // This runs inside the engine's lock, and goes on once the limit is waiting for that lock.
            isStarting.countDown()
            repeat(2_000) { if (testThread.state != Thread.State.BLOCKED) Thread.sleep(1L) }
        }
        engine.speak(LINE)
        runCurrent()
        val voiceThread = thread { voice.say(TtsState.Speaking(LINE)) }
        isStarting.await()
        pass(15_000L)
        voiceThread.join()

        assertEquals(TtsState.Speaking(LINE), engine.state.value)
        assertEquals(0, voice.givenUp)
        voice.say(TtsState.Idle)
        assertNoTimerLeft("after the end")
    }

    @Test
    fun `a voice that answers after the limit changes nothing`() = runTest {
        val engine = startEngine()
        engine.speak(LINE)
        pass(15_000L)
        assertEquals(1, events.size)

        voice.say(TtsState.Speaking(LINE))
        voice.say(TtsState.Idle)
        assertNoTimerLeft("after the late answer")
        assertEquals(TtsState.Error(HUNG_MESSAGE), engine.state.value)
        assertEquals(1, events.size)
    }

    @Test
    fun `the next line after a limit is read, with or without a stop before it`() = runTest {
        val engine = startEngine()
        listOf(true, false).forEach { stopsFirst ->
            engine.speak(LINE)
            pass(15_000L)
            assertEquals(TtsState.Error(HUNG_MESSAGE), engine.state.value)

            if (stopsFirst) engine.stop()
            val next = engine.speakTracked("Danke")
            runCurrent()
            voice.say(TtsState.Speaking("Danke"))
            assertEquals(listOf("Danke"), voice.playing)
            assertTrue(engine.state.value is TtsState.Speaking)
            voice.say(TtsState.Idle)
            assertEquals(TtsEvent.Completed(next), events.last())
        }
        assertNoTimerLeft("after the last line")
        assertEquals(4, events.size)
    }

    @Test
    fun `a stop, a normal end and a lost audio focus end the limit`() = runTest {
        val engine = startEngine()
        val endings = mapOf<String, () -> Unit>(
            "stop" to { engine.stop() },
            "normal end" to { voice.say(TtsState.Idle) },
            "lost focus" to { focus.onLost() },
        )
        endings.forEach { (name, end) ->
            listOf(false, true).forEach { hasStarted ->
                engine.speak(LINE)
                runCurrent()
                if (hasStarted) voice.say(TtsState.Speaking(LINE))
                pass(5_000L)
                end()
                val (state, soFar) = engine.state.value to events.size
                assertNoTimerLeft(name)
                assertEquals(name, state, engine.state.value)
                assertEquals(name, soFar, events.size)
            }
        }
        assertEquals("the voice did nothing wrong", 0, voice.givenUp)
    }

    @Test
    fun `a new line ends the limit of the one before and gets its own`() = runTest {
        val engine = startEngine()
        engine.speak(LINE)
        pass(3_000L)
        voice.say(TtsState.Speaking(LINE))
        pass(7_000L)
        val next = engine.speakTracked("Danke")
        pass(14_999L)
        assertEquals(emptyList<TtsEvent>(), events)
        voice.say(TtsState.Speaking("Danke"))
        voice.say(TtsState.Idle)

        assertNoTimerLeft("after both lines")
        assertEquals(listOf<TtsEvent>(TtsEvent.Completed(next)), events)
        assertEquals(0, voice.givenUp)
    }

    @Test
    fun `ML Kit that hangs in the middle of a line ends with an error`() = runTest {
        var isReading = false
        val mlKit = object : SilentMlKit() {
            override suspend fun trySpeak(text: String, onState: (TtsState) -> Unit): Boolean {
                playing = text
                onState(TtsState.Speaking(text))
                isReading = true
                try {
                    awaitCancellation()
                } finally {
                    isReading = false
                }
            }
        }
        val engine = startEngine(mlKit)
        val session = engine.speakTracked(LINE)
        pass(19_999L)
        assertEquals(LINE, mlKit.playing)
        assertEquals(TtsState.Speaking(LINE), engine.state.value)

        pass(1L)
        assertEquals(TtsState.Error(HUNG_MESSAGE), engine.state.value)
        assertEquals(listOf<TtsEvent>(TtsEvent.Failed(session, HUNG_MESSAGE)), events)
        assertEquals(null, mlKit.playing)
        assertFalse("more sound could come", isReading)
        assertEquals("the system voice must not take over", emptyList<String>(), voice.asked)
        assertEquals("the system voice did nothing wrong", 0, voice.givenUp)
        assertNoTimerLeft("after the limit")

        engine.speak("Danke", TtsSpeed.SLOW)
        runCurrent()
        assertEquals(listOf("Danke"), voice.playing)
    }

    @Test
    fun `the system voice reads the next lines at once after ML Kit hung`() = runTest {
        mapOf(false to 15_000L, true to 20_000L).forEach { (startsLines, limit) ->
            val mlKit = HungMlKit(startsLines)
            val engine = startEngine(mlKit)
            engine.speak(LINE)
            pass(limit)
            assertEquals(TtsState.Error(HUNG_MESSAGE), engine.state.value)

            listOf("Danke", "Bitte").forEach { text ->
                val next = engine.speakTracked(text)
                runCurrent()
                assertEquals("ML Kit started its line: $startsLines", listOf(text), voice.playing)
                voice.say(TtsState.Speaking(text))
                voice.say(TtsState.Idle)
                assertEquals(TtsEvent.Completed(next), events.last())
            }
            assertEquals(listOf(LINE), mlKit.asked)
        }
    }

    @Test
    fun `ML Kit that hung is left alone also when its call ends together with its line`() = runTest {
        val mlKit = HungMlKit()
        // Here a cancelled call comes back at once, and not only after the limit has done its work.
        val engine = startEngine(mlKit, UnconfinedTestDispatcher(testScheduler))
        engine.speak(LINE)
        pass(20_000L)
        assertEquals(TtsState.Error(HUNG_MESSAGE), engine.state.value)
        assertEquals("the system voice did nothing wrong", 0, voice.givenUp)

        engine.speak("Danke")
        runCurrent()
        assertEquals(listOf(LINE), mlKit.asked)
        assertEquals(listOf("Danke"), voice.playing)
    }

    @Test
    fun `a line that comes back late leaves the audio focus of the next line alone`() = runTest {
        val engine = startEngine()
        focus.onAcquired = {
            focus.onAcquired = {}
            pass(15_000L)
            engine.speak("Danke")
            runCurrent()
        }
        engine.speak(LINE)
        runCurrent()
        assertEquals(listOf("Danke"), voice.playing)
        assertTrue(focus.held)

        voice.say(TtsState.Speaking("Danke"))
        voice.say(TtsState.Idle)
        pass(700L)
        assertFalse(focus.held)
    }

    @Test
    fun `ML Kit that hung is asked again once the system voice failed too`() = runTest {
        val mlKit = HungMlKit()
        val engine = startEngine(mlKit)
        val failures = mapOf<String, () -> Unit>(
            "an error" to { voice.say(TtsState.Error("No German voice")) },
            "a hang" to { pass(15_000L) },
        )
        failures.forEach { (name, fail) ->
            engine.speak(LINE)
            pass(20_000L)
            engine.speak("Danke")
            runCurrent()
            assertEquals(name, listOf("Danke"), voice.playing)
            fail()
            assertTrue(name, engine.state.value is TtsState.Error)

            engine.speak("Bitte")
            runCurrent()
            assertEquals(name, "Bitte", mlKit.playing)
            engine.stop()
        }
        assertEquals(listOf(LINE, "Bitte", LINE, "Bitte"), mlKit.asked)
    }

    @Test
    fun `a line that another app took away does not change which voice is asked`() = runTest {
        val mlKit = HungMlKit()
        val engine = startEngine(mlKit)
        engine.speak("Hallo")
        runCurrent()
        focus.onLost()
        assertEquals(TtsState.Error(AUDIO_TAKEN_MESSAGE), engine.state.value)
        engine.speak(LINE)
        runCurrent()
        assertEquals("ML Kit did nothing wrong", LINE, mlKit.playing)

        pass(20_000L)
        engine.speak("Danke")
        runCurrent()
        assertEquals(listOf("Danke"), voice.playing)
        focus.onLost()
        assertEquals(TtsState.Error(AUDIO_TAKEN_MESSAGE), engine.state.value)
        engine.speak("Bitte")
        runCurrent()
        assertEquals("nor did the system voice", listOf("Bitte"), voice.playing)
        assertEquals(listOf("Hallo", LINE), mlKit.asked)
    }

    @Test
    fun `neither a stop nor a late answer brings back ML Kit that hung`() = runTest {
        val mlKit = HungMlKit()
        val engine = startEngine(mlKit)
        engine.speak(LINE)
        pass(20_000L)
        engine.stop()
        engine.speak("Danke")
        runCurrent()
        assertEquals("after a stop", listOf("Danke"), voice.playing)

        engine.stop()
        voice.say(TtsState.Error("Too late"))
        engine.speak("Bitte")
        runCurrent()
        assertEquals("after a late answer", listOf("Bitte"), voice.playing)
        assertEquals(listOf(LINE), mlKit.asked)
    }

    @Test
    fun `the system voice gets its full time after ML Kit failed late`() = runTest {
        val mlKit = object : SilentMlKit() {
            override suspend fun trySpeak(text: String, onState: (TtsState) -> Unit): Boolean {
                onState(TtsState.Speaking(text))
                delay(19_999L)
                return false
            }
        }
        val engine = startEngine(mlKit)
        val heard = engine.speakTracked(LINE)
        pass(19_999L)
        assertEquals(listOf(LINE), voice.asked)
        pass(14_999L)
        voice.say(TtsState.Speaking(LINE))
        pass(19_999L)
        voice.say(TtsState.Idle)
        assertEquals(listOf<TtsEvent>(TtsEvent.Completed(heard)), events)

        val neverStarted = engine.speakTracked(LINE)
        pass(19_999L + 14_999L)
        assertEquals(1, events.size)
        pass(1L)
        assertEquals(TtsEvent.Failed(neverStarted, HUNG_MESSAGE), events.last())

        val neverEnded = engine.speakTracked(LINE)
        pass(19_999L)
        voice.say(TtsState.Speaking(LINE))
        pass(19_999L)
        assertEquals(2, events.size)
        pass(1L)
        assertEquals(TtsEvent.Failed(neverEnded, HUNG_MESSAGE), events.last())
        assertEquals(2, voice.givenUp)
    }

    @Test
    fun `a voice app that blocks the call holds up neither the error nor the next line`() = runTest {
        val engine = startEngine()
        listOf(true, false).forEach { stopsFirst ->
            voice.onSpeak = {
                voice.onSpeak = {}
                pass(15_000L)
                assertEquals("while the call is still blocked", TtsState.Error(HUNG_MESSAGE), engine.state.value)
                if (stopsFirst) engine.stop()
                engine.speak("Danke")
                runCurrent()
                assertEquals(listOf("Danke"), voice.playing)
            }
            engine.speak(LINE)
            runCurrent()
            assertEquals("the blocked call came back and must not stop the next line", listOf("Danke"), voice.playing)
            voice.say(TtsState.Idle)
        }
        assertEquals(listOf(LINE, "Danke", LINE, "Danke"), voice.asked)
        assertEquals(4, events.size)
    }

    @Test
    fun `ML Kit that blocks is left alone until it has come back, whatever the system voice does`() = runTest {
        val mlKit = BlockedMlKit()
        val engine = startEngine(mlKit)
        fun read(text: String) {
            engine.speak(text)
            runCurrent()
            assertEquals("$text is read at once", listOf(text), voice.playing)
        }
        val whileBothCallsAreBlocked = {
            mlKit.onStop = {}
            val stops = mlKit.stops
            assertEquals(TtsState.Error(HUNG_MESSAGE), engine.state.value)
            engine.stop()
            read("Danke")
            voice.say(TtsState.Idle)
            assertEquals("the system voice did nothing wrong", 0, voice.givenUp)

            read("Bitte")
            voice.say(TtsState.Error("No German voice"))
            engine.stop()
            read("Hallo")
            pass(15_000L)
            assertEquals("now it was the system voice", 1, voice.givenUp)
            engine.stop()
            read("Tschüss")
            voice.say(TtsState.Idle)
            assertEquals("a stop would freeze the screen that asks for it", stops, mlKit.stops)
        }
        mlKit.onSpeak = {
            mlKit.onSpeak = {}
            mlKit.onStop = whileBothCallsAreBlocked
            pass(20_000L)
        }
        engine.speak(LINE)
        runCurrent()
        assertEquals(listOf("Danke", "Bitte", "Hallo", "Tschüss"), voice.asked)
        assertEquals(listOf(LINE), mlKit.asked)

        engine.speak("Bis morgen")
        runCurrent()
        assertEquals("it has come back, and the system voice had failed", listOf(LINE, "Bis morgen"), mlKit.asked)
    }

    @Test
    fun `a second tap while ML Kit blocks does not blame the system voice`() = runTest {
        val mlKit = BlockedMlKit()
        val engine = startEngine(mlKit)
        mlKit.onSpeak = {
            mlKit.onSpeak = {}
            pass(10_000L)
            val second = engine.speakTracked(LINE)
            pass(15_000L)
            assertEquals(listOf<TtsEvent>(TtsEvent.Failed(second, HUNG_MESSAGE)), events)
            engine.speak("Danke")
            runCurrent()
            assertEquals(listOf("Danke"), voice.playing)
        }
        engine.speak(LINE)
        runCurrent()
        assertEquals(listOf("Danke"), voice.playing)
        assertEquals(0, voice.givenUp)
        assertEquals(listOf(LINE), mlKit.asked)
    }

    @Test
    fun `ML Kit is not asked again while any of its calls is still blocked`() = runTest {
        val mlKit = BlockedMlKit()
        val engine = startEngine(mlKit)
        val whileTheThirdTapIsBlocked = {
            mlKit.onStop = {}
            // The stop after the limit comes back first.
            pass(15_000L)
            listOf("Danke", "Bitte").forEach { text ->
                engine.speak(text)
                runCurrent()
                assertEquals(listOf(text), voice.playing)
                voice.say(TtsState.Error("No German voice"))
            }
        }
        mlKit.onSpeak = {
            mlKit.onSpeak = {}
            engine.speak(LINE)
            runCurrent()
            mlKit.onStop = whileTheThirdTapIsBlocked
            engine.speak(LINE)
            runCurrent()
        }
        engine.speak(LINE)
        runCurrent()
        assertEquals(listOf("Danke", "Bitte"), voice.asked)
        assertEquals(0, voice.givenUp)
        assertEquals(listOf(LINE), mlKit.asked)

        engine.speak("Hallo")
        runCurrent()
        assertEquals(listOf(LINE, "Hallo"), mlKit.asked)
    }

    @Test
    fun `ML Kit that blocks the stop before a line is what hung, and its late return silences nothing`() = runTest {
        val mlKit = BlockedMlKit()
        val engine = startEngine(mlKit)
        mlKit.onStop = {
            mlKit.onStop = {}
            pass(15_000L)
            assertEquals(TtsState.Error(HUNG_MESSAGE), engine.state.value)
            engine.speak("Danke")
            runCurrent()
            assertEquals(listOf("Danke"), voice.playing)
        }
        engine.speak(LINE)
        runCurrent()
        assertEquals("the system voice did nothing wrong", 0, voice.givenUp)
        assertEquals(emptyList<String>(), mlKit.asked)
        assertEquals(listOf("Danke"), voice.playing)
    }

    @Test
    fun `a line whose time ran out before its voice was asked stays silent`() = runTest {
        var blockMlKit = {}
        val engine = startEngine(
            object : SilentMlKit() {
                override suspend fun trySpeak(text: String, onState: (TtsState) -> Unit): Boolean {
                    blockMlKit()
                    return false
                }
            },
        )
        val untilTheFocusIsBack: () -> Unit = {
            voice.onStop = {}
            focus.onAcquire = {}
            blockMlKit = {}
            pass(15_000L)
            pass(700L)
        }
        val blocked = mapOf<String, () -> Unit>(
            "the stop of the line before" to { voice.onStop = untilTheFocusIsBack },
            "the audio focus" to { focus.onAcquire = untilTheFocusIsBack },
            "ML Kit" to { blockMlKit = untilTheFocusIsBack },
        )
        blocked.forEach { (name, block) ->
            block()
            engine.speak(LINE)
            runCurrent()
            assertEquals(name, TtsState.Error(HUNG_MESSAGE), engine.state.value)
            assertNoTimerLeft(name)
            assertEquals(name, emptyList<String>(), voice.asked)
            assertFalse("$name: nothing would give the focus back", focus.held)
        }
        assertEquals("the first line must not quiet other apps any more", 2, focus.requests)
        assertEquals(3, events.size)
    }

    @Test
    fun `the stop after a limit does not silence a line that started meanwhile`() = runTest {
        val mlKit = HungMlKit()
        val engine = startEngine(mlKit)
        onEvent = {
            onEvent = {}
            engine.speak("Danke")
            runCurrent()
            assertEquals("Danke", mlKit.playing)
        }
        engine.speak(LINE, TtsSpeed.SLOW)
        pass(15_000L)
        assertEquals(1, events.size)
        assertEquals("Danke", mlKit.playing)
        engine.stop()

        onEvent = {
            onEvent = {}
            engine.speak("Bitte", TtsSpeed.SLOW)
            runCurrent()
            assertTrue("Bitte" in voice.playing)
        }
        engine.speak(LINE, TtsSpeed.SLOW)
        pass(15_000L)
        assertEquals(2, events.size)
        assertEquals("only the voice that hung is stopped", listOf("Bitte"), voice.playing)
    }

    /** [giveUp] puts a new player in the place of the one that hung, as the real voice does. */
    private class FakeSystemVoice : SystemTtsBackend {
        private class Player(var line: String? = null)

        private val players = mutableListOf(Player())
        private var callback: (TtsState) -> Unit = {}
        val asked = mutableListOf<String>()
        val playing: List<String> get() = players.mapNotNull { it.line }
        val givenUp: Int get() = players.size - 1
        var onSpeak: () -> Unit = {}
        var onStop: () -> Unit = {}

        fun say(state: TtsState) {
            if (state !is TtsState.Speaking) players.last().line = null
            callback(state)
        }

        override fun speak(text: String, speed: TtsSpeed, onState: (TtsState) -> Unit) {
            asked += text
            players.last().line = text
            callback = onState
            onSpeak()
        }

        override fun stop() {
            players.last().line = null
            onStop()
        }

        override fun giveUp(): () -> Unit {
            val hung = players.last()
            players += Player()
            return { hung.line = null }
        }

        override fun release() = Unit
    }
}

/** The engine with the real system voice, which has to create a [TextToSpeech] again after one that hung. */
@OptIn(ExperimentalCoroutinesApi::class)
class SystemVoiceRecoveryTest {
    private val created = mutableListOf<FakeTextToSpeech>()
    private val events = mutableListOf<TtsEvent>()

    /** Runs inside the constructor of [TextToSpeech]. */
    private var onCreate: (FakeTextToSpeech) -> Unit = {}

    private fun newAdapter() = AndroidSystemTtsAdapter { listener ->
        FakeTextToSpeech(listener).also {
            created += it
            onCreate(it)
        }
    }

    private fun TestScope.startEngine(): SpeechSynthesizerEngineImpl {
        val engine = SpeechSynthesizerEngineImpl(SilentMlKit(), newAdapter(), HeldFocus(), StandardTestDispatcher(testScheduler))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { engine.events.collect { events += it } }
        runCurrent()
        return engine
    }

    @Test
    fun `a voice app that never connects is started again for the next line`() = runTest {
        val engine = startEngine()
        engine.speak("Hallo")
        pass(15_000L)
        assertEquals(TtsState.Error(HUNG_MESSAGE), engine.state.value)
        assertTrue(created.single().isShutDown)

        engine.stop()
        val next = engine.speakTracked("Danke")
        runCurrent()
        assertEquals(2, created.size)
        created.last().connect()
        created.last().readToEnd()
        assertEquals(listOf("Danke"), created.last().spoken)
        assertEquals(TtsEvent.Completed(next), events.last())
        assertEquals(emptyList<String>(), created.first().spoken)
    }

    @Test
    fun `a voice app that hangs in a line is started again for the next one`() = runTest {
        val engine = startEngine()
        created.single().connect()
        engine.speak("Hallo")
        runCurrent()
        created.single().readToEnd()
        engine.speak("Wie geht's?")
        runCurrent()
        created.single().progress.onStart(created.single().utterances.last())
        pass(20_000L)
        assertEquals(TtsState.Error(HUNG_MESSAGE), engine.state.value)
        assertTrue(created.single().isShutDown)

        engine.stop()
        engine.stop()
        engine.speak("Danke")
        runCurrent()
        assertEquals(2, created.size)
        created.last().connect()
        assertEquals(listOf("Danke"), created.last().spoken)

        created.last().readToEnd()
        engine.speak("Bitte")
        runCurrent()
        assertEquals("a voice that works is kept", 2, created.size)
        assertEquals(listOf("Danke", "Bitte"), created.last().spoken)
    }

    @Test
    fun `a stop while the voice app starts does not start it again`() = runTest {
        val engine = startEngine()
        repeat(4) {
            engine.speak("Hallo $it")
            pass(10_000L)
            engine.stop()
        }
        engine.speak("Danke")
        runCurrent()
        assertEquals(1, created.size)
        assertFalse(created.single().isShutDown)

        created.single().connect()
        assertEquals(listOf("Danke"), created.single().spoken)
    }

    @Test
    fun `a late answer of a voice app that was given up changes nothing`() = runTest {
        val engine = startEngine()
        engine.speak("Hallo")
        pass(15_000L)
        val old = created.single()
        old.connect()
        engine.speak("Danke")
        runCurrent()
        assertEquals(2, created.size)

        created.last().onSetLanguage = { throw AssertionError("This one has not connected") }
        old.connect()
        old.connect(TextToSpeech.ERROR)
        created.last().onSetLanguage = { TextToSpeech.LANG_COUNTRY_AVAILABLE }
        assertEquals("the new one has not started yet", emptyList<String>(), created.flatMap { it.spoken })
        assertEquals(1, events.size)
        engine.stop()
        engine.speak("Bitte")
        runCurrent()
        assertEquals(emptyList<String>(), created.flatMap { it.spoken })
        assertEquals(2, created.size)

        created.last().connect()
        assertEquals(listOf("Bitte"), created.last().spoken)
        assertEquals(emptyList<String>(), old.spoken)
    }

    @Test
    fun `the learner has the error before the voice app is asked to stop, and a blocked call harms no later line`() = runTest {
        val engine = startEngine()
        val first = created.single()
        first.connect()
        var stateAtShutdown: TtsState? = null
        var stopsByNextTap = -1
        first.onShutdown = { stateAtShutdown = engine.state.value }
        first.onSpeak = {
            pass(15_000L)
            val stopsByLimit = first.stops
            engine.stop()
            engine.speak("Danke")
            runCurrent()
            stopsByNextTap = first.stops - stopsByLimit
            created.last().connect()
            TextToSpeech.ERROR
        }
        engine.speak("Hallo")
        runCurrent()
        assertEquals(TtsState.Error(HUNG_MESSAGE), stateAtShutdown)
        assertEquals("the next tap must not wait for the old one", 0, stopsByNextTap)
        assertEquals(listOf("Danke"), created.last().spoken)
        assertEquals("the old one failed, not this one", 1, events.size)

        created.last().readToEnd()
        engine.speak("Bitte")
        runCurrent()
        assertEquals(2, created.size)
        assertEquals(listOf("Danke", "Bitte"), created.last().spoken)
    }

    @Test
    fun `a voice app that blocks its own start does not take the place of the one after it`() = runTest {
        val engine = startEngine()
        created.single().connect(TextToSpeech.ERROR)
        onCreate = { blocked ->
            onCreate = {}
            blocked.connect(TextToSpeech.ERROR)
            pass(15_000L)
            engine.speak("Danke")
            runCurrent()
            created.last().connect()
        }
        engine.speak("Hallo")
        runCurrent()
        val working = created[2]
        assertEquals(listOf("Danke"), working.spoken)
        working.readToEnd()

        engine.speak("Bitte")
        runCurrent()
        assertEquals(listOf("Danke", "Bitte"), working.spoken)
        assertEquals("nothing else stays connected", listOf(working), created.filter { !it.isShutDown })
    }

    @Test
    fun `a voice app that blocks its setup until it was given up does not answer for the one after it`() = runTest {
        listOf(TextToSpeech.LANG_COUNTRY_AVAILABLE, TextToSpeech.LANG_MISSING_DATA).forEach { lateAnswer ->
            val engine = startEngine()
            val blocked = created.last()
            blocked.onSetLanguage = {
                pass(15_000L)
                engine.speak("Danke")
                runCurrent()
                lateAnswer
            }
            engine.speak("Hallo")
            runCurrent()
            blocked.connect()
            assertEquals("the next one has not started yet", TtsEvent.Failed(1L, HUNG_MESSAGE), events.last())
            engine.stop()
            val next = engine.speakTracked("Bitte")
            runCurrent()
            assertEquals(emptyList<String>(), created.last().spoken + blocked.spoken)

            created.last().connect()
            created.last().readToEnd()
            assertEquals(listOf("Bitte"), created.last().spoken)
            assertEquals(TtsEvent.Completed(next), events.last())
        }
        assertEquals(4, created.size)
    }

    @Test
    fun `a phone without a voice app says so, and the next line tries again`() = runTest {
        // TextToSpeech then answers from inside its own constructor.
        onCreate = { it.connect(TextToSpeech.ERROR) }
        val engine = startEngine()
        engine.speak("Hallo")
        runCurrent()
        assertTrue((engine.state.value as TtsState.Error).message.startsWith("This phone has no app that can speak."))

        onCreate = {}
        engine.speak("Danke")
        runCurrent()
        assertEquals(3, created.size)
        created.last().connect()
        assertEquals(listOf("Danke"), created.last().spoken)
        created.last().readToEnd()
        assertEquals(2, events.size)
    }

    @Test
    fun `a voice app that is installed but does not connect asks for another try`() = runTest {
        onCreate = {
            it.hasVoiceApp = true
            it.connect(TextToSpeech.ERROR)
        }
        val engine = startEngine()
        val line = engine.speakTracked("Hallo")
        runCurrent()
        assertEquals(listOf(TtsEvent.Failed(line, HUNG_MESSAGE)), events)
    }

    @Test
    fun `a line gets its answer while the voice can be given up`() {
        onCreate = { it.connect(TextToSpeech.ERROR) }
        val adapter = newAdapter()
        var wasFree = false
        adapter.speak("Hallo", TtsSpeed.NORMAL) {
            val other = thread { adapter.giveUp() }
            other.join(2_000L)
            wasFree = !other.isAlive
        }
        assertTrue(wasFree)
    }

    /** The android.jar of unit tests has no working methods, so each one that the voice uses is given here. */
    private class FakeTextToSpeech(private val listener: OnInitListener) : TextToSpeech(null, listener) {
        val spoken = mutableListOf<String>()
        val utterances = mutableListOf<String>()
        lateinit var progress: UtteranceProgressListener
        var isShutDown = false
        var hasVoiceApp = false
        var onSetLanguage: () -> Int = { LANG_COUNTRY_AVAILABLE }
        var onSpeak: () -> Int = { SUCCESS }
        var onShutdown: () -> Unit = {}
        var stops = 0

        fun connect(status: Int = SUCCESS) = listener.onInit(status)

        fun readToEnd() {
            progress.onStart(utterances.last())
            progress.onDone(utterances.last())
        }

        override fun setLanguage(loc: Locale?): Int = onSetLanguage()
        override fun getVoices(): Set<Voice> = emptySet()
        override fun getEngines(): List<EngineInfo> = if (hasVoiceApp) listOf(EngineInfo()) else emptyList()
        override fun setSpeechRate(speechRate: Float): Int = SUCCESS
        override fun setOnUtteranceProgressListener(listener: UtteranceProgressListener): Int {
            progress = listener
            return SUCCESS
        }
        override fun speak(text: CharSequence, queueMode: Int, params: Bundle?, utteranceId: String): Int {
            spoken += text.toString()
            utterances += utteranceId
            return onSpeak()
        }
        override fun stop(): Int {
            stops += 1
            return SUCCESS
        }
        override fun shutdown() {
            isShutDown = true
            onShutdown()
        }
    }
}
