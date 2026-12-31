package com.deutschpath.core.domain.progress

import com.deutschpath.core.model.AchievementId

/** The streak and vocabulary achievements, which every kind of practice can unlock and not only a finished lesson. */
object ActivityAchievements {
    fun reached(currentStreakDays: Int, srsCardsCount: Int): List<AchievementId> = buildList {
        if (currentStreakDays >= 3) add(AchievementId.STREAK_3)
        if (currentStreakDays >= 7) add(AchievementId.STREAK_7)
        if (srsCardsCount >= 25) add(AchievementId.VOCAB_25)
        if (srsCardsCount >= 50) add(AchievementId.VOCAB_50)
    }
}
