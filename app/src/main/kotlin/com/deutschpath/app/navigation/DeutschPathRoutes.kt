package com.deutschpath.app.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
sealed interface AppRoute : NavKey {
    @Serializable
    data object Path : AppRoute

    @Serializable
    data object Review : AppRoute

    @Serializable
    data object Practice : AppRoute

    @Serializable
    data object Profile : AppRoute

    @Serializable
    data class LessonPlayer(val unitId: String, val lessonId: String) : AppRoute

    @Serializable
    data class UnitGuidebook(val unitId: String) : AppRoute

    @Serializable
    data class StoryReader(val storyId: String) : AppRoute

    @Serializable
    data class RoleplaySession(val scenarioId: String) : AppRoute
}
