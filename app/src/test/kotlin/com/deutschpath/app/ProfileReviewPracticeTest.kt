package com.deutschpath.app

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.provider.Settings
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isOff
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import com.deutschpath.app.ui.alphabet.AlphabetLabRoute
import com.deutschpath.app.ui.alphabet.AlphabetLabScreen
import com.deutschpath.app.ui.alphabet.AlphabetLabUiState
import com.deutschpath.app.ui.alphabet.AlphabetLabViewModel
import com.deutschpath.app.ui.guidebook.UnitGuidebookRoute
import com.deutschpath.app.ui.guidebook.UnitGuidebookViewModel
import com.deutschpath.app.ui.mastery.MasteryLabRoute
import com.deutschpath.app.ui.mastery.MasteryLabScreen
import com.deutschpath.app.ui.mastery.MasteryLabUiState
import com.deutschpath.app.ui.mastery.MasteryLabViewModel
import com.deutschpath.app.ui.practice.PracticeRoute
import com.deutschpath.app.ui.practice.PracticeViewModel
import com.deutschpath.app.ui.profile.LocalModelOperationsCoordinator
import com.deutschpath.app.ui.profile.ProfileRoute
import com.deutschpath.app.ui.profile.ProfileScreen
import com.deutschpath.app.ui.profile.ProfileStatusEvent
import com.deutschpath.app.ui.profile.ProfileUiState
import com.deutschpath.app.ui.profile.ProfileViewModel
import com.deutschpath.app.ui.review.ReviewRoute
import com.deutschpath.app.ui.review.ReviewScreen
import com.deutschpath.app.ui.review.ReviewUiState
import com.deutschpath.app.ui.review.ReviewViewModel
import com.deutschpath.core.domain.repository.ContentPackRepository
import com.deutschpath.core.domain.repository.CurriculumRepository
import com.deutschpath.core.domain.repository.LocalAiTutorEngine
import com.deutschpath.core.domain.repository.LocalAudioShadowRecorder
import com.deutschpath.core.domain.repository.ProgressBackupRepository
import com.deutschpath.core.domain.repository.ProgressRepository
import com.deutschpath.core.domain.repository.RoadmapData
import com.deutschpath.core.domain.repository.SpeechRecognizerEngine
import com.deutschpath.core.domain.repository.SpeechSynthesizerEngine
import com.deutschpath.core.domain.repository.SrsRepository
import com.deutschpath.core.domain.repository.StudyReminderScheduler
import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.domain.repository.VoiceCallRepository
import com.deutschpath.core.domain.usecase.ComputeCefrEstimateUseCase
import com.deutschpath.core.domain.usecase.EvaluateSpeechAttemptUseCase
import com.deutschpath.core.domain.usecase.ExportBackupUseCase
import com.deutschpath.core.domain.usecase.GetDueReviewCardsUseCase
import com.deutschpath.core.domain.usecase.GetReviewAdviceUseCase
import com.deutschpath.core.domain.usecase.ImportBackupUseCase
import com.deutschpath.core.domain.usecase.SubmitSrsReviewUseCase
import com.deutschpath.core.model.Achievement
import com.deutschpath.core.model.AiBackendType
import com.deutschpath.core.model.AiModelKind
import com.deutschpath.core.model.AiModelSpec
import com.deutschpath.core.model.BackupImport
import com.deutschpath.core.model.BackupPreview
import com.deutschpath.core.model.CefrLevel
import com.deutschpath.core.model.ContentPack
import com.deutschpath.core.model.DailyActivity
import com.deutschpath.core.model.DeutschPathBackup
import com.deutschpath.core.model.DeviceAiCapabilities
import com.deutschpath.core.model.GrammarGuide
import com.deutschpath.core.model.GrammaticalGender
import com.deutschpath.core.model.LearnerMemoryFact
import com.deutschpath.core.model.LocalSttModelPaths
import com.deutschpath.core.model.ModelImportResult
import com.deutschpath.core.model.ModelRamFit
import com.deutschpath.core.model.PackInstallState
import com.deutschpath.core.model.RadioEpisode
import com.deutschpath.core.model.RoleplayScenario
import com.deutschpath.core.model.SrsCard
import com.deutschpath.core.model.StoryDialogue
import com.deutschpath.core.model.SttState
import com.deutschpath.core.model.TtsEvent
import com.deutschpath.core.model.TtsSpeed
import com.deutschpath.core.model.TtsState
import com.deutschpath.core.model.UserPreferences
import com.deutschpath.core.model.UserProgress
import com.deutschpath.core.model.VideoLesson
import com.deutschpath.core.model.VocabEntry
import com.deutschpath.core.ui.theme.DeutschPathTheme
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.lang.reflect.Proxy
import java.time.Duration
import java.time.LocalDate
import java.util.TimeZone
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private const val PHONE = "w411dp-h891dp"

/** Every item of the long Profile list fits on this screen, so a missing node is really missing. */
private const val TALL_PHONE = "w411dp-h4000dp"

private const val QUICK_PAIRS = 3_000

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = PHONE)
class ProfileReviewPracticeTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private val initialTimeZone = TimeZone.getDefault()

    @After
    fun restoreTimeZone() {
        TimeZone.setDefault(initialTimeZone)
    }

    // Profile

    @Test
    @Config(sdk = [34], qualifiers = TALL_PHONE)
    fun `importing a backup changes nothing until the learner confirms`() {
        val backups = FakeBackups()
        val vm = profileViewModel(backups = backups)
        val backupUri = Uri.parse("content://backups/my-backup.json")
        shadowOf(app.contentResolver).registerInputStreamSupplier(backupUri) { BACKUP_JSON.byteInputStream() }
        setRoute(activityResult = backupUri) { ProfileRoute(viewModel = vm) }

        composeRule.onNodeWithText("Import JSON").performClick()
        waitFor(hasText("Replace my current progress?"))
        composeRule.onNodeWithText("my-backup.json", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("In my-backup.json: 2 completed lessons, 340 XP", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("On this device now: 12 completed lessons", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()
        waitUntilGone(hasText("Replace my current progress?"))
        assertEquals(emptyList<String>(), backups.imported)

        composeRule.onNodeWithText("Import JSON").performClick()
        waitFor(hasText("Replace my current progress?"))
        composeRule.onNodeWithText("Replace").performClick()
        waitFor(hasText("Restored backup (2 lessons, 0 review cards)."))
        assertEquals(listOf(BACKUP_JSON), backups.imported)
    }

    @Test
    @Config(sdk = [34], qualifiers = TALL_PHONE)
    fun `a file that is not a backup is refused before anything is offered for replacement`() {
        val backups = FakeBackups()
        val vm = profileViewModel(backups = backups)
        val uri = Uri.parse("content://backups/holiday.json")
        shadowOf(app.contentResolver).registerInputStreamSupplier(uri) { "not a backup".byteInputStream() }
        setRoute(activityResult = uri) { ProfileRoute(viewModel = vm) }

        composeRule.onNodeWithText("Import JSON").performClick()
        waitFor(hasText("Import failed. Choose a DeutschPath backup file. Your progress did not change."))
        composeRule.onNodeWithText("Unexpected JSON token", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Replace my current progress?").assertDoesNotExist()
        assertEquals(emptyList<String>(), backups.imported)
    }

    @Test
    @Config(sdk = [34], qualifiers = TALL_PHONE)
    fun `exporting over a longer old backup leaves only the new one`() {
        val file = File.createTempFile("backup", ".json").apply { writeText("x".repeat(500)) }
        setRoute(activityResult = Uri.fromFile(file)) { ProfileRoute(viewModel = profileViewModel()) }

        composeRule.onNodeWithText("Export JSON").performClick()
        waitFor(hasText("Exported DeutschPath backup successfully."))

        assertEquals(BACKUP_JSON, file.readText())
    }

    @Test
    @Config(sdk = [34], qualifiers = TALL_PHONE)
    fun `clearing memories and removing a pack wait for confirmation`() {
        var clearCount = 0
        val removedPacks = mutableListOf<String>()
        composeRule.setContent {
            Profile(
                state = ProfileUiState(
                    memoryFacts = listOf(LearnerMemoryFact("m1", "profile", "city", "Berlin", "Ich wohne in Berlin", 1L)),
                    packs = listOf(
                        ContentPack(
                            id = "pack_traveler",
                            title = "Traveler Pack",
                            description = "Units 9 to 11",
                            cefrLevel = CefrLevel.A2,
                            version = 1,
                            assetFileName = "traveler.json",
                            sizeKb = 10,
                            isBundledCore = false,
                            installState = PackInstallState.INSTALLED,
                        ),
                    ),
                ),
                onClearMemoryFacts = { clearCount++ },
                onRemovePack = { removedPacks += it },
            )
        }

        composeRule.onNodeWithText("Clear All").performClick()
        composeRule.onNodeWithText("Cancel").performClick()
        assertEquals(0, clearCount)
        composeRule.onNodeWithText("Clear All").performClick()
        composeRule.onNodeWithText("Clear memories").performClick()
        assertEquals(1, clearCount)

        composeRule.onNodeWithContentDescription("Remove Traveler Pack").performClick()
        composeRule.onNodeWithText("Cancel").performClick()
        assertEquals(emptyList<String>(), removedPacks)
        composeRule.onNodeWithContentDescription("Remove Traveler Pack").performClick()
        composeRule.onNodeWithText("Remove pack").performClick()
        assertEquals(listOf("pack_traveler"), removedPacks)
    }

    @Test
    fun `a denied notification permission shows on screen with a way to the settings`() {
        val message = "Enable notification permission in Android settings to receive daily study reminders."
        var settingsOpened = 0
        val shown = mutableListOf<Long>()
        composeRule.setContent {
            Profile(
                state = ProfileUiState(status = ProfileStatusEvent(7L, message, offersNotificationSettings = true)),
                onOpenNotificationSettings = { settingsOpened++ },
                onStatusShown = { shown += it },
            )
        }

        composeRule.onNodeWithText(message).assertIsDisplayed()
        composeRule.onNodeWithText("Open settings").performClick()
        waitUntilGone(hasText(message))
        assertEquals(1, settingsOpened)
        assertEquals(listOf(7L), shown)
    }

    @Test
    @Config(sdk = [34], qualifiers = TALL_PHONE)
    fun `a reminder that Android blocks says so, leads to the settings and can still be turned off`() {
        val owner = ScreenOwner()
        val vm = profileViewModel(prefs = FakePrefs(UserPreferences(dailyReminderEnabled = true)))
        setRoute(owner) { ProfileRoute(viewModel = vm) }
        waitFor(hasText("Daily Offline Reminder") and isOn())

        composeRule.runOnUiThread { owner.leave() }
        shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(false)
        composeRule.runOnUiThread { owner.comeBack() }

        waitFor(hasText("Notifications are off in Android settings, so your reminder cannot reach you."))
        composeRule.onNodeWithText("Open settings").performClick()
        assertTrue(Settings.ACTION_APP_NOTIFICATION_SETTINGS in startedActions())

        composeRule.onNodeWithText("Daily Offline Reminder").assertIsOn().performClick()
        waitFor(hasText("Daily Offline Reminder") and isOff())
        composeRule.onNodeWithText("Notifications are off in Android settings, so your reminder cannot reach you.").assertDoesNotExist()
    }

    @Test
    @Config(sdk = [34], qualifiers = TALL_PHONE)
    fun `a reminder change that could not be saved says so`() {
        val prefs = FakePrefs(UserPreferences(dailyReminderEnabled = true))
        prefs.beforeUpdate = { throw IOException("disk full") }
        val vm = profileViewModel(prefs = prefs)
        setRoute { ProfileRoute(viewModel = vm) }

        composeRule.onNodeWithText("Daily Offline Reminder").performClick()
        waitFor(hasText("The reminder was not changed.", substring = true))
        composeRule.onNodeWithText("08:00").performClick()
        waitFor(hasText("The reminder time was not changed.", substring = true))
        composeRule.runOnUiThread { vm.onNotificationPermissionDenied() }
        waitFor(hasText("The reminder was not changed.", substring = true))
    }

    @Test
    fun `leaving profile stops neither a model import nor a new reminder time`() {
        val slowWork = CompletableDeferred<Unit>()
        val prefs = FakePrefs(UserPreferences(dailyReminderEnabled = true)).apply { beforeUpdate = { slowWork.await() } }
        val reminders = RecordingReminders()
        val aiTutor = FakeAiTutor(slowImport = slowWork)
        val vm = profileViewModel(prefs = prefs, reminders = reminders, aiTutor = aiTutor)
        val store = ViewModelStore().apply { put("profile", vm) }

        composeRule.runOnUiThread {
            vm.importModelFromUri("llama32_1b_q4", Uri.parse("content://models/llama.gguf"))
            vm.setDailyReminderHour(8)
            store.clear()
        }
        slowWork.complete(Unit)

        composeRule.waitUntil(timeoutMillis = 5_000L) { aiTutor.imported.isNotEmpty() && reminders.scheduledHours.isNotEmpty() }
        assertEquals(listOf("llama32_1b_q4"), aiTutor.imported)
        assertEquals(listOf(8), reminders.scheduledHours)
    }

    @Test
    @Config(sdk = [34], qualifiers = TALL_PHONE)
    fun `the last of two quick reminder times is the one that stays`() {
        val firstSave = CompletableDeferred<Unit>()
        val prefs = FakePrefs(UserPreferences(dailyReminderEnabled = true))
        prefs.beforeUpdate = {
            prefs.beforeUpdate = {}
            firstSave.await()
        }
        val reminders = RecordingReminders()
        setRoute { ProfileRoute(viewModel = profileViewModel(prefs = prefs, reminders = reminders)) }

        composeRule.onNodeWithText("08:00").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000L) { prefs.updateCount == 1 }
        composeRule.onNodeWithText("20:00").performClick()
        composeRule.waitForIdle()
        firstSave.complete(Unit)

        waitFor(hasText("Daily offline reminder updated to 20:00."))
        assertEquals(listOf(8, 20), reminders.scheduledHours)
    }

    /** The older message came last only when the second save ended within microseconds, so it takes many pairs to see it. */
    @Test
    fun `the message about the last of two quick reminder times always comes last`() {
        val vm = profileViewModel(prefs = FakePrefs(UserPreferences(dailyReminderEnabled = true)))
        val store = ViewModelStore().apply { put("profile", vm) }
        vm.viewModelScope.launch { vm.uiState.collect {} }

        val lastMessages = (1..QUICK_PAIRS).map { pair ->
            vm.setDailyReminderHour(8)
            vm.setDailyReminderHour(20)
            val deadline = System.nanoTime() + 15_000_000_000L
            while (vm.uiState.value.status?.seq != pair * 2L) {
                check(System.nanoTime() < deadline) { "Pair $pair was not saved" }
                shadowOf(Looper.getMainLooper()).idle()
            }
            vm.uiState.value.status?.message
        }
        store.clear()

        assertEquals(mapOf("Daily offline reminder updated to 20:00." to QUICK_PAIRS), lastMessages.groupingBy { it }.eachCount())
    }

    @Test
    @Config(sdk = [34], qualifiers = TALL_PHONE)
    fun `a profile that stays open moves on to the new day`() {
        // The second zone is 26 hours ahead of the first, so its date is always a later one.
        val earlierDate = TimeZone.getTimeZone("Etc/GMT+12")
        val laterDate = TimeZone.getTimeZone("Pacific/Kiritimati")
        TimeZone.setDefault(earlierDate)
        val owner = ScreenOwner()
        val vm = profileViewModel(
            activities = listOf(DailyActivity(LocalDate.now().toEpochDay(), xpEarned = 30, lessonsCompleted = 1, reviewsCompleted = 0)),
        )
        setRoute(owner) { ProfileRoute(viewModel = vm) }
        waitFor(hasText("Today: 30 / 50 XP", substring = true))

        TimeZone.setDefault(laterDate)
        composeRule.mainClock.advanceTimeBy(Duration.ofDays(1L).toMillis(), ignoreFrameDuration = true)
        waitFor(hasText("Today: 0 / 50 XP", substring = true))

        TimeZone.setDefault(earlierDate)
        app.sendBroadcast(Intent(Intent.ACTION_TIMEZONE_CHANGED))
        waitFor(hasText("Today: 30 / 50 XP", substring = true))

        composeRule.runOnUiThread { owner.leave() }
        TimeZone.setDefault(laterDate)
        composeRule.runOnUiThread { owner.comeBack() }
        waitFor(hasText("Today: 0 / 50 XP", substring = true))
    }

    @Test
    @Config(sdk = [34], qualifiers = TALL_PHONE)
    fun `model catalog offers imports only for files the app can load`() {
        val unusedSlot = AiModelSpec(
            id = "gemma4_e2b_q4",
            name = "Gemma 4 E2B",
            kind = AiModelKind.LLM,
            quantization = "Q4",
            estimatedSizeMb = 1480,
            estimatedPeakRamMb = 1850,
            minRecommendedDeviceRamMb = 6144,
            notes = "Balanced offline LLM.",
            acceptedExtensions = listOf("litertlm"),
        )
        val removed = mutableListOf<String>()
        composeRule.setContent {
            Profile(
                state = ProfileUiState(
                    modelCatalog = listOf(
                        unusedSlot,
                        unusedSlot.copy(id = "llama32_1b_q4", name = "Llama 3.2 1B", isDownloaded = true),
                        unusedSlot.copy(id = LocalSttModelPaths.TINY_ASR_MODEL_ID, name = "TinyASR German", kind = AiModelKind.STT),
                    ),
                ),
                onRemoveModel = { removed += it },
            )
        }

        composeRule.onNodeWithText("Gemma 4 E2B (Q4)").assertDoesNotExist()
        composeRule.onNodeWithText("LiteRT Local Model").assertDoesNotExist()
        composeRule.onNodeWithText("TinyASR German (Q4)").assertIsDisplayed()
        composeRule.onAllNodesWithText("Import File").assertCountEquals(1)

        composeRule.onNodeWithText("Llama 3.2 1B (Q4)").assertIsDisplayed()
        composeRule.onNodeWithText("Replace").assertDoesNotExist()
        composeRule.onNodeWithText("Remove").performClick()
        composeRule.onNode(hasText("Remove") and hasAnyAncestor(isDialog())).performClick()
        assertEquals(listOf("llama32_1b_q4"), removed)
    }

    @Test
    @Config(sdk = [34], qualifiers = TALL_PHONE)
    fun `sound effects can be switched off`() {
        var preferences by mutableStateOf(UserPreferences())
        composeRule.setContent {
            Profile(
                state = ProfileUiState(preferences = preferences),
                onUpdatePreferences = { transform -> preferences = transform(preferences) },
            )
        }

        composeRule.onNodeWithText("Sound Effects").assertIsOn().performClick()
        composeRule.onNodeWithText("Sound Effects").assertIsOff()
        assertEquals(UserPreferences(soundEffectsEnabled = false), preferences)
    }

    // Review

    @Test
    fun `review tells loading, no cards yet, and all caught up apart`() {
        var state by mutableStateOf(ReviewUiState(isLoading = true))
        composeRule.setContent {
            DeutschPathTheme {
                ReviewScreen(
                    state = state,
                    previewIntervals = { emptyMap() },
                    onUpdateQuery = {},
                    onUpdateGenderFilter = {},
                    onRateCard = { _, _ -> },
                    onAddToSrs = {},
                    onSpeak = {},
                )
            }
        }
        composeRule.onNodeWithText("Loading your cards...").assertIsDisplayed()
        composeRule.onNodeWithText("All caught up for today!").assertDoesNotExist()

        state = ReviewUiState()
        composeRule.onNodeWithText("No review cards yet").assertIsDisplayed()
        composeRule.onNodeWithText("Finish a lesson to add your first cards", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("All caught up for today!").assertDoesNotExist()

        state = ReviewUiState(srsVocabIds = setOf("v1"))
        composeRule.onNodeWithText("All caught up for today!").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w800dp-h330dp-land")
    fun `a card can be answered and rated without scrolling on a phone held sideways`() {
        val today = LocalDate.now().toEpochDay()
        val vm = reviewViewModel(srs = FakeSrs(srsCard("Kaffee", dueOn = today)))
        setRoute { ReviewRoute(viewModel = vm) }
        waitFor(hasText("0 / 1 reviewed"))

        composeRule.onNodeWithText("der Kaffee").assertIsDisplayed()
        composeRule.onNodeWithText("Show answer").assertIsDisplayed().performClick()

        for (text in listOf("a drink", "Again", "Easy")) composeRule.onNodeWithText(text).assertIsDisplayed()
    }

    // The window is as high as the page beside the navigation rail and under the status bar.
    @Test
    @Config(sdk = [34], qualifiers = "w800dp-h242dp-land")
    fun `a card shows its whole word and its button on a phone held sideways`() {
        val today = LocalDate.now().toEpochDay()
        val vm = reviewViewModel(srs = FakeSrs(srsCard("Kaffee", dueOn = today), srsCard("Tee", dueOn = today)))
        var fontScale by mutableStateOf(1f)
        setRoute {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                key(fontScale) { ReviewRoute(viewModel = vm) }
            }
        }
        waitFor(hasText("Show answer"))

        for (scale in listOf(1f, 1.3f, 2f)) {
            fontScale = scale
            composeRule.waitForIdle()
            val word = composeRule.onNodeWithText("der Kaffee", useUnmergedTree = true)
            assertEquals("The word is cut off at $scale", word.getUnclippedBoundsInRoot(), word.getBoundsInRoot())
            val button = composeRule.onNodeWithText("Show answer").assertIsDisplayed()
            if (scale < 2f) assertEquals("The button is cut off at $scale", button.getUnclippedBoundsInRoot(), button.getBoundsInRoot())
        }
    }

    @Test
    fun `a forgotten card returns after the others and counts once it is known`() {
        val today = LocalDate.now().toEpochDay()
        val vm = reviewViewModel(srs = FakeSrs(srsCard("Kaffee", dueOn = today), srsCard("Tee", dueOn = today)))
        assertTrue("Cards are unknown before the first load", vm.uiState.value.isLoading)
        setRoute { ReviewRoute(viewModel = vm) }

        waitFor(hasText("0 / 2 reviewed"))
        rateCurrentCard("Again")
        waitFor(hasText("Tee", substring = true))
        composeRule.onNodeWithText("0 / 2 reviewed").assertExists()
        rateCurrentCard("Good")
        waitFor(hasText("1 / 2 reviewed"))
        waitFor(hasText("Kaffee", substring = true))
        rateCurrentCard("Good")
        waitFor(hasText("2 / 2 reviewed"))
        waitFor(hasText("You reviewed 2 cards", substring = true))
    }

    @Test
    fun `a rating that could not be saved keeps the card and says so`() {
        val today = LocalDate.now().toEpochDay()
        val srs = FakeSrs(srsCard("Kaffee", dueOn = today)).apply { failing = true }
        setRoute { ReviewRoute(viewModel = reviewViewModel(srs = srs)) }

        rateCurrentCard("Good")
        waitFor(hasText("This rating was not saved.", substring = true))
        composeRule.onNodeWithText("0 / 1 reviewed").assertExists()

        srs.failing = false
        rateCurrentCard("Good")
        waitFor(hasText("You reviewed 1 card", substring = true))
        composeRule.onNodeWithText("This rating was not saved.", substring = true).assertDoesNotExist()
    }

    @Test
    fun `a rating that was lost stays on the screen while another card is saved`() {
        val today = LocalDate.now().toEpochDay()
        val gate = CompletableDeferred<Unit>()
        val srs = FakeSrs(srsCard("Kaffee", dueOn = today), srsCard("Tee", dueOn = today))
        setRoute { ReviewRoute(viewModel = reviewViewModel(srs = srs)) }
        srs.gate = gate
        srs.failNext = true
        rateCurrentCard("Good")
        waitFor(hasText("der Tee"))
        rateCurrentCard("Good")

        composeRule.runOnUiThread { gate.complete(Unit) }
        waitFor(hasText("1 / 2 reviewed"))
        composeRule.onNodeWithText("This rating was not saved.", substring = true).assertExists()

        rateCurrentCard("Good")
        waitFor(hasText("You reviewed 2 cards", substring = true))
        composeRule.onNodeWithText("This rating was not saved.", substring = true).assertDoesNotExist()
    }

    @Test
    fun `a rating that Android cut off is not counted after the restart`() {
        val today = LocalDate.now().toEpochDay()
        val savedState = SavedStateHandle()
        val srs = FakeSrs(srsCard("Kaffee", dueOn = today), srsCard("Tee", dueOn = today))
        val killed = reviewViewModel(srs = srs, savedState = savedState)
        var vm by mutableStateOf(killed)
        setRoute { ReviewRoute(viewModel = vm) }
        rateCurrentCard("Good")
        waitFor(hasText("1 / 2 reviewed"))
        srs.gate = CompletableDeferred()
        rateCurrentCard("Good")
        composeRule.waitForIdle()

        vm = reviewViewModel(srs = srs, savedState = savedState)

        waitFor(hasText("Show answer"))
        composeRule.onNodeWithText("1 / 2 reviewed").assertExists()
    }

    @Test
    fun `coming back on another day shows the cards that became due`() {
        TimeZone.setDefault(TimeZone.getTimeZone("Etc/GMT+12"))
        val tomorrow = LocalDate.now().toEpochDay() + 1
        val owner = ScreenOwner()
        val vm = reviewViewModel(srs = FakeSrs(srsCard("Kaffee", dueOn = tomorrow)))
        setRoute(owner) { ReviewRoute(viewModel = vm) }
        waitFor(hasText("All caught up for today!"))

        composeRule.runOnUiThread { owner.leave() }
        // This zone is 26 hours ahead, so its date is always a later one.
        TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Kiritimati"))
        composeRule.runOnUiThread { owner.comeBack() }

        waitFor(hasText("Show answer"))
    }

    @Test
    fun `dictionary search keeps the typed text and reads the vocabulary once`() {
        val curriculum = FakeCurriculum(vocab = listOf(vocab("Kaffee", "coffee"), vocab("Tee", "tea")))
        val vm = reviewViewModel(curriculum = curriculum)
        setRoute { ReviewRoute(viewModel = vm) }
        waitFor(hasText("Dictionary (2)"))
        composeRule.onNodeWithText("Dictionary (2)").performClick()

        composeRule.onNode(hasSetTextAction()).performTextInput("KAF")
        composeRule.onNode(hasSetTextAction()).performTextInput("fee")
        composeRule.onNode(hasSetTextAction()).assertTextContains("KAFfee")
        waitUntilGone(hasContentDescription("Hear der Tee"))
        composeRule.onNodeWithContentDescription("Hear der Kaffee").assertIsDisplayed()
        assertEquals(1, curriculum.vocabReads)
    }

    // The window is as high as the page beside the navigation rail and under the status bar.
    @Test
    @Config(sdk = [34], qualifiers = "w800dp-h242dp-land")
    fun `a dictionary word can be read and added on a phone held sideways at every text size`() {
        var fontScale by mutableStateOf(1f)
        val vm = reviewViewModel(curriculum = FakeCurriculum(vocab = listOf(vocab("Kaffee", "coffee"), vocab("Tee", "tea"))))
        setRoute {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                ReviewRoute(viewModel = vm)
            }
        }
        waitFor(hasText("Offline Dictionary (2)"))

        for (scale in listOf(1f, 1.3f, 2f)) {
            fontScale = scale
            val addButton = hasContentDescription("Add Tee to review deck")
            composeRule.onNode(hasScrollToNodeAction()).assertIsDisplayed().performScrollToNode(addButton)
            for (part in listOf(hasText("Tee"), hasText("tea"), addButton)) {
                val node = composeRule.onNode(part)
                assertEquals("Cut off at $scale", node.getUnclippedBoundsInRoot(), node.getBoundsInRoot())
            }
        }
    }

    // Practice and Mastery

    @Test
    fun `stopping in the practice lab scores what was heard`() {
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        val tts = FakeTts()
        val stt = FakeStt(tts, heard = "Ich möchte einen Kaffee, bitte.")
        val vm = practiceViewModel(tts, stt)
        setRoute { PracticeRoute(onOpenStory = {}, onOpenRoleplay = {}, viewModel = vm) }
        tts.speak("Ich möchte einen Kaffee, bitte.", TtsSpeed.NORMAL)

        scrollPracticeTo("Score Speech")
        composeRule.onNodeWithText("Score Speech").performClick()
        assertFalse("The app's own voice must not reach the microphone", stt.startedDuringAppVoice)
        waitFor(hasText("Stop"))
        composeRule.onNodeWithText("Stop").performClick()

        waitFor(hasContentDescription("Speaking score 100 percent"))
    }

    @Test
    fun `stopping in the mastery sprint scores what was heard`() {
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        val tts = FakeTts()
        val vm = masteryViewModel(tts, FakeStt(tts, heard = "Guten Morgen, wie heißen Sie?"))
        setRoute { MasteryLabRoute(onBack = {}, viewModel = vm) }

        composeRule.onNodeWithText("90-Day").performClick()
        composeRule.onNodeWithText("Score Speech").performScrollTo().performClick()
        waitFor(hasText("Stop"))
        composeRule.onNodeWithText("Stop").performClick()

        waitFor(hasContentDescription("Speaking score 100 percent"))
    }

    @Test
    fun `playing the model sentence ends the recording without a score`() {
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        val tts = FakeTts()
        val stt = FakeStt(tts, heard = "Guten Morgen, wie heißen Sie?")
        val vm = masteryViewModel(tts, stt)
        setRoute { MasteryLabRoute(onBack = {}, viewModel = vm) }

        composeRule.onNodeWithText("90-Day").performClick()
        composeRule.onNodeWithText("Score Speech").performScrollTo().performClick()
        composeRule.onNodeWithText("Listen").performScrollTo().performClick()
        assertEquals(SttState.Idle, stt.state.value)
        assertTrue(tts.isTalking)

        stt.finishListening()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Speaking score", substring = true).assertDoesNotExist()
    }

    @Test
    fun `denied microphone offers the app settings until it is allowed`() {
        val owner = ScreenOwner()
        val tts = FakeTts()
        val vm = practiceViewModel(tts, FakeStt(tts))
        setRoute(owner, activityResult = false) { PracticeRoute(onOpenStory = {}, onOpenRoleplay = {}, viewModel = vm) }
        val denied = hasText("Microphone permission denied. Enable it in App Settings to score your speech.")

        scrollPracticeTo("Score Speech")
        composeRule.onNodeWithText("Score Speech").performClick()
        waitFor(denied)
        composeRule.onNodeWithText("Open settings").performScrollTo().performClick()
        assertTrue(Settings.ACTION_APPLICATION_DETAILS_SETTINGS in startedActions())

        composeRule.runOnUiThread { owner.leave() }
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        composeRule.runOnUiThread { owner.comeBack() }
        waitUntilGone(denied)
    }

    @Test
    fun `mastery sprint hides the translation until it is revealed in both directions`() {
        val english = "Good morning, what is your name (formal)?"
        val german = "Guten Morgen, wie heißen Sie?"
        composeRule.setContent {
            DeutschPathTheme {
                MasteryLabScreen(
                    state = MasteryLabUiState(),
                    onBack = {},
                    onSpeak = { _, _ -> },
                    onSelectPrompt = {},
                    onToggleStt = {},
                )
            }
        }
        composeRule.onNodeWithText("90-Day").performClick()

        composeRule.onNodeWithText(english).assertIsDisplayed()
        composeRule.onNodeWithText(german).assertDoesNotExist()
        composeRule.onNodeWithText("Reveal Answer").performScrollTo().performClick()
        composeRule.onNodeWithText(german).assertIsDisplayed()

        composeRule.onNodeWithText("DE → EN Shadow").performScrollTo().performClick()
        composeRule.onNodeWithText(german).assertIsDisplayed()
        composeRule.onNodeWithText(english).assertDoesNotExist()
        composeRule.onNodeWithText("Reveal Answer").performScrollTo().performClick()
        composeRule.onNodeWithText(english).assertIsDisplayed()
    }

    // Leaving a screen: the next screen, such as a call, talks before the old one is disposed.

    @Test
    fun `leaving practice stops audio and the microphone at once and spares the next screen`() {
        val tts = FakeTts()
        val stt = FakeStt(tts)
        val recorder = FakeRecorder()
        val vm = practiceViewModel(tts, stt, recorder)
        recorder.startRecording()
        stt.startListening()

        assertSilencedOnceWhenLeft(tts, vm) { PracticeRoute(onOpenStory = {}, onOpenRoleplay = {}, viewModel = vm) }
        assertFalse(recorder.isRecording.value)
        assertEquals(SttState.Idle, stt.state.value)
    }

    @Test
    fun `leaving mastery stops audio at once and spares the next screen`() {
        val tts = FakeTts()
        val vm = masteryViewModel(tts, FakeStt(tts))
        assertSilencedOnceWhenLeft(tts, vm) { MasteryLabRoute(onBack = {}, viewModel = vm) }
    }

    @Test
    fun `leaving the alphabet lab stops audio at once and spares the next screen`() {
        val tts = FakeTts()
        val vm = AlphabetLabViewModel(tts, FakeSrs(), FakeProgress(), FakePrefs())
        assertSilencedOnceWhenLeft(tts, vm) { AlphabetLabRoute(onBack = {}, viewModel = vm) }
    }

    @Test
    fun `leaving review stops audio at once and spares the next screen`() {
        val tts = FakeTts()
        val vm = reviewViewModel(tts = tts)
        assertSilencedOnceWhenLeft(tts, vm) { ReviewRoute(viewModel = vm) }
    }

    @Test
    fun `leaving the guidebook stops audio at once and spares the next screen`() {
        val tts = FakeTts()
        val vm = UnitGuidebookViewModel(FakeCurriculum(), FakePrefs(), tts)
        assertSilencedOnceWhenLeft(tts, vm) { UnitGuidebookRoute(unitId = "unit_1", onBack = {}, viewModel = vm) }
    }

    // Default audio speed and letter selection

    @Test
    fun `mastery starts at the learner's default speed`() {
        val tts = FakeTts()
        val vm = masteryViewModel(tts, FakeStt(tts), FakePrefs(UserPreferences(defaultTtsSpeed = TtsSpeed.FAST)))
        setRoute { MasteryLabRoute(onBack = {}, viewModel = vm) }

        waitFor(hasText("1.15x"))
        composeRule.onNodeWithText("90-Day").performClick()
        composeRule.onNodeWithText("Listen").performScrollTo().performClick()
        assertEquals(listOf("Guten Morgen, wie heißen Sie?" to TtsSpeed.FAST), tts.spoken)
    }

    @Test
    fun `practice plays its phrases at the learner's default speed`() {
        val tts = FakeTts()
        val vm = practiceViewModel(tts, FakeStt(tts), prefs = FakePrefs(UserPreferences(defaultTtsSpeed = TtsSpeed.FAST)))
        setRoute { PracticeRoute(onOpenStory = {}, onOpenRoleplay = {}, viewModel = vm) }
        composeRule.waitUntil(timeoutMillis = 5_000L) { vm.uiState.value.defaultSpeed == TtsSpeed.FAST }

        scrollPracticeTo("Listen")
        composeRule.onNodeWithText("Listen").performClick()
        assertEquals(listOf("Ich möchte einen Kaffee, bitte." to TtsSpeed.FAST), tts.spoken)
    }

    @Test
    fun `alphabet lab starts at the default speed and announces the selected letter`() {
        val speeds = mutableListOf<TtsSpeed>()
        composeRule.setContent {
            DeutschPathTheme {
                AlphabetLabScreen(
                    state = AlphabetLabUiState(defaultSpeed = TtsSpeed.SLOW),
                    onBack = {},
                    onSpeak = { _, speed -> speeds += speed },
                    onAddWordToSrs = {},
                    onAddAllToSrs = {},
                    onSelfTestComplete = { _, _ -> },
                    onResetSelfTestRun = {},
                )
            }
        }
        val umlautO = hasText("Ö") and isSelectable()

        composeRule.onNode(umlautO).performScrollTo().assertIsNotSelected().performClick()
        composeRule.onNode(umlautO).assertIsSelected()
        composeRule.onNodeWithText("0.7x").performClick()
        composeRule.onNode(umlautO).performClick()
        assertEquals(listOf(TtsSpeed.SLOW, TtsSpeed.NORMAL), speeds)
    }

    // Helpers

    private fun setRoute(
        owner: ScreenOwner = ScreenOwner(),
        activityResult: Any? = null,
        content: @Composable () -> Unit,
    ) {
        val results = InstantActivityResults(activityResult)
        composeRule.setContent {
            CompositionLocalProvider(
                LocalLifecycleOwner provides owner,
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

    private fun waitUntilGone(matcher: SemanticsMatcher) {
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodes(matcher).fetchSemanticsNodes().isEmpty()
        }
    }

    private fun scrollPracticeTo(text: String) {
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText(text))
    }

    private fun rateCurrentCard(rating: String) {
        waitFor(hasText("Show answer"))
        composeRule.onNodeWithText("Show answer").performScrollTo().performClick()
        composeRule.onNodeWithText(rating).performScrollTo().performClick()
    }

    private fun startedActions(): List<String?> =
        generateSequence { shadowOf(app).nextStartedActivity }.map { it.action }.toList()

    private fun assertSilencedOnceWhenLeft(tts: FakeTts, viewModel: ViewModel, screen: @Composable () -> Unit) {
        val owner = ScreenOwner()
        val store = ViewModelStore().apply { put("screen", viewModel) }
        var onScreen by mutableStateOf(true)
        setRoute(owner) { if (onScreen) screen() }
        composeRule.waitForIdle()
        tts.speak("Guten Tag", TtsSpeed.NORMAL)

        composeRule.runOnUiThread { owner.leave() }
        assertFalse("Speech must stop when the learner leaves", tts.isTalking)

        tts.speak("Hallo, hier ist Klara!", TtsSpeed.NORMAL)
        onScreen = false
        composeRule.waitForIdle()
        composeRule.runOnUiThread { store.clear() }
        assertTrue("The old screen cut off the next one", tts.isTalking)
    }

    private fun srsCard(german: String, dueOn: Long) = SrsCard(
        id = "srs_$german",
        vocabId = german,
        unitId = "unit_1",
        frontGerman = "der $german",
        backEnglish = "a drink",
        ipa = "",
        article = GrammaticalGender.DER,
        exampleGerman = "",
        nextReviewEpochDay = dueOn,
    )

    private fun vocab(german: String, english: String) = VocabEntry(
        id = german,
        unitId = "unit_1",
        german = german,
        article = GrammaticalGender.DER,
        english = english,
        ipa = "",
        partOfSpeech = "noun",
        exampleGerman = "",
        exampleEnglish = "",
    )

    private fun reviewViewModel(
        srs: FakeSrs = FakeSrs(),
        curriculum: FakeCurriculum = FakeCurriculum(),
        tts: FakeTts = FakeTts(),
        savedState: SavedStateHandle = SavedStateHandle(),
    ) = ReviewViewModel(
        getDueReviewCards = GetDueReviewCardsUseCase(srs),
        submitSrsReview = SubmitSrsReviewUseCase(srs, FakeProgress(srs = srs)),
        curriculumRepository = curriculum,
        srsRepository = srs,
        preferencesRepository = FakePrefs(),
        getReviewAdvice = GetReviewAdviceUseCase(),
        ttsEngine = tts,
        savedState = savedState,
    )

    private fun practiceViewModel(
        tts: FakeTts,
        stt: FakeStt,
        recorder: FakeRecorder = FakeRecorder(),
        prefs: FakePrefs = FakePrefs(),
    ): PracticeViewModel {
        val progress = FakeProgress()
        return PracticeViewModel(
            curriculumRepository = FakeCurriculum(),
            progressRepository = progress,
            srsRepository = FakeSrs(),
            aiTutorEngine = FakeAiTutor(),
            ttsEngine = tts,
            sttEngine = stt,
            shadowRecorder = recorder,
            evaluateSpeechAttempt = EvaluateSpeechAttemptUseCase(progressRepository = progress),
            preferencesRepository = prefs,
        )
    }

    private fun masteryViewModel(tts: FakeTts, stt: FakeStt, prefs: FakePrefs = FakePrefs()) = MasteryLabViewModel(
        ttsEngine = tts,
        sttEngine = stt,
        evaluateSpeechAttempt = EvaluateSpeechAttemptUseCase(progressRepository = FakeProgress()),
        preferencesRepository = prefs,
    )

    @Test
    fun `profile shows no zeros while the saved progress is still loading`() {
        val vm = profileViewModel()
        var state by mutableStateOf(vm.uiState.value)
        composeRule.setContent { Profile(state = state) }
        composeRule.onNodeWithText("Total XP").assertDoesNotExist()

        state = ProfileUiState(progress = UserProgress(totalXp = 340))
        composeRule.onNodeWithText("340").assertExists()
    }

    private fun profileViewModel(
        prefs: FakePrefs = FakePrefs(),
        backups: FakeBackups = FakeBackups(),
        reminders: RecordingReminders = RecordingReminders(),
        aiTutor: FakeAiTutor = FakeAiTutor(),
        activities: List<DailyActivity> = emptyList(),
    ) = ProfileViewModel(
        curriculumRepository = FakeCurriculum(),
        progressRepository = FakeProgress(
            progress = UserProgress(totalXp = 340, currentStreakDays = 5, lessonsCompletedCount = 12),
            activities = activities,
        ),
        srsRepository = FakeSrs(),
        packRepository = FakePacks(),
        preferencesRepository = prefs,
        voiceCallRepository = FakeCalls(),
        aiTutorEngine = aiTutor,
        speechRecognizerEngine = FakeStt(FakeTts()),
        modelOpsCoordinator = LocalModelOperationsCoordinator.createForTest(aiTutor),
        studyReminderScheduler = reminders,
        computeCefrEstimate = ComputeCefrEstimateUseCase(),
        exportBackup = ExportBackupUseCase(backups),
        importBackup = ImportBackupUseCase(backups),
    )

    @Composable
    private fun Profile(
        state: ProfileUiState,
        onClearMemoryFacts: () -> Unit = {},
        onRemovePack: (String) -> Unit = {},
        onRemoveModel: (String) -> Unit = {},
        onUpdatePreferences: ((UserPreferences) -> UserPreferences) -> Unit = {},
        onOpenNotificationSettings: () -> Unit = {},
        onStatusShown: (Long) -> Unit = {},
    ) {
        DeutschPathTheme {
            ProfileScreen(
                state = state,
                onClearMemoryFacts = onClearMemoryFacts,
                onDeleteMemoryFact = {},
                onInstallPack = {},
                onRemovePack = onRemovePack,
                onUnloadModel = {},
                onLaunchModelImport = { _, _ -> },
                onVerifyModel = {},
                onRemoveModel = onRemoveModel,
                onUpdatePreferences = onUpdatePreferences,
                onRefillHearts = {},
                onExportBackup = {},
                onImportBackup = {},
                onResetAllProgress = {},
                onOpenNotificationSettings = onOpenNotificationSettings,
                onStatusShown = onStatusShown,
            )
        }
    }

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

    /** Answers every permission request and file picker with [result] at once. */
    private class InstantActivityResults(private val result: Any?) : ActivityResultRegistryOwner {
        override val activityResultRegistry: ActivityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(
                requestCode: Int,
                contract: ActivityResultContract<I, O>,
                input: I,
                options: ActivityOptionsCompat?,
            ) {
                dispatchResult(requestCode, result)
            }
        }
    }

    private class FakeTts : SpeechSynthesizerEngine {
        override val state = MutableStateFlow<TtsState>(TtsState.Idle)
        override val events: SharedFlow<TtsEvent> = MutableSharedFlow()
        override val activeEngineName: StateFlow<String> = MutableStateFlow("Fake TTS")
        val spoken = mutableListOf<Pair<String, TtsSpeed>>()
        val isTalking: Boolean get() = state.value is TtsState.Speaking

        override fun speak(text: String, speed: TtsSpeed) {
            spoken += text to speed
            state.value = TtsState.Speaking(text)
        }

        override fun speakTracked(text: String, speed: TtsSpeed): Long {
            speak(text, speed)
            return spoken.size.toLong()
        }

        override fun stop() {
            state.value = TtsState.Idle
        }

        override fun release() = Unit
    }

    private class FakeStt(private val tts: FakeTts, private val heard: String = "") : SpeechRecognizerEngine {
        override val state = MutableStateFlow<SttState>(SttState.Idle)
        override val activeEngineName: StateFlow<String> = MutableStateFlow("Fake STT")
        var startedDuringAppVoice = false

        override fun startListening() {
            startedDuringAppVoice = tts.isTalking
            state.value = SttState.Listening()
        }

        override fun finishListening() {
            state.value = SttState.Result(heard)
        }

        override fun stopListening() {
            state.value = SttState.Idle
        }

        override fun reset() {
            state.value = SttState.Idle
        }

        override fun release() = Unit
    }

    private class FakeRecorder : LocalAudioShadowRecorder {
        override val isRecording = MutableStateFlow(false)
        override val rmsLevel: StateFlow<Float> = MutableStateFlow(0f)
        override val takeId: StateFlow<Long?> = MutableStateFlow(null)

        override fun startRecording(): Long? {
            isRecording.value = true
            return 1L
        }

        override fun stopRecording() {
            isRecording.value = false
        }

        override fun playLastRecording(onComplete: () -> Unit) = Unit
        override fun stopPlayback() = Unit
        override fun release() = Unit
    }

    private class FakePrefs(initial: UserPreferences = UserPreferences()) : UserPreferencesRepository {
        private val preferences = MutableStateFlow(initial)

        @Volatile
        var beforeUpdate: suspend () -> Unit = {}

        @Volatile
        var updateCount = 0
        override fun observePreferences(): Flow<UserPreferences> = preferences
        override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
            updateCount++
            beforeUpdate()
            preferences.update(transform)
        }
    }

    private class FakeSrs(vararg initial: SrsCard) : SrsRepository by unused<SrsRepository>() {
        private val cards = MutableStateFlow(initial.toList())
        override fun observeDueCards(todayEpochDay: Long): Flow<List<SrsCard>> =
            cards.map { all -> all.filter { it.nextReviewEpochDay <= todayEpochDay } }
        override fun observeAllCards(): Flow<List<SrsCard>> = cards
        var failing = false
        var failNext = false
        var gate: CompletableDeferred<Unit>? = null
        override suspend fun saveCard(card: SrsCard) {
            gate?.await()
            val fails = failing || failNext
            failNext = false
            check(!fails) { "disk full" }
            cards.update { all -> all.map { if (it.id == card.id) card else it } }
        }
    }

    private class FakeCurriculum(
        private val vocab: List<VocabEntry> = emptyList(),
    ) : CurriculumRepository by unused<CurriculumRepository>() {
        @Volatile
        var vocabReads = 0
        override fun observeRoadmap(): Flow<RoadmapData> = flowOf(RoadmapData(emptyList(), emptyList(), emptyList()))
        override fun observeGrammarGuide(unitId: String): Flow<GrammarGuide?> = flowOf(null)
        override fun observeStories(): Flow<List<StoryDialogue>> = flowOf(emptyList())
        override fun observeRadioEpisodes(): Flow<List<RadioEpisode>> = flowOf(emptyList())
        override fun observeVideoLessons(): Flow<List<VideoLesson>> = flowOf(emptyList())
        override fun observeVocabForUnit(unitId: String): Flow<List<VocabEntry>> = flowOf(emptyList())
        override fun observeAllVocab(): Flow<List<VocabEntry>> = flow {
            vocabReads++
            emit(vocab)
        }
    }

    private class FakeProgress(
        private val progress: UserProgress = UserProgress(),
        private val srs: FakeSrs = FakeSrs(),
        private val activities: List<DailyActivity> = emptyList(),
    ) : ProgressRepository by unused<ProgressRepository>() {
        override fun observeUserProgress(): Flow<UserProgress> = flowOf(progress)
        override fun observeDailyActivities(): Flow<List<DailyActivity>> = flowOf(activities)
        override fun observeAchievements(): Flow<List<Achievement>> = flowOf(emptyList())
        override fun observeCompletedStoryIds(): Flow<Set<String>> = flowOf(emptySet())
        override fun observeCompletedRadioIds(): Flow<Set<String>> = flowOf(emptySet())
        override fun observeCompletedVideoIds(): Flow<Set<String>> = flowOf(emptySet())
        override fun observeCompletedRoleplayIds(): Flow<Set<String>> = flowOf(emptySet())
        override suspend fun recordSrsReview(card: SrsCard, epochDay: Long, xpEarned: Int) = srs.saveCard(card)
        override suspend fun recordSpeakingAttempt(scorePercent: Int, epochDay: Long) = Unit
    }

    private class FakeAiTutor(
        private val slowImport: CompletableDeferred<Unit>? = null,
    ) : LocalAiTutorEngine by unused<LocalAiTutorEngine>() {
        val imported = CopyOnWriteArrayList<String>()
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
        override val modelCatalog: StateFlow<List<AiModelSpec>> = MutableStateFlow(emptyList())
        override fun roleplayScenarios(): List<RoleplayScenario> = emptyList()
        override fun evaluateModelRamFit(modelId: String, capabilities: DeviceAiCapabilities?) = ModelRamFit(fits = true)
        override suspend fun importLocalModel(
            modelId: String,
            sourceFileName: String?,
            openInputStream: () -> InputStream?,
            expectedSha256: String?,
        ): Result<ModelImportResult> {
            slowImport?.await()
            imported += modelId
            return Result.failure(IOException("not a real model"))
        }
    }

    private class FakePacks : ContentPackRepository by unused<ContentPackRepository>() {
        override fun observePacks(): Flow<List<ContentPack>> = flowOf(emptyList())
    }

    private class FakeCalls : VoiceCallRepository by unused<VoiceCallRepository>() {
        override fun observeMemoryFacts(): Flow<List<LearnerMemoryFact>> = flowOf(emptyList())
    }

    private class FakeBackups : ProgressBackupRepository by unused<ProgressBackupRepository>() {
        val imported = mutableListOf<String>()
        override suspend fun exportBackupJson(): String = BACKUP_JSON
        override suspend fun previewBackupJson(rawJson: String): Result<BackupPreview> =
            if (rawJson == BACKUP_JSON) {
                Result.success(
                    BackupPreview(totalXp = 340, lessonsCompleted = 2, longestStreakDays = 4, srsCardCount = 0, exportedAtEpochMs = null),
                )
            } else {
                Result.failure(IllegalArgumentException("Unexpected JSON token at offset 0"))
            }

        override suspend fun importBackupJson(rawJson: String): Result<BackupImport> {
            imported += rawJson
            return Result.success(
                BackupImport(
                    DeutschPathBackup(
                        exportedAtEpochMs = 0L,
                        completedLessonIds = listOf("u1_l1", "u1_l2"),
                        lessonBestScores = emptyMap(),
                        dailyActivities = emptyList(),
                        srsCards = emptyList(),
                        unlockedAchievements = emptyList(),
                        installedPackIds = emptyList(),
                        preferences = UserPreferences(),
                    ),
                ),
            )
        }
    }

    private companion object {
        const val BACKUP_JSON = "{\"schemaVersion\":3}"
    }
}

private class RecordingReminders : StudyReminderScheduler {
    val scheduledHours = CopyOnWriteArrayList<Int>()
    override fun sync(preferences: UserPreferences) {
        scheduledHours += preferences.dailyReminderHour
    }

    override fun syncOnStartup(preferences: UserPreferences) = Unit
    override fun scheduleNextAfterRun(preferences: UserPreferences) = Unit
    override fun cancel() = Unit
}

/** A dependency that the tested screen must not use: every call to it fails the test. */
private inline fun <reified T : Any> unused(): T = Proxy.newProxyInstance(
    T::class.java.classLoader,
    arrayOf<Class<*>>(T::class.java),
) { _, method, _ -> error("Unexpected call to ${T::class.java.simpleName}.${method.name}") } as T
