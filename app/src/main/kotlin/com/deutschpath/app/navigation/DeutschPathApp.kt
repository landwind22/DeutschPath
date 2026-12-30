package com.deutschpath.app.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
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

@Composable
fun DeutschPathApp() {
    val backStack = rememberNavBackStack(AppRoute.Path)
    val currentKey = backStack.lastOrNull()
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
                    label = { Text(tab.label) },
                )
            }
        },
    ) {
        NavDisplay(
            backStack = backStack,
            onBack = {
                if (backStack.size > 1) {
                    backStack.removeLastOrNull()
                }
            },
            entryDecorators = listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
                rememberViewModelStoreNavEntryDecorator(),
            ),
            entryProvider = entryProvider {
                entry<AppRoute.Path> {
                    TopLevelDestination {
                        PathRoute(
                            onStartLesson = { unitId, lessonId ->
                                backStack.add(AppRoute.LessonPlayer(unitId, lessonId))
                            },
                            onOpenGuidebook = { unitId ->
                                backStack.add(AppRoute.UnitGuidebook(unitId))
                            },
                            onOpenStory = { storyId ->
                                backStack.add(AppRoute.StoryReader(storyId))
                            },
                            onOpenRoleplay = { scenarioId ->
                                backStack.add(AppRoute.RoleplaySession(scenarioId))
                            },
                            onOpenRadio = { episodeId ->
                                backStack.add(AppRoute.RadioEpisode(episodeId))
                            },
                            onOpenVideo = { videoId ->
                                backStack.add(AppRoute.VideoLesson(videoId))
                            },
                            onOpenAlphabetLab = {
                                backStack.add(AppRoute.AlphabetLab)
                            },
                            onOpenMasteryLab = {
                                backStack.add(AppRoute.MasteryLab)
                            },
                            onStartCall = { personaName, topicId ->
                                backStack.add(AppRoute.VoiceVideoCall(personaName, topicId))
                            },
                            onOpenProfile = {
                                navigateTopLevel(backStack, AppRoute.Profile)
                            },
                        )
                    }
                }
                entry<AppRoute.Review> {
                    TopLevelDestination { ReviewRoute() }
                }
                entry<AppRoute.Practice> {
                    TopLevelDestination {
                        PracticeRoute(
                            onOpenStory = { storyId ->
                                backStack.add(AppRoute.StoryReader(storyId))
                            },
                            onOpenRoleplay = { scenarioId ->
                                backStack.add(AppRoute.RoleplaySession(scenarioId))
                            },
                            onOpenVideo = { videoId ->
                                backStack.add(AppRoute.VideoLesson(videoId))
                            },
                            onOpenRadio = { episodeId ->
                                backStack.add(AppRoute.RadioEpisode(episodeId))
                            },
                            onOpenMatchBlitz = { unitId ->
                                backStack.add(AppRoute.MatchBlitz(unitId))
                            },
                            onOpenAlphabetLab = {
                                backStack.add(AppRoute.AlphabetLab)
                            },
                            onOpenMasteryLab = {
                                backStack.add(AppRoute.MasteryLab)
                            },
                            onStartCall = { personaName, topicId ->
                                backStack.add(AppRoute.VoiceVideoCall(personaName, topicId))
                            },
                        )
                    }
                }
                entry<AppRoute.Profile> {
                    TopLevelDestination { ProfileRoute() }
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
                            backStack.add(AppRoute.VoiceVideoCall(persona, null))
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

@Composable
private fun TopLevelDestination(content: @Composable () -> Unit) {
    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
        ) {
            content()
        }
    }
}

private fun navigateTopLevel(backStack: MutableList<NavKey>, target: AppRoute) {
    if (backStack.lastOrNull() == target) return
    backStack.clear()
    backStack.add(AppRoute.Path)
    if (target != AppRoute.Path) {
        backStack.add(target)
    }
}

private fun popIfTop(backStack: MutableList<NavKey>, expected: AppRoute) {
    if (backStack.size > 1 && backStack.lastOrNull() == expected) {
        backStack.removeLastOrNull()
    }
}
