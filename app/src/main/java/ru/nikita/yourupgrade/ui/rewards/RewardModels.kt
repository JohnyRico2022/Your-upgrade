package ru.nikita.yourupgrade.ui.rewards

import ru.nikita.yourupgrade.data.model.AchievementType

data class AchievementLevelUi(
    val level: Int,
    val threshold: Int,
    val points: Int,
    val isEarned: Boolean,
    val earnedDate: String? = null,
    val currentProgress: Int = 0
)

data class AchievementCategoryUi(
    val type: AchievementType,
    val title: String,
    val description: String,
    val iconEmoji: String,
    val levels: List<AchievementLevelUi>
)

data class RewardsUiState(
    val categories: List<AchievementCategoryUi> = emptyList(),
    val totalAchievementPoints: Int = 0,
    val hasEnoughHabits: Boolean = true,
    val habitsCount: Int = 0,
    val earnedHistory: List<EarnedAchievementUi> = emptyList()
)

//  модель для истории достижений
data class EarnedAchievementUi(
    val categoryTitle: String,
    val categoryIcon: String,
    val medalEmoji: String,
    val points: Int,
    val earnedDate: String,  // "15 ноября 2026"
    val progress: String     // "7/7"
)