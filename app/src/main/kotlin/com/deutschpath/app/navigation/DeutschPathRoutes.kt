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

    @Serializable
    data class VideoLesson(val videoId: String) : AppRoute

    @Serializable
    data class RadioEpisode(val episodeId: String) : AppRoute

    @Serializable
    data class MatchBlitz(val unitId: String? = null) : AppRoute

    @Serializable
    data object AlphabetLab : AppRoute

    @Serializable
    data object MasteryLab : AppRoute

    @Serializable
    data class VoiceVideoCall(val personaName: String, val topicId: String? = null) : AppRoute
}
