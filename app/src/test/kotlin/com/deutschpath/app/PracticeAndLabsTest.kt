package com.deutschpath.app

import android.Manifest
import android.app.Application
import android.os.Parcel
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.WindowInsets
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.filter
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onParent
import androidx.compose.ui.test.onSiblings
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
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
import com.deutschpath.core.domain.ai.RuleBasedGermanTutor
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
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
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
    fun `a roleplay that the learner leaves before the fifth answer is stored once and does not wait for the answer`() {
        for (canStop in listOf(true, false)) {
            progress.practiceXp.clear()
            tutor.canStop = canStop
            val answer = leaveDuringAnswer(5)
            assertEquals("Stored while the answer is on its way", listOf(15), progress.practiceXp)
            answer.complete(Unit)
            shadowOf(app.mainLooper).idle()
            assertEquals(listOf(15), progress.practiceXp)
        }
        assertEquals(mapOf("cafe" to 2), progress.finishedRoleplays)
    }

    @Test
    fun `a roleplay that the learner leaves before the fourth answer is not stored`() {
        leaveDuringAnswer(4).complete(Unit)
        shadowOf(app.mainLooper).idle()
        assertEquals(emptyList<Int>(), progress.practiceXp)
        assertEquals(emptyMap<String, Int>(), progress.finishedRoleplays)
    }

    @Test
    fun `the free tutor pays when the learner leaves before the fifth answer, and not before the fourth`() {
        leaveDuringAnswer(4, scenarioId = "free_tutor")
        assertEquals(emptyList<Int>(), progress.practiceXp)
        leaveDuringAnswer(5, scenarioId = "free_tutor")
        assertEquals(listOf(15), progress.practiceXp)
        assertEquals(emptyMap<String, Int>(), progress.finishedRoleplays)
    }

    @Test
    fun `roleplay XP that was not saved is saved when the learner leaves`() {
        val vm = roleplay()
        progress.failures = 1
        repeat(5) { vm.sendMessage("Einen Kaffee, bitte.") }
        assertEquals(emptyList<Int>(), progress.practiceXp)
        vm.viewModelScope.cancel()
        assertEquals(listOf(15), progress.practiceXp)
    }

    /** Sends that many messages and leaves while the tutor still thinks about the last one. */
    private fun leaveDuringAnswer(number: Int, scenarioId: String = "cafe"): CompletableDeferred<Unit> {
        tutor.gate = null
        val vm = roleplay(scenarioId = scenarioId)
        repeat(number - 1) { vm.sendMessage("Einen Kaffee, bitte.") }
        val answer = CompletableDeferred<Unit>().also { tutor.gate = it }
        vm.sendMessage("Danke.")
        assertTrue(vm.uiState.value.isThinking)
        vm.viewModelScope.cancel()
        return answer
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
        composeRule.onNodeWithText("Offline German Tutor").assertIsDisplayed()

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
        composeRule.onNodeWithText("Offline German Tutor").assertDoesNotExist()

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
    fun `the count stays slim and whole at every text size, and the bar gives way to it`() =
        assertProgressIsSlimAndWhole(sizesWithBar = listOf(1f, 1.3f))

    @Test
    @Config(qualifiers = "w740dp-h340dp-land")
    fun `the bar and the count stay slim and whole on a phone held sideways`() {
        buttonsBeside = 48
        assertProgressIsSlimAndWhole(sizesWithBar = listOf(1f, 1.3f, 2f))
    }

    private fun assertProgressIsSlimAndWhole(sizesWithBar: List<Float>) {
        showSessions()
        val vm = open("cafe_order")
        val titleTops = mutableMapOf<Float, Dp>()
        for (phrase in listOf("4 of 5 replies", "Done")) {
            sendReplies(vm, if (phrase == "Done") 1 else 4)
            for (size in listOf(1f, 1.3f, 2f)) {
                textSize = size
                composeRule.waitForIdle()
                assertSlimAndWhole(phrase, hasBar = phrase != "Done" && size in sizesWithBar)
                val titleTop = composeRule.onNodeWithText("Im Café bestellen").getUnclippedBoundsInRoot().top
                assertEquals("The title moved at $size", titleTops.getOrPut(size) { titleTop }, titleTop)
            }
        }
    }

    /** In the second line of the title, which is as high as the name of the AI engine was. */
    private fun assertSlimAndWhole(phrase: String, hasBar: Boolean) {
        val count = composeRule.onNodeWithText(phrase).assertIsDisplayed()
        assertEquals("Lines of $phrase at $textSize", 1, wholeText(count).lineCount)
        val bounds = count.getUnclippedBoundsInRoot()
        val lineHeight = mapOf(1f to 13.dp, 1.3f to 16.dp, 2f to 25.dp).getValue(textSize)
        assertEquals("The height of $phrase at $textSize", lineHeight, bounds.height)
        val title = composeRule.onNodeWithText("Im Café bestellen").getUnclippedBoundsInRoot()
        val barBottom = chat().getUnclippedBoundsInRoot().top
        assertTrue("The app bar is $barBottom high at $textSize", barBottom <= maxOf(64.dp, title.height + lineHeight))
        val callButton = composeRule.onNodeWithContentDescription("Switch to voice call").getUnclippedBoundsInRoot()
        assertTrue("$phrase is under the button at $textSize", bounds.right <= callButton.left)

        val saysNothing = SemanticsMatcher("has no words") { it.layoutInfo.isPlaced && it.config.none() }
        val bars = count.onSiblings().filter(saysNothing)
        bars.assertCountEquals(if (hasBar) 1 else 0)
        if (!hasBar) return
        val bar = bars.onFirst().assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("The bar is ${bar.width} wide at $textSize", bar.width >= 64.dp)
        assertTrue("The bar is under the count or the button at $textSize", bar.left >= bounds.right && bar.right <= callButton.left)
        assertTrue("The bar is not beside the count at $textSize", bar.top >= bounds.top && bar.bottom <= bounds.bottom)
    }

    /** Fails when a letter of it is cut off. */
    private fun wholeText(node: SemanticsNodeInteraction): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        val text = layout.layoutInput.text
        assertEquals("$text is cut off at $textSize", node.getUnclippedBoundsInRoot(), node.getBoundsInRoot())
        val widestLine = (0 until layout.lineCount).maxOf { layout.getLineRight(it) - layout.getLineLeft(it) }
        assertTrue("$text is cut off at $textSize", widestLine <= layout.size.width && layout.multiParagraph.height <= layout.size.height)
        return layout
    }

    // A roleplay in a low window, with the scenarios of the app and their suggested replies

    private var systemBars by mutableIntStateOf(0)
    private var buttonsBeside by mutableIntStateOf(0)
    private var keyboard by mutableIntStateOf(0)
    private var textSize by mutableFloatStateOf(1f)
    private var session by mutableStateOf<Pair<String, RoleplayViewModel>?>(null)
    private var left = false

    /** The insets are pixels, and a pixel is one dp in these tests. */
    private fun showSessions() {
        tutor.rules = RuleBasedGermanTutor()
        show {
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, systemBars, 0, 0))
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, buttonsBeside, systemBars))
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, keyboard))
                .build()
            DeviceConfigurationOverride(DeviceConfigurationOverride.WindowInsets(insets)) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, textSize)) {
                    session?.let { (id, vm) ->
                        // Android opens the page again for a new text size.
                        key(vm, textSize) { RoleplaySessionRoute(id, onBack = { left = true }, viewModel = vm) }
                    }
                }
            }
        }
    }

    private fun open(scenarioId: String): RoleplayViewModel {
        val vm = roleplay(scenarioId = scenarioId)
        session = scenarioId to vm
        composeRule.waitForIdle()
        return vm
    }

    private fun chat() = composeRule.onNode(hasScrollToIndexAction())
    private fun textField() = composeRule.onNode(hasSetTextAction())

    @Test
    @Config(qualifiers = "w740dp-h340dp-land")
    fun `sideways the chat and the text field keep their room in every roleplay`() {
        showSessions()
        for (bars in listOf(0, 24)) {
            systemBars = bars
            assertRoom(chat = mapOf(1f to 150.dp, 1.3f to 140.dp, 2f to 130.dp), field = mapOf(1f to 56.dp, 1.3f to 63.dp, 2f to 74.dp))
        }
    }

    /** Before the progress was in the app bar, this chat had 3 dp, and none at a larger text size. */
    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun `the open keyboard leaves room for the chat and the text field in every roleplay`() {
        showSessions()
        systemBars = 24
        keyboard = 260
        assertRoom(chat = mapOf(1f to 210.dp, 1.3f to 200.dp, 2f to 120.dp), field = mapOf(1f to 56.dp, 1.3f to 63.dp, 2f to 116.dp))
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun `a small phone with large text keeps room for the chat in every roleplay`() {
        showSessions()
        systemBars = 24
        assertRoom(chat = mapOf(2f to 350.dp), field = mapOf(2f to 116.dp))
    }

    private fun assertRoom(chat: Map<Float, Dp>, field: Map<Float, Dp>) {
        for (size in chat.keys) for (id in tutor.roleplayScenarios().map { it.id } + "free_tutor") {
            textSize = size
            open(id)
            val where = "in $id with system bars of $systemBars at $size"
            val chatHeight = chat().getUnclippedBoundsInRoot().height
            assertTrue("The chat is $chatHeight high $where", chatHeight >= chat.getValue(size))
            assertEquals("The text field $where", field.getValue(size), textField().getUnclippedBoundsInRoot().height)
            assertEquals("The text field is cut off $where", textField().getUnclippedBoundsInRoot(), textField().getBoundsInRoot())
        }
    }

    /** The heights are the ones from before the progress was shown, less the two gaps of 4 dp between the suggestions. */
    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun `in a normal window the suggestions and the umlaut keys stay below the chat`() {
        systemBars = 24
        showSessions()
        for ((size, chatHeight) in listOf(1f to 231.dp, 1.3f to 224.dp)) {
            textSize = size
            open("cafe_order")
            assertEquals("The chat at $size", chatHeight, chat().getUnclippedBoundsInRoot().height)
            assertControlsBelowTheChat()
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun `on a large phone the suggestions and the umlaut keys stay below the chat at every text size`() {
        systemBars = 24
        showSessions()
        for (size in listOf(1f, 1.3f, 2f)) {
            textSize = size
            open("cafe_order")
            assertControlsBelowTheChat()
        }
    }

    private fun assertControlsBelowTheChat() {
        val suggestion = composeRule.onNodeWithText("Haben Sie auch Kuchen?").assertIsDisplayed().getUnclippedBoundsInRoot()
        val umlaut = composeRule.onNodeWithContentDescription("Insert German character ä").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("At $textSize", suggestion.top >= chat().getUnclippedBoundsInRoot().bottom)
        assertTrue("At $textSize", umlaut.top >= suggestion.bottom && umlaut.bottom <= textField().getUnclippedBoundsInRoot().top)
    }

    @Test
    @Config(qualifiers = "w740dp-h340dp-land")
    fun `sideways an answer can be read when it arrives, and a suggestion can be sent after a scroll`() {
        systemBars = 24
        showSessions()
        for (size in listOf(1f, 2f)) for (scenario in tutor.roleplayScenarios()) {
            textSize = size
            tutor.gate = null
            val vm = open(scenario.id)
            for (suggestion in scenario.suggestedReplies) {
                val answer = CompletableDeferred<Unit>().also { tutor.gate = it }
                chat().performScrollToNode(hasText(suggestion))
                composeRule.onNodeWithText(suggestion).assertIsDisplayed().performClick()
                composeRule.waitForIdle()
                assertEquals(suggestion, vm.uiState.value.messages.last().text)
                composeRule.runOnUiThread { answer.complete(Unit) }
                composeRule.waitForIdle()
                assertCanBeRead(lastMessage(vm), "the answer in ${scenario.id} at $size")
            }
        }
    }

    private fun lastMessage(vm: RoleplayViewModel): SemanticsNodeInteraction {
        val message = vm.uiState.value.messages.last()
        assertFalse("The partner has not answered", message.isUser)
        return composeRule.onAllNodes(hasText(message.text)).onLast()
    }

    /** Whole in view, or from its top when it is higher than the chat. */
    private fun assertCanBeRead(node: SemanticsNodeInteraction, what: String) {
        val bounds = node.assertIsDisplayed().getUnclippedBoundsInRoot()
        val chat = chat().getUnclippedBoundsInRoot()
        assertTrue("$what starts at ${bounds.top} in a chat from ${chat.top}", bounds.top >= chat.top)
        assertTrue(
            "$what ends at ${bounds.bottom} in a chat to ${chat.bottom}",
            bounds.bottom <= chat.bottom || bounds.top <= chat.top + 16.dp,
        )
    }

    @Test
    @Config(qualifiers = "w740dp-h340dp-land")
    fun `sideways the result comes into view when it is saved, and Finish can be reached`() {
        systemBars = 24
        showSessions()
        for (size in listOf(1f, 2f)) for (scenario in tutor.roleplayScenarios()) {
            textSize = size
            left = false
            progress.gate = null
            val vm = open(scenario.id)
            sendReplies(vm, 4)
            val saved = CompletableDeferred<Unit>().also { progress.gate = it }
            textField().performTextInput("Das ist alles, danke.")
            composeRule.onNodeWithContentDescription("Send").performClick()
            composeRule.waitForIdle()
            assertCanBeRead(lastMessage(vm), "the answer in ${scenario.id} at $size")

            composeRule.runOnUiThread { saved.complete(Unit) }
            composeRule.waitForIdle()
            val result = composeRule.onNodeWithText("Gut gemacht! +15 XP").assertIsDisplayed()
            assertCanBeRead(result.onParent(), "the result in ${scenario.id} at $size")
            composeRule.onNodeWithText("Finish").performScrollTo()
            composeRule.waitForIdle()
            val finish = composeRule.onNodeWithText("Finish").assertIsDisplayed()
            assertEquals("Finish is cut off in ${scenario.id} at $size", finish.getUnclippedBoundsInRoot(), finish.getBoundsInRoot())
            finish.performClick()
            assertTrue("Finish at $size", left)
        }
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun `the opening keyboard keeps the text and the focus, and an umlaut key still types`() {
        systemBars = 24
        showSessions()
        open("cafe_order")
        textField().performTextInput("Sch")
        keyboard = 260
        composeRule.waitForIdle()
        textField().assertIsFocused().assert(hasText("Sch"))
        assertTrue("There is no chat to scroll", chat().getUnclippedBoundsInRoot().height >= 48.dp)

        chat().performTouchInput { swipeUp() }
        composeRule.onNodeWithContentDescription("Insert German character ö").assertIsDisplayed().performClick()
        textField().assertIsFocused().assert(hasText("Schö"))
    }

    @Test
    @Config(qualifiers = "w740dp-h340dp-land")
    fun `sideways an error is announced wherever the chat stands`() {
        showSessions()
        sendReplies(open("cafe_order"), 4)
        chat().performScrollToIndex(0)
        assertNewErrorIsAnnounced("No speech detected.")
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp")
    fun `the title, the count and both buttons are whole on a narrow phone with large text`() {
        systemBars = 24
        textSize = 2f
        showSessions()
        for (scenario in tutor.roleplayScenarios()) {
            open(scenario.id)
            val title = composeRule.onNodeWithText(scenario.titleGerman).assertIsDisplayed()
            val count = composeRule.onNodeWithText("0 of 5 replies").assertIsDisplayed()
            wholeText(title)
            assertEquals(1, wholeText(count).lineCount)
            val (back, call) = listOf("Back", "Switch to voice call").map { name ->
                val button = composeRule.onNodeWithContentDescription(name).assertIsDisplayed()
                val bounds = button.getUnclippedBoundsInRoot()
                assertEquals("$name is cut off in ${scenario.id}", bounds, button.getBoundsInRoot())
                assertTrue("$name is small in ${scenario.id}", bounds.width >= 48.dp && bounds.height >= 48.dp)
                bounds
            }
            for (text in listOf(title, count).map { it.getUnclippedBoundsInRoot() }) {
                assertTrue("The title is under a button in ${scenario.id}", text.left >= back.right && text.right <= call.left)
            }
            assertTrue("The title is under the count", title.getUnclippedBoundsInRoot().bottom <= count.getUnclippedBoundsInRoot().top + 1.dp)
        }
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
    fun `the keyboard closes for the result, but not for a learner who is typing on`() {
        showSessions()
        for ((scenario, typed) in tutor.roleplayScenarios().map { it.id }.zip(listOf("", "Und"))) {
            val vm = open(scenario)
            sendReplies(vm, 4)
            textField().performClick().assertIsFocused()
            if (typed.isNotEmpty()) textField().performTextInput(typed)
            sendReplies(vm, 1)
            if (typed.isEmpty()) textField().assertIsNotFocused() else textField().assertIsFocused().assert(hasText(typed))
        }
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun `suggested replies on two lines do not touch`() {
        showSessions()
        open("cafe_order")
        val (first, second) = listOf("Ich möchte einen Kaffee, bitte.", "Einen Tee mit Milch, bitte.")
            .map { composeRule.onNodeWithText(it).assertIsDisplayed().getUnclippedBoundsInRoot() }
        assertTrue("$first and $second", second.top - first.bottom >= 4.dp)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun `a suggested reply on two lines keeps its distance from the border`() {
        showSessions()
        textSize = 2f
        open("wochenmarkt")
        val reply = "Ich kaufe einen Apfel und Brot."
        val chip = composeRule.onNodeWithText(reply).getUnclippedBoundsInRoot()
        val text = composeRule.onNodeWithText(reply, useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("$reply is on one line: $chip", chip.height > 60.dp)
        assertTrue("$text in $chip", text.top - chip.top >= 4.dp && chip.bottom - text.bottom >= 4.dp)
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

        /** False for a model that first finishes its answer when the learner leaves. */
        var canStop = true

        /** The scenarios and answers of the app instead of the two short ones below. */
        var rules: RuleBasedGermanTutor? = null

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

        override fun roleplayScenarios(): List<RoleplayScenario> = rules?.roleplayScenarios() ?: listOf(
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
            think()
            failure?.let { throw it }
            rules?.let { return it.replyToRoleplay(scenario, userMessage, history.count { said -> said.isUser } + 1) }
            return RoleplayMessage(id = "reply", isUser = false, text = "Gern!", englishTranslation = "Sure!")
        }

        override suspend fun correctSentence(input: String): TutorCorrectionResult {
            think()
            return TutorCorrectionResult(
                original = input,
                corrected = input.replace("ist", "bin"),
                isCorrect = false,
                issues = listOf(GrammarIssue("Ich ist", "Verb conjugation (sein)", "Ich bin", explanation)),
                summary = "Found 1 suggestion.",
                backendUsed = AiBackendType.OFFLINE_RULE_BASED,
            )
        }

        private suspend fun think() {
            val answer = gate ?: return
            if (canStop) answer.await() else withContext(NonCancellable) { answer.await() }
        }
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
