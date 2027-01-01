package com.deutschpath.app

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.deutschpath.app.LearningLoopViewModelTest.FakeCurriculumRepo
import com.deutschpath.app.LearningLoopViewModelTest.FakePrefsRepo
import com.deutschpath.app.LearningLoopViewModelTest.FakeProgressRepo
import com.deutschpath.app.ui.radio.RadioEpisodeRoute
import com.deutschpath.app.ui.radio.RadioEpisodeViewModel
import com.deutschpath.app.ui.story.StoryReaderRoute
import com.deutschpath.app.ui.story.StoryReaderViewModel
import com.deutschpath.app.ui.video.VideoLessonRoute
import com.deutschpath.app.ui.video.VideoLessonScreen
import com.deutschpath.app.ui.video.VideoLessonUiState
import com.deutschpath.app.ui.video.VideoLessonViewModel
import com.deutschpath.core.domain.repository.CurriculumRepository
import com.deutschpath.core.domain.repository.FeedbackSound
import com.deutschpath.core.domain.repository.FeedbackSoundPlayer
import com.deutschpath.core.domain.repository.ProgressRepository
import com.deutschpath.core.domain.repository.SpeechSynthesizerEngine
import com.deutschpath.core.model.AchievementId
import com.deutschpath.core.model.CefrLevel
import com.deutschpath.core.model.ComprehensionQuestion
import com.deutschpath.core.model.DialogueLine
import com.deutschpath.core.model.Lesson
import com.deutschpath.core.model.LessonType
import com.deutschpath.core.model.RadioEpisode
import com.deutschpath.core.model.RadioLine
import com.deutschpath.core.model.StoryDialogue
import com.deutschpath.core.model.TtsEvent
import com.deutschpath.core.model.TtsSpeed
import com.deutschpath.core.model.TtsState
import com.deutschpath.core.model.UserPreferences
import com.deutschpath.core.model.VideoCheckpoint
import com.deutschpath.core.model.VideoCue
import com.deutschpath.core.model.VideoLesson
import com.deutschpath.core.ui.theme.DeutschPathTheme
import java.io.IOException
import java.time.Duration
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Place, answer cues, reward and saving on the story, radio and video screens. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class MediaScreensTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val progress = RecordingProgress()
    private val voice = ScriptedVoice()
    private val sounds = mutableListOf<FeedbackSound>()
    private val haptics = mutableListOf<HapticFeedbackType>()
    private val viewModels = ViewModelStore()
    private var savedState = SavedStateHandle()
    private var left = false
    private lateinit var page: @Composable () -> Unit

    private enum class Media(val id: String, val xp: Int) { STORY("story_1", 25), RADIO("radio_1", 25), VIDEO("video_1", 30) }

    private fun open(
        media: Media,
        preferences: UserPreferences = UserPreferences(),
        content: CurriculumRepository = SampleContent(),
        fontScale: Float = 1f,
    ) {
        build(media, preferences, content, fontScale)
        showPage()
    }

    private fun build(
        media: Media,
        preferences: UserPreferences = UserPreferences(),
        content: CurriculumRepository = SampleContent(),
        fontScale: Float = 1f,
    ) {
        val prefs = FakePrefsRepo(preferences)
        val soundPlayer = object : FeedbackSoundPlayer {
            override fun play(sound: FeedbackSound) {
                sounds += sound
            }
        }
        val onBack = { left = true }
        val route: @Composable () -> Unit
        when (media) {
            Media.STORY -> {
                val vm = kept { StoryReaderViewModel(content, progress, prefs, voice, soundPlayer, savedState) }
                route = { StoryReaderRoute(media.id, onBack, vm) }
            }
            Media.RADIO -> {
                val vm = kept { RadioEpisodeViewModel(content, progress, voice, prefs, soundPlayer, savedState) }
                route = { RadioEpisodeRoute(media.id, onBack, vm) }
            }
            Media.VIDEO -> {
                val vm = kept { VideoLessonViewModel(content, progress, voice, prefs, soundPlayer, savedState) }
                route = { VideoLessonRoute(media.id, onBack, vm) }
            }
        }
        page = {
            CompositionLocalProvider(
                LocalHapticFeedback provides object : HapticFeedback {
                    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                        haptics += hapticFeedbackType
                    }
                },
                LocalDensity provides Density(LocalDensity.current.density, fontScale),
            ) {
                DeutschPathTheme { route() }
            }
        }
    }

    private fun showPage() {
        composeRule.runOnUiThread { composeRule.activity.setContent { page() } }
        composeRule.waitForIdle()
    }

    /** Outlives a rotation, as the ViewModels of the app do. */
    private inline fun <reified VM : ViewModel> kept(crossinline create: () -> VM): VM =
        ViewModelProvider.create(viewModels, viewModelFactory { initializer { create() } })[VM::class]

    private fun rotate() {
        composeRule.activityRule.scenario.recreate()
        showPage()
    }

    private fun goHomeAndBack() {
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        composeRule.waitForIdle()
    }

    private fun scrollTo(matcher: SemanticsMatcher) {
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(matcher)
    }

    private fun tap(text: String) {
        scrollTo(hasText(text))
        composeRule.onNodeWithText(text).performClick()
    }

    private fun tapButton(text: String) = composeRule.onNodeWithText(text).performClick()

    private fun waitForText(text: String) = composeRule.waitUntil("\"$text\" is shown", WAIT_MS) {
        composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }

    private fun assertFullyOnScreen(node: SemanticsNodeInteraction) {
        node.assertIsDisplayed()
        val bounds = node.getUnclippedBoundsInRoot()
        val screen = composeRule.onRoot().getUnclippedBoundsInRoot()
        assertTrue("$bounds is outside $screen", bounds.top >= screen.top && bounds.bottom <= screen.bottom)
    }

    private val completeButton = hasText("XP)", substring = true) and hasClickAction()

    private fun reachCompleteButton(media: Media) {
        if (media == Media.STORY) {
            tap("Berlin")
            tap("Kaffee")
        }
        scrollTo(completeButton)
    }

    private fun tapComplete() = composeRule.onNode(completeButton).performClick()

    // Saving

    private fun failedSaveSaysWhatToDo(media: Media) {
        progress.failures = 1
        open(media, fontScale = 2f)
        reachCompleteButton(media)

        tapComplete()

        val advice = hasText("Check that the phone has free storage", substring = true)
        assertFullyOnScreen(composeRule.onNode(advice))
        assertFullyOnScreen(composeRule.onNode(completeButton))
        composeRule.onAllNodesWithText("SQLITE", substring = true).assertCountEquals(0)
        assertFalse(left)

        tapComplete()

        composeRule.onAllNodes(advice).assertCountEquals(0)
        assertEquals(listOf(Saved(media.id, media.xp)), progress.saved)
    }

    @Test
    fun `a story that was not saved says what to do and can be saved again`() = failedSaveSaysWhatToDo(Media.STORY)

    @Test
    fun `an episode that was not saved says what to do and can be saved again`() = failedSaveSaysWhatToDo(Media.RADIO)

    @Test
    fun `a video that was not saved says what to do and can be saved again`() = failedSaveSaysWhatToDo(Media.VIDEO)

    private fun twoTapsSaveOnceAndShowTheXp(media: Media) {
        val saving = CompletableDeferred<Unit>().also { progress.gate = it }
        open(media)
        reachCompleteButton(media)

        tapComplete()
        tapComplete()
        composeRule.runOnUiThread { saving.complete(Unit) }

        composeRule.onNodeWithText("Gut gemacht! +${media.xp} XP").assertIsDisplayed()
        assertEquals(listOf(Saved(media.id, media.xp)), progress.saved)
        assertFalse(left)

        tapButton("Finish")
        assertTrue(left)
    }

    @Test
    fun `two taps save a story once and show its XP`() = twoTapsSaveOnceAndShowTheXp(Media.STORY)

    @Test
    fun `two taps save an episode once and show its XP`() = twoTapsSaveOnceAndShowTheXp(Media.RADIO)

    @Test
    fun `two taps save a video once and show its XP`() = twoTapsSaveOnceAndShowTheXp(Media.VIDEO)

    private fun isSavedAfterLeavingMeanwhile(media: Media) {
        val saving = CompletableDeferred<Unit>().also { progress.gate = it }
        open(media)
        reachCompleteButton(media)
        tapComplete()

        composeRule.runOnUiThread { viewModels.clear() }
        composeRule.runOnUiThread { saving.complete(Unit) }
        composeRule.waitForIdle()

        assertEquals(listOf(Saved(media.id, media.xp)), progress.saved)
    }

    @Test
    fun `a story is saved when the learner leaves meanwhile`() = isSavedAfterLeavingMeanwhile(Media.STORY)

    @Test
    fun `an episode is saved when the learner leaves meanwhile`() = isSavedAfterLeavingMeanwhile(Media.RADIO)

    @Test
    fun `a video is saved when the learner leaves meanwhile`() = isSavedAfterLeavingMeanwhile(Media.VIDEO)

    private fun resultPageComesBackAfterProcessDeath(media: Media) {
        open(media)
        reachCompleteButton(media)
        tapComplete()
        waitForText("Gut gemacht! +${media.xp} XP")

        composeRule.runOnUiThread { viewModels.clear() }
        savedState = SavedStateHandle(savedState.keys().associateWith { savedState.get<Any?>(it) })
        build(media)
        rotate() // The screen starts from nothing too, so it has to load the content again.

        composeRule.onNodeWithText("Gut gemacht! +${media.xp} XP").assertIsDisplayed()
        assertEquals(listOf(Saved(media.id, media.xp)), progress.saved)
    }

    @Test
    fun `the result of a story comes back when Android ended the app`() = resultPageComesBackAfterProcessDeath(Media.STORY)

    @Test
    fun `the result of an episode comes back when Android ended the app`() = resultPageComesBackAfterProcessDeath(Media.RADIO)

    @Test
    fun `the result of a video comes back when Android ended the app`() = resultPageComesBackAfterProcessDeath(Media.VIDEO)

    @Test
    fun `the voice does not talk over the result of a story`() {
        open(Media.STORY)
        tap("Berlin")
        tap("Kaffee")
        tap("Satz 1")
        assertTrue(voice.isSpeaking)
        scrollTo(completeButton)
        tapComplete()

        composeRule.onNodeWithText("Gut gemacht! +25 XP").assertIsDisplayed()
        assertFalse(voice.isSpeaking)
    }

    private fun nothingStartsBehindTheResult(media: Media, start: () -> Unit) {
        val gate = CompletableDeferred<Unit>().also { progress.gate = it }
        open(media)
        reachCompleteButton(media)
        tapComplete()
        start()

        composeRule.runOnUiThread { gate.complete(Unit) }
        waitForText("Gut gemacht! +${media.xp} XP")
        assertFalse("The voice talks over the result", voice.isSpeaking)
        assertEquals(emptyList<String>(), voice.spoken)
    }

    @Test
    fun `a line tapped while a story is being saved stays silent`() = nothingStartsBehindTheResult(Media.STORY) { tap("Satz 1") }

    @Test
    fun `a show cannot be started while its episode is being saved`() = nothingStartsBehindTheResult(Media.RADIO) {
        composeRule.onNodeWithContentDescription("Play Show").performClick()
        tap("Satz 1")
    }

    @Test
    fun `a clip started while its video is being saved stops at the result`() {
        val gate = CompletableDeferred<Unit>().also { progress.gate = it }
        open(Media.VIDEO, content = SampleContent(video = sampleVideo.copy(checkpoints = emptyList())))
        reachCompleteButton(Media.VIDEO)
        tapComplete()
        tap("Play")
        waitForText("Pause")
        composeRule.waitUntil("the clip is being read out", WAIT_MS) { voice.isSpeaking }

        composeRule.runOnUiThread { gate.complete(Unit) }
        waitForText("Gut gemacht! +30 XP")

        assertFalse("The voice talks over the result", voice.isSpeaking)
    }

    private fun resultShowsTheXpThatWasPaid(media: Media) {
        val gate = CompletableDeferred<Unit>().also { progress.gate = it }
        open(media)
        reachCompleteButton(media)
        tapComplete()

        // The save of an earlier visit ends first, so this one pays as a repeat.
        progress.completed.value = setOf(media.id)
        composeRule.runOnUiThread { gate.complete(Unit) }

        waitForText("Gut gemacht! +5 XP")
    }

    @Test
    fun `a story shows the XP that was paid when two saves overlap`() = resultShowsTheXpThatWasPaid(Media.STORY)

    @Test
    fun `an episode shows the XP that was paid when two saves overlap`() = resultShowsTheXpThatWasPaid(Media.RADIO)

    @Test
    fun `a video shows the XP that was paid when two saves overlap`() = resultShowsTheXpThatWasPaid(Media.VIDEO)

    private fun repeatShowsWhatARepeatPays(media: Media) {
        progress.completed.value = setOf(media.id)
        open(media)
        reachCompleteButton(media)

        tapComplete()

        composeRule.onNodeWithText("Gut gemacht! +5 XP").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Back").performClick()
        assertTrue(left)
    }

    @Test
    fun `a repeated story shows the XP of a repeat`() = repeatShowsWhatARepeatPays(Media.STORY)

    @Test
    fun `a repeated episode shows the XP of a repeat`() = repeatShowsWhatARepeatPays(Media.RADIO)

    @Test
    fun `a repeated video shows the XP of a repeat`() = repeatShowsWhatARepeatPays(Media.VIDEO)

    @Test
    fun `the reward stays on screen through a rotation and does not hold Back`() {
        open(Media.RADIO)
        reachCompleteButton(Media.RADIO)
        tapComplete()

        rotate()

        composeRule.onNodeWithText("Gut gemacht! +25 XP").assertIsDisplayed()
        assertFalse(composeRule.activity.onBackPressedDispatcher.hasEnabledCallbacks())
        assertEquals(1, progress.saved.size)
    }

    @Test
    fun `listening with the German hidden is saved together with the episode`() {
        open(Media.RADIO)
        tapButton("Hide DE")
        tapButton("Play Show")
        reachCompleteButton(Media.RADIO)

        tapComplete()

        assertEquals(listOf(Saved("radio_1", 25, usedBlindListening = true)), progress.saved)
        assertTrue("The award is part of that save", progress.unlockedApart.isEmpty())
    }

    // Answers

    private fun answerRightThenWrong(media: Media, preferences: UserPreferences) {
        open(media, preferences)
        if (media == Media.VIDEO) {
            tapButton("Play")
            waitForText("Checkpoint Quiz")
            tap("Berlin")
            tap("Resume video")
            waitForText("Drink?")
        } else {
            tap("Berlin")
        }
        tap("Tee")
    }

    private fun answersGiveTheirCues(media: Media) {
        answerRightThenWrong(media, UserPreferences(soundEffectsEnabled = true, hapticsEnabled = true))
        assertEquals(listOf(FeedbackSound.CORRECT, FeedbackSound.INCORRECT), sounds)
        assertEquals(listOf(HapticFeedbackType.Confirm, HapticFeedbackType.Reject), haptics)

        // Coming back to an answered question is not a new answer.
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Satz 1"))
        scrollTo(hasText("Tee"))
        composeRule.waitForIdle()
        assertEquals(2, sounds.size)
        assertEquals(2, haptics.size)
    }

    private fun answersRespectTheSettings(media: Media) {
        answerRightThenWrong(media, UserPreferences(soundEffectsEnabled = false, hapticsEnabled = true))
        assertTrue(sounds.isEmpty())
        assertEquals(2, haptics.size)
    }

    @Test
    fun `story answers give the cues for right and wrong`() = answersGiveTheirCues(Media.STORY)

    @Test
    fun `radio answers give the cues for right and wrong`() = answersGiveTheirCues(Media.RADIO)

    @Test
    fun `video answers give the cues for right and wrong`() = answersGiveTheirCues(Media.VIDEO)

    @Test
    fun `story answers are silent with sound effects off`() = answersRespectTheSettings(Media.STORY)

    @Test
    fun `radio answers are silent with sound effects off`() = answersRespectTheSettings(Media.RADIO)

    @Test
    fun `video answers are silent with sound effects off`() = answersRespectTheSettings(Media.VIDEO)

    @Test
    fun `answers do not vibrate with haptics off`() {
        answerRightThenWrong(Media.STORY, UserPreferences(soundEffectsEnabled = true, hapticsEnabled = false))
        assertTrue(haptics.isEmpty())
        assertEquals(2, sounds.size)
    }

    @Test
    fun `radio answers survive process death`() {
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            // A new ViewModel after the restoration, so the page starts without its episode, as after process death.
            val vm = remember { RadioEpisodeViewModel(SampleContent(), progress, voice, FakePrefsRepo(), NoSounds, savedState) }
            DeutschPathTheme { RadioEpisodeRoute("radio_1", onBack = {}, viewModel = vm) }
        }
        tap("Tee")

        restoration.emulateSavedInstanceStateRestore()

        scrollTo(hasText("Tee"))
        composeRule.onNodeWithText("Tee").assert(hasStateDescription("Your answer, incorrect"))
    }

    // Playing

    @Test
    fun `a show that was playing goes on after a rotation`() {
        open(Media.RADIO)
        tapButton("Play Show")

        rotate()

        composeRule.onNodeWithText("Pause Show").assertIsDisplayed()
        finishLine()
        assertEquals("Satz 2", voice.spoken.last())
    }

    @Test
    fun `a paused show stays paused after a rotation`() {
        open(Media.RADIO)
        tapButton("Play Show")
        tapButton("Pause Show")

        rotate()

        composeRule.onNodeWithText("Play Show").assertIsDisplayed()
        assertFalse(voice.isSpeaking)
    }

    @Test
    fun `a show can be paused while the page follows the lines`() {
        open(Media.RADIO)
        tapButton("Play Show")
        composeRule.onNodeWithContentDescription("Pause Show").assertDoesNotExist()

        repeat(10) { finishLine() }
        composeRule.onNodeWithText("Pause Show").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Pause Show").performClick()

        assertFalse(voice.isSpeaking)
        composeRule.onNodeWithContentDescription("Play Show").assertIsDisplayed()
    }

    @Test
    fun `a show stays paused after Home and back`() {
        open(Media.RADIO)
        tapButton("Play Show")

        goHomeAndBack()

        composeRule.onNodeWithText("Play Show").assertIsDisplayed()
        assertFalse(voice.isSpeaking)
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun `the controls of a video are on the screen of a phone held sideways`() {
        open(Media.VIDEO)

        assertFullyOnScreen(composeRule.onNodeWithText("Play"))
    }

    @Test
    fun `a video that was playing goes on after a rotation`() {
        open(Media.VIDEO, content = SampleContent(video = sampleVideo.copy(checkpoints = emptyList())))
        tapButton("Play")
        waitForText("Pause")

        rotate()

        waitForText("Pause")
    }

    @Test
    fun `a paused video stays paused after a rotation`() {
        open(Media.VIDEO, content = SampleContent(video = sampleVideo.copy(checkpoints = emptyList())))
        tapButton("Play")
        waitForText("Pause")
        tapButton("Pause")

        rotate()

        assertStaysPaused()
    }

    @Test
    fun `a video stays paused after Home and back`() {
        open(Media.VIDEO, content = SampleContent(video = sampleVideo.copy(checkpoints = emptyList())))
        tapButton("Play")
        waitForText("Pause")

        goHomeAndBack()

        assertStaysPaused()
    }

    @Test
    fun `a video left for Home stays paused when the phone turns before the learner is back`() {
        build(Media.VIDEO, content = SampleContent(video = sampleVideo.copy(checkpoints = emptyList())))
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent { page() }
        tapButton("Play")
        waitForText("Pause")

        composeRule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        restoration.emulateSavedInstanceStateRestore()
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)

        assertStaysPaused()
    }

    @Test
    fun `a video that has ended does not start again after a rotation`() {
        open(Media.VIDEO, content = SampleContent(video = sampleVideo.copy(checkpoints = emptyList())))
        tapButton("Play")
        waitForText("Pause")
        composeRule.waitUntil("the clip has ended", WAIT_MS) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
            composeRule.onAllNodesWithText("Play").fetchSemanticsNodes().isNotEmpty()
        }
        val spoken = voice.spoken.size

        rotate()

        assertStaysPaused()
        assertEquals(spoken, voice.spoken.size)
    }

    private fun assertStaysPaused() {
        repeat(20) {
            Thread.sleep(50) // The player prepares on its own thread.
            advance(100)
            composeRule.onNodeWithText("Play").assertIsDisplayed()
        }
    }

    private fun advance(ms: Long) {
        composeRule.runOnUiThread { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms)) }
        composeRule.waitForIdle()
    }

    private fun finishLine() {
        composeRule.runOnUiThread { voice.finishLine() }
        advance(500)
    }

    @Test
    fun `Play Show starts at the first line once the show has ended`() {
        open(Media.RADIO)
        tapButton("Play Show")
        repeat(LINES) { finishLine() }
        assertEquals("Satz $LINES", voice.spoken.last())

        tap("Play Show")

        assertEquals("Satz 1", voice.spoken.last())
        finishLine()
        assertEquals("Satz 2", voice.spoken.last())
    }

    @Test
    fun `Play Show goes on where it was paused`() {
        open(Media.RADIO)
        tapButton("Play Show")
        repeat(LINES - 1) { finishLine() }
        tap("Pause Show")

        tap("Play Show")

        assertEquals("Satz $LINES", voice.spoken.last())
    }

    // Screen reader

    @Test
    fun `the current radio line is marked in words`() {
        open(Media.RADIO)
        tapButton("Play Show")
        finishLine()

        composeRule.onNode(hasStateDescription("Current line")).assert(hasText("Sentence 2"))
    }

    @Test
    fun `the current subtitle is marked in words`() {
        showVideo { VideoLessonUiState(video = sampleVideo, positionMs = 2_500L) }

        scrollTo(hasText("Satz 2"))
        composeRule.onNode(hasStateDescription("Current line")).assert(hasText("Satz 2"))
    }

    private fun showVideo(state: () -> VideoLessonUiState) {
        page = {
            DeutschPathTheme {
                VideoLessonScreen(
                    state = state(),
                    videoSurface = {},
                    onBack = {},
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
        showPage()
    }

    private val liveRegion = SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)

    /** A screen reader announces a change in a region it already knows, so the region has to be there before the error. */
    private fun assertAnnouncedOnce(message: String, fail: () -> Unit) {
        val knownRegions = composeRule.onAllNodes(liveRegion).fetchSemanticsNodes().map { it.id }

        composeRule.runOnUiThread(fail)
        composeRule.waitForIdle()

        val region = composeRule.onNode(liveRegion and hasText(message, substring = true))
        region.assertIsDisplayed()
        assertTrue("The region is new", region.fetchSemanticsNode().id in knownRegions)
        composeRule.onAllNodesWithText(message, substring = true).assertCountEquals(1)
    }

    @Test
    fun `a failed voice is announced once on each screen`() {
        Media.entries.forEach { media ->
            open(media)
            if (media == Media.RADIO) tapButton("Play Show")
            assertAnnouncedOnce("No German voice") { voice.fail("No German voice") }
            composeRule.runOnUiThread { voice.stop() }
        }
    }

    @Test
    fun `a failed save is announced once`() {
        progress.failures = 1
        open(Media.RADIO)
        reachCompleteButton(Media.RADIO)
        val tapped = composeRule.onNode(completeButton)
        val knownRegions = composeRule.onAllNodes(liveRegion).fetchSemanticsNodes().map { it.id }

        tapped.performClick()

        val region = composeRule.onNode(liveRegion and hasText("free storage", substring = true))
        assertTrue("The region is new", region.fetchSemanticsNode().id in knownRegions)
        composeRule.onAllNodesWithText("free storage", substring = true).assertCountEquals(1)
    }

    @Test
    fun `a clip that cannot play is announced once, where the picture should be`() {
        var error by mutableStateOf<String?>(null)
        showVideo { VideoLessonUiState(video = sampleVideo, playerError = error) }

        assertAnnouncedOnce("This clip could not play") { error = "This clip could not play on your phone." }
    }

    // Wording

    @Test
    fun `a story with one question asks for one`() {
        open(Media.STORY, content = SampleContent(story = sampleStory.copy(questions = sampleStory.questions.take(1))))
        scrollTo(completeButton)
        composeRule.onNodeWithText("Answer the comprehension question to finish. 1 to go.").assertIsDisplayed()
    }

    private companion object {
        const val WAIT_MS = 15_000L
    }
}

private const val LINES = 12

private val questions = listOf(
    ComprehensionQuestion("Where?", listOf("Berlin", "Wien"), 0, "He says: aus Berlin."),
    ComprehensionQuestion("Drink?", listOf("Kaffee", "Tee"), 0, "He says: einen Kaffee."),
)

private val sampleStory = StoryDialogue(
    id = "story_1",
    unitId = "unit_1",
    titleGerman = "Im Treppenhaus",
    titleEnglish = "In the stairwell",
    setting = "Two neighbours meet",
    lines = (1..LINES).map { DialogueLine("Lukas", "Satz $it", "Sentence $it") },
    questions = questions,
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
    xpReward = 25,
    lines = (1..LINES).map { RadioLine("Anna", german = "Satz $it", english = "Sentence $it") },
    checkpoints = questions,
)

private val sampleVideo = VideoLesson(
    id = "video_1",
    unitId = "unit_1",
    titleGerman = "Hallo aus Berlin!",
    titleEnglish = "Hello from Berlin!",
    city = "Berlin",
    cefrLevel = CefrLevel.A1_INTRO,
    durationSeconds = 12,
    assetVideoFile = "vid_berlin_greetings.mp4",
    xpReward = 30,
    cues = (1..LINES).map { VideoCue((it - 1) * 2_000L, it * 2_000L, "Lukas", "Satz $it", "Sentence $it") },
    checkpoints = questions.map { VideoCheckpoint(0L, it.question, it.options, it.correctIndex, it.explanation) },
)

private data class Saved(val id: String, val xp: Int, val usedBlindListening: Boolean = false)

private class RecordingProgress : ProgressRepository by FakeProgressRepo() {
    val saved = mutableListOf<Saved>()
    val unlockedApart = mutableListOf<AchievementId>()
    val completed = MutableStateFlow<Set<String>>(emptySet())
    var failures = 0
    var gate: CompletableDeferred<Unit>? = null

    override fun observeCompletedStoryIds(): Flow<Set<String>> = completed
    override fun observeCompletedRadioIds(): Flow<Set<String>> = completed
    override fun observeCompletedVideoIds(): Flow<Set<String>> = completed

    override suspend fun recordStoryCompletion(storyId: String, xpEarned: Int, epochDay: Long) =
        save(Saved(storyId, xpEarned), ProgressRepository.REPLAY_STORY_XP)

    override suspend fun recordRadioCompletion(episodeId: String, xpEarned: Int, epochDay: Long, usedBlindListening: Boolean) =
        save(Saved(episodeId, xpEarned, usedBlindListening), ProgressRepository.REPLAY_MEDIA_XP)

    override suspend fun recordVideoCompletion(videoId: String, xpEarned: Int, epochDay: Long) =
        save(Saved(videoId, xpEarned), ProgressRepository.REPLAY_MEDIA_XP)

    override suspend fun unlockAchievement(id: AchievementId, epochDay: Long) {
        unlockedApart += id
    }

    private suspend fun save(completion: Saved, repeatXp: Int): Int {
        gate?.await()
        if (failures > 0) {
            failures -= 1
            throw IOException("disk I/O error (code 1546 SQLITE_IOERR_TRUNCATE)")
        }
        saved += completion
        val isRepeat = completion.id in completed.value
        completed.value += completion.id
        return if (isRepeat) repeatXp else completion.xp
    }
}

private class SampleContent(
    private val story: StoryDialogue = sampleStory,
    private val video: VideoLesson = sampleVideo,
) : CurriculumRepository by FakeCurriculumRepo(Lesson("l1", "unit_1", "L1", LessonType.VOCABULARY, 1), emptyList()) {
    override fun observeStory(storyId: String): Flow<StoryDialogue?> = flowOf(story)
    override fun observeRadioEpisode(episodeId: String): Flow<RadioEpisode?> = flowOf(sampleEpisode)
    override fun observeVideoLesson(videoId: String): Flow<VideoLesson?> = flowOf(video)
}

private object NoSounds : FeedbackSoundPlayer {
    override fun play(sound: FeedbackSound) = Unit
}

private class ScriptedVoice : SpeechSynthesizerEngine {
    override val state = MutableStateFlow<TtsState>(TtsState.Idle)
    override val events = MutableSharedFlow<TtsEvent>(extraBufferCapacity = 8)
    override val activeEngineName = MutableStateFlow("Scripted")
    val spoken = mutableListOf<String>()
    var isSpeaking = false
        private set
    private var session = 0L

    override fun speak(text: String, speed: TtsSpeed) {
        speakTracked(text, speed)
    }

    override fun speakTracked(text: String, speed: TtsSpeed): Long {
        spoken += text
        isSpeaking = true
        session += 1
        return session
    }

    override fun stop() {
        isSpeaking = false
        session += 1
        state.value = TtsState.Idle
    }

    override fun release() = Unit

    fun finishLine() {
        isSpeaking = false
        events.tryEmit(TtsEvent.Completed(session))
    }

    fun fail(message: String) {
        isSpeaking = false
        state.value = TtsState.Error(message)
        events.tryEmit(TtsEvent.Failed(session, message))
    }
}
