package com.deutschpath.app.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.deutschpath.app.ui.alphabet.AlphabetLabRoute
import com.deutschpath.app.ui.call.VoiceVideoCallRoute
import com.deutschpath.app.ui.guidebook.UnitGuidebookRoute
import com.deutschpath.app.ui.lesson.LessonPlayerRoute
import com.deutschpath.app.ui.mastery.MasteryLabRoute
import com.deutschpath.app.ui.match.MatchBlitzRoute
import com.deutschpath.app.ui.path.PathRoute
import com.deutschpath.app.ui.practice.PracticeRoute
import com.deutschpath.app.ui.profile.ProfileRoute
import com.deutschpath.app.ui.radio.RadioEpisodeRoute
import com.deutschpath.app.ui.review.ReviewRoute
import com.deutschpath.app.ui.roleplay.RoleplaySessionRoute
import com.deutschpath.app.ui.story.StoryReaderRoute
import com.deutschpath.app.ui.video.VideoLessonRoute

private enum class TopLevelTab(
    val route: AppRoute,
    val label: String,
    val icon: ImageVector,
) {
    PATH(AppRoute.Path, "Path", Icons.Rounded.Route),
    REVIEW(AppRoute.Review, "Review", Icons.Rounded.Style),
    PRACTICE(AppRoute.Practice, "Practice", Icons.Rounded.AutoAwesome),
    PROFILE(AppRoute.Profile, "Profile", Icons.Rounded.Person),
}

/** Four names share the width of the phone. Past this text size the longest one would break inside the word. */
private const val MAX_TAB_LABEL_SCALE = 1.5f

@Composable
internal fun TabLabel(text: String) {
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(MAX_TAB_LABEL_SCALE)),
    ) {
        Text(text, maxLines = 1)
    }
}

@Composable
fun DeutschPathApp() {
    val backStack = rememberNavBackStack(AppRoute.Path)
    val currentKey = backStack.lastOrNull()
    // Set when the path sends the learner to Profile for a pack, so that Profile opens at the packs.
    var showPacks by rememberSaveable { mutableStateOf(false) }
    val isTopLevel = currentKey is AppRoute.Path ||
        currentKey is AppRoute.Review ||
        currentKey is AppRoute.Practice ||
        currentKey is AppRoute.Profile

    val layoutType = if (isTopLevel) {
        NavigationSuiteScaffoldDefaults.navigationSuiteType(currentWindowAdaptiveInfoV2())
    } else {
        NavigationSuiteType.None
    }

    NavigationSuiteScaffold(
        layoutType = layoutType,
        navigationSuiteItems = {
            TopLevelTab.entries.forEach { tab ->
                item(
                    selected = currentKey == tab.route,
                    onClick = { navigateTopLevel(backStack, tab.route) },
                    icon = { Icon(tab.icon, contentDescription = tab.label) },
                    label = { TabLabel(tab.label) },
                )
            }
        },
    ) {
        DeutschPathNavDisplay(
            backStack = backStack,
            entryProvider = entryProvider {
                entry<AppRoute.Path> { key ->
                    TopLevelDestination {
                        PathRoute(
                            onStartLesson = { unitId, lessonId ->
                                pushFrom(backStack, key, AppRoute.LessonPlayer(unitId, lessonId))
                            },
                            onOpenGuidebook = { unitId ->
                                pushFrom(backStack, key, AppRoute.UnitGuidebook(unitId))
                            },
                            onOpenStory = { storyId ->
                                pushFrom(backStack, key, AppRoute.StoryReader(storyId))
                            },
                            onOpenRoleplay = { scenarioId ->
                                pushFrom(backStack, key, AppRoute.RoleplaySession(scenarioId))
                            },
                            onOpenRadio = { episodeId ->
                                pushFrom(backStack, key, AppRoute.RadioEpisode(episodeId))
                            },
                            onOpenVideo = { videoId ->
                                pushFrom(backStack, key, AppRoute.VideoLesson(videoId))
                            },
                            onOpenAlphabetLab = {
                                pushFrom(backStack, key, AppRoute.AlphabetLab)
                            },
                            onOpenMasteryLab = {
                                pushFrom(backStack, key, AppRoute.MasteryLab)
                            },
                            onStartCall = { personaName, topicId ->
                                pushFrom(backStack, key, AppRoute.VoiceVideoCall(personaName, topicId))
                            },
                            onOpenProfile = {
                                pushFrom(backStack, key, AppRoute.Profile)
                            },
                            onOpenPacks = {
                                showPacks = true
                                pushFrom(backStack, key, AppRoute.Profile)
                            },
                            onOpenReview = {
                                pushFrom(backStack, key, AppRoute.Review)
                            },
                        )
                    }
                }
                entry<AppRoute.Review> {
                    TopLevelDestination { ReviewRoute() }
                }
                entry<AppRoute.Practice> { key ->
                    TopLevelDestination {
                        PracticeRoute(
                            onOpenStory = { storyId ->
                                pushFrom(backStack, key, AppRoute.StoryReader(storyId))
                            },
                            onOpenRoleplay = { scenarioId ->
                                pushFrom(backStack, key, AppRoute.RoleplaySession(scenarioId))
                            },
                            onOpenVideo = { videoId ->
                                pushFrom(backStack, key, AppRoute.VideoLesson(videoId))
                            },
                            onOpenRadio = { episodeId ->
                                pushFrom(backStack, key, AppRoute.RadioEpisode(episodeId))
                            },
                            onOpenMatchBlitz = { unitId ->
                                pushFrom(backStack, key, AppRoute.MatchBlitz(unitId))
                            },
                            onOpenAlphabetLab = {
                                pushFrom(backStack, key, AppRoute.AlphabetLab)
                            },
                            onOpenMasteryLab = {
                                pushFrom(backStack, key, AppRoute.MasteryLab)
                            },
                            onStartCall = { personaName, topicId ->
                                pushFrom(backStack, key, AppRoute.VoiceVideoCall(personaName, topicId))
                            },
                        )
                    }
                }
                entry<AppRoute.Profile> {
                    TopLevelDestination {
                        ProfileRoute(showPacks = showPacks, onPacksShown = { showPacks = false })
                    }
                }
                entry<AppRoute.LessonPlayer> { key ->
                    LessonPlayerRoute(
                        unitId = key.unitId,
                        lessonId = key.lessonId,
                        onExit = { popIfTop(backStack, key) },
                    )
                }
                entry<AppRoute.UnitGuidebook> { key ->
                    UnitGuidebookRoute(
                        unitId = key.unitId,
                        onBack = { popIfTop(backStack, key) },
                    )
                }
                entry<AppRoute.StoryReader> { key ->
                    StoryReaderRoute(
                        storyId = key.storyId,
                        onBack = { popIfTop(backStack, key) },
                    )
                }
                entry<AppRoute.RoleplaySession> { key ->
                    RoleplaySessionRoute(
                        scenarioId = key.scenarioId,
                        onBack = { popIfTop(backStack, key) },
                        onStartVideoCall = { persona ->
                            pushFrom(backStack, key, AppRoute.VoiceVideoCall(persona, null))
                        },
                    )
                }
                entry<AppRoute.VideoLesson> { key ->
                    VideoLessonRoute(
                        videoId = key.videoId,
                        onBack = { popIfTop(backStack, key) },
                    )
                }
                entry<AppRoute.RadioEpisode> { key ->
                    RadioEpisodeRoute(
                        episodeId = key.episodeId,
                        onBack = { popIfTop(backStack, key) },
                    )
                }
                entry<AppRoute.MatchBlitz> { key ->
                    MatchBlitzRoute(
                        unitId = key.unitId,
                        onBack = { popIfTop(backStack, key) },
                    )
                }
                entry<AppRoute.AlphabetLab> { key ->
                    AlphabetLabRoute(
                        onBack = { popIfTop(backStack, key) },
                    )
                }
                entry<AppRoute.MasteryLab> { key ->
                    MasteryLabRoute(
                        onBack = { popIfTop(backStack, key) },
                    )
                }
                entry<AppRoute.VoiceVideoCall> { key ->
                    VoiceVideoCallRoute(
                        personaName = key.personaName,
                        topicId = key.topicId,
                        onBack = { popIfTop(backStack, key) },
                    )
                }
            },
        )
    }
}

/**
 * Shows [backStack] while the tabs that are not on it stay decorated. An entry that leaves the decorated list counts as
 * popped and loses its saved state and ViewModels, so this is what lets a tab keep its search, filters and scroll.
 */
@Composable
internal fun DeutschPathNavDisplay(
    backStack: NavBackStack<NavKey>,
    entryProvider: (NavKey) -> NavEntry<NavKey>,
) {
    val parkedTabs = TopLevelTab.entries.map { it.route }.filterNot { it in backStack }
    val entries = rememberDecoratedNavEntries(
        backStack = backStack + parkedTabs,
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
        entryProvider = entryProvider,
    )
    NavDisplay(
        entries = entries.take(backStack.size),
        onBack = {
            if (backStack.size > 1) {
                backStack.removeLastOrNull()
            }
        },
    )
}

private val BottomBarTypes = setOf(
    NavigationSuiteType.ShortNavigationBarCompact,
    NavigationSuiteType.ShortNavigationBarMedium,
    NavigationSuiteType.NavigationBar,
)

/** A tab page. The bar or rail beside it keeps clear of the system bars on its own side, so nothing in the page adds them again. */
@Composable
internal fun TopLevelDestination(content: @Composable () -> Unit) {
    val besideBottomBar =
        NavigationSuiteScaffoldDefaults.navigationSuiteType(currentWindowAdaptiveInfoV2()) in BottomBarTypes
    val freeSides = WindowInsetsSides.Top + WindowInsetsSides.End +
        if (besideBottomBar) WindowInsetsSides.Start else WindowInsetsSides.Bottom
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.only(freeSides),
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(ScaffoldDefaults.contentWindowInsets),
        ) {
            content()
        }
    }
}

internal fun navigateTopLevel(backStack: MutableList<NavKey>, target: AppRoute) {
    if (backStack.lastOrNull() == target) return
    backStack.clear()
    backStack.add(AppRoute.Path)
    if (target != AppRoute.Path) {
        backStack.add(target)
    }
}

/** Opens [target] only while [source] is on top, so a double tap cannot open a screen twice. */
internal fun pushFrom(backStack: MutableList<NavKey>, source: AppRoute, target: AppRoute) {
    if (backStack.lastOrNull() == source) {
        backStack.add(target)
    }
}

private fun popIfTop(backStack: MutableList<NavKey>, expected: AppRoute) {
    if (backStack.size > 1 && backStack.lastOrNull() == expected) {
        backStack.removeLastOrNull()
    }
}
