package com.deutschpath.app

import android.Manifest
import android.app.Application
import android.os.Parcel
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.WindowInsets
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import com.deutschpath.app.ui.alphabet.AlphabetLabRoute
import com.deutschpath.app.ui.alphabet.AlphabetLabViewModel
import com.deutschpath.app.ui.common.STORAGE_HINT
import com.deutschpath.app.ui.guidebook.UnitGuidebookRoute
import com.deutschpath.app.ui.guidebook.UnitGuidebookViewModel
import com.deutschpath.app.ui.mastery.MasteryLabRoute
import com.deutschpath.app.ui.mastery.MasteryLabViewModel
import com.deutschpath.app.ui.match.MatchBlitzRoute
import com.deutschpath.app.ui.match.MatchBlitzScreen
import com.deutschpath.app.ui.match.MatchBlitzUiState
import com.deutschpath.app.ui.match.MatchBlitzViewModel
import com.deutschpath.app.ui.practice.PracticeRoute
import com.deutschpath.app.ui.practice.PracticeViewModel
import com.deutschpath.app.ui.practice.ShadowPhrase
import com.deutschpath.app.ui.roleplay.RoleplaySessionRoute
import com.deutschpath.app.ui.roleplay.RoleplayViewModel
import com.deutschpath.core.domain.mastery.GermanMasteryCompendium
import com.deutschpath.core.domain.repository.CurriculumRepository
import com.deutschpath.core.domain.repository.FeedbackSound
import com.deutschpath.core.domain.repository.FeedbackSoundPlayer
import com.deutschpath.core.domain.repository.LocalAiTutorEngine
import com.deutschpath.core.domain.repository.LocalAudioShadowRecorder
import com.deutschpath.core.domain.repository.ProgressRepository
import com.deutschpath.core.domain.repository.SpeechRecognizerEngine
import com.deutschpath.core.domain.repository.SpeechSynthesizerEngine
import com.deutschpath.core.domain.repository.SrsRepository
import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.domain.usecase.EvaluateSpeechAttemptUseCase
import com.deutschpath.core.model.AiBackendType
import com.deutschpath.core.model.CefrLevel
import com.deutschpath.core.model.DeviceAiCapabilities
import com.deutschpath.core.model.GrammarGuide
import com.deutschpath.core.model.GrammarIssue
import com.deutschpath.core.model.GrammaticalGender
import com.deutschpath.core.model.RadioEpisode
import com.deutschpath.core.model.RoleplayMessage
import com.deutschpath.core.model.RoleplayScenario
import com.deutschpath.core.model.SrsCard
import com.deutschpath.core.model.StoryDialogue
import com.deutschpath.core.model.SttState
import com.deutschpath.core.model.TtsEvent
import com.deutschpath.core.model.TtsSpeed
import com.deutschpath.core.model.TtsState
import com.deutschpath.core.model.TutorCorrectionResult
import com.deutschpath.core.model.UserPreferences
import com.deutschpath.core.model.UserProgress
import com.deutschpath.core.model.VideoLesson
import com.deutschpath.core.model.VocabEntry
import com.deutschpath.core.ui.theme.DeutschPathTheme
import java.io.IOException
import java.lang.reflect.Proxy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private const val EXCEPTION_TEXT = "database or disk is full (code 13 SQLITE_FULL)"
private const val NO_VOICE = "No German voice is installed."
private const val PHRASE = "Ich möchte einen Kaffee, bitte."

/** What the learner hears, sees and keeps in Practice, the labs, roleplay and Match Blitz when something goes wrong. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h4000dp")
class PracticeAndLabsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val sounds = Sounds()
    private val tts = FakeTts(sounds)
    private val stt = FakeStt(sounds)
    private val recorder = FakeRecorder(sounds)
    private val progress = FakeProgress()
    private val srs = FakeSrs()
    private val tutor = FakeTutor()

    // A failed save

    @Test
    fun `a practice score that was not saved still shows, and the next one is saved`() {
        show { PracticeRoute(onOpenStory = {}, onOpenRoleplay = {}, viewModel = practice()) }
        assertScoreSurvivesAFailedSave(PHRASE)
    }

    @Test
    fun `a mastery score that was not saved still shows, and the next one is saved`() {
        show { MasteryLabRoute(onBack = {}, viewModel = mastery()) }
        composeRule.onNodeWithText("90-Day").performClick()
        assertScoreSurvivesAFailedSave("Guten Morgen, wie heißen Sie?")
    }

    private fun assertScoreSurvivesAFailedSave(phrase: String) {
        val notSaved = hasText("This attempt was not saved. $STORAGE_HINT")
        stt.heard = phrase
        progress.failures = 1
        scoreSpeech()
        waitFor(hasContentDescription("Speaking score 100 percent"))
        composeRule.onNode(notSaved).assertIsDisplayed()
        assertTrue(progress.speakingScores.isEmpty())

        scoreSpeech()
        waitUntilGone(notSaved)
        composeRule.onNodeWithContentDescription("Speaking score 100 percent").assertIsDisplayed()
        assertEquals(listOf(100), progress.speakingScores)
    }

    private fun scoreSpeech() {
        composeRule.onNodeWithText("Score Speech").performClick()
        waitFor(hasText("Stop"))
        composeRule.onNodeWithText("Stop").performClick()
    }

    @Test
    fun `a self-test that was not saved can be saved again, but only once`() {
        val vm = alphabet()
        show { AlphabetLabRoute(onBack = {}, viewModel = vm) }
        progress.failures = 1
        composeRule.onNodeWithText("Test").performClick()
        repeat(18) {
            composeRule.onNodeWithText("Reveal & Listen").performClick()
            composeRule.onNodeWithText("Got It").performClick()
        }
        waitFor(hasText("18 / 18 mastered"))
        composeRule.onNodeWithText("This self-test was not saved. $STORAGE_HINT").assertIsDisplayed()

        composeRule.onNodeWithText("Save again").performClick()
        waitUntilGone(hasText("Save again"))
        composeRule.runOnUiThread { vm.recordSelfTestComplete(18, 18) }
        composeRule.waitForIdle()
        assertEquals(listOf(8), progress.practiceXp)
    }

    @Test
    fun `a self-test is saved once while its first save is still running`() {
        val vm = alphabet()
        val gate = CompletableDeferred<Unit>().also { progress.gate = it }
        vm.recordSelfTestComplete(18, 18)
        vm.recordSelfTestComplete(18, 18)
        gate.complete(Unit)
        shadowOf(app.mainLooper).idle()
        assertEquals(listOf(8), progress.practiceXp)
    }

    @Test
    fun `a self-test that fails to save late leaves the next run alone`() {
        val vm = alphabet()
        show { AlphabetLabRoute(onBack = {}, viewModel = vm) }
        val gate = CompletableDeferred<Unit>().also { progress.gate = it }
        progress.failures = 1
        vm.recordSelfTestComplete(18, 18)
        vm.resetSelfTestRun()
        progress.gate = null
        composeRule.runOnUiThread { gate.complete(Unit) }
        composeRule.waitForIdle()
        assertEquals(null, vm.uiState.value.selfTestSaveError)

        vm.recordSelfTestComplete(18, 18)
        vm.recordSelfTestComplete(18, 18)
        composeRule.waitForIdle()
        assertEquals(listOf(8), progress.practiceXp)
    }

    private fun lateScoreStaysAway(select: () -> Unit) {
        val gate = CompletableDeferred<Unit>().also { progress.gate = it }
        progress.failures = 1
        scoreSpeech()
        select()
        composeRule.runOnUiThread { gate.complete(Unit) }
        composeRule.waitForIdle()

        composeRule.onAllNodes(hasContentDescription("Speaking score", substring = true)).assertCountEquals(0)
        composeRule.onAllNodes(hasText("This attempt was not saved.", substring = true)).assertCountEquals(0)
    }

    @Test
    fun `a practice score that fails to save late does not show under the next phrase`() {
        val vm = practice()
        show { PracticeRoute(onOpenStory = {}, onOpenRoleplay = {}, viewModel = vm) }
        stt.heard = PHRASE
        lateScoreStaysAway {
            composeRule.runOnUiThread {
                vm.selectPhrase(ShadowPhrase("other", CefrLevel.A1_INTRO, "Guten Tag!", "Good day!", "", ""))
            }
        }
    }

    @Test
    fun `a mastery score that fails to save late does not show under the next prompt`() {
        val vm = mastery()
        show { MasteryLabRoute(onBack = {}, viewModel = vm) }
        composeRule.onNodeWithText("90-Day").performClick()
        stt.heard = "Guten Morgen, wie heißen Sie?"
        lateScoreStaysAway { composeRule.runOnUiThread { vm.selectPrompt(GermanMasteryCompendium.speakingSprintPrompts[1]) } }
    }

    @Test
    fun `a self-test is saved when the learner leaves meanwhile`() {
        val vm = alphabet()
        val gate = CompletableDeferred<Unit>().also { progress.gate = it }
        vm.recordSelfTestComplete(18, 18)
        vm.viewModelScope.cancel()
        gate.complete(Unit)
        shadowOf(app.mainLooper).idle()
        assertEquals(listOf(8), progress.practiceXp)
    }

    @Test
    fun `roleplay XP that was not saved says so, and the next message saves it`() {
        val vm = roleplay()
        show { RoleplaySessionRoute("cafe", onBack = {}, viewModel = vm) }
        val notSaved = hasText("Your XP was not saved.", substring = true)
        progress.failures = 1
        composeRule.runOnUiThread { repeat(5) { vm.sendMessage("Einen Kaffee, bitte.") } }
        waitFor(notSaved)

        composeRule.runOnUiThread { vm.sendMessage("Danke.") }
        waitUntilGone(notSaved)
        assertEquals(listOf(15), progress.practiceXp)
    }

    @Test
    fun `roleplay XP is paid once when the learner goes on and then leaves while it is saved`() {
        val vm = roleplay()
        val gate = CompletableDeferred<Unit>().also { progress.gate = it }
        repeat(6) { vm.sendMessage("Einen Kaffee, bitte.") }
        vm.viewModelScope.cancel()
        gate.complete(Unit)
        shadowOf(app.mainLooper).idle()
        assertEquals(listOf(15), progress.practiceXp)
    }

    @Test
    fun `roleplay XP that Android cut off is paid after the restart`() {
        val saved = SavedStateHandle()
        progress.gate = CompletableDeferred()
        val first = roleplay(saved)
        repeat(5) { first.sendMessage("Einen Kaffee, bitte.") }

        progress.gate = null
        roleplay(afterProcessDeath(saved)).sendMessage("Danke.")
        assertEquals(listOf(15), progress.practiceXp)
    }

    // A finished roleplay

    @Test
    fun `a finished roleplay is stored once under the scenario that was played, and again when it is played again`() {
        val vm = roleplay(scenarioId = "gone")
        repeat(7) { vm.sendMessage("Einen Kaffee, bitte.") }
        assertEquals(mapOf("cafe" to 1), progress.finishedRoleplays)
        assertEquals(listOf(15), progress.practiceXp)

        val again = roleplay()
        repeat(5) { again.sendMessage("Einen Kaffee, bitte.") }
        assertEquals(mapOf("cafe" to 2), progress.finishedRoleplays)
        assertEquals(listOf(15, 15), progress.practiceXp)
    }

    @Test
    fun `the free tutor is paid once, has no bar and is never stored as a roleplay`() {
        val vm = roleplay(scenarioId = "free_tutor")
        show { RoleplaySessionRoute("free_tutor", onBack = {}, viewModel = vm) }
        composeRule.onNode(aReplyCount).assertDoesNotExist()

        sendReplies(vm, 6)
        assertEquals(listOf(15), progress.practiceXp)
        assertEquals(emptyMap<String, Int>(), progress.finishedRoleplays)
        composeRule.onNode(aReplyCount).assertDoesNotExist()
        composeRule.onNodeWithText("Done").assertDoesNotExist()
    }

    @Test
    fun `a roleplay that was saved just before Android ended the app shows its result and is not paid again`() {
        val vm = roleplay(savedButNotMarked())
        show { RoleplaySessionRoute("cafe", onBack = {}, viewModel = vm) }

        composeRule.onNodeWithText("Gut gemacht! +15 XP").assertIsDisplayed()
        composeRule.onNodeWithText("Done").assertIsDisplayed()
        assertEquals(listOf(HapticFeedbackType.Confirm), felt)
        assertEquals(listOf(15), progress.practiceXp)
        assertEquals(mapOf("cafe" to 1), progress.finishedRoleplays)
    }

    @Test
    fun `a roleplay whose count could not be read at the start opens without an error and is stored once`() {
        progress.countFailures = 1
        val kept = savedButNotMarked { assertEquals(null, it.uiState.value.saveError) }
        assertEquals(mapOf("cafe" to 1), progress.finishedRoleplays)

        roleplay(kept)
        assertEquals(mapOf("cafe" to 1), progress.finishedRoleplays)
        assertEquals(listOf(15), progress.practiceXp)
    }

    @Test
    fun `a count that still cannot be read at the end says that the XP was not saved`() {
        progress.countFailures = 2
        val vm = roleplay()
        repeat(5) { vm.sendMessage("Einen Kaffee, bitte.") }
        assertTrue("Your XP was not saved." in vm.uiState.value.saveError.orEmpty())
        assertEquals(emptyList<Int>(), progress.practiceXp)

        vm.sendMessage("Danke.")
        assertEquals(null, vm.uiState.value.saveError)
        assertEquals(mapOf("cafe" to 1), progress.finishedRoleplays)
    }

    /** What Android keeps when it ends the app right after the fifth reply was saved and before the app noted that. */
    private fun savedButNotMarked(onOpened: (RoleplayViewModel) -> Unit = {}): SavedStateHandle {
        val saved = SavedStateHandle()
        var kept = SavedStateHandle()
        progress.onPracticeSaved = { kept = afterProcessDeath(saved) }
        val vm = roleplay(saved).also(onOpened)
        repeat(5) { vm.sendMessage("Einen Kaffee, bitte.") }
        progress.onPracticeSaved = {}
        return kept
    }

    @Test
    fun `a roleplay counts the replies in chat and in voice mode and ends in Done`() {
        val vm = roleplay()
        show { RoleplaySessionRoute("cafe", onBack = {}, viewModel = vm) }
        composeRule.onNodeWithText("0 of 5 replies").assertIsDisplayed()

        sendReplies(vm, 2)
        assertReadAsOnePhrase("2 of 5 replies")
        composeRule.onNodeWithContentDescription("Switch to voice call").performClick()
        assertReadAsOnePhrase("2 of 5 replies")
        composeRule.onNodeWithText("Berlin café").assertIsDisplayed()
        composeRule.onNode(hasText("Turn ", substring = true)).assertDoesNotExist()

        sendReplies(vm, 2)
        composeRule.onNodeWithText("4 of 5 replies").assertIsDisplayed()
        val pageTop = composeRule.onNodeWithText("Berlin café").getUnclippedBoundsInRoot().top
        sendReplies(vm, 1)
        assertReadAsOnePhrase("Done")
        assertEquals("The page moved", pageTop, composeRule.onNodeWithText("Berlin café").getUnclippedBoundsInRoot().top)
        composeRule.onNode(aReplyCount).assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Switch to chat").performClick()
        assertReadAsOnePhrase("Done")
        composeRule.onNode(aReplyCount).assertDoesNotExist()
    }

    /** No percentage beside the words, and no announcement, because the partner speaks after every message. */
    private fun assertReadAsOnePhrase(phrase: String) {
        val isAnnounced = SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)
        composeRule.onNodeWithText(phrase).assertIsDisplayed().assert(!isAnnounced).assert(!hasAnyAncestor(isAnnounced))
        composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo), useUnmergedTree = true)
            .assertDoesNotExist()
    }

    @Test
    fun `a roleplay is done only when it is saved`() {
        val vm = roleplay()
        show { RoleplaySessionRoute("cafe", onBack = {}, viewModel = vm) }
        val gate = CompletableDeferred<Unit>().also { progress.gate = it }
        progress.failures = 2
        sendReplies(vm, 5)
        composeRule.onNodeWithText("5 of 5 replies").assertIsDisplayed()
        composeRule.onNodeWithText("Done").assertDoesNotExist()

        composeRule.runOnUiThread { gate.complete(Unit) }
        waitFor(hasText("Your XP was not saved.", substring = true))
        repeat(2) {
            composeRule.onNodeWithText("5 of 5 replies").assertIsDisplayed()
            composeRule.onNodeWithText("Done").assertDoesNotExist()
            sendReplies(vm, 1)
        }
        composeRule.onNodeWithText("Done").assertIsDisplayed()
        composeRule.onNode(aReplyCount).assertDoesNotExist()
    }

    @Test
    fun `a finished roleplay is still done after a restart`() {
        val saved = SavedStateHandle()
        val first = roleplay(saved)
        repeat(5) { first.sendMessage("Einen Kaffee, bitte.") }

        val vm = roleplay(afterProcessDeath(saved))
        show { RoleplaySessionRoute("cafe", onBack = {}, viewModel = vm) }
        composeRule.onNodeWithText("Done").assertIsDisplayed()
        composeRule.onNode(aReplyCount).assertDoesNotExist()
    }

    @Test
    fun `a roleplay that an older version finished is done and not paid again`() {
        val saved = SavedStateHandle()
        val first = roleplay(saved)
        repeat(5) { first.sendMessage("Einen Kaffee, bitte.") }
        val olderState = listOf("roleplay_messages", "roleplay_message_seq", "roleplay_rewarded").associateWith { saved.get<Any?>(it) }

        val vm = roleplay(SavedStateHandle(olderState))
        show { RoleplaySessionRoute("cafe", onBack = {}, viewModel = vm) }
        sendReplies(vm, 1)
        composeRule.onNodeWithText("Done").assertIsDisplayed()
        assertEquals(listOf(15), progress.practiceXp)
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp")
    fun `the bar stays slim and whole at every text size`() = assertBarIsSlimAndWhole()

    @Test
    @Config(qualifiers = "w740dp-h340dp-land")
    fun `the bar stays slim and whole on a phone held sideways`() = assertBarIsSlimAndWhole()

    private fun assertBarIsSlimAndWhole() {
        val vm = roleplay()
        var fontScale by mutableStateOf(1f)
        val buttonsBeside = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 48, 0))
            .build()
        show {
            DeviceConfigurationOverride(DeviceConfigurationOverride.WindowInsets(buttonsBeside)) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                    RoleplaySessionRoute("cafe", onBack = {}, viewModel = vm)
                }
            }
        }
        for (phrase in listOf("4 of 5 replies", "Done")) {
            sendReplies(vm, if (phrase == "Done") 1 else 4)
            for (scale in listOf(1f, 1.3f, 2f)) {
                fontScale = scale
                composeRule.waitForIdle()
                assertSlimAndWhole(phrase, scale)
            }
        }
    }

    private fun assertSlimAndWhole(phrase: String, scale: Float) {
        val text = composeRule.onNodeWithText(phrase).assertIsDisplayed()
        val bounds = text.getUnclippedBoundsInRoot()
        val screen = composeRule.onAllNodes(isRoot()).onFirst().getUnclippedBoundsInRoot()
        assertEquals("$phrase is cut off at $scale", bounds, text.getBoundsInRoot())
        assertTrue("$phrase is ${bounds.height} high at $scale", bounds.height <= 32.dp)
        assertTrue("$phrase is under the buttons of the phone at $scale", bounds.right <= screen.right - 48.dp)
        if (phrase != "Done") assertTrue("No room for the bar beside $phrase at $scale", bounds.left >= 76.dp)
        val layouts = mutableListOf<TextLayoutResult>()
        text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        assertEquals("Lines of $phrase at $scale", 1, layout.lineCount)
        assertTrue("$phrase is cut off at $scale", layout.size.width >= layout.multiParagraph.maxIntrinsicWidth)
    }

    @Test
    @Config(qualifiers = "w411dp-h600dp")
    fun `the result is felt once, however often its card appears`() {
        val vm = roleplay()
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent { Themed { RoleplaySessionRoute("cafe", onBack = {}, viewModel = vm) } }
        val card = hasText("Gut gemacht! +15 XP")
        val chat = composeRule.onNode(hasScrollToIndexAction())
        sendReplies(vm, 4)
        assertEquals(emptyList<HapticFeedbackType>(), felt)
        sendReplies(vm, 1)
        chat.performScrollToNode(card)
        assertEquals(listOf(HapticFeedbackType.Confirm), felt)

        chat.performScrollToIndex(0)
        composeRule.onNode(card).assertDoesNotExist()
        chat.performScrollToNode(card)
        composeRule.onNodeWithContentDescription("Switch to voice call").performClick()
        composeRule.onNode(card).assertExists()
        composeRule.onNodeWithContentDescription("Switch to chat").performClick()
        restoration.emulateSavedInstanceStateRestore()
        chat.performScrollToNode(card)
        assertEquals(listOf(HapticFeedbackType.Confirm), felt)
    }

    @Test
    fun `the result is not felt when haptic feedback is off`() {
        val vm = roleplay(prefs = FakePrefs(UserPreferences(hapticsEnabled = false)))
        show { RoleplaySessionRoute("cafe", onBack = {}, viewModel = vm) }
        sendReplies(vm, 5)
        composeRule.onNodeWithText("Gut gemacht! +15 XP").assertIsDisplayed()
        assertEquals(emptyList<HapticFeedbackType>(), felt)
    }

    @Test
    fun `practice marks only the roleplay that was finished`() {
        show { PracticeRoute(onOpenStory = {}, onOpenRoleplay = {}, viewModel = practice()) }
        val done = hasContentDescription("Roleplay completed")
        composeRule.onNodeWithText("Im Café bestellen").assertIsDisplayed()
        composeRule.onNode(done).assertDoesNotExist()

        composeRule.runOnUiThread {
            val vm = roleplay()
            repeat(5) { vm.sendMessage("Einen Kaffee, bitte.") }
        }
        composeRule.onNodeWithText("Im Café bestellen").assert(done)
        composeRule.onNodeWithText("In der Bäckerei").assertIsDisplayed().assert(!done)
    }

    private val aReplyCount = hasText("of 5 replies", substring = true)

    private fun sendReplies(vm: RoleplayViewModel, count: Int) {
        composeRule.runOnUiThread { repeat(count) { vm.sendMessage("Einen Kaffee, bitte.") } }
        composeRule.waitForIdle()
    }

    @Test
    fun `words that could not be added say so until it works`() {
        show { AlphabetLabRoute(onBack = {}, viewModel = alphabet()) }
        composeRule.onNodeWithText("Words").performClick()
        srs.failures = 2

        composeRule.onNodeWithText("Add All 21 to review").performClick()
        waitFor(hasText("These words were not added. $STORAGE_HINT"))
        composeRule.onAllNodesWithContentDescription("Add ", substring = true).onFirst().performClick()
        waitFor(hasText("This word was not added. $STORAGE_HINT"))

        composeRule.onNodeWithText("Add All 21 to review").performClick()
        waitUntilGone(hasText("not added", substring = true))
        assertEquals(listOf(21), srs.added)
    }

    // Roleplay after the process was killed

    @Test
    fun `a roleplay comes back with every message and goes on`() {
        val saved = SavedStateHandle()
        val first = roleplay(saved)
        repeat(3) { first.sendMessage("Einen Kaffee, bitte $it.") }

        val second = roleplay(afterProcessDeath(saved))
        assertEquals(7, second.uiState.value.messages.size)
        assertEquals(first.uiState.value.messages, second.uiState.value.messages)

        second.sendMessage("Danke.")
        val ids = second.uiState.value.messages.map { it.id }
        assertEquals("Two messages with one id crash the list", ids.distinct(), ids)
    }

    @Test
    fun `a roleplay pays its reward once, however often the process is killed`() {
        var saved = SavedStateHandle()
        repeat(3) {
            val vm = roleplay(saved)
            repeat(3) { vm.sendMessage("Einen Kaffee, bitte.") }
            saved = afterProcessDeath(saved)
        }
        assertEquals(9, roleplay(saved).uiState.value.messages.count { it.isUser })
        assertEquals(listOf(15), progress.practiceXp)
    }

    @Test
    fun `the free tutor comes back with its corrections`() {
        val saved = SavedStateHandle()
        val first = roleplay(saved, "free_tutor")
        first.sendMessage("Ich ist müde.")

        val second = roleplay(afterProcessDeath(saved), "free_tutor")
        assertTrue(second.uiState.value.isFreeTutor)
        assertEquals(first.uiState.value.messages, second.uiState.value.messages)
        assertEquals("Ich bin müde.", second.uiState.value.messages.last().correction?.corrected)
    }

    @Test
    fun `a reply that the killed process owed leaves a chat that goes on`() {
        val saved = SavedStateHandle()
        tutor.gate = CompletableDeferred()
        roleplay(saved).sendMessage("Einen Kaffee, bitte.")

        tutor.gate = null
        val vm = roleplay(afterProcessDeath(saved))
        show { RoleplaySessionRoute("cafe", onBack = {}, viewModel = vm) }

        assertFalse(vm.uiState.value.isThinking)
        composeRule.onNodeWithText("Einen Kaffee, bitte.").assertIsDisplayed()
        composeRule.onNodeWithText("Your message got no answer. Please send it again.").assertIsDisplayed()

        composeRule.runOnUiThread { vm.sendMessage("Einen Tee, bitte.") }
        waitFor(hasText("Gern!"))
        composeRule.onNodeWithText("Your message got no answer. Please send it again.").assertDoesNotExist()
    }

    @Test
    fun `a very long chat stays small enough for Android to save`() {
        val saved = SavedStateHandle()
        val vm = roleplay(saved, "free_tutor")
        tutor.explanation = "Mit ich steht bin. ".repeat(50)
        repeat(500) { vm.sendMessage("Ich ist müde $it.") }

        val parcel = Parcel.obtain()
        saved.keys().forEach { parcel.writeValue(saved.get<Any>(it)) }
        assertTrue("${parcel.dataSize()} bytes", parcel.dataSize() in 1..400_000)
        parcel.recycle()

        val restored = roleplay(afterProcessDeath(saved), "free_tutor").uiState.value.messages
        assertEquals(vm.uiState.value.messages.takeLast(100), restored.takeLast(100))
    }

    /** Android keeps the values of the handle and drops everything else. */
    private fun afterProcessDeath(saved: SavedStateHandle) =
        SavedStateHandle(saved.keys().associateWith { saved.get<Any?>(it) })

    // Plain words

    @Test
    fun `a failed reply is explained in plain words`() {
        val vm = roleplay()
        show { RoleplaySessionRoute("cafe", onBack = {}, viewModel = vm) }
        tutor.failure = IllegalStateException(EXCEPTION_TEXT)

        composeRule.runOnUiThread { vm.sendMessage("Einen Kaffee, bitte.") }

        waitFor(hasText("Your message got no answer. Please send it again."))
        composeRule.onAllNodes(hasText(EXCEPTION_TEXT, substring = true)).assertCountEquals(0)
        assertFalse(vm.uiState.value.isThinking)
    }

    @Test
    fun `practice names no speech technology and no raw drill id`() {
        show { PracticeRoute(onOpenStory = {}, onOpenRoleplay = {}, viewModel = practice()) }
        waitFor(hasText("28 CEFR drills", substring = true))
        assertNoJargon()
        composeRule.onAllNodes(hasText("S1 ·", substring = true)).assertCountEquals(0)
        composeRule.onNodeWithText("Drill 1 · ${CefrLevel.A1_INTRO.code}").assertIsDisplayed()
    }

    @Test
    fun `the mastery lab names no speech technology`() {
        show { MasteryLabRoute(onBack = {}, viewModel = mastery()) }
        for (tab in listOf("Traps", "Idioms", "Charts", "90-Day")) {
            composeRule.onNodeWithText(tab).performClick()
            assertNoJargon()
        }
    }

    @Test
    fun `the alphabet lab names no speech technology`() {
        show { AlphabetLabRoute(onBack = {}, viewModel = alphabet()) }
        for (tab in listOf("Letters", "Rules", "Test", "Words")) {
            composeRule.onNodeWithText(tab).performClick()
            assertNoJargon()
        }
    }

    private fun assertNoJargon() {
        for (word in listOf("TTS", "STT")) {
            composeRule.onAllNodes(hasText(word, substring = true)).assertCountEquals(0)
            composeRule.onAllNodes(hasContentDescription(word, substring = true)).assertCountEquals(0)
        }
    }

    @Test
    fun `the tutor promises only a look for common mistakes`() {
        val welcome = roleplay(scenarioId = "free_tutor").uiState.value.messages.single().englishTranslation.orEmpty()
        assertTrue(welcome, "common mistakes" in welcome)
        assertFalse(welcome, "conjugation" in welcome || "V2" in welcome)
    }

    // The voice

    @Test
    fun `practice says why it cannot speak`() = assertSaysWhyItCannotSpeak(
        tapSpeaker = { composeRule.onNodeWithText("Listen").performClick() },
    ) { PracticeRoute(onOpenStory = {}, onOpenRoleplay = {}, viewModel = practice()) }

    @Test
    fun `the mastery lab says why it cannot speak`() = assertSaysWhyItCannotSpeak(
        tapSpeaker = { composeRule.onAllNodesWithContentDescription("Hear safe phrase", substring = true).onFirst().performClick() },
    ) { MasteryLabRoute(onBack = {}, viewModel = mastery()) }

    @Test
    fun `the alphabet lab says why it cannot speak`() = assertSaysWhyItCannotSpeak(
        tapSpeaker = { composeRule.onNodeWithText("Listen").performClick() },
    ) { AlphabetLabRoute(onBack = {}, viewModel = alphabet()) }

    @Test
    fun `roleplay says why it cannot speak`() {
        val vm = roleplay()
        assertSaysWhyItCannotSpeak(
            tapSpeaker = { composeRule.onNodeWithContentDescription("Hear message").performClick() },
        ) { RoleplaySessionRoute("cafe", onBack = {}, viewModel = vm) }
    }

    @Test
    fun `the guidebook says why it cannot speak`() {
        val vm = UnitGuidebookViewModel(FakeCurriculum(), FakePrefs(), tts)
        assertSaysWhyItCannotSpeak(
            tapSpeaker = { composeRule.onNodeWithText("Wort1", substring = true).performClick() },
        ) { UnitGuidebookRoute(unitId = "unit_1", onBack = {}, viewModel = vm) }
    }

    @Test
    fun `Match Blitz says why it cannot speak`() = assertSaysWhyItCannotSpeak(
        tapSpeaker = { composeRule.onNodeWithText("der Wort1").performClick() },
    ) { MatchBlitzRoute(unitId = null, onBack = {}, viewModel = matchBlitz) }

    private val matchBlitz by lazy { match() }

    /** The engine is shared: what went wrong elsewhere stays off this screen, even when the same thing then goes wrong here. */
    private fun assertSaysWhyItCannotSpeak(tapSpeaker: () -> Unit, screen: @Composable () -> Unit) {
        val owner = ScreenOwner()
        show(owner, screen)
        composeRule.runOnUiThread { tts.state.value = TtsState.Error(NO_VOICE) }
        composeRule.onNodeWithText(NO_VOICE).assertDoesNotExist()

        tts.error = NO_VOICE
        tapSpeaker()
        composeRule.onNodeWithText(NO_VOICE).assertIsDisplayed()

        composeRule.runOnUiThread {
            owner.leave()
            tts.state.value = TtsState.Error(NO_VOICE)
            owner.comeBack()
        }
        composeRule.onNodeWithText(NO_VOICE).assertDoesNotExist()
    }

    @Test
    fun `in practice every sound stops the one before it`() {
        val vm = practice()
        val actions = mapOf<String, () -> Unit>(
            "voice" to { vm.speak(PHRASE, TtsSpeed.NORMAL) },
            "playback" to vm::playShadowRecording,
            "scoring" to vm::toggleStt,
            "recording" to vm::toggleShadowRecord,
        )
        for ((first, startFirst) in actions) {
            for ((second, startSecond) in actions - first) {
                startFirst()
                startSecond()
                assertEquals("$second after $first", 1, sounds.playing.size)
                vm.stopAll()
            }
        }
        assertEquals(emptyList<String>(), sounds.overlaps)
    }

    @Test
    fun `a recording that cannot start says so until one does`() {
        show { PracticeRoute(onOpenStory = {}, onOpenRoleplay = {}, viewModel = practice()) }
        val failed = hasText("The recording could not start. Another app may be using the microphone.")
        recorder.micIsFree = false
        composeRule.onNodeWithText("Shadow Rec").performClick()
        waitFor(failed)

        recorder.micIsFree = true
        composeRule.onNodeWithText("Shadow Rec").performClick()
        waitUntilGone(failed)
        composeRule.onNodeWithText("Stop rec").assertIsDisplayed()
    }

    @Test
    fun `choosing another drill stops the recording and keeps the old take off the new drill`() {
        val vm = practice()
        show { PracticeRoute(onOpenStory = {}, onOpenRoleplay = {}, viewModel = vm) }
        composeRule.onNodeWithText("Shadow Rec").performClick()
        waitFor(hasText("Stop rec"))

        composeRule.runOnUiThread {
            vm.selectPhrase(ShadowPhrase("other", CefrLevel.A1_INTRO, "Guten Tag!", "Good day!", "", ""))
        }

        waitUntilGone(hasText("Stop rec"))
        assertEquals(emptySet<String>(), sounds.playing)
        waitUntilGone(hasText("Replay your recording"))
    }

    @Test
    fun `practice offers only the take of the phrase on the screen for replay`() {
        val vm = practice()
        show { PracticeRoute(onOpenStory = {}, onOpenRoleplay = {}, viewModel = vm) }
        val replay = hasText("Replay your recording")
        fun score(hear: () -> Unit) = composeRule.runOnUiThread {
            vm.toggleStt()
            hear()
            vm.toggleStt()
        }
        composeRule.onNode(replay).assertDoesNotExist()

        score(hear = {})
        composeRule.waitForIdle()
        composeRule.onNode(replay).assertDoesNotExist()

        score(hear = { stt.keptTakeId = recorder.keepWhatTinyAsrHeard() })
        waitFor(replay)

        composeRule.runOnUiThread { recorder.keepWhatTinyAsrHeard() }
        waitUntilGone(replay)

        composeRule.onNodeWithText("Shadow Rec").performClick()
        waitFor(hasText("Stop rec"))
        composeRule.onNodeWithText("Stop rec").performClick()
        waitFor(replay)
    }

    @Test
    fun `a take that is kept late is not offered for the next phrase`() {
        val vm = practice()
        show { PracticeRoute(onOpenStory = {}, onOpenRoleplay = {}, viewModel = vm) }
        recorder.savesLate = true

        composeRule.runOnUiThread {
            vm.toggleShadowRecord()
            vm.selectPhrase(ShadowPhrase("other", CefrLevel.A1_INTRO, "Guten Tag!", "Good day!", "", ""))
            vm.toggleStt()
            recorder.finishSaving()
            vm.toggleStt()
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Replay your recording").assertDoesNotExist()
    }

    @Test
    fun `the slow button names the speed that the next tap brings back`() {
        val prefs = FakePrefs(UserPreferences(defaultTtsSpeed = TtsSpeed.FAST))
        val viewModel = AlphabetLabViewModel(tts, srs, progress, prefs)
        show { AlphabetLabRoute(onBack = {}, viewModel = viewModel) }

        waitFor(hasContentDescription("Fast speed active, switch to slow"))
        composeRule.onNodeWithContentDescription("Fast speed active, switch to slow").performClick()
        composeRule.onNodeWithContentDescription("Slow speed active, switch to fast").performClick()
        composeRule.onNodeWithContentDescription("Fast speed active, switch to slow").assertIsDisplayed()
    }

    // Screen readers

    @Test
    fun `roleplay errors land in a region that a screen reader already watches`() {
        val vm = roleplay()
        show { RoleplaySessionRoute("cafe", onBack = {}, viewModel = vm) }
        assertNewErrorIsAnnounced("No speech detected.")

        composeRule.onNodeWithContentDescription("Switch to voice call").performClick()
        assertNewErrorIsAnnounced("The microphone is off.")
    }

    @Test
    fun `what a speaking attempt answers on practice is announced`() {
        show { PracticeRoute(onOpenStory = {}, onOpenRoleplay = {}, viewModel = practice()) }
        assertSpeakingAnswersAreAnnounced(PHRASE)
    }

    @Test
    fun `what a speaking attempt answers in the mastery lab is announced`() {
        show { MasteryLabRoute(onBack = {}, viewModel = mastery()) }
        composeRule.onNodeWithText("90-Day").performClick()
        assertSpeakingAnswersAreAnnounced("Guten Morgen, wie heißen Sie?")
    }

    private fun assertSpeakingAnswersAreAnnounced(phrase: String) {
        assertNewErrorIsAnnounced("No speech detected.")

        stt.heard = phrase
        progress.failures = 1
        val watched = watchedRegions()
        scoreSpeech()
        listOf(hasContentDescription("Speaking score 100 percent"), hasText("This attempt was not saved.", substring = true)).forEach {
            waitFor(it)
            assertTrue("The region must be there before the answer", composeRule.onNode(it).fetchSemanticsNode().id in watched)
        }
    }

    @Test
    fun `a round that could not be saved on leaving is announced`() {
        show { MatchBlitzRoute(unitId = null, onBack = {}, viewModel = matchBlitz) }
        matchPair(1)
        val watched = watchedRegions()
        progress.failures = 1
        composeRule.onNodeWithContentDescription("Back").performClick()

        val notSaved = hasText("Could not save this round. $STORAGE_HINT")
        waitFor(notSaved)
        assertTrue("The region must be there before the error", composeRule.onNode(notSaved).fetchSemanticsNode().id in watched)
    }

    private fun assertNewErrorIsAnnounced(message: String) {
        val watched = watchedRegions()
        composeRule.runOnUiThread { stt.state.value = SttState.Error(message) }
        val error = composeRule.onNodeWithText(message).assertIsDisplayed().fetchSemanticsNode()
        assertTrue("The region must be there before the error", error.id in watched)
        composeRule.runOnUiThread { stt.reset() }
    }

    private fun watchedRegions(): List<Int> =
        composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)).fetchSemanticsNodes().map { it.id }

    @Test
    fun `the end of a Match Blitz round is announced once and counts one pair right`() {
        var state by mutableStateOf(MatchBlitzUiState(isLoading = false, matchedPairs = 1, bestCombo = 1, boardPairs = match().uiState.value.boardPairs))
        show {
            MatchBlitzScreen(state, onBack = {}, onSelectGerman = {}, onSelectEnglish = {}, onPlayAgain = {}, onFinishEarly = {})
        }
        val announced = SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle)
        composeRule.onAllNodes(announced).assertCountEquals(0)

        state = state.copy(isFinished = true, earnedXp = 3)
        assertEquals("Round over. 1 pair matched.", roundOver(announced))
        composeRule.onNodeWithText("1 pair matched · Best combo 1×").assertIsDisplayed()

        state = state.copy(saveError = "Could not save this round.")
        assertEquals("Round over. 1 pair matched.", roundOver(announced))
    }

    private fun roundOver(announced: SemanticsMatcher): String =
        composeRule.onNode(announced).fetchSemanticsNode().config[SemanticsProperties.PaneTitle]

    // Match Blitz while a round is being saved

    @Test
    fun `the board is closed while a round that the learner leaves is saved`() {
        val vm = match()
        val gate = CompletableDeferred<Unit>().also { progress.gate = it }
        show { MatchBlitzRoute(unitId = null, onBack = {}, viewModel = vm) }
        matchPair(1)
        composeRule.onNodeWithContentDescription("Back").performClick()

        composeRule.onNodeWithText("der Wort2").assertIsNotEnabled()
        composeRule.runOnUiThread {
            vm.selectGerman("v2")
            vm.selectEnglish("v2")
            gate.complete(Unit)
        }
        composeRule.waitForIdle()

        assertEquals(1, vm.uiState.value.matchedPairs)
        assertEquals(listOf(1), progress.matchedPairs)
    }

    @Test
    fun `a round saved while the phone was turned leaves the new screen`() {
        val vm = match()
        val gate = CompletableDeferred<Unit>().also { progress.gate = it }
        val left = mutableListOf<String>()
        var screen by mutableStateOf("before the turn")
        show { key(screen) { screen.let { name -> MatchBlitzRoute(unitId = null, onBack = { left += name }, viewModel = vm) } } }
        matchPair(1)
        composeRule.onNodeWithContentDescription("Back").performClick()

        screen = "after the turn"
        composeRule.waitForIdle()
        composeRule.runOnUiThread { gate.complete(Unit) }
        composeRule.waitForIdle()

        assertEquals(listOf("after the turn"), left)
    }

    @Test
    fun `a round that fails to save late can still be saved, and ends no other round`() {
        val vm = match()
        val gate = CompletableDeferred<Unit>().also { progress.gate = it }
        show { MatchBlitzRoute(unitId = null, onBack = {}, viewModel = vm) }
        matchPair(1)
        composeRule.onNodeWithText("Finish").performClick()
        composeRule.onNodeWithText("Play Again").performClick()

        progress.gate = null
        composeRule.runOnUiThread { gate.completeExceptionally(IOException(EXCEPTION_TEXT)) }
        composeRule.onNodeWithText("Save again").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(1), progress.matchedPairs)

        composeRule.onNodeWithText("Play Again").performClick()
        composeRule.onNodeWithText("Finish").assertIsDisplayed()
    }

    private fun matchPair(number: Int) {
        composeRule.onNodeWithText("der Wort$number").performClick()
        composeRule.onNodeWithText("Word$number").performClick()
    }

    // Helpers

    private val app: Application get() = ApplicationProvider.getApplicationContext()

    private fun show(owner: LifecycleOwner = ScreenOwner(), screen: @Composable () -> Unit) {
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        composeRule.setContent { Themed(owner, screen) }
        composeRule.waitForIdle()
    }

    private val felt = mutableListOf<HapticFeedbackType>()
    private val haptics = object : HapticFeedback {
        override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
            felt += hapticFeedbackType
        }
    }

    @Composable
    private fun Themed(owner: LifecycleOwner = ScreenOwner(), screen: @Composable () -> Unit) {
        CompositionLocalProvider(LocalLifecycleOwner provides owner, LocalHapticFeedback provides haptics) {
            DeutschPathTheme { screen() }
        }
    }

    private fun waitFor(matcher: SemanticsMatcher) {
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitUntilGone(matcher: SemanticsMatcher) {
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodes(matcher).fetchSemanticsNodes().isEmpty()
        }
    }

    private val practiceViewModel by lazy {
        PracticeViewModel(
            curriculumRepository = FakeCurriculum(),
            progressRepository = progress,
            srsRepository = srs,
            aiTutorEngine = tutor,
            ttsEngine = tts,
            sttEngine = stt,
            shadowRecorder = recorder,
            evaluateSpeechAttempt = EvaluateSpeechAttemptUseCase(progressRepository = progress),
            preferencesRepository = FakePrefs(),
        )
    }

    private val masteryViewModel by lazy {
        MasteryLabViewModel(tts, stt, EvaluateSpeechAttemptUseCase(progressRepository = progress), FakePrefs())
    }

    private val alphabetViewModel by lazy { AlphabetLabViewModel(tts, srs, progress, FakePrefs()) }

    private fun practice() = practiceViewModel
    private fun mastery() = masteryViewModel
    private fun alphabet() = alphabetViewModel

    private fun roleplay(
        saved: SavedStateHandle = SavedStateHandle(),
        scenarioId: String = "cafe",
        prefs: FakePrefs = FakePrefs(),
    ) = RoleplayViewModel(saved, tutor, tts, stt, progress, prefs).also { it.load(scenarioId) }

    private fun match() = MatchBlitzViewModel(FakeCurriculum(), progress, tts, FakePrefs(), SilentSounds)
        .also { it.start(null) }

    private class ScreenOwner : LifecycleOwner {
        private val registry = LifecycleRegistry(this).apply { currentState = Lifecycle.State.RESUMED }
        override val lifecycle: Lifecycle get() = registry

        fun leave() {
            registry.currentState = Lifecycle.State.STARTED
        }

        fun comeBack() {
            registry.currentState = Lifecycle.State.RESUMED
        }
    }

    /** Which of the voice, the playback and the two microphones are on, and which ever started over another one. */
    private class Sounds {
        val playing = mutableSetOf<String>()
        val overlaps = mutableListOf<String>()

        fun start(source: String) {
            if ((playing - source).isNotEmpty()) overlaps += "$source over ${playing - source}"
            playing += source
        }

        fun stop(source: String) {
            playing -= source
        }
    }

    private class FakeTts(private val sounds: Sounds) : SpeechSynthesizerEngine {
        override val state = MutableStateFlow<TtsState>(TtsState.Idle)
        override val events: SharedFlow<TtsEvent> = MutableSharedFlow()
        override val activeEngineName: StateFlow<String> = MutableStateFlow("Fake TTS")
        var error: String? = null

        override fun speak(text: String, speed: TtsSpeed) {
            speakTracked(text, speed)
        }

        override fun speakTracked(text: String, speed: TtsSpeed): Long {
            val message = error
            if (message == null) sounds.start("voice")
            state.value = if (message == null) TtsState.Speaking(text) else TtsState.Error(message)
            return 1L
        }

        override fun stop() {
            sounds.stop("voice")
            state.value = TtsState.Idle
        }

        override fun release() = Unit
    }

    private class FakeStt(private val sounds: Sounds) : SpeechRecognizerEngine {
        override val state = MutableStateFlow<SttState>(SttState.Idle)
        override val activeEngineName: StateFlow<String> = MutableStateFlow("Fake STT")
        var heard = ""
        var keptTakeId: Long? = null

        override fun startListening() {
            sounds.start("scoring")
            state.value = SttState.Listening()
        }

        override fun finishListening() {
            sounds.stop("scoring")
            state.value = SttState.Result(heard, takeId = keptTakeId)
        }

        override fun stopListening() {
            sounds.stop("scoring")
            state.value = SttState.Idle
        }

        override fun reset() = stopListening()
        override fun release() = Unit
    }

    private class FakeRecorder(private val sounds: Sounds) : LocalAudioShadowRecorder {
        override val isRecording = MutableStateFlow(false)
        override val rmsLevel: StateFlow<Float> = MutableStateFlow(0f)
        override val takeId = MutableStateFlow<Long?>(1L)
        var micIsFree = true
        private var lastId = 1L

        override fun startRecording(): Long? {
            if (!micIsFree) return null
            sounds.start("recording")
            isRecording.value = true
            takeId.value = null
            return ++lastId
        }

        /** What TinyASR heard, on this or another screen. */
        fun keepWhatTinyAsrHeard(): Long = (++lastId).also { takeId.value = it }

        /** The real recorder writes the file after the stop, so a take can be kept later than that. */
        var savesLate = false
        fun finishSaving() {
            takeId.value = lastId
        }

        override fun stopRecording() {
            if (isRecording.value && !savesLate) finishSaving()
            sounds.stop("recording")
            isRecording.value = false
        }

        override fun playLastRecording(onComplete: () -> Unit) = sounds.start("playback")
        override fun stopPlayback() = sounds.stop("playback")
        override fun release() = Unit
    }

    private class FakeProgress : ProgressRepository by unused<ProgressRepository>() {
        var failures = 0
        var gate: CompletableDeferred<Unit>? = null
        val speakingScores = mutableListOf<Int>()
        val practiceXp = mutableListOf<Int>()
        val matchedPairs = mutableListOf<Int>()
        private val roleplays = MutableStateFlow<Map<String, Int>>(emptyMap())
        val finishedRoleplays: Map<String, Int> get() = roleplays.value
        var countFailures = 0
        var onPracticeSaved: () -> Unit = {}

        override fun observeUserProgress(): Flow<UserProgress> = flowOf(UserProgress())
        override fun observeCompletedStoryIds(): Flow<Set<String>> = flowOf(emptySet())
        override fun observeCompletedRadioIds(): Flow<Set<String>> = flowOf(emptySet())
        override fun observeCompletedVideoIds(): Flow<Set<String>> = flowOf(emptySet())
        override fun observeCompletedRoleplayIds(): Flow<Set<String>> = roleplays.map { it.keys }

        override suspend fun recordSpeakingAttempt(scorePercent: Int, epochDay: Long) {
            write()
            speakingScores += scorePercent
        }

        override suspend fun recordPractice(xpEarned: Int, epochDay: Long) {
            write()
            practiceXp += xpEarned
            onPracticeSaved()
        }

        override suspend fun roleplayCompletedCount(scenarioId: String): Int {
            if (countFailures > 0) {
                countFailures -= 1
                throw IOException(EXCEPTION_TEXT)
            }
            return roleplays.value[scenarioId] ?: 0
        }

        override suspend fun recordRoleplayCompletion(
            scenarioId: String,
            xpEarned: Int,
            epochDay: Long,
            completedCountAtStart: Int?,
        ) {
            write()
            val completedCount = roleplays.value[scenarioId] ?: 0
            if (completedCountAtStart != null && completedCount > completedCountAtStart) return
            practiceXp += xpEarned
            roleplays.value += scenarioId to completedCount + 1
            onPracticeSaved()
        }

        override suspend fun recordMatchBlitzResult(matchedPairs: Int, xpEarned: Int, epochDay: Long) {
            write()
            this.matchedPairs += matchedPairs
        }

        private suspend fun write() {
            gate?.await()
            if (failures > 0) {
                failures -= 1
                throw IOException(EXCEPTION_TEXT)
            }
        }
    }

    private class FakeSrs : SrsRepository by unused<SrsRepository>() {
        var failures = 0
        val added = mutableListOf<Int>()
        override fun observeAllCards(): Flow<List<SrsCard>> = flowOf(emptyList())
        override suspend fun upsertCardsForVocab(vocabEntries: List<VocabEntry>, firstDueEpochDay: Long) {
            if (failures > 0) {
                failures -= 1
                throw IOException(EXCEPTION_TEXT)
            }
            added += vocabEntries.size
        }
    }

    private class FakePrefs(private val preferences: UserPreferences = UserPreferences()) : UserPreferencesRepository {
        override fun observePreferences(): Flow<UserPreferences> = flowOf(preferences)
        override suspend fun update(transform: (UserPreferences) -> UserPreferences) = Unit
    }

    private class FakeCurriculum : CurriculumRepository by unused<CurriculumRepository>() {
        override fun observeStories(): Flow<List<StoryDialogue>> = flowOf(emptyList())
        override fun observeRadioEpisodes(): Flow<List<RadioEpisode>> = flowOf(emptyList())
        override fun observeVideoLessons(): Flow<List<VideoLesson>> = flowOf(emptyList())

        override fun observeGrammarGuide(unitId: String): Flow<GrammarGuide?> = flowOf(null)
        override fun observeVocabForUnit(unitId: String): Flow<List<VocabEntry>> = observeAllVocab()

        /** Exactly one board, so every pair is on it. */
        override fun observeAllVocab(): Flow<List<VocabEntry>> = flowOf(
            (1..5).map { VocabEntry("v$it", "unit_1", "Wort$it", GrammaticalGender.DER, null, "Word$it", "", "noun", "", "") },
        )
    }

    private class FakeTutor : LocalAiTutorEngine by unused<LocalAiTutorEngine>() {
        var gate: CompletableDeferred<Unit>? = null
        var failure: Exception? = null
        var explanation = "With 'ich' use 'bin'."

        override val capabilities: StateFlow<DeviceAiCapabilities> = MutableStateFlow(
            DeviceAiCapabilities(
                totalRamMb = 6144,
                availableRamMb = 3072,
                safeModelBudgetMb = 1536,
                isLowRamDevice = false,
                aiCoreAvailable = false,
                activeBackend = AiBackendType.OFFLINE_RULE_BASED,
            ),
        )

        override fun roleplayScenarios(): List<RoleplayScenario> = listOf(
            RoleplayScenario(
                id = "cafe",
                unitId = "unit_1",
                title = "Order in a café",
                titleGerman = "Im Café bestellen",
                setting = "Berlin café",
                cefrLevel = CefrLevel.A1_INTRO,
                openingGerman = "Guten Tag! Was möchten Sie trinken?",
                openingEnglish = "Good day! What would you like to drink?",
                suggestedReplies = emptyList(),
            ),
            RoleplayScenario(
                id = "bakery",
                unitId = "unit_2",
                title = "Buy bread",
                titleGerman = "In der Bäckerei",
                setting = "Hamburg bakery",
                cefrLevel = CefrLevel.A1_INTRO,
                openingGerman = "Was darf es sein?",
                openingEnglish = "What can I get you?",
                suggestedReplies = emptyList(),
            ),
        )

        override suspend fun replyToRoleplay(
            scenario: RoleplayScenario,
            userMessage: String,
            history: List<RoleplayMessage>,
        ): RoleplayMessage {
            gate?.await()
            failure?.let { throw it }
            return RoleplayMessage(id = "reply", isUser = false, text = "Gern!", englishTranslation = "Sure!")
        }

        override suspend fun correctSentence(input: String) = TutorCorrectionResult(
            original = input,
            corrected = input.replace("ist", "bin"),
            isCorrect = false,
            issues = listOf(GrammarIssue("Ich ist", "Verb conjugation (sein)", "Ich bin", explanation)),
            summary = "Found 1 suggestion.",
            backendUsed = AiBackendType.OFFLINE_RULE_BASED,
        )
    }

    private object SilentSounds : FeedbackSoundPlayer {
        override fun play(sound: FeedbackSound) = Unit
    }
}

/** A dependency that the tested screen must not use: every call to it fails the test. */
private inline fun <reified T : Any> unused(): T = Proxy.newProxyInstance(
    T::class.java.classLoader,
    arrayOf<Class<*>>(T::class.java),
) { _, method, _ -> error("Unexpected call to ${T::class.java.simpleName}.${method.name}") } as T
