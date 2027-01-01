package com.deutschpath.app

import android.app.Application
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.deutschpath.app.navigation.TabLabel
import com.deutschpath.app.ui.path.PathScreen
import com.deutschpath.app.ui.path.PathUiState
import com.deutschpath.app.ui.path.PathViewModel
import com.deutschpath.app.ui.profile.LocalModelOperationsCoordinator
import com.deutschpath.app.ui.profile.ProfileRoute
import com.deutschpath.app.ui.profile.ProfileScreen
import com.deutschpath.app.ui.profile.ProfileUiState
import com.deutschpath.app.ui.profile.ProfileViewModel
import com.deutschpath.app.ui.review.ReviewRoute
import com.deutschpath.app.ui.review.ReviewViewModel
import com.deutschpath.core.domain.repository.ContentPackRepository
import com.deutschpath.core.domain.repository.CurriculumRepository
import com.deutschpath.core.domain.repository.LocalAiTutorEngine
import com.deutschpath.core.domain.repository.ProgressBackupRepository
import com.deutschpath.core.domain.repository.ProgressRepository
import com.deutschpath.core.domain.repository.RoadmapData
import com.deutschpath.core.domain.repository.SpeechRecognizerEngine
import com.deutschpath.core.domain.repository.SpeechSynthesizerEngine
import com.deutschpath.core.domain.repository.SrsRepository
import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.domain.repository.VoiceCallRepository
import com.deutschpath.core.domain.usecase.ComputeCefrEstimateUseCase
import com.deutschpath.core.domain.usecase.ComputeDailyQuestsUseCase
import com.deutschpath.core.domain.usecase.ExportBackupUseCase
import com.deutschpath.core.domain.usecase.GetDueReviewCardsUseCase
import com.deutschpath.core.domain.usecase.GetReviewAdviceUseCase
import com.deutschpath.core.domain.usecase.ImportBackupUseCase
import com.deutschpath.core.domain.usecase.SubmitSrsReviewUseCase
import com.deutschpath.core.model.Achievement
import com.deutschpath.core.model.AchievementId
import com.deutschpath.core.model.AiBackendType
import com.deutschpath.core.model.AiModelKind
import com.deutschpath.core.model.AiModelSpec
import com.deutschpath.core.model.BackupImport
import com.deutschpath.core.model.CefrLevel
import com.deutschpath.core.model.ContentPack
import com.deutschpath.core.model.DailyActivity
import com.deutschpath.core.model.DailyQuest
import com.deutschpath.core.model.DeutschPathBackup
import com.deutschpath.core.model.DeviceAiCapabilities
import com.deutschpath.core.model.GrammaticalGender
import com.deutschpath.core.model.LearnerMemoryFact
import com.deutschpath.core.model.LearningUnit
import com.deutschpath.core.model.Lesson
import com.deutschpath.core.model.LessonType
import com.deutschpath.core.model.ModelRamFit
import com.deutschpath.core.model.PackInstallState
import com.deutschpath.core.model.QuestKind
import com.deutschpath.core.model.ReviewRating
import com.deutschpath.core.model.Section
import com.deutschpath.core.model.SrsCard
import com.deutschpath.core.model.SttState
import com.deutschpath.core.model.TtsSpeed
import com.deutschpath.core.model.TtsState
import com.deutschpath.core.model.UserPreferences
import com.deutschpath.core.model.UserProgress
import com.deutschpath.core.model.VocabEntry
import com.deutschpath.core.ui.theme.DarkSemanticColors
import com.deutschpath.core.ui.theme.DeutschPathTheme
import com.deutschpath.core.ui.theme.LightSemanticColors
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.lang.reflect.Proxy
import java.time.LocalDate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Every item of the Profile and Path lists fits on this screen. */
private const val TALL = "w411dp-h4000dp"

/** What the learner sees on the four tabs when there is nothing left to do, something fails, or there is only one of a thing. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = TALL)
class ShellGapsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val app: Application get() = ApplicationProvider.getApplicationContext()

    // Path

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp")
    fun `a finished path offers the next pack at the top`() {
        var packs = 0
        var reviews = 0
        show {
            Path(finishedPath(packsLeft = 2), onOpenPacks = { packs++ }, onOpenReview = { reviews++ })
        }

        composeRule.onNodeWithText("Get the next pack").assertIsDisplayed().performClick()

        assertEquals(1 to 0, packs to reviews)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp")
    fun `a finished path with no pack left offers review`() {
        var reviews = 0
        show { Path(finishedPath(packsLeft = 0), onOpenReview = { reviews++ }) }

        composeRule.onNodeWithText("Review").assertIsDisplayed().performClick()

        assertEquals(1, reviews)
    }

    @Test
    fun `counts of one read as one`() {
        show {
            Path(
                pathState(unit(lessons = 1)).copy(
                    progress = UserProgress(totalXp = 100, heartsRemaining = 1),
                    preferences = UserPreferences(heartsEnabled = true),
                    availableOptionalPackCount = 1,
                ),
            )
        }

        composeRule.onNodeWithContentDescription("1 heart remaining").assertExists()
        composeRule.onNodeWithText("0 / 1 lesson complete").assertExists()
        composeRule.onNodeWithText("unit").assertExists()
        composeRule.onNodeWithText("Sections").assertDoesNotExist()
    }

    @Test
    fun `the roleplay stone does not claim it was never started`() {
        show { Path(pathState(unit().copy(roleplayId = "cafe")), onOpenRoleplay = {}) }

        composeRule.onNodeWithContentDescription("Unit 1 roleplay adventure").assert(hasStateDescription("Open"))
    }

    @Test
    fun `a finished roleplay says so on its stone`() {
        show { Path(roleplayState(isCompleted = true), onOpenRoleplay = {}) }

        composeRule.onNodeWithContentDescription("Unit 1 roleplay adventure").assert(hasStateDescription("Completed"))
    }

    @Test
    fun `the roleplay stone of a locked unit is locked`() {
        show { Path(roleplayState(isUnlocked = false), onOpenRoleplay = {}) }

        composeRule.onNodeWithContentDescription("Unit 1 roleplay adventure").assert(hasStateDescription("Locked"))
    }

    @Test
    @Config(sdk = [34], qualifiers = "w800dp-h2000dp")
    fun `the detail pane says where a roleplay stands`() {
        var state by mutableStateOf(roleplayState())
        show { Path(state, onOpenRoleplay = {}) }
        val button = composeRule.onNodeWithText("Roleplay")
        button.assert(hasStateDescription("Open"))

        state = roleplayState(isCompleted = true)
        button.assert(hasStateDescription("Completed"))

        state = roleplayState(isUnlocked = false)
        button.assert(hasStateDescription("Locked"))
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h4000dp")
    fun `the place on the main button is whole at twice the font size`() {
        show(fontScale = 2f) { Path(pathState(unit())) }
        val place = "Unit 1 · Lesson 1 of 2"
        val layouts = mutableListOf<TextLayoutResult>()

        composeRule.onNodeWithText(place, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }

        val layout = layouts.single()
        val widestLine = (0 until layout.lineCount).maxOf { layout.getLineRight(it) }
        assertTrue("$place is cut off at the side", widestLine <= layout.size.width)
        assertFalse("$place is cut off at the bottom", layout.didOverflowHeight)
        val line = composeRule.onNodeWithText(place, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val button = composeRule.onNodeWithText(place).getUnclippedBoundsInRoot()
        assertTrue("The line ends at ${line.bottom}, the button at ${button.bottom}", line.bottom < button.bottom)
    }

    @Test
    fun `daily quests is a heading`() {
        show { Path(pathState(unit()).copy(dailyQuests = listOf(quest()))) }

        composeRule.onNodeWithText("Daily Quests").assert(isHeading())
    }

    @Test
    fun `jump to section is a heading`() {
        val second = unit().copy(id = "unit_2", sectionId = "sec_2", orderIndex = 2, lessons = emptyList())
        show { Path(pathState(unit(), second)) }

        composeRule.onNodeWithText("Sections").performClick()

        composeRule.onNodeWithText("Jump to Section").assert(isHeading())
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h2000dp")
    fun `lab buttons sit beside the text at the normal font size`() {
        show { Path(pathState(unit()), onOpenLab = {}) }

        for ((title, button) in LABS) {
            val text = composeRule.onNodeWithText(title, useUnmergedTree = true).getUnclippedBoundsInRoot()
            val open = composeRule.onNodeWithText(button).getUnclippedBoundsInRoot()
            assertTrue("$button starts at ${open.left}, the text ends at ${text.right}", open.left >= text.right)
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h4000dp")
    fun `lab buttons go below the text at twice the font size`() {
        show(fontScale = 2f) { Path(pathState(unit()), onOpenLab = {}) }

        for ((title, button) in LABS) {
            val text = composeRule.onNodeWithText(title, useUnmergedTree = true).getUnclippedBoundsInRoot()
            val open = composeRule.onNodeWithText(button).getUnclippedBoundsInRoot()
            assertTrue("$button starts at ${open.top}, the title ends at ${text.bottom}", open.top >= text.bottom)
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h4000dp")
    fun `names stay in one piece at twice the font size`() {
        show(fontScale = 2f) {
            Column {
                Box(Modifier.width(90.dp)) { ProvideTextStyle(MaterialTheme.typography.labelMedium) { TabLabel("Practice") } }
                Path(pathState(unit()))
            }
        }

        for (name in listOf("Practice", "DeutschPath")) {
            val layouts = mutableListOf<TextLayoutResult>()
            composeRule.onNodeWithText(name).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            assertEquals(name, 1, layout.lineCount)
            assertTrue("$name is cut off", layout.size.width >= layout.multiParagraph.maxIntrinsicWidth)
        }
    }

    @Test
    fun `the start bubble bobs and then rests`() {
        composeRule.mainClock.autoAdvance = false
        show { Path(pathState(unit())) }
        fun top() = composeRule.onNodeWithText("START").getUnclippedBoundsInRoot().top

        composeRule.mainClock.advanceTimeBy(100L)
        val atStart = top()
        composeRule.mainClock.advanceTimeBy(800L)
        assertTrue("The bubble did not move", top() < atStart)

        composeRule.mainClock.advanceTimeBy(10_000L)
        val rested = top()
        composeRule.mainClock.advanceTimeBy(900L)
        assertEquals(rested, top())
    }

    @Test
    fun `a claimed reward is announced only once it is saved`() {
        show { Path(pathState(unit()).copy(dailyQuests = listOf(quest()))) }

        composeRule.onNodeWithContentDescription("Claim 15 XP").performClick()

        composeRule.onNodeWithText("15 XP claimed").assertDoesNotExist()
    }

    @Test
    fun `a saved reward is confirmed`() {
        val progress = object : ProgressRepository by FakeProgress() {
            override suspend fun claimDailyQuest(questId: String, rewardXp: Int, epochDay: Long) = true
        }
        val vm = PathViewModel(
            curriculumRepository = object : CurriculumRepository by FakeCurriculum() {
                override suspend fun ensureSeeded() = Unit
            },
            progressRepository = progress,
            srsRepository = FakeSrs(),
            preferencesRepository = FakePrefs(),
            computeCefrEstimate = ComputeCefrEstimateUseCase(),
            computeDailyQuests = ComputeDailyQuestsUseCase(),
        )
        show {
            PathScreen(
                state = pathState(unit()).copy(dailyQuests = listOf(quest())),
                onStartLesson = { _, _ -> },
                onOpenGuidebook = {},
                onOpenStory = {},
                onOpenProfile = {},
                onClaimQuest = vm::claimQuest,
                messages = vm.messages,
            )
        }

        composeRule.onNodeWithContentDescription("Claim 15 XP").performClick()

        waitFor(hasText("15 XP claimed"))
    }

    @Test
    fun `text on every section colour can be read`() {
        for (colors in listOf(LightSemanticColors, DarkSemanticColors)) {
            colors.sectionPalettes.forEach { (id, palette) ->
                listOf(
                    "accent on container" to (palette.accent to palette.container),
                    "text on accent" to (palette.onAccent to palette.accent),
                    "text on container" to (palette.onContainer to palette.container),
                ).forEach { (name, pair) ->
                    val (a, b) = pair.first.luminance() to pair.second.luminance()
                    val ratio = (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)
                    assertTrue("$id $name is $ratio:1", ratio >= 4.5f)
                }
            }
        }
    }

    // Profile

    @Test
    fun `a setting that could not be saved says so and works on the next try`() {
        val prefs = FakePrefs().apply { failing = true }
        val vm = profileViewModel(prefs = prefs)
        show { ProfileRoute(viewModel = vm) }

        composeRule.onNodeWithText("Sound Effects").performClick()
        waitFor(hasText("That was not saved.", substring = true))

        prefs.failing = false
        composeRule.onNodeWithText("Sound Effects").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Sound Effects").assertIsOff()
    }

    @Test
    fun `a failed export shows a plain sentence`() {
        val uri = Uri.parse("content://backups/full.json")
        shadowOf(app.contentResolver).registerOutputStreamSupplier(uri) {
            object : OutputStream() {
                override fun write(b: Int): Unit = throw IOException("write failed: ENOSPC")
            }
        }
        show(activityResult = uri) { ProfileRoute(viewModel = profileViewModel()) }

        composeRule.onNodeWithText("Export JSON").performClick()

        waitFor(hasText("The backup could not be confirmed.", substring = true))
        composeRule.onNodeWithText("ENOSPC", substring = true).assertDoesNotExist()
    }

    @Test
    fun `an export that was cut short is not called a success`() {
        val uri = Uri.parse("content://backups/cut.json")
        val written = ByteArrayOutputStream()
        shadowOf(app.contentResolver).registerOutputStreamSupplier(uri) { written }
        shadowOf(app.contentResolver).registerInputStreamSupplier(uri) { BACKUP_JSON.dropLast(3).byteInputStream() }
        show(activityResult = uri) { ProfileRoute(viewModel = profileViewModel()) }

        composeRule.onNodeWithText("Export JSON").performClick()

        waitFor(hasText("The backup could not be confirmed.", substring = true))
        composeRule.onNodeWithText("Exported DeutschPath backup", substring = true).assertDoesNotExist()
    }

    @Test
    fun `a restored backup with one lesson and one card says so`() {
        val uri = Uri.parse("content://backups/one.json")
        shadowOf(app.contentResolver).registerInputStreamSupplier(uri) { BACKUP_JSON.byteInputStream() }
        show(activityResult = uri) { ProfileRoute(viewModel = profileViewModel()) }

        composeRule.onNodeWithText("Import JSON").performClick()
        waitFor(hasText("Replace my current progress?"))
        composeRule.onNodeWithText("Replace").performClick()

        waitFor(hasText("Restored backup (1 lesson, 1 review card)."))
    }

    @Test
    fun `an import that restored only the progress says what is missing`() {
        val uri = Uri.parse("content://backups/one.json")
        shadowOf(app.contentResolver).registerInputStreamSupplier(uri) { BACKUP_JSON.byteInputStream() }
        val vm = profileViewModel(backups = FakeBackups(restoresAll = false))
        show(activityResult = uri) { ProfileRoute(viewModel = vm) }

        composeRule.onNodeWithText("Import JSON").performClick()
        waitFor(hasText("Replace my current progress?"))
        composeRule.onNodeWithText("Replace").performClick()

        waitFor(hasText("Your settings were not restored.", substring = true))
        composeRule.onNodeWithText("Some content packs were not installed.", substring = true).assertExists()
    }

    @Test
    fun `one remembered fact is kept until the learner confirms`() {
        val forgotten = mutableListOf<String>()
        show { Profile(ProfileUiState(memoryFacts = listOf(FACT)), onDeleteMemoryFact = { forgotten += it }) }
        val delete = "Delete memory: Favorite food"

        composeRule.onNodeWithContentDescription(delete).performClick()
        composeRule.onNodeWithText("Cancel").performClick()
        assertEquals(emptyList<String>(), forgotten)

        composeRule.onNodeWithContentDescription(delete).performClick()
        composeRule.onNodeWithText("Delete").performClick()
        assertEquals(listOf("m1"), forgotten)
    }

    @Test
    fun `an install that shows a percentage can be restarted`() {
        val installed = mutableListOf<String>()
        show {
            Profile(ProfileUiState(packs = listOf(pack(PackInstallState.DOWNLOADING))), onInstallPack = { installed += it })
        }

        composeRule.onNodeWithContentDescription("Restart installing Traveler Pack").performClick()

        assertEquals(listOf("pack_traveler"), installed)
    }

    @Test
    fun `profile has no abbreviations or raw keys`() {
        val model = AiModelSpec(
            id = "tiny",
            name = "TinyASR German",
            kind = AiModelKind.STT,
            quantization = "Q4",
            estimatedSizeMb = 36,
            estimatedPeakRamMb = 46,
            minRecommendedDeviceRamMb = 2048,
            notes = "Optional offline German STT with word timestamps.",
            isDownloaded = true,
        )
        show {
            Profile(
                ProfileUiState(
                    memoryFacts = listOf(FACT),
                    modelCatalog = listOf(model),
                    aiCapabilities = CAPABILITIES,
                ),
            )
        }

        for (word in listOf("STT", "TTS", "_", "AI Governor")) {
            composeRule.onAllNodes(hasText(word, substring = true)).assertCountEquals(0)
            composeRule.onAllNodes(hasContentDescription(word, substring = true)).assertCountEquals(0)
        }
    }

    @Test
    fun `a locked achievement is named as locked`() {
        show { Profile(ProfileUiState(achievements = listOf(Achievement(AchievementId.FIRST_LESSON)))) }

        composeRule.onNodeWithContentDescription("Locked").assertExists()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h700dp")
    fun `profile opens at the packs when the path asks for them`() {
        var shown = 0
        show {
            Profile(
                ProfileUiState(packs = listOf(pack(PackInstallState.AVAILABLE)), memoryFacts = List(12) { FACT.copy(id = "m$it") }),
                showPacks = true,
                onPacksShown = { shown++ },
            )
        }

        composeRule.onNodeWithText("Offline Content Packs").assertIsDisplayed()
        assertEquals(1, shown)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w800dp-h400dp")
    fun `a wide profile goes back to the packs when the path asks for them`() {
        var asked by mutableStateOf(false)
        show {
            Profile(
                ProfileUiState(packs = List(6) { pack(PackInstallState.AVAILABLE).copy(id = "pack_$it") }, achievements = emptyList()),
                showPacks = asked,
            )
        }
        val packsColumn = composeRule.onAllNodes(hasScrollAction())[1]
        packsColumn.performScrollToIndex(5)
        composeRule.onNodeWithText("Offline Content Packs").assertIsNotDisplayed()

        asked = true

        composeRule.onNodeWithText("Offline Content Packs").assertIsDisplayed()
    }

    // Review

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp")
    fun `a search with no hit says so and offers to show all genders`() {
        val vm = reviewViewModel(curriculum = FakeCurriculum(listOf(vocab("Kaffee"))))
        show { ReviewRoute(viewModel = vm) }
        waitFor(hasText("Dictionary (1)"))
        composeRule.onNodeWithText("Dictionary (1)").performClick()

        composeRule.onNode(hasSetTextAction()).performTextInput("xyz")
        waitFor(hasText("No word found for 'xyz'"))
        composeRule.onNodeWithText("Show all").assertDoesNotExist()

        composeRule.onNodeWithText("die").performClick()
        waitFor(hasText("Show all"))
        composeRule.onNodeWithText("Show all").performClick()
        composeRule.waitForIdle()
        assertEquals(null, vm.uiState.value.genderFilter)
    }

    @Test
    fun `a voice that cannot speak says so on review`() {
        val tts = FakeTts()
        val vm = reviewViewModel(tts = tts)
        show { ReviewRoute(viewModel = vm) }

        tts.state.value = TtsState.Error("No German voice is installed.")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("No German voice is installed.").assertDoesNotExist()

        composeRule.runOnIdle { vm.speak("der Kaffee") }
        waitFor(hasText("No German voice is installed."))
    }

    @Test
    fun `a card rated while the last one is still being saved is saved too`() {
        val srs = FakeSrs(card("Kaffee"), card("Tee"))
        val vm = reviewViewModel(srs = srs)
        show { ReviewRoute(viewModel = vm) }
        waitFor(hasText("0 / 2 reviewed"))

        srs.slowSave = CompletableDeferred()
        composeRule.runOnIdle {
            vm.rateCard(card("Kaffee"), ReviewRating.GOOD)
            vm.rateCard(card("Kaffee"), ReviewRating.GOOD)
            vm.rateCard(card("Tee"), ReviewRating.GOOD)
        }
        srs.slowSave?.complete(Unit)

        composeRule.waitUntil(5_000) { srs.saved.size == 2 }
        assertEquals(listOf(card("Kaffee").id, card("Tee").id), srs.saved)
    }

    @Test
    fun `a rated card cannot be rated again before its new schedule is known`() {
        val srs = FakeSrs(card("Kaffee"), card("Tee")).apply { isListSlow = true }
        val vm = reviewViewModel(srs = srs)
        show { ReviewRoute(viewModel = vm) }
        waitFor(hasText("0 / 2 reviewed"))

        composeRule.runOnIdle { vm.rateCard(card("Kaffee"), ReviewRating.GOOD) }
        composeRule.waitUntil(5_000) { srs.saved.size == 1 }
        waitFor(hasText("1 / 2 reviewed"))
        composeRule.onNodeWithText("Kaffee", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Tee", substring = true).assertIsDisplayed()
        composeRule.runOnIdle { vm.rateCard(card("Kaffee"), ReviewRating.GOOD) }
        composeRule.waitForIdle()
        assertEquals(listOf(card("Kaffee").id), srs.saved)

        composeRule.runOnIdle { srs.updateList() }
        composeRule.runOnIdle { vm.rateCard(card("Kaffee"), ReviewRating.GOOD) }
        composeRule.waitForIdle()
        assertEquals(listOf(card("Kaffee").id), srs.saved)
        composeRule.onNodeWithText("1 / 2 reviewed").assertIsDisplayed()
    }

    @Test
    fun `the last card rated Again waits for its new schedule and does not end the session`() {
        val srs = FakeSrs(card("Kaffee")).apply { isListSlow = true }
        val vm = reviewViewModel(srs = srs)
        show { ReviewRoute(viewModel = vm) }
        waitFor(hasText("0 / 1 reviewed"))

        composeRule.runOnIdle { vm.rateCard(card("Kaffee"), ReviewRating.AGAIN) }
        composeRule.waitUntil(5_000) { srs.saved.size == 1 }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("0 / 1 reviewed").assertIsDisplayed()
        composeRule.onNodeWithText("You reviewed", substring = true).assertDoesNotExist()

        composeRule.runOnIdle { srs.updateList() }
        waitFor(hasText("Kaffee", substring = true))
        val again = vm.uiState.value.dueCards.single()
        assertEquals(1, again.totalReviews)
        composeRule.runOnIdle { vm.rateCard(again, ReviewRating.GOOD) }
        composeRule.waitUntil(5_000) { srs.saved.size == 2 }
    }

    @Test
    fun `the session count and gender filter survive process death`() {
        val srs = FakeSrs(card("Kaffee"), card("Tee"), card("Saft"))
        val handle = SavedStateHandle()
        val first = reviewViewModel(srs = srs, handle = handle)
        var shown by mutableStateOf(first)
        show { ReviewRoute(viewModel = shown) }
        waitFor(hasText("0 / 3 reviewed"))
        composeRule.runOnIdle { first.updateGenderFilter(GrammaticalGender.DIE) }
        composeRule.runOnIdle { first.rateCard(card("Kaffee"), ReviewRating.GOOD) }
        waitFor(hasText("1 / 3 reviewed"))
        composeRule.runOnIdle { first.rateCard(card("Tee"), ReviewRating.GOOD) }
        waitFor(hasText("2 / 3 reviewed"))

        val restored = reviewViewModel(srs = srs, handle = handle)
        composeRule.runOnIdle { shown = restored }

        // Two cards done and one still due, as before the process died.
        waitFor(hasText("2 / 3 reviewed"))
        composeRule.waitUntil(timeoutMillis = 5_000L) { restored.uiState.value.genderFilter == GrammaticalGender.DIE }
    }

    // Helpers

    private fun show(fontScale: Float = 1f, activityResult: Any? = null, content: @Composable () -> Unit) {
        val results = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(
                    requestCode: Int,
                    contract: ActivityResultContract<I, O>,
                    input: I,
                    options: ActivityOptionsCompat?,
                ) {
                    dispatchResult(requestCode, activityResult)
                }
            }
        }
        composeRule.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(
                LocalDensity provides Density(density, fontScale),
                LocalActivityResultRegistryOwner provides results,
            ) {
                DeutschPathTheme { content() }
            }
        }
    }

    private fun waitFor(matcher: SemanticsMatcher) {
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun isHeading() = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)

    @Composable
    private fun Path(
        state: PathUiState,
        onOpenPacks: () -> Unit = {},
        onOpenReview: () -> Unit = {},
        onOpenRoleplay: ((String) -> Unit)? = null,
        onOpenLab: (() -> Unit)? = null,
    ) {
        PathScreen(
            state = state,
            onStartLesson = { _, _ -> },
            onOpenGuidebook = {},
            onOpenStory = {},
            onOpenProfile = {},
            onOpenRoleplay = onOpenRoleplay,
            onOpenAlphabetLab = onOpenLab,
            onOpenMasteryLab = onOpenLab,
            onOpenPacks = onOpenPacks,
            onOpenReview = onOpenReview,
        )
    }

    @Composable
    private fun Profile(
        state: ProfileUiState,
        onDeleteMemoryFact: (String) -> Unit = {},
        onInstallPack: (String) -> Unit = {},
        showPacks: Boolean = false,
        onPacksShown: () -> Unit = {},
    ) {
        ProfileScreen(
            state = state,
            onClearMemoryFacts = {},
            onDeleteMemoryFact = onDeleteMemoryFact,
            onInstallPack = onInstallPack,
            onRemovePack = {},
            onUnloadModel = {},
            onLaunchModelImport = { _, _ -> },
            onVerifyModel = {},
            onRemoveModel = {},
            onUpdatePreferences = {},
            onRefillHearts = {},
            onExportBackup = {},
            onImportBackup = {},
            onResetAllProgress = {},
            showPacks = showPacks,
            onPacksShown = onPacksShown,
        )
    }

    private fun unit(lessons: Int = 2, completed: Int = 0) = LearningUnit(
        id = "unit_1",
        sectionId = "sec_1",
        packId = "pack_a1_core",
        title = "Topic 1",
        titleGerman = "Thema 1",
        description = "",
        cefrLevel = CefrLevel.A1_INTRO,
        orderIndex = 1,
        iconKey = "star",
        objectives = emptyList(),
        isUnlocked = true,
        lessons = (1..lessons).map {
            Lesson("u1_l$it", "unit_1", "Lesson 1.$it", LessonType.VOCABULARY, orderIndex = it, isCompleted = it <= completed)
        },
    )

    private fun pathState(vararg units: LearningUnit) = PathUiState(
        isLoading = false,
        sections = units.map { it.sectionId }.distinct().mapIndexed { index, id ->
            Section(id, "Section ${index + 1}", "Basics", CefrLevel.A1_INTRO, index + 1)
        },
        units = units.toList(),
        progress = UserProgress(totalXp = 100),
        todayXp = 20,
    )

    private fun roleplayState(isCompleted: Boolean = false, isUnlocked: Boolean = true) =
        pathState(unit().copy(roleplayId = "cafe", isUnlocked = isUnlocked))
            .copy(completedRoleplayIds = if (isCompleted) setOf("cafe") else emptySet())

    private fun finishedPath(packsLeft: Int) =
        pathState(unit(completed = 2)).copy(availableOptionalPackCount = packsLeft)

    private fun quest() = DailyQuest("quest_1_xp", 1L, QuestKind.EARN_XP, "Earn 50 XP", "", current = 50, target = 50, rewardXp = 15)

    private fun pack(state: PackInstallState) = ContentPack(
        id = "pack_traveler",
        title = "Traveler Pack",
        description = "Units 9 to 11",
        cefrLevel = CefrLevel.A2,
        version = 1,
        assetFileName = "traveler.json",
        sizeKb = 10,
        isBundledCore = false,
        installState = state,
        progressPercent = 40,
    )

    private fun card(german: String) = SrsCard(
        id = "srs_$german",
        vocabId = german,
        unitId = "unit_1",
        frontGerman = "der $german",
        backEnglish = "a drink",
        ipa = "",
        article = GrammaticalGender.DER,
        exampleGerman = "",
        nextReviewEpochDay = LocalDate.now().toEpochDay(),
    )

    private fun vocab(german: String) = VocabEntry(
        id = german,
        unitId = "unit_1",
        german = german,
        article = GrammaticalGender.DER,
        english = "coffee",
        ipa = "",
        partOfSpeech = "noun",
        exampleGerman = "",
        exampleEnglish = "",
    )

    private fun reviewViewModel(
        srs: FakeSrs = FakeSrs(),
        curriculum: FakeCurriculum = FakeCurriculum(),
        tts: FakeTts = FakeTts(),
        handle: SavedStateHandle = SavedStateHandle(),
    ) = ReviewViewModel(
        getDueReviewCards = GetDueReviewCardsUseCase(srs),
        submitSrsReview = SubmitSrsReviewUseCase(srs, FakeProgress(srs)),
        curriculumRepository = curriculum,
        srsRepository = srs,
        preferencesRepository = FakePrefs(),
        getReviewAdvice = GetReviewAdviceUseCase(),
        ttsEngine = tts,
        savedState = handle,
    )

    private fun profileViewModel(
        prefs: FakePrefs = FakePrefs(),
        backups: FakeBackups = FakeBackups(),
    ): ProfileViewModel {
        val aiTutor = FakeAiTutor()
        return ProfileViewModel(
            curriculumRepository = FakeCurriculum(),
            progressRepository = FakeProgress(),
            srsRepository = FakeSrs(),
            packRepository = object : ContentPackRepository by stub<ContentPackRepository>() {
                override fun observePacks(): Flow<List<ContentPack>> = flowOf(emptyList())
            },
            preferencesRepository = prefs,
            voiceCallRepository = object : VoiceCallRepository by stub<VoiceCallRepository>() {
                override fun observeMemoryFacts(): Flow<List<LearnerMemoryFact>> = flowOf(emptyList())
            },
            aiTutorEngine = aiTutor,
            speechRecognizerEngine = object : SpeechRecognizerEngine by stub<SpeechRecognizerEngine>() {
                override val state = MutableStateFlow<SttState>(SttState.Idle)
                override val activeEngineName: StateFlow<String> = MutableStateFlow("Android Offline STT (de-DE)")
            },
            modelOpsCoordinator = LocalModelOperationsCoordinator.createForTest(aiTutor),
            studyReminderScheduler = stub(),
            computeCefrEstimate = ComputeCefrEstimateUseCase(),
            exportBackup = ExportBackupUseCase(backups),
            importBackup = ImportBackupUseCase(backups),
        )
    }

    private class FakePrefs : UserPreferencesRepository {
        private val preferences = MutableStateFlow(UserPreferences())
        var failing = false
        override fun observePreferences(): Flow<UserPreferences> = preferences
        override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
            if (failing) throw IOException("disk full")
            preferences.update(transform)
        }
    }

    private class FakeSrs(vararg initial: SrsCard) : SrsRepository by stub<SrsRepository>() {
        private val cards = MutableStateFlow(initial.toList())
        override fun observeDueCards(todayEpochDay: Long): Flow<List<SrsCard>> = cards
        override fun observeAllCards(): Flow<List<SrsCard>> = cards
        val saved = mutableListOf<String>()
        var slowSave: CompletableDeferred<Unit>? = null

        /** Saved, but the list of due cards does not show it yet. */
        private val staleCards = mutableListOf<SrsCard>()
        var isListSlow = false
        override suspend fun saveCard(card: SrsCard) {
            slowSave?.await()
            saved += card.id
            staleCards += card
            if (!isListSlow) updateList()
        }

        /** A card rated Again is due again, any other one is not. */
        fun updateList() {
            cards.update { all ->
                all.filterNot { old -> staleCards.any { it.id == old.id } } + staleCards.filter { it.intervalDays == 0 }
            }
            staleCards.clear()
        }
    }

    private class FakeCurriculum(
        private val vocab: List<VocabEntry> = emptyList(),
    ) : CurriculumRepository by stub<CurriculumRepository>() {
        override fun observeRoadmap(): Flow<RoadmapData> = flowOf(RoadmapData(emptyList(), emptyList(), emptyList()))
        override fun observeAllVocab(): Flow<List<VocabEntry>> = flowOf(vocab)
    }

    private class FakeProgress(private val srs: FakeSrs = FakeSrs()) : ProgressRepository by stub<ProgressRepository>() {
        override fun observeUserProgress(): Flow<UserProgress> = flowOf(UserProgress())
        override fun observeDailyActivities(): Flow<List<DailyActivity>> = flowOf(emptyList())
        override fun observeAchievements(): Flow<List<Achievement>> = flowOf(emptyList())
        override fun observeAllClaimedQuestIds(): Flow<Set<String>> = flowOf(emptySet())
        override fun observeCompletedStoryIds(): Flow<Set<String>> = flowOf(emptySet())
        override fun observeCompletedRadioIds(): Flow<Set<String>> = flowOf(emptySet())
        override fun observeCompletedVideoIds(): Flow<Set<String>> = flowOf(emptySet())
        override fun observeCompletedRoleplayIds(): Flow<Set<String>> = flowOf(emptySet())
        override suspend fun recordSrsReview(card: SrsCard, epochDay: Long, xpEarned: Int) = srs.saveCard(card)
    }

    private class FakeTts : SpeechSynthesizerEngine by stub<SpeechSynthesizerEngine>() {
        override val state = MutableStateFlow<TtsState>(TtsState.Idle)
        override fun speak(text: String, speed: TtsSpeed) = Unit
        override fun stop() = Unit
    }

    private class FakeAiTutor : LocalAiTutorEngine by stub<LocalAiTutorEngine>() {
        override val capabilities: StateFlow<DeviceAiCapabilities> = MutableStateFlow(CAPABILITIES)
        override val modelCatalog: StateFlow<List<AiModelSpec>> = MutableStateFlow(emptyList())
        override fun evaluateModelRamFit(modelId: String, capabilities: DeviceAiCapabilities?) = ModelRamFit(fits = true)
    }

    private class FakeBackups(private val restoresAll: Boolean = true) : ProgressBackupRepository by stub<ProgressBackupRepository>() {
        override suspend fun exportBackupJson(): String = BACKUP_JSON
        override suspend fun previewBackupJson(rawJson: String) = Result.success(
            com.deutschpath.core.model.BackupPreview(
                totalXp = 10, lessonsCompleted = 1, longestStreakDays = 1, srsCardCount = 1, exportedAtEpochMs = null,
            ),
        )

        override suspend fun importBackupJson(rawJson: String) = Result.success(
            BackupImport(
                DeutschPathBackup(
                    exportedAtEpochMs = 0L,
                    completedLessonIds = listOf("u1_l1"),
                    lessonBestScores = emptyMap(),
                    dailyActivities = emptyList(),
                    srsCards = listOf(
                        SrsCard(
                            id = "a", vocabId = "a", unitId = "unit_1", frontGerman = "der Tee", backEnglish = "tea", ipa = "",
                            article = GrammaticalGender.DER, exampleGerman = "", nextReviewEpochDay = 1L,
                        ),
                    ),
                    unlockedAchievements = emptyList(),
                    installedPackIds = emptyList(),
                    preferences = UserPreferences(),
                ),
                settingsRestored = restoresAll,
                packsRequested = restoresAll,
            ),
        )
    }

    private companion object {
        const val BACKUP_JSON = "{\"schemaVersion\":3}"
        val LABS = listOf(
            "A1.1 Das Alphabet · Phonics Lab" to "Open Lab",
            "Mastery Lab · B2–C1 & 90-Day Sprint" to "Open Mastery",
        )
        val FACT = LearnerMemoryFact("m1", "taste", "favorite_food", "Brot", "Ich esse gern Brot", 1L)
        val CAPABILITIES = DeviceAiCapabilities(
            totalRamMb = 6144,
            availableRamMb = 3072,
            safeModelBudgetMb = 1536,
            isLowRamDevice = false,
            aiCoreAvailable = false,
            activeBackend = AiBackendType.OFFLINE_RULE_BASED,
        )
    }
}

/** A dependency that the tested screen must not use: every call to it fails the test. */
private inline fun <reified T : Any> stub(): T = Proxy.newProxyInstance(
    T::class.java.classLoader,
    arrayOf<Class<*>>(T::class.java),
) { _, method, _ -> error("Unexpected call to ${T::class.java.simpleName}.${method.name}") } as T
