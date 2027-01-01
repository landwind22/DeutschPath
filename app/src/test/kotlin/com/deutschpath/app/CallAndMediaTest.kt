package com.deutschpath.app

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsToggleable
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextRange
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.deutschpath.app.ui.call.VoiceVideoCallRoute
import com.deutschpath.app.ui.call.VoiceVideoCallViewModel
import com.deutschpath.app.ui.match.MatchBlitzRoute
import com.deutschpath.app.ui.match.MatchBlitzViewModel
import com.deutschpath.app.ui.radio.RadioEpisodeRoute
import com.deutschpath.app.ui.radio.RadioEpisodeScreen
import com.deutschpath.app.ui.radio.RadioEpisodeUiState
import com.deutschpath.app.ui.radio.RadioEpisodeViewModel
import com.deutschpath.app.ui.roleplay.RoleplaySessionRoute
import com.deutschpath.app.ui.roleplay.RoleplayViewModel
import com.deutschpath.app.ui.story.StoryReaderRoute
import com.deutschpath.app.ui.story.StoryReaderViewModel
import com.deutschpath.app.ui.video.VideoLessonScreen
import com.deutschpath.app.ui.video.VideoLessonUiState
import com.deutschpath.app.ui.video.VideoLessonViewModel
import com.deutschpath.core.domain.repository.CurriculumRepository
import com.deutschpath.core.domain.repository.FeedbackSound
import com.deutschpath.core.domain.repository.FeedbackSoundPlayer
import com.deutschpath.core.domain.repository.LocalAiTutorEngine
import com.deutschpath.core.domain.repository.ProgressRepository
import com.deutschpath.core.domain.repository.SpeechRecognizerEngine
import com.deutschpath.core.domain.repository.SpeechSynthesizerEngine
import com.deutschpath.core.domain.repository.SrsRepository
import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.domain.repository.VoiceCallRepository
import com.deutschpath.core.model.AchievementId
import com.deutschpath.core.model.AiBackendType
import com.deutschpath.core.model.CallPersona
import com.deutschpath.core.model.CallSessionRecord
import com.deutschpath.core.model.CallTurn
import com.deutschpath.core.model.CefrLevel
import com.deutschpath.core.model.ComprehensionQuestion
import com.deutschpath.core.model.DeviceAiCapabilities
import com.deutschpath.core.model.DialogueLine
import com.deutschpath.core.model.GrammaticalGender
import com.deutschpath.core.model.LearnerMemoryFact
import com.deutschpath.core.model.RadioEpisode
import com.deutschpath.core.model.RadioLine
import com.deutschpath.core.model.RoleplayMessage
import com.deutschpath.core.model.RoleplayScenario
import com.deutschpath.core.model.StoryDialogue
import com.deutschpath.core.model.SttState
import com.deutschpath.core.model.TtsEvent
import com.deutschpath.core.model.TtsSpeed
import com.deutschpath.core.model.TtsState
import com.deutschpath.core.model.UserPreferences
import com.deutschpath.core.model.UserProgress
import com.deutschpath.core.model.VideoCheckpoint
import com.deutschpath.core.model.VideoCue
import com.deutschpath.core.model.VideoLesson
import com.deutschpath.core.model.VocabEntry
import com.deutschpath.core.ui.theme.DeutschPathTheme
import java.io.IOException
import java.lang.reflect.Proxy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.job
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What a learner sees and keeps on the call, roleplay, story, radio, video and Match Blitz screens. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class CallAndMediaTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var left = false

    private fun pressSystemBack() {
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
    }

    private fun scrollTo(matcher: SemanticsMatcher) {
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(matcher)
    }

    @Test
    fun `system back during a call saves it and shows the recap`() {
        val calls = StubVoiceCalls()
        val vm = callViewModel(calls = calls)
        composeRule.setContent {
            DeutschPathTheme { VoiceVideoCallRoute("KLARA", null, onBack = { left = true }, viewModel = vm) }
        }
        composeRule.runOnUiThread { vm.submitUserTurn("Mir geht es gut!") }
        composeRule.waitForIdle()

        pressSystemBack()

        composeRule.onNodeWithText("Call Complete!").assertExists()
        assertEquals(listOf(1), calls.saved.map { it.userTurns })
        assertFalse(left)
    }

    @Test
    fun `the hands-free switch says its name`() {
        composeRule.setContent {
            DeutschPathTheme { VoiceVideoCallRoute("KLARA", null, onBack = {}, viewModel = callViewModel()) }
        }
        composeRule.onNodeWithText("Hands-Free").assertIsToggleable().assertIsOff()
    }

    @Test
    fun `system back before the first turn leaves the call`() {
        val calls = StubVoiceCalls()
        val vm = callViewModel(calls = calls)
        composeRule.setContent {
            DeutschPathTheme { VoiceVideoCallRoute("KLARA", null, onBack = { left = true }, viewModel = vm) }
        }

        pressSystemBack()

        assertTrue(left)
        assertTrue(calls.saved.isEmpty())
    }

    private fun openMatchRoundWithOnePair(progress: StubProgress): MatchBlitzViewModel {
        val vm = matchViewModel(progress = progress)
        composeRule.setContent {
            DeutschPathTheme { MatchBlitzRoute(unitId = null, onBack = { left = true }, viewModel = vm) }
        }
        composeRule.runOnUiThread {
            val pair = vm.uiState.value.boardPairs.first()
            vm.selectGerman(pair.id)
            vm.selectEnglish(pair.id)
        }
        composeRule.waitForIdle()
        return vm
    }

    @Test
    fun `system back in the middle of a Match Blitz round keeps the score once`() {
        val progress = StubProgress()
        openMatchRoundWithOnePair(progress)

        pressSystemBack()
        assertTrue(left)
        pressSystemBack()

        assertEquals(listOf(1), progress.matchedPairs)
    }

    @Test
    fun `the back arrow in the middle of a Match Blitz round keeps the score`() {
        val progress = StubProgress()
        openMatchRoundWithOnePair(progress)

        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.waitForIdle()

        assertTrue(left)
        assertEquals(listOf(1), progress.matchedPairs)
    }

    @Test
    fun `a Match Blitz score that cannot be saved stays on the screen for a retry`() {
        val progress = StubProgress().apply { failNextSave = true }
        openMatchRoundWithOnePair(progress)

        pressSystemBack()
        assertFalse(left)

        composeRule.onNodeWithText("Save again").performScrollTo().performClick()
        composeRule.onNodeWithText("Could not save this round.", substring = true).assertDoesNotExist()
        assertEquals(listOf(1), progress.matchedPairs)
    }

    @Test
    fun `finishing a Match Blitz round early does not claim the time is up`() {
        openMatchRoundWithOnePair(StubProgress())

        composeRule.onNodeWithText("Finish").performClick()

        composeRule.onNodeWithText("Runde beendet!").assertExists()
        composeRule.onNodeWithText("Zeit ist um!").assertDoesNotExist()
    }

    private fun openStory(
        story: StoryDialogue? = sampleStory,
        progress: StubProgress = StubProgress(),
        tts: StubTts = StubTts(),
    ) {
        val vm = StoryReaderViewModel(StubCurriculum(story = story), progress, StubPreferences(), tts, StubSounds(), SavedStateHandle())
        composeRule.setContent {
            DeutschPathTheme { StoryReaderRoute("story_1", onBack = { left = true }, viewModel = vm) }
        }
    }

    private val completeStory = hasText("Complete Story", substring = true)

    @Test
    fun `a story can be completed once, after its questions are answered`() {
        val progress = StubProgress()
        openStory(progress = progress)
        scrollTo(completeStory)
        composeRule.onNode(completeStory).assertIsNotEnabled()
        composeRule.onNodeWithText("1 to go", substring = true).assertExists()

        scrollTo(hasText("Wien"))
        composeRule.onNodeWithText("Wien").performClick()
        scrollTo(completeStory)
        composeRule.onNode(completeStory).assertIsEnabled().performClick()
        composeRule.onNodeWithText("Finish").performClick()

        assertTrue(left)
        assertEquals(listOf(25), progress.storyXp)
    }

    @Test
    fun `a wrong story answer reveals the right option in words`() {
        openStory()
        scrollTo(hasText("Wien"))

        composeRule.onNodeWithText("Wien").performClick()

        composeRule.onNodeWithText("Not quite. Correct answer: Berlin").assertExists()
        composeRule.onNodeWithText("Wien").assert(hasStateDescription("Your answer, incorrect"))
        composeRule.onNodeWithText("Berlin").assert(hasStateDescription("Correct answer"))
    }

    @Test
    fun `a story that could not be saved can be completed again`() {
        val progress = StubProgress().apply { failNextSave = true }
        openStory(progress = progress)
        scrollTo(hasText("Berlin"))
        composeRule.onNodeWithText("Berlin").performClick()
        scrollTo(completeStory)

        composeRule.onNode(completeStory).performClick()
        composeRule.onNodeWithText("Could not save your story", substring = true).assertExists()
        assertFalse(left)

        scrollTo(completeStory)
        composeRule.onNode(completeStory).performClick()
        composeRule.onNodeWithText("Gut gemacht! +25 XP").assertIsDisplayed()
        assertEquals(listOf(25), progress.storyXp)
    }

    @Test
    fun `a failed voice is reported on the story screen`() {
        val tts = StubTts()
        openStory(tts = tts)

        tts.state.value = TtsState.Error("No German voice is installed.")

        composeRule.onNodeWithText("No German voice is installed.").assertIsDisplayed()
    }

    @Test
    fun `a closed story does not stop the voice that the next screen already uses`() {
        val tts = StubTts()
        val vm = StoryReaderViewModel(StubCurriculum(story = sampleStory), StubProgress(), StubPreferences(), tts, StubSounds(), SavedStateHandle())
        var shown by mutableStateOf(true)
        composeRule.setContent {
            DeutschPathTheme { if (shown) StoryReaderRoute("story_1", onBack = {}, viewModel = vm) }
        }
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        assertEquals("Leaving the foreground stops the voice", 1, tts.stops)

        composeRule.runOnUiThread { shown = false }
        composeRule.waitForIdle()

        assertEquals(1, tts.stops)
    }

    private fun assertNotFoundLeadsBack(message: String) {
        composeRule.onNodeWithText(message).assertIsDisplayed()
        composeRule.onNodeWithText("Go back").performClick()
        assertTrue(left)
    }

    @Test
    fun `a missing story says so and leads back`() {
        openStory(story = null)
        assertNotFoundLeadsBack("This story could not be opened.")
    }

    @Test
    fun `a missing radio episode says so and leads back`() {
        val vm = RadioEpisodeViewModel(StubCurriculum(), StubProgress(), StubTts(), StubPreferences(), StubSounds(), SavedStateHandle())
        composeRule.setContent {
            DeutschPathTheme { RadioEpisodeRoute("gone", onBack = { left = true }, viewModel = vm) }
        }
        assertNotFoundLeadsBack("This episode could not be opened.")
    }

    @Test
    fun `a missing video says so and leads back`() {
        val vm = VideoLessonViewModel(StubCurriculum(), StubProgress(), StubTts(), StubPreferences(), StubSounds(), SavedStateHandle())
        composeRule.runOnUiThread { vm.load("gone") }
        setVideoContent { VideoLessonUiState(isMissing = vm.isMissing.value) }
        assertNotFoundLeadsBack("This video could not be opened.")
    }

    private fun setVideoContent(state: () -> VideoLessonUiState) {
        composeRule.setContent {
            DeutschPathTheme {
                VideoLessonScreen(
                    state = state(),
                    videoSurface = {},
                    onBack = { left = true },
                    onTogglePlay = {},
                    onRestart = {},
                    onSelectSpeed = {},
                    onToggleNarration = {},
                    onToggleTranslations = {},
                    onTapCue = { _, _, _ -> },
                    onAnswerCheckpoint = {},
                    onResumeAfterCheckpoint = {},
                    onComplete = {},
                )
            }
        }
    }

    @Test
    fun `an opening video checkpoint scrolls into view`() {
        var checkpoint by mutableStateOf<Int?>(null)
        setVideoContent { VideoLessonUiState(video = sampleVideo, activeCheckpointIndex = checkpoint) }
        scrollTo(hasText("Satz 30"))

        composeRule.runOnUiThread { checkpoint = 0 }

        composeRule.onNodeWithText("Checkpoint Quiz").assertIsDisplayed()
    }

    @Test
    fun `radio follows the active line until the learner scrolls away`() {
        var activeLine by mutableIntStateOf(0)
        composeRule.setContent {
            DeutschPathTheme {
                RadioEpisodeScreen(
                    state = RadioEpisodeUiState(episode = sampleEpisode, activeLineIndex = activeLine, isAutoPlaying = true),
                    onBack = {},
                    onTogglePlay = {},
                    onPrevLine = {},
                    onNextLine = {},
                    onTapLine = {},
                    onSelectSpeed = {},
                    onToggleTranslations = {},
                    onComplete = {},
                )
            }
        }
        repeat(12) {
            composeRule.runOnUiThread { activeLine += 1 }
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithText("Satz 13").assertIsDisplayed()

        scrollTo(hasText("Satz 30"))
        composeRule.runOnUiThread { activeLine += 1 }

        composeRule.onNodeWithText("Satz 30").assertIsDisplayed()
        composeRule.onNodeWithText("Satz 14").assertDoesNotExist()
    }

    private fun openRoleplay(vm: RoleplayViewModel) {
        composeRule.setContent {
            DeutschPathTheme { RoleplaySessionRoute("cafe", onBack = { left = true }, viewModel = vm) }
        }
    }

    @Test
    fun `the partner shows as typing until the reply arrives`() {
        val tutor = StubTutor().apply { replyGate = CompletableDeferred() }
        val vm = roleplayViewModel(tutor = tutor)
        openRoleplay(vm)

        composeRule.runOnUiThread { vm.sendMessage("Einen Kaffee, bitte.") }
        composeRule.onNodeWithContentDescription("Partner is typing").assertIsDisplayed()

        composeRule.runOnUiThread { tutor.replyGate.complete(Unit) }
        composeRule.onNodeWithContentDescription("Partner is typing").assertDoesNotExist()
        composeRule.onNodeWithText("Gern!").assertIsDisplayed()
    }

    @Test
    fun `five roleplay turns earn one reward and the chat goes on`() {
        val progress = StubProgress()
        val vm = roleplayViewModel(progress = progress)
        openRoleplay(vm)
        val reward = "Gut gemacht! +15 XP"

        repeat(4) {
            composeRule.runOnUiThread { vm.sendMessage("Einen Kaffee, bitte.") }
            composeRule.waitForIdle()
        }
        assertTrue(progress.practiceXp.isEmpty())

        composeRule.runOnUiThread { vm.sendMessage("Einen Kaffee, bitte.") }
        scrollTo(hasText(reward))
        composeRule.onNodeWithText("You sent 5 messages in German.").assertExists()

        composeRule.runOnUiThread { vm.sendMessage("Haben Sie auch Kuchen?") }
        composeRule.onNodeWithText(reward).assertDoesNotExist()
        composeRule.onAllNodesWithText("Gern!").onFirst().assertExists()
        assertEquals(6, vm.uiState.value.messages.count { it.isUser })
        assertEquals(listOf(15), progress.practiceXp)
    }

    @Test
    fun `an umlaut key types at the cursor`() {
        openRoleplay(roleplayViewModel())
        val field = composeRule.onNode(hasSetTextAction())
        field.performTextInput("schn")
        field.performTextInputSelection(TextRange(3))

        composeRule.onNodeWithContentDescription("Insert German character ö").performClick()

        field.assert(hasText("schön"))
    }
}

/** Speech and timing, which need a virtual clock. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CallAndMediaViewModelTest {
    private val dispatcher = StandardTestDispatcher()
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

    private fun TestScope.startedCall(): VoiceVideoCallViewModel {
        val vm = callViewModel(tts = tts, stt = stt).closedAfterTest(this)
        vm.setMicPermission(true)
        vm.startCall("KLARA", null)
        runCurrent()
        return vm
    }

    private fun TestScope.waitForHandsFree() {
        runCurrent()
        advanceTimeBy(1_000L)
        runCurrent()
    }

    @Test
    fun `stopping the mic in a call sends what was said`() = runTest(dispatcher) {
        val vm = startedCall()
        vm.startMic()
        runCurrent()

        stt.heard = "Mir geht es gut!"
        vm.stopMic()
        runCurrent()

        assertEquals(listOf("Mir geht es gut!"), vm.uiState.value.turns.filter { it.isUser }.map { it.german })
        vm.pauseAudioAndTimer()
    }

    @Test
    fun `stopping the mic in a roleplay hands over what was said`() = runTest(dispatcher) {
        val vm = roleplayViewModel(stt = stt)
        vm.startMic()
        runCurrent()

        stt.heard = "Guten Tag"
        vm.stopMic()
        runCurrent()

        assertEquals("Guten Tag", vm.transcriptInput.value)
    }

    @Test
    fun `hands-free waits for the persona, retries twice after silence, then says it paused`() = runTest(dispatcher) {
        val vm = startedCall()
        vm.setHandsFree(true)
        waitForHandsFree()
        assertEquals("The persona is still talking", 0, stt.starts)

        tts.finishLine()
        waitForHandsFree()
        assertEquals(1, stt.starts)

        repeat(2) {
            stt.hearNothing()
            waitForHandsFree()
        }
        assertEquals(3, stt.starts)
        assertFalse(vm.uiState.value.isHandsFreePaused)

        stt.hearNothing()
        waitForHandsFree()
        assertEquals(3, stt.starts)
        assertTrue(vm.uiState.value.isHandsFreePaused)
        vm.pauseAudioAndTimer()
    }

    @Test
    fun `hands-free turned on after the persona stopped talking starts listening`() = runTest(dispatcher) {
        val vm = startedCall()
        tts.finishLine()
        waitForHandsFree()
        assertEquals(0, stt.starts)

        vm.setHandsFree(true)
        waitForHandsFree()

        assertEquals(1, stt.starts)
        vm.pauseAudioAndTimer()
    }

    @Test
    fun `hands-free goes on when the voice cannot speak`() = runTest(dispatcher) {
        val vm = startedCall()
        vm.setHandsFree(true)
        tts.failLine()
        waitForHandsFree()

        assertEquals(1, stt.starts)
        assertEquals("No German voice", vm.uiState.value.errorMessage)
        vm.pauseAudioAndTimer()
    }

    @Test
    fun `a turn sent just before the phone rotates is answered, and hands-free waits for the answer`() = runTest(dispatcher) {
        val vm = startedCall()
        vm.setHandsFree(true)
        vm.submitUserTurn("Mir geht es gut!")
        vm.pauseAudioAndTimer()
        runCurrent()

        assertEquals(listOf("Mir geht es gut!"), vm.uiState.value.turns.filter { it.isUser }.map { it.german })
        assertFalse(vm.uiState.value.isThinking)
        val answer = vm.uiState.value.turns.last()
        assertFalse(answer.isUser)
        assertFalse(answer.german in tts.spoken)

        vm.onResume()
        waitForHandsFree()
        assertEquals(listOf(answer.german), tts.spoken.drop(1))
        assertEquals("The answer is still being spoken", 0, stt.starts)

        tts.finishLine()
        waitForHandsFree()
        assertEquals(1, stt.starts)
        vm.pauseAudioAndTimer()
    }

    @Test
    fun `the app never sends its own voice as the learner's words in a roleplay`() = runTest(dispatcher) {
        val vm = roleplayViewModel(stt = stt)
        vm.startMic()
        runCurrent()
        stt.heard = "Guten Tag! Was möchten Sie trinken?"

        vm.speak("Guten Tag! Was möchten Sie trinken?")
        vm.stopMic()
        runCurrent()

        assertEquals("", vm.transcriptInput.value)
    }

    @Test
    fun `a mic granted in the system dialog starts when the call resumes`() = runTest(dispatcher) {
        val vm = startedCall()
        vm.pauseAudioAndTimer()
        vm.startMic()
        runCurrent()
        assertEquals(0, stt.starts)

        vm.onResume()
        runCurrent()

        assertEquals(1, stt.starts)
        vm.pauseAudioAndTimer()
    }

    private fun TestScope.soundsOfAMatchAndAMismatch(soundsOn: Boolean): List<FeedbackSound> {
        val sounds = StubSounds()
        val vm = matchViewModel(preferences = UserPreferences(soundEffectsEnabled = soundsOn), sounds = sounds)
        vm.start(null)
        runCurrent()
        val (first, second, third) = vm.uiState.value.boardPairs
        vm.selectGerman(first.id)
        vm.selectEnglish(first.id)
        vm.selectGerman(second.id)
        vm.selectEnglish(third.id)
        vm.finishEarly()
        runCurrent()
        return sounds.played
    }

    @Test
    fun `a match and a mismatch sound different`() = runTest(dispatcher) {
        assertEquals(listOf(FeedbackSound.CORRECT, FeedbackSound.INCORRECT), soundsOfAMatchAndAMismatch(soundsOn = true))
    }

    @Test
    fun `Match Blitz stays silent when sound effects are off`() = runTest(dispatcher) {
        assertEquals(emptyList<FeedbackSound>(), soundsOfAMatchAndAMismatch(soundsOn = false))
    }
}

private val sampleStory = StoryDialogue(
    id = "story_1",
    unitId = "unit_1",
    titleGerman = "Im Treppenhaus",
    titleEnglish = "In the stairwell",
    setting = "Two neighbours meet",
    lines = listOf(DialogueLine("Lukas", "Ich komme aus Berlin.", "I come from Berlin.")),
    questions = listOf(ComprehensionQuestion("Where is Lukas from?", listOf("Berlin", "Wien"), 0, "He says: aus Berlin.")),
    xpReward = 25,
)

private val sampleEpisode = RadioEpisode(
    id = "radio_1",
    unitId = "unit_1",
    titleGerman = "Hallo Berlin!",
    titleEnglish = "Hello Berlin!",
    hostName = "Anna",
    topic = "Greetings",
    cefrLevel = CefrLevel.A1_INTRO,
    lines = (1..30).map { RadioLine("Anna", german = "Satz $it", english = "Sentence $it") },
    checkpoints = emptyList(),
)

private val sampleVideo = VideoLesson(
    id = "video_1",
    unitId = "unit_1",
    titleGerman = "Hallo aus Berlin!",
    titleEnglish = "Hello from Berlin!",
    city = "Berlin",
    cefrLevel = CefrLevel.A1_INTRO,
    durationSeconds = 60,
    assetVideoFile = "vid_berlin_greetings.mp4",
    cues = (1..30).map { VideoCue(it * 2_000L, it * 2_000L + 1_900L, "Lukas", "Satz $it", "Sentence $it") },
    checkpoints = listOf(VideoCheckpoint(8_000L, "Who speaks?", listOf("Lukas", "Anna"), 0, "Lukas speaks.")),
)

private val sampleScenario = RoleplayScenario(
    id = "cafe",
    unitId = "unit_1",
    title = "Order in a café",
    titleGerman = "Im Café bestellen",
    setting = "Berlin café",
    cefrLevel = CefrLevel.A1_INTRO,
    openingGerman = "Guten Tag! Was möchten Sie trinken?",
    openingEnglish = "Good day! What would you like to drink?",
    suggestedReplies = emptyList(),
)

/** The clock of an open call never stops, so a test that fails before it ends the call would run forever. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun VoiceVideoCallViewModel.closedAfterTest(test: TestScope): VoiceVideoCallViewModel = also { vm ->
    test.backgroundScope.coroutineContext.job.invokeOnCompletion { vm.viewModelScope.cancel() }
}

internal fun callViewModel(
    calls: StubVoiceCalls = StubVoiceCalls(),
    tts: SpeechSynthesizerEngine = StubTts(),
    stt: StubStt = StubStt(),
    cards: SrsRepository = unstubbed<SrsRepository>(),
    tutor: StubTutor = StubTutor(),
) = VoiceVideoCallViewModel(
    voiceCallRepository = calls,
    progressRepository = StubProgress(),
    srsRepository = cards,
    aiTutorEngine = tutor,
    ttsEngine = tts,
    sttEngine = stt,
)

private fun roleplayViewModel(
    progress: StubProgress = StubProgress(),
    tutor: StubTutor = StubTutor(),
    stt: StubStt = StubStt(),
) = RoleplayViewModel(
    savedStateHandle = SavedStateHandle(),
    aiTutorEngine = tutor,
    ttsEngine = StubTts(),
    sttEngine = stt,
    progressRepository = progress,
    preferencesRepository = StubPreferences(),
)

private fun matchViewModel(
    progress: StubProgress = StubProgress(),
    preferences: UserPreferences = UserPreferences(),
    sounds: StubSounds = StubSounds(),
) = MatchBlitzViewModel(
    curriculumRepository = StubCurriculum(),
    progressRepository = progress,
    ttsEngine = StubTts(),
    preferencesRepository = StubPreferences(preferences),
    feedbackSoundPlayer = sounds,
)

/** A stand-in whose every member fails, so the stubs below declare only the members that these screens use. */
internal inline fun <reified T : Any> unstubbed(): T =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf<Class<*>>(T::class.java)) { _, method, _ ->
        error("${T::class.java.simpleName}.${method.name} is not stubbed")
    } as T

internal class StubProgress : ProgressRepository by unstubbed<ProgressRepository>() {
    var failNextSave = false
    val storyXp = mutableListOf<Int>()
    val practiceXp = mutableListOf<Int>()
    val matchedPairs = mutableListOf<Int>()
    private val roleplays = MutableStateFlow<Map<String, Int>>(emptyMap())

    override fun observeUserProgress(): Flow<UserProgress> = flowOf(UserProgress())
    override fun observeCompletedStoryIds(): Flow<Set<String>> = flowOf(emptySet())
    override fun observeCompletedRadioIds(): Flow<Set<String>> = flowOf(emptySet())
    override fun observeCompletedVideoIds(): Flow<Set<String>> = flowOf(emptySet())
    override fun observeCompletedRoleplayIds(): Flow<Set<String>> = roleplays.map { it.keys }

    override suspend fun recordStoryCompletion(storyId: String, xpEarned: Int, epochDay: Long): Int {
        failIfAsked()
        storyXp += xpEarned
        return xpEarned
    }

    override suspend fun recordPractice(xpEarned: Int, epochDay: Long) {
        failIfAsked()
        practiceXp += xpEarned
    }

    override suspend fun roleplayCompletedCount(scenarioId: String): Int = roleplays.value[scenarioId] ?: 0

    override suspend fun recordRoleplayCompletion(
        scenarioId: String,
        xpEarned: Int,
        epochDay: Long,
        completedCountAtStart: Int?,
    ) {
        failIfAsked()
        val completedCount = roleplayCompletedCount(scenarioId)
        if (completedCountAtStart != null && completedCount > completedCountAtStart) return
        practiceXp += xpEarned
        roleplays.value += scenarioId to completedCount + 1
    }

    override suspend fun recordMatchBlitzResult(matchedPairs: Int, xpEarned: Int, epochDay: Long) {
        failIfAsked()
        this.matchedPairs += matchedPairs
    }

    private fun failIfAsked() {
        if (failNextSave) {
            failNextSave = false
            error("Disk full")
        }
    }
}

private class StubCurriculum(
    private val story: StoryDialogue? = null,
) : CurriculumRepository by unstubbed<CurriculumRepository>() {
    override fun observeStory(storyId: String): Flow<StoryDialogue?> = flowOf(story)
    override fun observeRadioEpisode(episodeId: String): Flow<RadioEpisode?> = flowOf(null)
    override fun observeVideoLesson(videoId: String): Flow<VideoLesson?> = flowOf(null)
    override fun observeAllVocab(): Flow<List<VocabEntry>> = flowOf(
        (1..6).map { VocabEntry("v$it", "unit_1", "Wort$it", GrammaticalGender.DER, null, "Word$it", "[v]", "noun", "ex", "en") },
    )
}

private class StubPreferences(private val preferences: UserPreferences = UserPreferences()) : UserPreferencesRepository {
    override fun observePreferences(): Flow<UserPreferences> = flowOf(preferences)
    override suspend fun update(transform: (UserPreferences) -> UserPreferences) = Unit
}

/** Keeps the contract of [VoiceCallRepository.recordCallSession]. The second achievement comes with the second turn. */
internal class StubVoiceCalls : VoiceCallRepository by unstubbed<VoiceCallRepository>() {
    private val rows = linkedMapOf<String, CallSessionRecord>()
    private val unlocked = mutableSetOf<AchievementId>()
    val saved: List<CallSessionRecord> get() = rows.values.toList()
    val savedFacts = mutableSetOf<String>()
    val deletedFacts = mutableListOf<String>()
    var saveGate = CompletableDeferred(Unit)
    var failNextSave = false

    override fun observeMemoryFacts(): Flow<List<LearnerMemoryFact>> = flowOf(emptyList())

    override suspend fun recordCallSession(
        session: CallSessionRecord,
        newFacts: List<LearnerMemoryFact>,
    ): List<AchievementId> {
        saveGate.await()
        if (failNextSave) {
            failNextSave = false
            throw IOException("database or disk is full (code 13 SQLITE_FULL)")
        }
        val stored = rows[session.id]
        val call = when {
            stored == null -> session
            session.userTurns < stored.userTurns -> stored
            else -> session.copy(epochDay = stored.epochDay, xpEarned = maxOf(session.xpEarned, stored.xpEarned))
        }
        rows[session.id] = call
        savedFacts += newFacts.map { it.id }
        return listOfNotNull(
            AchievementId.FIRST_VIDEO_CALL,
            AchievementId.FIRST_SPEAKING_90.takeIf { call.userTurns >= 2 },
        ).filter(unlocked::add)
    }

    override suspend fun deleteMemoryFact(factId: String) {
        deletedFacts += factId
    }
}

internal class StubTutor : LocalAiTutorEngine by unstubbed<LocalAiTutorEngine>() {
    var replyGate = CompletableDeferred(Unit)

    override val capabilities = MutableStateFlow(
        DeviceAiCapabilities(
            totalRamMb = 6144,
            availableRamMb = 3072,
            safeModelBudgetMb = 1536,
            isLowRamDevice = false,
            aiCoreAvailable = false,
            activeBackend = AiBackendType.OFFLINE_RULE_BASED,
        ),
    )

    override fun roleplayScenarios(): List<RoleplayScenario> = listOf(sampleScenario)

    override suspend fun replyToRoleplay(
        scenario: RoleplayScenario,
        userMessage: String,
        history: List<RoleplayMessage>,
    ): RoleplayMessage {
        replyGate.await()
        return RoleplayMessage(id = "reply", isUser = false, text = "Gern!")
    }

    override suspend fun generateCallReply(
        persona: CallPersona,
        topicId: String,
        userMessage: String,
        history: List<CallTurn>,
        memoryFacts: List<LearnerMemoryFact>,
    ): CallTurn? {
        replyGate.await()
        return null
    }
}

internal class StubTts : SpeechSynthesizerEngine {
    override val state = MutableStateFlow<TtsState>(TtsState.Idle)
    override val events = MutableSharedFlow<TtsEvent>(extraBufferCapacity = 8)
    override val activeEngineName = MutableStateFlow("Stub TTS")
    val spoken = mutableListOf<String>()
    var stops = 0
    private var session = 0L

    override fun speak(text: String, speed: TtsSpeed) {
        speakTracked(text, speed)
    }

    override fun speakTracked(text: String, speed: TtsSpeed): Long {
        spoken += text
        session += 1
        return session
    }

    override fun stop() {
        stops += 1
    }

    override fun release() = Unit

    fun finishLine() {
        events.tryEmit(TtsEvent.Completed(session))
    }

    fun failLine(message: String = "No German voice") {
        events.tryEmit(TtsEvent.Failed(session, message))
    }
}

internal class StubStt : SpeechRecognizerEngine {
    override val state = MutableStateFlow<SttState>(SttState.Idle)
    override val activeEngineName = MutableStateFlow("Stub STT")
    var starts = 0
    var heard = ""

    override fun startListening() {
        starts += 1
        state.value = SttState.Listening()
    }

    override fun finishListening() {
        if (state.value is SttState.Listening) state.value = SttState.Result(heard)
    }

    override fun stopListening() {
        state.value = SttState.Idle
    }

    override fun reset() {
        state.value = SttState.Idle
    }

    override fun release() = Unit

    fun hearNothing() {
        state.value = SttState.Error("No speech was heard.")
    }
}

private class StubSounds : FeedbackSoundPlayer {
    val played = mutableListOf<FeedbackSound>()
    override fun play(sound: FeedbackSound) {
        played += sound
    }
}
