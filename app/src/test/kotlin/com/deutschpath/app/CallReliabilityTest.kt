package com.deutschpath.app

import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.viewModelScope
import com.deutschpath.app.ui.call.VoiceVideoCallRoute
import com.deutschpath.app.ui.call.VoiceVideoCallViewModel
import com.deutschpath.core.domain.repository.SpeechSynthesizerEngine
import com.deutschpath.core.domain.repository.SrsRepository
import com.deutschpath.core.model.AchievementId
import com.deutschpath.core.model.CaptionVisibilityMode
import com.deutschpath.core.model.SrsCard
import com.deutschpath.core.model.TtsSpeed
import com.deutschpath.core.model.TtsState
import com.deutschpath.core.speech.AUDIO_TAKEN_MESSAGE
import com.deutschpath.core.ui.theme.DeutschPathTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What the learner sees when Android or the phone gets in the way of a call. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class CallReliabilityTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val calls = StubVoiceCalls()
    private val tts = StubTts()
    private val vm = callViewModel(calls = calls, tts = tts)
    private lateinit var view: View
    private var timesLeft = 0

    private val liveRegion = SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)

    private fun openCall() {
        composeRule.setContent {
            view = LocalView.current
            DeutschPathTheme { VoiceVideoCallRoute("KLARA", null, onBack = { timesLeft += 1 }, viewModel = vm) }
        }
    }

    private fun say(text: String) {
        composeRule.runOnUiThread { vm.submitUserTurn(text) }
        composeRule.waitForIdle()
    }

    private fun scrollTo(matcher: SemanticsMatcher) {
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(matcher)
    }

    @Test
    fun `leaving the app saves the call and keeps it open`() {
        openCall()
        say("Mir geht es gut!")
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        assertTrue("Only paused, so still on the screen", calls.saved.isEmpty())

        composeRule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        composeRule.waitForIdle()
        assertEquals(listOf(1), calls.saved.map { it.userTurns })

        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        composeRule.onNodeWithText("End Call").performClick()
        composeRule.onNodeWithText("Call Complete!").assertExists()
        composeRule.onNodeWithText("Unlocked: ${AchievementId.FIRST_VIDEO_CALL.title}").assertExists()
        assertEquals(1, calls.saved.size)
    }

    @Test
    fun `the screen stays on during a call and may go dark on the recap`() {
        openCall()
        say("Mir geht es gut!")
        composeRule.runOnIdle { assertTrue(view.keepScreenOn) }

        composeRule.onNodeWithText("End Call").performClick()

        composeRule.onNodeWithText("Call Complete!").assertExists()
        composeRule.runOnIdle { assertFalse(view.keepScreenOn) }
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun `what the coach says scrolls into view on a phone held sideways`() {
        openCall()
        composeRule.onNodeWithText("0.7x").assertIsDisplayed()
        composeRule.onNodeWithText("Or type in German...").performScrollTo()
        composeRule.onNodeWithText("0.7x").assertIsNotDisplayed()

        say("Mir geht es gut!")

        composeRule.onNodeWithText("0.7x").assertIsDisplayed()
    }

    @Test
    fun `deleting a remembered fact asks first`() {
        openCall()
        say("Ich esse gerne Pizza.")
        composeRule.onNodeWithText("End Call").performClick()
        val delete = hasContentDescription("Delete fact: Favorite food")
        scrollTo(delete)

        composeRule.onNode(delete).performClick()
        composeRule.onNodeWithText("Delete this fact?").assertExists()
        composeRule.onNodeWithText("Cancel").performClick()
        assertTrue(calls.deletedFacts.isEmpty())
        composeRule.onNodeWithText("Favorite food: Pizza").assertExists()

        composeRule.onNode(delete).performClick()
        composeRule.onNodeWithText("Delete").performClick()
        assertEquals(listOf("mem_favorite_food"), calls.deletedFacts)
        composeRule.onNodeWithText("Delete this fact?").assertDoesNotExist()
        composeRule.onNodeWithText("Favorite food: Pizza").assertDoesNotExist()
    }

    @Test
    fun `one tip and one turn are counted in the singular`() {
        openCall()
        say("Ich bin voll.")
        composeRule.onNodeWithText("1 grammar tip saved for recap").assertExists()

        composeRule.onNodeWithText("End Call").performClick()

        scrollTo(hasText("Save 1 correction to review"))
        assertTrue(calls.saved.single().summary.startsWith("1 turn with Klara"))
    }

    @Test
    fun `the recap counts the cards that it saves and promises only what was checked`() {
        openCall()
        say("Ich habe ein Termin mit der Chef.")

        composeRule.onNodeWithText("End Call").performClick()

        scrollTo(hasText("Save 2 corrections to review"))
        scrollTo(hasText("Suggested fix: Ich habe einen Termin mit dem Chef."))
        listOf("Accusative case (masculine):", "preposition (mit):").forEach { scrollTo(hasText(it, substring = true)) }
    }

    @Test
    fun `the recap offers no cards when a correction makes none`() {
        openCall()
        say("Heute ich gehen nach Hause.")

        composeRule.onNodeWithText("End Call").performClick()

        scrollTo(hasText("Call Transcript"))
        composeRule.onNodeWithText("to review", substring = true).assertDoesNotExist()
    }

    @Test
    fun `an error in a call is announced to a screen reader`() {
        openCall()
        composeRule.onNode(liveRegion).assertExists("A screen reader only announces changes in a region it already knows")

        composeRule.runOnUiThread { tts.failLine() }

        composeRule.onNode(liveRegion).assert(hasText("No German voice"))
    }

    @Test
    fun `a call that was not saved is announced on the recap in plain words`() {
        openCall()
        say("Mir geht es gut!")
        calls.saveGate = CompletableDeferred()
        calls.failNextSave = true
        composeRule.onNodeWithText("End Call").performClick()
        composeRule.onNode(liveRegion).assertExists()

        composeRule.runOnUiThread { calls.saveGate.complete(Unit) }

        composeRule.onNode(liveRegion).assert(hasText("This call was not saved.", substring = true))
        composeRule.onNodeWithText("SQLITE", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Retry Save").performClick()
        composeRule.onNodeWithText("Retry Save").assertDoesNotExist()
        assertEquals(1, calls.saved.size)
    }

    @Test
    fun `Done waits for the save, and a save that fails keeps the recap open`() {
        openCall()
        say("Mir geht es gut!")
        calls.saveGate = CompletableDeferred()
        calls.failNextSave = true
        composeRule.onNodeWithText("End Call").performClick()
        tapDone()
        assertEquals(0, timesLeft)

        composeRule.runOnUiThread { calls.saveGate.complete(Unit) }
        composeRule.onNodeWithText("This call was not saved.", substring = true).assertExists()
        assertEquals(0, timesLeft)

        calls.saveGate = CompletableDeferred()
        composeRule.onNodeWithText("Retry Save").performClick()
        tapDone()
        composeRule.runOnUiThread { calls.saveGate.complete(Unit) }
        composeRule.waitForIdle()
        assertEquals(1, timesLeft)
        assertEquals(1, calls.saved.size)
    }

    @Test
    fun `Done leaves without a save when saving keeps failing`() {
        openCall()
        say("Mir geht es gut!")
        calls.failNextSave = true
        composeRule.onNodeWithText("End Call").performClick()

        tapDone()

        assertEquals(1, timesLeft)
    }

    private fun tapDone() {
        scrollTo(hasText("Done"))
        composeRule.onNodeWithText("Done").performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun `the call and its recap show no jargon and no raw keys`() {
        openCall()
        say("Ich esse gerne Pizza.")
        assertNoJargon()

        composeRule.onNodeWithText("End Call").performClick()

        assertNoJargon()
    }

    private fun assertNoJargon() {
        val shown = composeRule.onAllNodes(SemanticsMatcher("any node") { true }, useUnmergedTree = true).fetchSemanticsNodes().flatMap { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
                node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        }
        assertTrue(shown.isNotEmpty())
        assertEquals(emptyList<String>(), shown.filter { Regex("TTS|STT|_").containsMatchIn(it) })
    }
}

/** Saving, speech and timing, which need a virtual clock. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CallReliabilityViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val calls = StubVoiceCalls()
    private val tts = StubTts()
    private val stt = StubStt()

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.startedCall(voice: SpeechSynthesizerEngine = tts, tutor: StubTutor = StubTutor()): VoiceVideoCallViewModel {
        val vm = callViewModel(calls = calls, tts = voice, stt = stt, tutor = tutor).closedAfterTest(this)
        vm.setMicPermission(true)
        vm.startCall("KLARA", null)
        runCurrent()
        return vm
    }

    private fun TestScope.say(vm: VoiceVideoCallViewModel, text: String) {
        vm.submitUserTurn(text)
        runCurrent()
    }

    private fun TestScope.leaveApp(vm: VoiceVideoCallViewModel) {
        vm.pauseAudioAndTimer()
        vm.saveInBackground()
        runCurrent()
    }

    private fun TestScope.waitForHandsFree() {
        runCurrent()
        advanceTimeBy(1_000L)
        runCurrent()
    }

    @Test
    fun `a call saved in the background and ended later is one call with all its achievements`() = runTest(dispatcher) {
        val vm = startedCall()
        say(vm, "Ich heiße Maya.")
        leaveApp(vm)
        assertEquals(listOf(1), calls.saved.map { it.userTurns })
        assertEquals(setOf("mem_name"), calls.savedFacts)
        assertFalse(vm.uiState.value.showScorecard)

        vm.onResume()
        say(vm, "Mir geht es gut!")
        vm.finishCall {}
        runCurrent()

        assertEquals(listOf(2), calls.saved.map { it.userTurns })
        val recap = vm.uiState.value
        assertTrue(recap.showScorecard && recap.isSessionSaved)
        assertEquals(listOf(AchievementId.FIRST_VIDEO_CALL, AchievementId.FIRST_SPEAKING_90), recap.newlyUnlocked)
        assertEquals(calls.saved.single().xpEarned, recap.savedSession?.xpEarned)

        leaveApp(vm)
        assertEquals(1, calls.saved.size)
    }

    @Test
    fun `a call without a learner turn is never saved`() = runTest(dispatcher) {
        val vm = startedCall()
        leaveApp(vm)
        vm.onResume()
        vm.finishCall {}
        runCurrent()

        assertTrue(calls.saved.isEmpty())
    }

    @Test
    fun `a save goes on when the screen goes away`() = runTest(dispatcher) {
        listOf<VoiceVideoCallViewModel.() -> Unit>({ saveInBackground() }, { finishCall {} }).forEachIndexed { index, startSave ->
            calls.saveGate = CompletableDeferred()
            val vm = startedCall()
            say(vm, "Mir geht es gut!")
            vm.startSave()
            runCurrent()

            vm.viewModelScope.cancel()
            calls.saveGate.complete(Unit)
            runCurrent()

            assertEquals(index + 1, calls.saved.size)
        }
    }

    @Test
    fun `an answer that comes after the app went to the background is saved with its turn`() = runTest(dispatcher) {
        val vm = startedCall()
        vm.submitUserTurn("Mir geht es gut!")
        vm.pauseAudioAndTimer()
        vm.saveInBackground()
        assertEquals(0, vm.uiState.value.userTurnCount)

        runCurrent()

        assertEquals(listOf(1), calls.saved.map { it.userTurns })
    }

    @Test
    fun `what the learner said counts while its answer is still being prepared`() = runTest(dispatcher) {
        val endings = listOf<VoiceVideoCallViewModel.() -> Unit>({ finishCall { error("There is a turn to save") } }, { saveInBackground() })
        endings.forEachIndexed { index, end ->
            val vm = startedCall(tutor = StubTutor().apply { replyGate = CompletableDeferred() })
            say(vm, "Ich heiße Maya.")
            assertTrue(vm.uiState.value.isThinking)

            vm.end()
            runCurrent()

            assertEquals(List(index + 1) { 1 }, calls.saved.map { it.userTurns })
            assertEquals(setOf("mem_name"), calls.savedFacts)
        }
    }

    @Test
    fun `an answer comes once, after what the learner said`() = runTest(dispatcher) {
        val tutor = StubTutor().apply { replyGate = CompletableDeferred() }
        val vm = startedCall(tutor = tutor)
        say(vm, "Mir geht es gut!")

        tutor.replyGate.complete(Unit)
        runCurrent()

        val turns = vm.uiState.value.turns
        assertEquals(listOf(false, true, false), turns.map { it.isUser })
        assertEquals(turns.map { it.id }.distinct(), turns.map { it.id })
    }

    @Test
    fun `a background save that fails stays silent and the next one makes up for it`() = runTest(dispatcher) {
        val vm = startedCall()
        say(vm, "Mir geht es gut!")
        calls.failNextSave = true
        leaveApp(vm)
        assertTrue(calls.saved.isEmpty())
        assertNull(vm.uiState.value.errorMessage)

        vm.onResume()
        leaveApp(vm)

        assertEquals(1, calls.saved.size)
    }

    @Test
    fun `a recap that was not saved is saved when the learner leaves the app`() = runTest(dispatcher) {
        val vm = startedCall()
        say(vm, "Mir geht es gut!")
        calls.failNextSave = true
        vm.finishCall {}
        runCurrent()
        assertFalse(vm.uiState.value.isSessionSaved)

        leaveApp(vm)

        assertEquals(1, calls.saved.size)
        assertTrue(vm.uiState.value.isSessionSaved)
        assertNull(vm.uiState.value.errorMessage)
    }

    @Test
    fun `the recap shows the xp that the day got when the text was revealed after a save`() = runTest(dispatcher) {
        val vm = startedCall()
        say(vm, "Mir geht es gut!")
        leaveApp(vm)
        vm.onResume()
        vm.setCaptionMode(CaptionVisibilityMode.GERMAN_ONLY)
        vm.finishCall {}
        runCurrent()

        assertEquals(34, calls.saved.single().xpEarned)
        assertEquals(34, vm.uiState.value.savedSession?.xpEarned)
    }

    @Test
    fun `a new call on the same screen is a second call`() = runTest(dispatcher) {
        val vm = startedCall()
        say(vm, "Mir geht es gut!")
        vm.finishCall {}
        runCurrent()

        vm.onResume()
        vm.startCall("BRUNO", null)
        runCurrent()
        assertFalse(vm.uiState.value.showScorecard)
        say(vm, "Mir geht es gut!")
        leaveApp(vm)

        assertEquals(listOf("Klara", "Bruno"), calls.saved.map { it.persona.displayName })
    }

    @Test
    fun `a line that a pause cut off is spoken again and a finished one is not`() = runTest(dispatcher) {
        val vm = startedCall()
        vm.onResume()
        assertEquals("The screen may resume while the line is spoken", 1, tts.spoken.size)

        vm.pauseAudioAndTimer()
        vm.onResume()
        assertEquals(2, tts.spoken.size)
        assertEquals(1, tts.spoken.distinct().size)

        tts.finishLine()
        runCurrent()
        vm.pauseAudioAndTimer()
        vm.onResume()
        assertEquals(2, tts.spoken.size)
    }

    @Test
    fun `a line that the learner cut off with the mic is not spoken again`() = runTest(dispatcher) {
        val vm = startedCall()
        vm.startMic()
        vm.pauseAudioAndTimer()
        vm.onResume()

        assertEquals(1, tts.spoken.size)
    }

    @Test
    fun `hands-free pauses when another app takes the audio and waits for the learner`() = runTest(dispatcher) {
        val vm = startedCall()
        vm.setHandsFree(true)
        tts.failLine(AUDIO_TAKEN_MESSAGE)
        waitForHandsFree()
        assertEquals(0, stt.starts)
        assertTrue(vm.uiState.value.isHandsFreePaused)
        assertEquals(AUDIO_TAKEN_MESSAGE, vm.uiState.value.errorMessage)

        vm.pauseAudioAndTimer()
        vm.onResume()
        assertEquals("The line was not heard to its end", 2, tts.spoken.size)
        tts.state.value = TtsState.Speaking(tts.spoken.last())
        runCurrent()
        assertNull("The voice is back", vm.uiState.value.errorMessage)
        tts.state.value = TtsState.Idle
        tts.finishLine()
        waitForHandsFree()
        assertEquals("The screen says to tap the mic", 0, stt.starts)
        assertTrue(vm.uiState.value.isHandsFreePaused)

        vm.startMic()
        assertEquals(1, stt.starts)
        assertFalse(vm.uiState.value.isHandsFreePaused)
    }

    @Test
    fun `coming back to the app does not open a mic that hands-free or the learner closed`() = runTest(dispatcher) {
        val vm = startedCall()
        tts.finishLine()
        vm.setHandsFree(true)
        waitForHandsFree()
        repeat(3) {
            stt.hearNothing()
            waitForHandsFree()
        }
        assertTrue(vm.uiState.value.isHandsFreePaused)
        vm.pauseAudioAndTimer()
        vm.onResume()
        waitForHandsFree()
        assertEquals("Hands-Free had paused itself", 3, stt.starts)

        vm.startMic()
        runCurrent()
        vm.stopMic()
        vm.pauseAudioAndTimer()
        vm.onResume()
        waitForHandsFree()
        assertEquals("The learner had tapped Stop", 4, stt.starts)
        assertTrue(vm.uiState.value.isHandsFreePaused)
    }

    @Test
    fun `saving the cards does not hide that the call itself was not saved`() = runTest(dispatcher) {
        val cards = StubCards()
        val vm = callViewModel(calls = calls, tts = tts, stt = stt, cards = cards).closedAfterTest(this)
        vm.startCall("KLARA", null)
        runCurrent()
        say(vm, "Ich habe ein Termin mit der Chef.")
        calls.failNextSave = true
        vm.finishCall {}
        runCurrent()

        vm.saveCorrectionsToSrs()
        runCurrent()
        assertEquals(2, cards.saved.size)
        assertTrue(vm.uiState.value.errorMessage.orEmpty().startsWith("This call was not saved."))

        vm.finishCall {}
        runCurrent()
        assertTrue(vm.uiState.value.isSessionSaved)
        assertNull(vm.uiState.value.errorMessage)
    }

    /** The review cards after a call with [sentences] whose corrections were saved. */
    private fun TestScope.cardsAfterCall(cards: StubCards, vararg sentences: String): List<SrsCard> {
        val vm = callViewModel(calls = calls, tts = tts, stt = stt, cards = cards).closedAfterTest(this)
        vm.startCall("KLARA", null)
        runCurrent()
        sentences.forEach { say(vm, it) }
        vm.finishCall {}
        vm.saveCorrectionsToSrs()
        runCurrent()
        return cards.saved
    }

    @Test
    fun `a card holds the part that was checked, not the sentence around it`() = runTest(dispatcher) {
        val card = cardsAfterCall(StubCards(), "Er gehen mit der Zug.").single()

        assertEquals("mit dem Zug", card.frontGerman)
        assertEquals("Dative preposition: not \"mit der Zug\"", card.backEnglish)
        assertEquals("", card.exampleGerman)
    }

    @Test
    fun `each issue is one card, and a second save adds nothing`() = runTest(dispatcher) {
        val cards = StubCards()
        val first = cardsAfterCall(cards, "Ich habe ein Termin mit der Chef.").toList()
        assertEquals(listOf("habe einen Termin", "mit dem Chef"), first.map { it.frontGerman })
        assertEquals(emptyList<SrsCard>(), first.filter { it.backEnglish.contains(it.frontGerman, ignoreCase = true) })

        assertEquals(first, cardsAfterCall(cards, "Mit der Chef habe ich nicht gesprochen.", "Ich habe ein Termin mit der Chef."))
    }

    @Test
    fun `a fix that is no safe question makes no card`() = runTest(dispatcher) {
        val sentences = listOf(
            "Heute ich gehen nach Hause.", // Moves words and leaves the wrong verb form.
            "Ich lerne, weil ich habe kein Zeit.", // The same for a whole clause.
            "Ich trinke gern kaffee.", // The question would show the answer.
            "Ich fahre mit der Kollege.", // The tutor says "mit dem Kollege", without the -n.
            "Das ist mein Bus und die Zug ist da.", // "der Zug" would take the place of the word's own card.
        )
        sentences.forEach { sentence ->
            val vm = startedCall()
            say(vm, sentence)
            assertEquals("The tutor corrects: $sentence", 1, vm.uiState.value.correctionsCount)
        }

        assertEquals(emptyList<String>(), cardsAfterCall(StubCards(), *sentences.toTypedArray()).map { it.frontGerman })
    }

    @Test
    fun `no exception text reaches the learner`() = runTest(dispatcher) {
        var broken = false
        val vm = startedCall(
            object : SpeechSynthesizerEngine by tts {
                override fun speakTracked(text: String, speed: TtsSpeed): Long =
                    if (broken) error("code -9") else tts.speakTracked(text, speed)
            },
        )
        say(vm, "Ich bin voll.")

        // The review deck of this test has no working method, so each write throws.
        vm.saveCorrectionsToSrs()
        runCurrent()
        assertTrue(vm.uiState.value.errorMessage.orEmpty().startsWith("These corrections were not saved."))

        broken = true
        say(vm, "Mir geht es gut!")
        assertEquals("That did not work. Please send your reply again.", vm.uiState.value.errorMessage)

        calls.failNextSave = true
        vm.finishCall {}
        runCurrent()
        assertTrue(vm.uiState.value.errorMessage.orEmpty().startsWith("This call was not saved."))
    }
}

private class StubCards : SrsRepository by unstubbed<SrsRepository>() {
    val saved = mutableListOf<SrsCard>()
    override suspend fun insertCardIgnore(card: SrsCard) {
        if (saved.none { it.id == card.id }) saved += card
    }
}
