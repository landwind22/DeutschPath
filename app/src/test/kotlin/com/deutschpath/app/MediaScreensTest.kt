package com.deutschpath.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.MediaCodecInfo
import android.media.MediaCrypto
import android.media.MediaFormat
import android.os.Looper
import android.provider.Settings
import android.view.Surface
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
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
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
import com.deutschpath.core.speech.AUDIO_TAKEN_MESSAGE
import com.deutschpath.core.ui.theme.DeutschPathTheme
import java.io.IOException
import java.nio.ByteBuffer
import java.time.Duration
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.MediaCodecInfoBuilder
import org.robolectric.shadows.ShadowLog
import org.robolectric.shadows.ShadowMediaCodec
import org.robolectric.shadows.ShadowMediaCodecList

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
    private lateinit var buildAgain: () -> Unit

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
        buildAgain = { build(media, preferences, content, fontScale) }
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

    private fun comeBackAfterProcessDeath() {
        composeRule.runOnUiThread { viewModels.clear() }
        savedState = SavedStateHandle(savedState.keys().associateWith { savedState.get<Any?>(it) })
        buildAgain()
        rotate() // The screen starts from nothing too, so it has to load the content again.
    }

    private fun goHomeAndBack() {
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        composeRule.waitForIdle()
    }

    private fun scrollTo(matcher: SemanticsMatcher) {
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(matcher)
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

    private fun reachCompleteButton(media: Media) = when (media) {
        Media.STORY -> {
            tap("Berlin")
            tap("Kaffee")
            scrollTo(completeButton)
        }
        Media.RADIO -> {
            tap("Play Show")
            repeat(LINES) { finishLine() }
        }
        Media.VIDEO -> {
            tap("Play")
            playClipUntil("the video can be finished") { isShown(completeButton) }
        }
    }

    private fun tapComplete() = composeRule.onNode(completeButton).performClick()

    private fun isShown(matcher: SemanticsMatcher) = composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()

    /** Lets the clip run, and answers each quiz on the way. */
    private fun playClipUntil(what: String, isThere: () -> Boolean) = composeRule.waitUntil(what, WAIT_MS) {
        if (isShown(hasText("Checkpoint Quiz"))) {
            val answer = if (isShown(hasText("Where?"))) "Berlin" else "Kaffee"
            if (!isShown(hasText("Resume video"))) tap(answer)
            tap("Resume video")
        }
        // The clip runs on one clock, and the page looks at it on the other.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
        composeRule.mainClock.advanceTimeBy(200)
        isThere()
    }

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
        sounds.clear()
        tapComplete()

        composeRule.runOnUiThread { viewModels.clear() }
        composeRule.runOnUiThread { saving.complete(Unit) }
        composeRule.waitForIdle()

        assertEquals(listOf(Saved(media.id, media.xp)), progress.saved)
        assertEquals("The next screen does not get the chime", emptyList<FeedbackSound>(), sounds)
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

        comeBackAfterProcessDeath()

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
        val spokenBefore = voice.spoken.toList()
        tapComplete()
        start()

        composeRule.runOnUiThread { gate.complete(Unit) }
        waitForText("Gut gemacht! +${media.xp} XP")
        assertFalse("The voice talks over the result", voice.isSpeaking)
        assertEquals(spokenBefore, voice.spoken)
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
        scrollTo(hasContentDescription("Restart video"))
        composeRule.onNodeWithContentDescription("Restart video").performClick()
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
        reachCompleteButton(Media.RADIO)

        tapComplete()

        assertEquals(listOf(Saved("radio_1", 25, usedBlindListening = true)), progress.saved)
        assertTrue("The award is part of that save", progress.unlockedApart.isEmpty())
    }

    // What counts as played

    private fun nothingToFinishYet(media: Media, goal: String, goOn: String) {
        open(media)
        composeRule.onNodeWithText(goal).assertIsDisplayed()

        scrollTo(hasText(goOn))

        composeRule.onNodeWithText(goOn).assertIsDisplayed()
        composeRule.onAllNodes(hasText("XP)", substring = true)).assertCountEquals(0)
        composeRule.onAllNodesWithText("Finish", substring = true).assertCountEquals(0)
    }

    @Test
    fun `a show that was not played cannot be finished`() =
        nothingToFinishYet(Media.RADIO, "Listen to every line to earn 25 XP", "Keep listening")

    @Test
    fun `a video that was not played cannot be finished`() =
        nothingToFinishYet(Media.VIDEO, "Watch to the end to earn 30 XP", "Keep watching")

    @Test
    fun `a repeated show has to be played too`() {
        progress.completed.value = setOf("radio_1")
        nothingToFinishYet(Media.RADIO, "Listen to every line to earn 5 XP", "Keep listening")

        reachCompleteButton(Media.RADIO)

        composeRule.onNodeWithText("Finish (+5 XP)").assertIsDisplayed()
    }

    @Test
    fun `a repeated video has to be played too`() {
        progress.completed.value = setOf("video_1")
        nothingToFinishYet(Media.VIDEO, "Watch to the end to earn 5 XP", "Keep watching")

        reachCompleteButton(Media.VIDEO)

        composeRule.onNodeWithText("Finish (+5 XP)").assertIsDisplayed()
    }

    private fun assertGoal(text: String) {
        scrollTo(hasText(text))
        composeRule.onNodeWithText(text).assertIsDisplayed()
    }

    private fun assertNoFinish() = composeRule.onAllNodes(hasText("Finish", substring = true)).assertCountEquals(0)

    private fun assertFinishIsTheOnlyWayOn(media: Media) {
        composeRule.onNodeWithText("Finish (+${media.xp} XP)").assertIsDisplayed()
        scrollTo(hasText("Satz 3"))
        composeRule.onAllNodesWithText("Keep ", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("Finish without", substring = true).assertCountEquals(0)
    }

    @Test
    fun `a show can be finished once every line was heard`() {
        open(Media.RADIO, content = shortShow)
        tapButton("Play Show")
        assertGoal("Listen to every line to earn 25 XP")
        finishLine()
        assertGoal("1 of 3 lines heard")
        finishLine()
        assertGoal("2 of 3 lines heard")
        assertNoFinish()

        finishLine()

        assertGoal("All lines heard")
        assertFinishIsTheOnlyWayOn(Media.RADIO)
    }

    @Test
    fun `the bar of a show fills by the lines that were heard`() {
        open(Media.RADIO, content = shortShow)
        tap("Satz 3")
        assertEquals(0f, shownProgress(), 0.02f)

        finishLine()

        assertEquals(1f / 3, shownProgress(), 0.02f)
    }

    private fun shownProgress(): Float {
        composeRule.waitForIdle()
        return composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
            .fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
    }

    @Test
    fun `the lines of a show count in any order`() {
        open(Media.RADIO, content = shortShow)

        listOf("Satz 3", "Satz 1", "Satz 2").forEach {
            assertNoFinish()
            tap(it)
            finishLine()
        }

        assertFinishIsTheOnlyWayOn(Media.RADIO)
    }

    @Test
    fun `a line that was cut off does not count`() {
        open(Media.RADIO, content = shortShow)
        tapButton("Play Show")
        val cutOff = voice.session
        composeRule.onNodeWithContentDescription("Next line").performClick()
        endLine(cutOff)
        assertGoal("Listen to every line to earn 25 XP")

        tapButton("Play Show")
        tapButton("Pause Show")
        finishLine()
        assertGoal("Listen to every line to earn 25 XP")

        tapButton("Play Show")
        val failed = voice.session
        composeRule.runOnUiThread { voice.fail("No German voice") }
        endLine(failed)
        assertGoal("Listen to every line to earn 25 XP")
    }

    private fun endLine(session: Long) {
        composeRule.runOnUiThread { voice.events.tryEmit(TtsEvent.Completed(session)) }
        advance(500)
    }

    @Test
    fun `Keep listening plays from the first missing line`() {
        open(Media.RADIO)
        tap("Satz 1")
        finishLine()
        tap("Satz $LINES")
        finishLine()

        tap("Keep listening")

        composeRule.onNodeWithText("Pause Show").assertIsDisplayed()
        assertEquals("Satz 2", voice.spoken.last())
        finishLine()
        assertEquals("Satz 3", voice.spoken.last())
    }

    @Test
    fun `Keep listening starts a show that is at its end`() {
        open(Media.RADIO, content = shortShow)
        tapButton("Play Show")
        composeRule.onNodeWithContentDescription("Next line").performClick()
        finishLine()
        tap("Play Show")
        finishLine()
        finishLine()
        assertGoal("2 of 3 lines heard")

        tap("Keep listening")
        assertEquals("Satz 1", voice.spoken.last())
        finishLine()

        assertFinishIsTheOnlyWayOn(Media.RADIO)
    }

    @Test
    fun `Keep listening brings the player back into view with large text`() {
        open(Media.RADIO, content = shortShow, fontScale = 2f)
        tap("Satz 3")
        finishLine()

        tap("Keep listening")

        assertFullyOnScreen(composeRule.onNodeWithText("Pause Show"))
        composeRule.onNodeWithText("1 of 3 lines heard").assertIsDisplayed()
    }

    private fun keepListeningDoesNotCutOffTheMissingLine(start: String) {
        open(Media.RADIO, content = shortShow)
        tap(start)
        assertEquals(listOf("Satz 1"), voice.spoken)

        tap("Keep listening")

        assertEquals(listOf("Satz 1"), voice.spoken)
        finishLine()
        assertEquals(listOf("Satz 1", "Satz 2"), voice.spoken)
    }

    @Test
    fun `Keep listening lets the show read on`() = keepListeningDoesNotCutOffTheMissingLine("Play Show")

    @Test
    fun `Keep listening lets a tapped line end and goes on from there`() = keepListeningDoesNotCutOffTheMissingLine("Satz 1")

    @Test
    fun `heard lines survive a rotation and process death`() {
        open(Media.RADIO, content = shortShow)
        tap("Satz 1")
        finishLine()

        rotate()
        assertGoal("1 of 3 lines heard")
        comeBackAfterProcessDeath()
        assertGoal("1 of 3 lines heard")

        tap("Keep listening")
        assertEquals("Satz 2", voice.spoken.last())
        finishLine()
        finishLine()
        comeBackAfterProcessDeath()
        assertFinishIsTheOnlyWayOn(Media.RADIO)
    }

    @Test
    fun `a video can be finished once it ran`() {
        open(Media.VIDEO, content = plainClip)
        tap("Play")
        playClipUntil("the goal counts down") { isShown(hasText("0:07 left to watch")) }
        assertNoFinish()

        playClipUntil("the video can be finished") { isShown(completeButton) }

        assertGoal("Watched")
        assertFinishIsTheOnlyWayOn(Media.VIDEO)
    }

    private fun playToTheEnd() {
        if (!isShown(hasText("Pause"))) tap("Play")
        waitForText("Pause")
        playClipUntil("the clip has ended") { isShown(hasText("Play")) }
    }

    @Test
    fun `jumping to the last line does not fill what was skipped`() {
        open(Media.VIDEO, content = plainClip)
        tap("Satz 3")

        playToTheEnd()

        assertGoal("0:07 left to watch")
        assertNoFinish()
    }

    @Test
    fun `jumping while the clip runs does not fill what was skipped`() {
        open(Media.VIDEO, content = plainClip)
        tap("Play")
        playClipUntil("two seconds ran") { isShown(hasText("0:02 / 0:12")) }
        tap("Satz 3")

        playToTheEnd()

        assertGoal("0:05 left to watch")
        assertNoFinish()
    }

    @Test
    fun `Keep watching plays from the first missing second`() {
        open(Media.VIDEO, content = plainClip)
        tap("Satz 3")
        playToTheEnd()

        tap("Keep watching")

        composeRule.onNodeWithText("0:00 / 0:12").assertIsDisplayed()
        playClipUntil("the first line is read") { voice.spoken.last() == "Satz 1" }
        playClipUntil("the video can be finished") { isShown(completeButton) }
    }

    @Test
    fun `Keep watching lets a clip run on`() {
        open(Media.VIDEO, content = plainClip)
        tap("Play")
        playClipUntil("five seconds ran") { isShown(hasText("0:05 / 0:12")) }
        val spoken = voice.spoken.toList()

        tap("Keep watching")

        playClipUntil("the clip ran on") { isShown(hasText("0:06 / 0:12")) }
        assertEquals(spoken, voice.spoken)
        composeRule.onNodeWithText("Pause").assertIsDisplayed()
    }

    @Test
    fun `Keep watching goes back to a gap while the clip runs past it`() {
        open(Media.VIDEO, content = plainClip)
        tap("Play")
        playClipUntil("two seconds ran") { isShown(hasText("0:02 / 0:12")) }
        tap("Satz 3")
        playClipUntil("the clip ran on past the gap") { isShown(hasText("0:09 / 0:12")) }

        tap("Keep watching")

        composeRule.onNodeWithText("0:02 / 0:12").assertIsDisplayed()
    }

    @Test
    fun `what ran right before a jump counts`() {
        open(Media.VIDEO, content = plainClip)
        tap("Play")
        playClipUntil("two seconds ran") { isShown(hasText("0:02 / 0:12")) }
        scrollTo(hasText("Satz 3"))
        val leftBefore = secondsLeft()
        // The page looks at the clip on the clock of Compose. Holding it lets the clip run unseen.
        composeRule.mainClock.autoAdvance = false
        repeat(20) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
            Thread.sleep(20) // The player runs on its own thread.
        }

        composeRule.onNodeWithText("Satz 3").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.mainClock.autoAdvance = true

        val counted = leftBefore - secondsLeft()
        assertTrue("Only $counted of the four seconds count", counted >= 3)
    }

    private fun secondsLeft(): Int {
        composeRule.waitForIdle()
        val goal = composeRule.onNode(hasText(" left to watch", substring = true)).fetchSemanticsNode()
        return goal.config[SemanticsProperties.Text].first().text.substringBefore(' ').substringAfter(':').toInt()
    }

    @Test
    fun `Keep watching and Play lead to a quiz that is open`() {
        open(Media.VIDEO)
        tap("Play")
        waitForText("Checkpoint Quiz")

        listOf("Keep watching", "Play").forEach {
            tap(it)

            composeRule.onNodeWithText("Checkpoint Quiz").assertIsDisplayed()
            composeRule.onNodeWithText("Play").assertIsNotDisplayed()
        }
    }

    @Test
    fun `what was watched survives a rotation and process death`() {
        open(Media.VIDEO, content = plainClip)
        tap("Play")
        playClipUntil("five seconds ran") { isShown(hasText("0:06 left to watch")) }
        tap("Pause")

        rotate()
        assertGoal("0:06 left to watch")
        comeBackAfterProcessDeath()
        assertGoal("0:06 left to watch")

        tap("Play")
        playClipUntil("the video can be finished") { isShown(completeButton) }
        comeBackAfterProcessDeath()
        assertGoal("Watched")
        assertFinishIsTheOnlyWayOn(Media.VIDEO)
    }

    @Test
    fun `Restart keeps what was reached`() {
        open(Media.VIDEO, content = plainClip)
        reachCompleteButton(Media.VIDEO)

        scrollTo(hasContentDescription("Restart video"))
        composeRule.onNodeWithContentDescription("Restart video").performClick()
        waitForText("Pause")

        assertGoal("Watched")
        composeRule.onNode(completeButton).assertIsDisplayed()
    }

    // The way through when the phone cannot play it

    private fun openFailedShow(fontScale: Float = 1f) {
        open(Media.RADIO, content = shortShow, fontScale = fontScale)
        tap("Play Show")
        composeRule.runOnUiThread { voice.fail(NO_GERMAN_VOICE) }
        composeRule.waitForIdle()
    }

    private fun openFailedClip(content: CurriculumRepository = SampleContent(video = missingClip), fontScale: Float = 1f) {
        open(Media.VIDEO, content = content, fontScale = fontScale)
        waitForText("Finish without the clip")
    }

    @Test
    fun `a show that the phone cannot read is finished without sound for its full reward`() {
        open(Media.RADIO, content = shortShow)
        tapButton("Hide DE")
        tapButton("Play Show")
        composeRule.runOnUiThread { voice.fail("No German voice") }

        composeRule.onNodeWithText("No German voice").assertIsDisplayed()
        composeRule.onNodeWithText("Read the lines, then finish without sound.").assertIsDisplayed()
        composeRule.onNodeWithText("Finish without sound").assertHeightIsAtLeast(48.dp)
        tapButton("Finish without sound")

        composeRule.onNodeWithText("Gut gemacht! +25 XP").assertIsDisplayed()
        assertEquals("No Blind Listener without listening", listOf(Saved("radio_1", 25, usedBlindListening = false)), progress.saved)
    }

    @Test
    fun `a clip that the phone cannot play is finished without it for its full reward`() {
        openFailedClip()

        composeRule.onNodeWithText("This clip could not play", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Read the lines, then finish without the clip.").assertIsDisplayed()
        composeRule.onNodeWithText("Finish without the clip").assertHeightIsAtLeast(48.dp)
        tap("Finish without the clip")

        composeRule.onNodeWithText("Gut gemacht! +30 XP").assertIsDisplayed()
        assertEquals(listOf(Saved("video_1", 30)), progress.saved)
    }

    @Test
    fun `a voice that fails in a video is no way through`() {
        open(Media.VIDEO, content = plainClip)
        tap("Play")
        playClipUntil("the clip is being read out") { voice.isSpeaking }

        composeRule.runOnUiThread { voice.fail("No German voice") }

        composeRule.onNodeWithText("No German voice").assertIsDisplayed()
        assertNoFinish()
        playClipUntil("the video can be finished") { isShown(completeButton) }
    }

    /** Gives the phone a video decoder that fails for the first [failures] clips it is set up for, and counts those. */
    private fun addDecoder(failures: Int): () -> Int {
        var attempts = 0
        val capabilities = MediaCodecInfoBuilder.CodecCapabilitiesBuilder.newBuilder()
            .setMediaFormat(MediaFormat.createVideoFormat(MimeTypes.VIDEO_H264, 512, 288))
            .setColorFormats(intArrayOf(MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible))
            .setProfileLevels(emptyArray())
            .build()
        ShadowMediaCodecList.addCodec(
            MediaCodecInfoBuilder.newBuilder().setName(DECODER).setCapabilities(capabilities).build(),
        )
        val codec = object : ShadowMediaCodec.CodecConfig.Codec {
            override fun process(`in`: ByteBuffer, out: ByteBuffer) = Unit

            override fun onConfigured(format: MediaFormat, surface: Surface?, crypto: MediaCrypto?, flags: Int) {
                attempts += 1
                check(attempts > failures)
            }
        }
        ShadowMediaCodec.addDecoder(DECODER, ShadowMediaCodec.CodecConfig(1_000_000, 1_000_000, codec))
        MediaCodecUtil.clearDecoderInfoCache()
        return { attempts }
    }

    /** media3 remembers the decoders it found for as long as the tests run. */
    @After
    fun forgetDecoders() = MediaCodecUtil.clearDecoderInfoCache()

    @Test
    fun `a decoder that fails once is no way through a video`() {
        val attempts = addDecoder(failures = 1)
        open(Media.VIDEO, content = plainClip)

        playClipUntil("the clip was set up again") { attempts() == 2 }

        assertNoFinish()
        composeRule.onAllNodesWithText("This clip could not play", substring = true).assertCountEquals(0)
    }

    @Test
    fun `a clip that fails with the second decoder too opens the way through`() {
        val attempts = addDecoder(failures = 2)
        open(Media.VIDEO, content = plainClip)

        playClipUntil("the way through is open") { isShown(hasText("Finish without the clip")) }

        assertEquals(2, attempts())
    }

    @Test
    fun `a line that the voice never ends opens the way through and is read again`() {
        open(Media.RADIO, content = shortShow)
        tap("Play Show")
        finishLine()
        composeRule.runOnUiThread { voice.fail(VOICE_TIMED_OUT) }

        composeRule.onNodeWithText(VOICE_TIMED_OUT).assertIsDisplayed()
        composeRule.onNodeWithText("Finish without sound").assertIsDisplayed()
        tap("Keep listening")

        assertEquals(listOf("Satz 1", "Satz 2", "Satz 2"), voice.spoken)
    }

    @Test
    fun `the way through a show stays until every line was heard`() {
        openFailedShow()

        rotate()
        composeRule.onNodeWithText("Finish without sound").assertIsDisplayed()
        comeBackAfterProcessDeath()
        composeRule.onNodeWithText("Finish without sound").assertIsDisplayed()

        tap("Keep listening")
        finishLine()
        composeRule.onNodeWithText("Finish without sound").assertIsDisplayed()
        finishLine()
        finishLine()
        assertFinishIsTheOnlyWayOn(Media.RADIO)
    }

    @Test
    fun `another app that takes the sound is no way through a show`() {
        open(Media.RADIO, content = shortShow)
        tap("Play Show")
        finishLine()
        composeRule.runOnUiThread { voice.fail(AUDIO_TAKEN_MESSAGE) }

        composeRule.onNodeWithText(AUDIO_TAKEN_MESSAGE).assertIsDisplayed()
        composeRule.onAllNodesWithText("Finish without sound").assertCountEquals(0)
        assertGoal("1 of 3 lines heard")

        tap("Play Show")
        assertEquals("Satz 2", voice.spoken.last())
        composeRule.runOnUiThread { voice.fail(AUDIO_TAKEN_MESSAGE) }
        tap("Keep listening")
        assertEquals("Satz 2", voice.spoken.last())
        composeRule.onNodeWithText("Pause Show").assertIsDisplayed()
        composeRule.runOnUiThread { voice.fail(AUDIO_TAKEN_MESSAGE) }

        comeBackAfterProcessDeath()
        composeRule.onAllNodesWithText("Finish without sound").assertCountEquals(0)
        assertGoal("1 of 3 lines heard")
        tap("Keep listening")
        finishLine()
        finishLine()
        assertFinishIsTheOnlyWayOn(Media.RADIO)
    }

    @Test
    fun `the way through a failed show stays when another app takes the sound`() {
        openFailedShow()
        tap("Play Show")
        composeRule.runOnUiThread { voice.fail(AUDIO_TAKEN_MESSAGE) }

        composeRule.onNodeWithText(AUDIO_TAKEN_MESSAGE).assertIsDisplayed()
        composeRule.onNodeWithText("Finish without sound").assertIsDisplayed()
        comeBackAfterProcessDeath()
        composeRule.onNodeWithText("Finish without sound").assertIsDisplayed()
    }

    @Test
    fun `the way through a video stays until the clip ran`() {
        val clip = MutableStateFlow<VideoLesson?>(missingClip)
        openFailedClip(SampleContent(videos = clip))

        rotate()
        assertGoal("Finish without the clip")
        comeBackAfterProcessDeath()
        assertGoal("Finish without the clip")

        clip.value = plainVideo
        composeRule.waitForIdle()
        assertGoal("Finish without the clip")
        tap("Play")
        playClipUntil("the video can be finished") { isShown(completeButton) }
        scrollTo(hasText("Play") or hasText("Pause"))
        assertFinishIsTheOnlyWayOn(Media.VIDEO)
    }

    @Test
    fun `Keep watching tries a failed clip again`() {
        openFailedClip()
        fun failures() = ShadowLog.getLogsForTag("DeutschPath").count { "could not play" in it.msg }
        assertEquals(1, failures())

        tap("Keep watching")

        playClipUntil("the clip was tried again") { failures() == 2 }
        waitForText("Finish without the clip")
        composeRule.onNodeWithText("This clip could not play", substring = true).assertIsDisplayed()
    }

    private fun failedSaveCanBeTriedAgainBeside(button: String, saved: Saved) {
        progress.failures = 1
        composeRule.onNodeWithText(button).performScrollTo().performClick()

        val advice = hasText("Check that the phone has free storage", substring = true)
        assertFullyOnScreen(composeRule.onNode(advice))
        assertFullyOnScreen(composeRule.onNodeWithText(button))

        tapButton(button)
        assertEquals(listOf(saved), progress.saved)
    }

    @Test
    fun `an episode finished without sound can be saved again`() {
        openFailedShow(fontScale = 2f)
        failedSaveCanBeTriedAgainBeside("Finish without sound", Saved("radio_1", 25))
    }

    @Test
    fun `a video finished without its clip can be saved again`() {
        openFailedClip(fontScale = 2f)
        failedSaveCanBeTriedAgainBeside("Finish without the clip", Saved("video_1", 30))
    }

    // Reaching the goal

    private fun reachingTheGoalIsFeltAndAnnouncedOnce(media: Media, announcement: String) {
        open(media)
        val knownRegions = composeRule.onAllNodes(liveRegion).fetchSemanticsNodes().map { it.id }

        reachCompleteButton(media)

        val region = composeRule.onNode(liveRegion and hasContentDescription(announcement))
        assertTrue("The region is new", region.fetchSemanticsNode().id in knownRegions)
        assertTrue("The region has no size", region.fetchSemanticsNode().size.height > 0)
        assertEquals(1, haptics.count { it == HapticFeedbackType.SegmentTick })

        rotate()
        comeBackAfterProcessDeath()
        assertEquals(1, haptics.count { it == HapticFeedbackType.SegmentTick })
    }

    @Test
    fun `the last line of a show is felt and announced once`() =
        reachingTheGoalIsFeltAndAnnouncedOnce(Media.RADIO, "All lines heard. You can finish now.")

    @Test
    fun `the last second of a video is felt and announced once`() =
        reachingTheGoalIsFeltAndAnnouncedOnce(Media.VIDEO, "Watched. You can finish now.")

    @Test
    fun `reaching the goal does not vibrate with haptics off`() {
        open(Media.RADIO, UserPreferences(hapticsEnabled = false), shortShow)
        reachCompleteButton(Media.RADIO)
        assertTrue(haptics.isEmpty())
    }

    @Test
    fun `the Finish bar slides in, but not with reduced motion`() {
        fun firstTop(): Float {
            composeRule.mainClock.autoAdvance = false
            composeRule.runOnUiThread { voice.finishLine() }
            composeRule.mainClock.advanceTimeUntil { isShown(completeButton) }
            val top = composeRule.onNode(completeButton).fetchSemanticsNode().positionInRoot.y
            composeRule.mainClock.autoAdvance = true
            composeRule.waitForIdle()
            return top - composeRule.onNode(completeButton).fetchSemanticsNode().positionInRoot.y
        }
        open(Media.RADIO, content = shortShow)
        listOf("Satz 1", "Satz 2").forEach { tap(it); finishLine() }
        tap("Satz 3")
        assertTrue("It comes from below", firstTop() > 0f)

        startOver()
        reduceMotion()
        open(Media.RADIO, content = shortShow)
        listOf("Satz 1", "Satz 2").forEach { tap(it); finishLine() }
        tap("Satz 3")
        assertEquals(0f, firstTop(), 0.5f)
    }

    private fun reduceMotion() {
        Settings.Global.putFloat(composeRule.activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    // The result

    private fun finish(media: Media, preferences: UserPreferences = UserPreferences()) {
        open(media, preferences)
        reachCompleteButton(media)
        sounds.clear()
        haptics.clear()
        tapComplete()
        waitForText("Gut gemacht! +${media.xp} XP")
    }

    private fun resultIsCelebratedOnce(media: Media) {
        finish(media)
        assertEquals(listOf(FeedbackSound.LESSON_COMPLETE), sounds)
        assertEquals(listOf(HapticFeedbackType.Confirm), haptics)

        rotate()
        comeBackAfterProcessDeath()

        composeRule.onNodeWithText("Gut gemacht! +${media.xp} XP").assertIsDisplayed()
        assertEquals(listOf(FeedbackSound.LESSON_COMPLETE), sounds)
        assertEquals(listOf(HapticFeedbackType.Confirm), haptics)
    }

    @Test
    fun `a finished story is celebrated once`() = resultIsCelebratedOnce(Media.STORY)

    @Test
    fun `a finished show is celebrated once`() = resultIsCelebratedOnce(Media.RADIO)

    @Test
    fun `a finished video is celebrated once`() = resultIsCelebratedOnce(Media.VIDEO)

    @Test
    fun `the celebration follows both settings`() {
        Media.entries.forEach { media ->
            finish(media, UserPreferences(soundEffectsEnabled = false, hapticsEnabled = true))
            assertEquals(emptyList<FeedbackSound>(), sounds)
            assertEquals(listOf(HapticFeedbackType.Confirm), haptics)
            startOver()

            finish(media, UserPreferences(soundEffectsEnabled = true, hapticsEnabled = false))
            assertEquals(listOf(FeedbackSound.LESSON_COMPLETE), sounds)
            assertEquals(emptyList<HapticFeedbackType>(), haptics)
            startOver()
        }
    }

    private fun startOver() {
        composeRule.runOnUiThread {
            composeRule.activity.setContent {}
            viewModels.clear()
        }
        composeRule.waitForIdle()
        savedState = SavedStateHandle()
        progress.completed.value = emptySet()
    }

    @Test
    fun `a failed save gives no chime`() {
        progress.failures = 1
        open(Media.RADIO, content = shortShow)
        reachCompleteButton(Media.RADIO)
        tapComplete()
        assertEquals(emptyList<FeedbackSound>(), sounds)
    }

    /** The picture of the result page when it appears and [ms] later. */
    private fun resultMovesWithin(ms: Long): Boolean {
        open(Media.STORY)
        reachCompleteButton(Media.STORY)
        composeRule.mainClock.autoAdvance = false
        tapComplete()
        composeRule.mainClock.advanceTimeUntil { isShown(hasText("Gut gemacht!", substring = true)) }
        composeRule.mainClock.advanceTimeByFrame()
        val first = screenshot()
        composeRule.mainClock.advanceTimeBy(ms)
        return !first.sameAs(screenshot()).also { composeRule.mainClock.autoAdvance = true }
    }

    private fun screenshot(): Bitmap {
        lateinit var picture: Bitmap
        composeRule.runOnUiThread {
            val view = composeRule.activity.window.decorView
            picture = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(picture))
        }
        return picture
    }

    @Test
    fun `the result is celebrated with confetti`() = assertTrue(resultMovesWithin(300))

    @Test
    fun `nothing moves on the result with reduced motion`() {
        reduceMotion()
        assertFalse(resultMovesWithin(300))
    }

    // Large text on a phone held sideways

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun `the result can be read and closed with large text on a phone held sideways`() {
        open(Media.STORY, fontScale = 2f)
        reachCompleteButton(Media.STORY)
        tapComplete()

        assertFullyOnScreen(composeRule.onNodeWithText("Finish"))
        assertFullyOnScreen(composeRule.onNodeWithText("Gut gemacht! +25 XP").performScrollTo())
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun `a show can be finished with large text on a phone held sideways`() {
        open(Media.RADIO, content = shortShow, fontScale = 2f)
        scrollTo(hasText("Keep listening"))
        assertFullyOnScreen(composeRule.onNodeWithText("Keep listening"))
        progress.failures = 1
        reachCompleteButton(Media.RADIO)
        assertFullyOnScreen(composeRule.onNode(completeButton).performScrollTo())

        tapComplete()

        composeRule.onNodeWithText("Could not save this episode", substring = true).assertIsDisplayed()
        assertFullyOnScreen(composeRule.onNode(completeButton).performScrollTo())
        assertLinesKeepHalfOfTheWindow()
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun `a show without sound can be read and finished with large text on a phone held sideways`() {
        openFailedShow(fontScale = 2f)
        composeRule.onNodeWithText(NO_GERMAN_VOICE).assertIsDisplayed()

        assertFullyOnScreen(composeRule.onNodeWithText("Finish without sound").performScrollTo())
        assertLinesKeepHalfOfTheWindow()
        scrollTo(hasText("Satz 3"))
        composeRule.onNodeWithText("Satz 3").assertIsDisplayed()
    }

    private fun assertLinesKeepHalfOfTheWindow() {
        val screen = composeRule.onRoot().getUnclippedBoundsInRoot()
        val list = composeRule.onNode(hasScrollToNodeAction()).getUnclippedBoundsInRoot()
        assertTrue("The list ends at ${list.bottom} of ${screen.height}", list.bottom >= screen.height / 2 - 1.dp)
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun `a video can be finished with large text on a phone held sideways`() {
        open(Media.VIDEO, content = plainClip, fontScale = 2f)
        scrollTo(hasText("Keep watching"))
        assertFullyOnScreen(composeRule.onNodeWithText("Keep watching"))

        reachCompleteButton(Media.VIDEO)

        assertFullyOnScreen(composeRule.onNode(completeButton).performScrollTo())
        assertLinesKeepHalfOfTheWindow()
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
        scrollTo(hasText("Satz 1"))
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
    fun `after a rotation the page goes to the active line only while the show is playing`() {
        open(Media.RADIO)
        // The text itself, because the lower edge of its card is still on the screen.
        val firstLine = composeRule.onNodeWithText("Satz 1", useUnmergedTree = true)
        // The player card and the first line are above the second one.
        composeRule.onNode(hasScrollToNodeAction()).performScrollToIndex(2)
        firstLine.assertIsNotDisplayed()

        rotate()
        firstLine.assertIsNotDisplayed()

        composeRule.onNodeWithContentDescription("Play Show").performClick()
        rotate()
        firstLine.assertIsDisplayed()
    }

    @Test
    fun `a playing show stays in view when the phone is turned sideways`() {
        open(Media.RADIO)
        tapButton("Play Show")
        repeat(2) { finishLine() }
        val line = composeRule.onNodeWithText("Satz 3", useUnmergedTree = true).assertIsDisplayed()

        RuntimeEnvironment.setQualifiers("w891dp-h411dp-land")
        rotate()

        line.assertIsDisplayed()
        finishLine()
        composeRule.onNodeWithText("Satz 4", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `a playing show stays in view when its next line starts during the rotation`() {
        open(Media.RADIO)
        tapButton("Play Show")
        repeat(2) { finishLine() }

        RuntimeEnvironment.setQualifiers("w891dp-h411dp-land")
        composeRule.activityRule.scenario.recreate()
        finishLine()
        showPage()

        composeRule.onNodeWithText("Satz 4", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `a learner who scrolled away from a playing show stays there after a rotation`() {
        open(Media.RADIO)
        tapButton("Play Show")
        scrollTo(hasText("Satz $LINES"))

        rotate()

        composeRule.onNodeWithText("Satz $LINES").assertIsDisplayed()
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

    private fun assertFailedSaveIsAnnouncedOnce(save: SemanticsMatcher) {
        progress.failures = 1
        val button = composeRule.onNode(save)
        val knownRegions = composeRule.onAllNodes(liveRegion).fetchSemanticsNodes().map { it.id }

        button.performClick()

        val region = composeRule.onNode(liveRegion and hasText("free storage", substring = true))
        assertTrue("The region is new", region.fetchSemanticsNode().id in knownRegions)
        composeRule.onAllNodesWithText("free storage", substring = true).assertCountEquals(1)
    }

    @Test
    fun `a failed save is announced once`() {
        listOf(Media.RADIO, Media.VIDEO).forEach { media ->
            open(media)
            reachCompleteButton(media)
            assertFailedSaveIsAnnouncedOnce(completeButton)
        }
    }

    @Test
    fun `a failed save without the sound or the clip is announced once`() {
        openFailedShow()
        assertFailedSaveIsAnnouncedOnce(hasText("Finish without sound"))

        openFailedClip()
        assertFailedSaveIsAnnouncedOnce(hasText("Finish without the clip"))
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
        const val DECODER = "test.avc.decoder"
        const val VOICE_TIMED_OUT = "The voice could not play this. Tap again to retry."

        /** As long as the real one. */
        const val NO_GERMAN_VOICE = "This phone has no German voice yet. Add German in the text-to-speech settings of Android."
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

/** With the lines of the clips in the app, and no quiz. */
private val plainVideo = sampleVideo.copy(
    cues = (1..3).map { VideoCue((it - 1) * 4_000L, it * 4_000L, "Lukas", "Satz $it", "Sentence $it") },
    checkpoints = emptyList(),
)

private val plainClip = SampleContent(video = plainVideo)

/** As long as the shows of the app. */
private val shortShow = SampleContent(episode = sampleEpisode.copy(lines = sampleEpisode.lines.take(3)))

private val missingClip = plainVideo.copy(assetVideoFile = "not_there.mp4")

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
    private val episode: RadioEpisode = sampleEpisode,
    video: VideoLesson = sampleVideo,
    private val videos: Flow<VideoLesson?> = flowOf(video),
) : CurriculumRepository by FakeCurriculumRepo(Lesson("l1", "unit_1", "L1", LessonType.VOCABULARY, 1), emptyList()) {
    override fun observeStory(storyId: String): Flow<StoryDialogue?> = flowOf(story)
    override fun observeRadioEpisode(episodeId: String): Flow<RadioEpisode?> = flowOf(episode)
    override fun observeVideoLesson(videoId: String): Flow<VideoLesson?> = videos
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
    var session = 0L
        private set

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
