package com.deutschpath.app

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.WindowInsets
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import com.deutschpath.app.LearningLoopViewModelTest.FakeCurriculumRepo
import com.deutschpath.app.LearningLoopViewModelTest.FakePrefsRepo
import com.deutschpath.app.LearningLoopViewModelTest.FakeProgressRepo
import com.deutschpath.app.LearningLoopViewModelTest.FakeSrsRepo
import com.deutschpath.app.navigation.AppRoute
import com.deutschpath.app.navigation.DeutschPathNavDisplay
import com.deutschpath.app.navigation.TopLevelDestination
import com.deutschpath.app.navigation.navigateTopLevel
import com.deutschpath.app.navigation.pushFrom
import com.deutschpath.app.ui.path.PathScreen
import com.deutschpath.app.ui.path.PathUiState
import com.deutschpath.app.ui.path.PathViewModel
import com.deutschpath.core.domain.repository.CurriculumRepository
import com.deutschpath.core.domain.repository.ProgressRepository
import com.deutschpath.core.domain.repository.RoadmapData
import com.deutschpath.core.domain.usecase.ComputeCefrEstimateUseCase
import com.deutschpath.core.domain.usecase.ComputeDailyQuestsUseCase
import com.deutschpath.core.model.CefrLevel
import com.deutschpath.core.model.DailyQuest
import com.deutschpath.core.model.LearningUnit
import com.deutschpath.core.model.Lesson
import com.deutschpath.core.model.LessonType
import com.deutschpath.core.model.QuestKind
import com.deutschpath.core.model.Section
import com.deutschpath.core.model.UserPreferences
import com.deutschpath.core.model.UserProgress
import com.deutschpath.core.ui.theme.DeutschPathTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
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

private fun lesson(unit: Int, index: Int, isCompleted: Boolean = false) = Lesson(
    id = "u${unit}_l$index",
    unitId = "unit_$unit",
    title = "Lesson $unit.$index",
    type = LessonType.VOCABULARY,
    orderIndex = index,
    isCompleted = isCompleted,
)

/** A unit with two lessons. */
private fun unit(
    order: Int,
    isUnlocked: Boolean,
    completedLessons: Int = 0,
    sectionId: String = "sec_1",
) = LearningUnit(
    id = "unit_$order",
    sectionId = sectionId,
    packId = "pack_a1_core",
    title = "Topic $order",
    titleGerman = "Thema $order",
    description = "",
    cefrLevel = CefrLevel.A1_INTRO,
    orderIndex = order,
    iconKey = "star",
    objectives = emptyList(),
    isUnlocked = isUnlocked,
    lessons = (1..2).map { lesson(order, it, isCompleted = it <= completedLessons) },
    storyId = "story_$order",
)

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class PathAndNavigationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var home by mutableStateOf(PathUiState())
    private val startedLessons = mutableListOf<String>()
    private val openedStories = mutableListOf<String>()
    private val openedGuidebooks = mutableListOf<String>()
    private val claimedQuests = mutableListOf<String>()
    private val performedHaptics = mutableListOf<HapticFeedbackType>()

    private val roadmap get() = composeRule.onNode(hasScrollToIndexAction())

    private fun homeState(
        vararg units: LearningUnit,
        progress: UserProgress = UserProgress(totalXp = 100),
    ) = PathUiState(
        isLoading = false,
        sections = units.map { it.sectionId }.distinct().mapIndexed { index, id ->
            Section(id, "Section ${index + 1}", "Basics", CefrLevel.A1_INTRO, index + 1)
        },
        units = units.toList(),
        progress = progress,
        todayXp = 20,
    )

    private fun showHome(
        state: PathUiState,
        setContent: (@Composable () -> Unit) -> Unit = { composeRule.setContent(it) },
    ) {
        home = state
        val haptics = object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                performedHaptics.add(hapticFeedbackType)
            }
        }
        setContent {
            DeutschPathTheme {
                CompositionLocalProvider(LocalHapticFeedback provides haptics) {
                    PathScreen(
                        state = home,
                        onStartLesson = { _, lessonId -> startedLessons.add(lessonId) },
                        onOpenGuidebook = { openedGuidebooks.add(it) },
                        onOpenStory = { openedStories.add(it) },
                        onOpenProfile = {},
                        onClaimQuest = { claimedQuests.add(it.id) },
                    )
                }
            }
        }
    }

    @Test
    fun `a tab page reaches down to the bottom bar`() {
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 63))
            .build()
        composeRule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.WindowInsets(insets)) {
                TopLevelDestination { Box(Modifier.fillMaxSize().navigationBarsPadding().testTag("page")) }
            }
        }
        val screenBottom = composeRule.onAllNodes(isRoot()).onFirst().fetchSemanticsNode().boundsInRoot.bottom
        assertEquals(screenBottom, composeRule.onNodeWithTag("page").fetchSemanticsNode().boundsInRoot.bottom, 1f)
    }

    /** Taps the title row. The centre of an expanded card is one of its lesson rows. */
    private fun tapUnitTitle(title: String) {
        composeRule.onNodeWithText(title).performTouchInput { click(topCenter + Offset(0f, 24.dp.toPx())) }
    }

    private fun assertBelowPinnedHeader(unitTitle: String) {
        val header = composeRule.onNodeWithText("Section 1").assertIsDisplayed().getUnclippedBoundsInRoot()
        val card = composeRule.onNodeWithText(unitTitle).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("Header ends at ${header.bottom}, card starts at ${card.top}", card.top >= header.bottom)
    }

    @Test
    fun `only the first open lesson is current when several units are unlocked`() {
        showHome(
            homeState(
                unit(1, isUnlocked = true, completedLessons = 2),
                unit(2, isUnlocked = true, completedLessons = 1),
                unit(3, isUnlocked = true, sectionId = "sec_2"),
            ),
        )

        composeRule.onAllNodesWithText("START").assertCountEquals(1)
        composeRule.onNode(hasContentDescription("Lesson 2.2")).assert(hasStateDescription("Current"))
        roadmap.performScrollToNode(hasContentDescription("Lesson 3.1"))
        composeRule.onNode(hasContentDescription("Lesson 3.1")).assert(hasStateDescription("Not started"))
        roadmap.performScrollToNode(hasContentDescription("Lesson 1.1"))
        composeRule.onNode(hasContentDescription("Lesson 1.1")).assert(hasStateDescription("Completed"))
    }

    @Test
    fun `continue opens the current lesson for a returning learner`() {
        showHome(
            homeState(
                unit(1, isUnlocked = true, completedLessons = 2),
                unit(2, isUnlocked = true, completedLessons = 1),
            ),
        )

        roadmap.performScrollToNode(hasText("Continue: Lesson 2.2"))
        composeRule.onNodeWithText("Start Lesson 1", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Continue: Lesson 2.2").performClick()

        assertEquals(listOf("u2_l2"), startedLessons)
    }

    @Test
    fun `first run shows the start card instead of continue`() {
        showHome(homeState(unit(1, isUnlocked = true), progress = UserProgress(totalXp = 0)))

        composeRule.onNodeWithText("Continue:", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Start Lesson 1: Lesson 1.1").performClick()

        assertEquals(listOf("u1_l1"), startedLessons)
    }

    @Test
    fun `current unit collapses and expands again`() {
        showHome(homeState(unit(1, isUnlocked = true, completedLessons = 1), unit(2, isUnlocked = false)))
        val title = "Unit 1 · Thema 1"

        composeRule.onNodeWithText(title).assert(hasStateDescription("Expanded"))
        composeRule.onNodeWithText("Lesson 1.2").assertExists()

        tapUnitTitle(title)
        composeRule.onNodeWithText(title).assert(hasStateDescription("Collapsed"))
        composeRule.onNodeWithText("Lesson 1.2").assertDoesNotExist()

        tapUnitTitle(title)
        composeRule.onNodeWithText(title).assert(hasStateDescription("Expanded"))
        composeRule.onNodeWithText("Lesson 1.2").assertExists()
    }

    @Test
    fun `locked stone says which unit to finish first`() {
        showHome(homeState(unit(1, isUnlocked = true), unit(2, isUnlocked = false)))

        roadmap.performScrollToNode(hasContentDescription("Lesson 2.1"))
        composeRule.onNodeWithContentDescription("Lesson 2.1")
            .assert(hasStateDescription("Locked"))
            .performClick()

        composeRule.onNodeWithText("Finish Unit 1 first").assertIsDisplayed()
        assertTrue(startedLessons.isEmpty())
    }

    @Test
    fun `locked unit keeps its story closed and its guidebook open`() {
        showHome(homeState(unit(1, isUnlocked = true), unit(2, isUnlocked = false)))
        roadmap.performScrollToNode(hasText("Unit 2 · Thema 2"))
        tapUnitTitle("Unit 2 · Thema 2")
        composeRule.onNodeWithText("Unit 2 · Thema 2").assert(hasStateDescription("Expanded, locked"))

        roadmap.performScrollToNode(hasText("Story"))
        composeRule.onNodeWithText("Guidebook").performClick()
        composeRule.onNodeWithText("Story").assert(hasStateDescription("Locked")).performClick()

        composeRule.onNodeWithText("Finish Unit 1 first").assertIsDisplayed()
        assertEquals(listOf("unit_2"), openedGuidebooks)
        assertTrue(openedStories.isEmpty())
    }

    @Test
    fun `streak line shows only until today counts`() {
        val line = "Practice today to keep your 5-day streak"
        val state = homeState(
            unit(1, isUnlocked = true),
            progress = UserProgress(totalXp = 100, currentStreakDays = 5, streakFreezeProtected = true),
        )
        showHome(state.copy(todayXp = 0))

        composeRule.onNodeWithText(line).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("5 day streak, protected by streak freeze, not extended yet today")
            .assertIsDisplayed()

        composeRule.runOnIdle { home = state.copy(todayXp = 10) }
        composeRule.onNodeWithText(line).assertDoesNotExist()

        composeRule.runOnIdle { home = state.copy(todayXp = 0, progress = UserProgress(totalXp = 100)) }
        composeRule.onNodeWithText("Practice today", substring = true).assertDoesNotExist()
    }

    @Test
    fun `claiming a quest follows the haptics setting`() {
        val quest = DailyQuest(
            id = "quest_1_xp",
            epochDay = 1L,
            kind = QuestKind.EARN_XP,
            title = "Earn 50 XP",
            subtitle = "Keep going",
            current = 50,
            target = 50,
            rewardXp = 15,
        )
        val state = homeState(unit(1, isUnlocked = true)).copy(dailyQuests = listOf(quest))
        showHome(state)

        composeRule.onNodeWithContentDescription("Claim 15 XP").performClick()
        assertEquals(listOf(HapticFeedbackType.Confirm), performedHaptics)

        composeRule.runOnIdle { home = state.copy(preferences = UserPreferences(hapticsEnabled = false)) }
        composeRule.onNodeWithContentDescription("Claim 15 XP").performClick()
        composeRule.runOnIdle {
            assertEquals(1, performedHaptics.size)
            assertEquals(listOf("quest_1_xp", "quest_1_xp"), claimedQuests)
        }
    }

    @Test
    fun `home opens at the current unit once and offers a way back to it`() {
        val state = homeState(
            *(1..4).map { unit(it, isUnlocked = true, completedLessons = 2) }.toTypedArray(),
            unit(5, isUnlocked = true),
            unit(6, isUnlocked = false),
        )
        showHome(state)

        assertBelowPinnedHeader("Unit 5 · Thema 5")
        composeRule.onNodeWithText("Jump to current").assertDoesNotExist()

        roadmap.performScrollToIndex(3)
        composeRule.runOnIdle { home = state.copy(todayXp = 40) }
        composeRule.onNodeWithText("Unit 5 · Thema 5").assertDoesNotExist()

        composeRule.onNodeWithText("Jump to current").performClick()
        assertBelowPinnedHeader("Unit 5 · Thema 5")
        composeRule.onNodeWithText("Jump to current").assertDoesNotExist()
    }

    /** Open units 1 to 6, where only unit 5 was started. The place is its second lesson. */
    private fun stateInUnit5() = homeState(
        *(1..4).map { unit(it, isUnlocked = true) }.toTypedArray(),
        unit(5, isUnlocked = true, completedLessons = 1),
        unit(6, isUnlocked = false),
        progress = UserProgress(totalXp = 100, lastNewLessonId = "u5_l1"),
    )

    @Test
    fun `every cue leads to the learner's place in the middle of the path`() {
        showHome(stateInUnit5())

        assertBelowPinnedHeader("Unit 5 · Thema 5")
        composeRule.onNodeWithText("Unit 5 · Thema 5").assert(hasStateDescription("Expanded"))
        composeRule.onAllNodesWithText("START").assertCountEquals(1)
        composeRule.onNodeWithContentDescription("Lesson 5.2").assert(hasStateDescription("Current"))

        roadmap.performScrollToIndex(3)
        composeRule.onNodeWithText("Unit 1 · Thema 1").assert(hasStateDescription("Collapsed"))
        composeRule.onNodeWithText("START").assertDoesNotExist()
        composeRule.onNodeWithText("Jump to current").performClick()
        assertBelowPinnedHeader("Unit 5 · Thema 5")

        roadmap.performScrollToIndex(0)
        composeRule.onNodeWithText("Continue: Lesson 5.2").performClick()
        assertEquals(listOf("u5_l2"), startedLessons)
    }

    @Test
    fun `the main button says which unit and lesson it opens`() {
        val lessons = (1..5).map { lesson(16, it, isCompleted = it == 1) }
        showHome(homeState(unit(16, isUnlocked = true).copy(lessons = lessons)))

        composeRule.onNodeWithText("Continue: Lesson 16.2")
            .assert(hasText("Unit 16 · Lesson 2 of 5"))
            .performClick()

        assertEquals(listOf("u16_l2"), startedLessons)
    }

    private fun threeUnits(place: String? = null, unit1Done: Int = 0, unit2Done: Int = 0) = homeState(
        unit(1, isUnlocked = true, completedLessons = unit1Done),
        unit(2, isUnlocked = true, completedLessons = unit2Done),
        unit(3, isUnlocked = true),
        progress = UserProgress(totalXp = 100, lastNewLessonId = place),
    )

    private fun assertUnit(order: Int, state: String) {
        roadmap.performScrollToNode(hasText("Unit $order · Thema $order"))
        composeRule.onNodeWithText("Unit $order · Thema $order").assert(hasStateDescription(state))
    }

    private fun tapUnit(order: Int) {
        roadmap.performScrollToNode(hasText("Unit $order · Thema $order"))
        tapUnitTitle("Unit $order · Thema $order")
    }

    private fun show(state: PathUiState) = composeRule.runOnIdle { home = state }

    @Test
    fun `a unit opened by hand stays open until the place moves to another unit`() {
        val restoration = StateRestorationTester(composeRule)
        showHome(threeUnits(), setContent = restoration::setContent)
        tapUnit(3)
        assertUnit(3, "Expanded")

        show(threeUnits().copy(todayXp = 40))
        assertUnit(3, "Expanded")

        // After process death the screen has no place until the state has loaded.
        show(PathUiState())
        restoration.emulateSavedInstanceStateRestore()
        show(threeUnits())
        assertUnit(3, "Expanded")

        show(threeUnits(place = "u2_l1", unit2Done = 1))
        assertUnit(2, "Expanded")
        assertUnit(3, "Collapsed")

        // The old choice does not come back with the place at which it was made.
        show(threeUnits(place = "u1_l1", unit1Done = 1, unit2Done = 1))
        assertUnit(1, "Expanded")
        assertUnit(3, "Collapsed")
    }

    @Test
    fun `a collapsed unit does not leave the next one collapsed`() {
        showHome(threeUnits())
        tapUnit(1)
        show(threeUnits().copy(todayXp = 40))
        assertUnit(1, "Collapsed")

        show(threeUnits(place = "u2_l1", unit2Done = 1))

        assertUnit(2, "Expanded")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w800dp-h4000dp")
    fun `the detail pane follows the place too`() {
        // Tall enough for every unit, so nothing has to scroll. The pane heads itself with the German title alone.
        fun card(order: Int) = composeRule.onNodeWithText("Unit $order · Thema $order")
        showHome(threeUnits())
        card(3).performClick()
        show(threeUnits().copy(todayXp = 40))
        card(3).assert(hasStateDescription("Selected"))
        composeRule.onNodeWithText("Thema 3").assertIsDisplayed()

        show(threeUnits(place = "u2_l1", unit2Done = 1))

        card(2).assert(hasStateDescription("Selected"))
        card(3).assert(hasStateDescription("Not selected"))
        composeRule.onNodeWithText("Thema 2").assertIsDisplayed()
    }

    @Test
    fun `double tap opens a screen once`() {
        val backStack = mutableListOf<NavKey>(AppRoute.Path)

        repeat(2) { pushFrom(backStack, AppRoute.Path, AppRoute.StoryReader("story_1")) }

        assertEquals(listOf(AppRoute.Path, AppRoute.StoryReader("story_1")), backStack)
    }

    private class SearchViewModel : ViewModel() {
        var query by mutableStateOf("none")
    }

    private lateinit var backStack: NavBackStack<NavKey>
    private lateinit var backDispatcher: OnBackPressedDispatcher

    @Composable
    private fun Tabs() {
        backStack = rememberNavBackStack(AppRoute.Path)
        backDispatcher = checkNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
        DeutschPathNavDisplay(
            backStack = backStack,
            entryProvider = entryProvider {
                entry<AppRoute.Path> { Text("Path home") }
                entry<AppRoute.Review> {
                    val search = viewModel { SearchViewModel() }
                    var filter by rememberSaveable { mutableStateOf("none") }
                    Column {
                        Text("Query: ${search.query}")
                        Text("Filter: $filter")
                        Button(
                            onClick = {
                                search.query = "Kaffee"
                                filter = "der"
                            },
                        ) { Text("Search") }
                    }
                }
                entry<AppRoute.Practice> { Text("Practice home") }
                entry<AppRoute.Profile> { Text("Profile home") }
            },
        )
    }

    private fun openTab(route: AppRoute) {
        composeRule.runOnIdle { navigateTopLevel(backStack, route) }
    }

    @Test
    fun `a tab keeps its search and filter while other tabs are open`() {
        composeRule.setContent { Tabs() }
        openTab(AppRoute.Review)
        composeRule.onNodeWithText("Search").performClick()

        openTab(AppRoute.Practice)
        composeRule.onNodeWithText("Practice home").assertIsDisplayed()
        openTab(AppRoute.Path)
        composeRule.onNodeWithText("Path home").assertIsDisplayed()
        openTab(AppRoute.Review)

        composeRule.onNodeWithText("Query: Kaffee").assertIsDisplayed()
        composeRule.onNodeWithText("Filter: der").assertIsDisplayed()
    }

    @Test
    fun `system back from a tab returns to the path`() {
        composeRule.setContent { Tabs() }
        openTab(AppRoute.Review)
        openTab(AppRoute.Profile)
        composeRule.onNodeWithText("Profile home").assertIsDisplayed()

        composeRule.runOnIdle { backDispatcher.onBackPressed() }

        composeRule.onNodeWithText("Path home").assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(listOf(AppRoute.Path), backStack.toList()) }
    }

    @Test
    fun `open tab and the filters of other tabs survive state restoration`() {
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent { Tabs() }
        openTab(AppRoute.Review)
        composeRule.onNodeWithText("Search").performClick()
        openTab(AppRoute.Practice)

        restoration.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText("Practice home").assertIsDisplayed()
        openTab(AppRoute.Review)
        composeRule.onNodeWithText("Filter: der").assertIsDisplayed()
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PathViewModelTest {

    @Before
    fun setup() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** Seeding ends only when the test completes [seeding]. Until then the tables are empty. */
    private class SeedingCurriculumRepo :
        CurriculumRepository by FakeCurriculumRepo(lesson(1, 1), emptyList()) {
        val roadmap = MutableStateFlow(RoadmapData(emptyList(), emptyList(), emptyList()))
        var seeding = CompletableDeferred<Unit>()

        override fun observeRoadmap(): Flow<RoadmapData> = roadmap
        override suspend fun ensureSeeded() = seeding.await()
    }

    private val curriculum = SeedingCurriculumRepo()
    private val progress = FakeProgressRepo()

    private fun createViewModel() = PathViewModel(
        curriculumRepository = curriculum,
        progressRepository = progress,
        srsRepository = FakeSrsRepo(),
        preferencesRepository = FakePrefsRepo(),
        computeCefrEstimate = ComputeCefrEstimateUseCase(),
        computeDailyQuests = ComputeDailyQuestsUseCase(),
    )

    @Test
    fun `a reward that could not be saved says so`() = runTest {
        val viewModel = PathViewModel(
            curriculumRepository = curriculum,
            progressRepository = object : ProgressRepository by progress {
                override suspend fun claimDailyQuest(questId: String, rewardXp: Int, epochDay: Long): Boolean = error("disk full")
            },
            srsRepository = FakeSrsRepo(),
            preferencesRepository = FakePrefsRepo(),
            computeCefrEstimate = ComputeCefrEstimateUseCase(),
            computeDailyQuests = ComputeDailyQuestsUseCase(),
        )
        viewModel.claimQuest(DailyQuest("quest_1_xp", 1L, QuestKind.EARN_XP, "Earn 50 XP", "", current = 50, target = 50, rewardXp = 15))

        assertTrue(viewModel.messages.first().startsWith("Your reward was not saved."))
    }

    @Test
    fun `home stays on the loader until the first curriculum arrives`() = runTest {
        progress.progress.value = UserProgress(totalXp = 77)
        val viewModel = createViewModel()

        // The XP tells a state built from the repositories apart from the initial one.
        val whileSeeding = viewModel.uiState.first { it.progress.totalXp == 77 }
        assertTrue(whileSeeding.isLoading)

        curriculum.roadmap.value = RoadmapData(emptyList(), listOf(unit(1, isUnlocked = true)), emptyList())
        curriculum.seeding.complete(Unit)

        val ready = viewModel.uiState.first { it.units.isNotEmpty() }
        assertFalse(ready.isLoading)
        assertEquals("u1_l1", ready.currentLesson?.id)
    }

    @Test
    fun `home follows the learner's place and finished roleplays`() = runTest {
        progress.progress.value = UserProgress(totalXp = 100, lastNewLessonId = "u2_l1")
        val units = listOf(unit(1, isUnlocked = true), unit(2, isUnlocked = true, completedLessons = 1))
        curriculum.roadmap.value = RoadmapData(emptyList(), units, emptyList())
        curriculum.seeding.complete(Unit)
        val viewModel = createViewModel()

        assertEquals("u2_l2", viewModel.uiState.first { it.units.isNotEmpty() }.currentLesson?.id)

        progress.progress.value = UserProgress(totalXp = 110, lastNewLessonId = null)
        assertEquals("u1_l1", viewModel.uiState.first { it.progress.totalXp == 110 }.currentLesson?.id)

        progress.recordRoleplayCompletion("cafe", xpEarned = 10, epochDay = 1L)
        assertEquals(setOf("cafe"), viewModel.uiState.first { it.completedRoleplayIds.isNotEmpty() }.completedRoleplayIds)
    }

    @Test
    fun `retry shows the loader and then the error again`() = runTest {
        val viewModel = createViewModel()
        curriculum.seeding.completeExceptionally(IllegalStateException("Disk full"))
        val failed = viewModel.uiState.first { it.seedError != null }
        assertFalse(failed.isLoading)

        curriculum.seeding = CompletableDeferred()
        viewModel.retrySeed()
        val retrying = viewModel.uiState.first { it.seedError == null }
        assertTrue(retrying.isLoading)

        curriculum.seeding.completeExceptionally(IllegalStateException("Disk full"))
        val failedAgain = viewModel.uiState.first { it.seedError != null }
        assertEquals("Check that the phone has free storage, then try again.", failedAgain.seedError)
        assertFalse(failedAgain.isLoading)
    }
}
