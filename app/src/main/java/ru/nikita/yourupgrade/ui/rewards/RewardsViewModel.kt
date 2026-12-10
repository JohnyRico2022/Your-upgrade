package ru.nikita.yourupgrade.ui.rewards

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import ru.nikita.yourupgrade.data.calculator.AchievementChecker
import ru.nikita.yourupgrade.data.calculator.AppUsageTracker
import ru.nikita.yourupgrade.data.local.AppDatabase
import ru.nikita.yourupgrade.data.model.AchievementType
import ru.nikita.yourupgrade.data.model.CompletionMode
import ru.nikita.yourupgrade.data.model.HabitType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class RewardsViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getDatabase(application)
    private val dateFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")

    companion object {
        private const val MIN_HABITS_FOR_ACHIEVEMENTS = 4
    }

    private val _uiState = MutableStateFlow(RewardsUiState())
    val uiState: StateFlow<RewardsUiState> = _uiState.asStateFlow()

    init {
        loadRewards()
    }

    fun loadRewards() {
        viewModelScope.launch {
            val state = withContext(Dispatchers.IO) {
                buildRewardsState()
            }
            _uiState.value = state
        }
    }

    private suspend fun buildRewardsState(): RewardsUiState {
        val allHabits = db.habitDao().getAllHabitsSync()

        val dailyHabits = allHabits.filter {
            it.type == HabitType.DAILY && it.isActive
        }

        // Проверяем количество привычек
        if (dailyHabits.size < MIN_HABITS_FOR_ACHIEVEMENTS) {
            return RewardsUiState(
                categories = emptyList(),
                totalAchievementPoints = 0,
                hasEnoughHabits = false,
                habitsCount = dailyHabits.size
            )
        }


        val achievements = db.achievementDao().getAllAchievementsSync()
        val totalPoints = db.achievementDao().getTotalAchievementPoints() ?: 0
        val allLogs = db.habitLogDao().getAllLogsSync()
        val currentStreak = AppUsageTracker.getCurrentStreak(db)

        // Считаем прогресс для каждой категории
        val fullDaysProgress = countFullDays(dailyHabits, allLogs)
        val fullDaysStreakProgress = countFullDaysStreak(dailyHabits, allLogs)
        val habitStreakProgress = countMaxHabitStreak(dailyHabits, allLogs)

        val categories = mutableListOf<AchievementCategoryUi>()

        // 1. Полные дни
        categories.add(
            buildCategory(
                type = AchievementType.FULL_DAYS,
                title = "Полные дни",
                description = "Все ежедневные привычки выполнены за день",
                iconEmoji = "🏆",
                thresholds = listOf(3, 10, 30),
                achievements = achievements,
                currentProgress = fullDaysProgress
            )
        )

        // 2. Серия полных дней
        categories.add(
            buildCategory(
                type = AchievementType.FULL_DAYS_STREAK,
                title = "Серия полных дней",
                description = "Полные дни подряд",
                iconEmoji = "🔥",
                thresholds = listOf(3, 7, 15),
                achievements = achievements,
                currentProgress = fullDaysStreakProgress
            )
        )

        // 3. Привычка подряд
        categories.add(
            buildCategory(
                type = AchievementType.HABIT_STREAK,
                title = "Мастер привычки",
                description = "Любая привычка выполнена подряд",
                iconEmoji = "💪",
                thresholds = listOf(5, 15, 21),
                achievements = achievements,
                currentProgress = habitStreakProgress
            )
        )

        // 4. Заход в приложение
        categories.add(
            buildCategory(
                type = AchievementType.APP_USAGE,
                title = "Постоянный пользователь",
                description = "Заходи каждый день подряд",
                iconEmoji = "📱",
                thresholds = listOf(7, 21, 60),
                achievements = achievements,
                currentProgress = currentStreak
            )
        )

        // 🆕 Строим историю достижений
        val earnedHistory = buildEarnedHistory(categories, achievements)

        return RewardsUiState(
            categories = categories,
            totalAchievementPoints = totalPoints,
            hasEnoughHabits = true,
            habitsCount = dailyHabits.size,
            earnedHistory = earnedHistory
        )
    }

    // 🆕 Формирование истории достижений
    private fun buildEarnedHistory(
        categories: List<AchievementCategoryUi>,
        achievements: List<ru.nikita.yourupgrade.data.local.entity.AchievementEntity>
    ): List<EarnedAchievementUi> {

        // 🆕 Отладка
        android.util.Log.d("MyLog", "Всего достижений в БД: ${achievements.size}")
        android.util.Log.d("MyLog", "Категорий для поиска: ${categories.size}")

        achievements.forEach { ach ->
            android.util.Log.d("MyLog", "  - ${ach.type}, level=${ach.level}, date=${ach.earnedDate}, points=${ach.points}")
        }

        val result = achievements
            .sortedByDescending { it.earnedDate }
            .mapNotNull { achievement ->
                val category = categories.find { it.type == achievement.type }
                if (category == null) {
                    android.util.Log.d("MyLog", "  ❌ Не найдена категория для type=${achievement.type}")
                    return@mapNotNull null
                }

                val levelUi = category.levels.find { it.level == achievement.level }
                if (levelUi == null) {
                    android.util.Log.d("MyLog", "  ❌ Не найден level=${achievement.level} в категории ${category.title}")
                    return@mapNotNull null
                }

                android.util.Log.d("MyLog", "  ✅ Добавляем: ${category.title}, level=${achievement.level}")

                EarnedAchievementUi(
                    categoryTitle = category.title,
                    categoryIcon = category.iconEmoji,
                    medalEmoji = getMedalEmoji(achievement.level),
                    points = achievement.points.toInt(),  // 🆕 Конвертация Float → Int
                    earnedDate = formatEarnedDate(achievement.earnedDate),
                    progress = "${levelUi.threshold}/${levelUi.threshold}"
                )
            }

        android.util.Log.d("MyLog", "Итого элементов в истории: ${result.size}")
        return result
    }

    // 🆕 Медаль по уровню
    fun getMedalEmoji(level: Int): String {
        return when (level) {
            1 -> "🥉"
            2 -> "🥈"
            3 -> "🥇"
            else -> "🏅"
        }
    }

    // 🆕 Форматирование даты: "2026-11-15" → "15 ноября 2026"
    private fun formatEarnedDate(dateStr: String): String {
        return try {
            val date = LocalDate.parse(dateStr, dateFormatter)
            val months = listOf(
                "января", "февраля", "марта", "апреля", "мая", "июня",
                "июля", "августа", "сентября", "октября", "ноября", "декабря"
            )
            "${date.dayOfMonth} ${months[date.monthValue - 1]} ${date.year}"
        } catch (e: Exception) {
            dateStr
        }
    }


    private fun buildCategory(
        type: AchievementType,
        title: String,
        description: String,
        iconEmoji: String,
        thresholds: List<Int>,
        achievements: List<ru.nikita.yourupgrade.data.local.entity.AchievementEntity>,
        currentProgress: Int
    ): AchievementCategoryUi {
        val levels = thresholds.mapIndexed { index, threshold ->
            val level = index + 1
            val earned = achievements.find { it.type == type && it.level == level }
            val isEarned = earned != null

            val isFirstUnearned = !isEarned &&
                    thresholds.take(index).all { idx ->
                        achievements.any { it.type == type && it.level == idx + 1 }
                    }

            AchievementLevelUi(
                level = level,
                threshold = threshold,
                points = listOf(2, 3, 4)[index],
                isEarned = earned != null,
                earnedDate = earned?.earnedDate,
                currentProgress =  currentProgress
            )
        }

        return AchievementCategoryUi(
            type = type,
            title = title,
            description = description,
            iconEmoji = iconEmoji,
            levels = levels
        )
    }

    // === Подсчёт прогресса ===

    private fun countFullDays(
        dailyHabits: List<ru.nikita.yourupgrade.data.local.entity.HabitEntity>,
        allLogs: List<ru.nikita.yourupgrade.data.local.entity.HabitLogEntry>
    ): Int {
        if (dailyHabits.isEmpty()) {
            android.util.Log.d("MyLog", "countFullDays: нет daily привычек, возвращаю 0")
            return 0
        }

        android.util.Log.d("MyLog", "=== countFullDays НАЧАЛО ===")
        android.util.Log.d("MyLog", "Всего логов в БД: ${allLogs.size}")
        android.util.Log.d("MyLog", "Daily привычек для проверки: ${dailyHabits.size}")

        val logsByDate = allLogs.groupBy { it.date }
        val today = LocalDate.now()
        val minCreatedDate = dailyHabits.minOf { habit ->
            Instant.ofEpochMilli(habit.createdAt).atZone(ZoneId.systemDefault()).toLocalDate()
        }

        android.util.Log.d("MyLog", "Период проверки: с $minCreatedDate по $today (включительно)")

        var count = 0
        var checkDate = minCreatedDate
        //val logs = mutableListOf<String>()  // 🆕 Для отладки

        // 🆕 Включая сегодня!
        while (!checkDate.isAfter(today)) {
            val isFull = isFullDay(dailyHabits, logsByDate, checkDate)
            val dateStr = checkDate.format(dateFormatter)

            android.util.Log.d("MyLog", "$dateStr: ${if (isFull) "✅ ПОЛНЫЙ" else "❌ неполный"}")


            if (isFull) {
                count++
            }
            checkDate = checkDate.plusDays(1)
        }

        android.util.Log.d("MyLog", "ИТОГО полных дней: $count")
        android.util.Log.d("MyLog", "=== countFullDays КОНЕЦ ===")

        return count
    }

    private fun countFullDaysStreak(
        dailyHabits: List<ru.nikita.yourupgrade.data.local.entity.HabitEntity>,
        allLogs: List<ru.nikita.yourupgrade.data.local.entity.HabitLogEntry>
    ): Int {
        if (dailyHabits.isEmpty()) return 0

        val logsByDate = allLogs.groupBy { it.date }
        val today = LocalDate.now()
        val minCreatedDate = dailyHabits.minOf { habit ->
            Instant.ofEpochMilli(habit.createdAt).atZone(ZoneId.systemDefault()).toLocalDate()
        }

        var streak = 0
        var checkDate = today

        while (!checkDate.isBefore(minCreatedDate)) {
            if (isFullDay(dailyHabits, logsByDate, checkDate)) {
                streak++
                checkDate = checkDate.minusDays(1)
            } else {
                break
            }
        }

        // 🆕 Отладка
        android.util.Log.d("MyLog", "Текущая серия полных дней: $streak")

        return streak
    }

    private fun countMaxHabitStreak(
        dailyHabits: List<ru.nikita.yourupgrade.data.local.entity.HabitEntity>,
        allLogs: List<ru.nikita.yourupgrade.data.local.entity.HabitLogEntry>
    ): Int {
        if (dailyHabits.isEmpty()) return 0

        val logsByDate = allLogs.groupBy { it.date }
        val today = LocalDate.now()
        val todayStr = today.format(dateFormatter)
        var maxStreak = 0

        for (habit in dailyHabits) {
            val createdDate = Instant.ofEpochMilli(habit.createdAt)
                .atZone(ZoneId.systemDefault()).toLocalDate()


            // 🆕 Проверяем, выполнена ли привычка сегодня
            val todayLog = logsByDate[todayStr]?.find { it.habitId == habit.id }
            val todayDone = todayLog != null && todayLog.earnedPoints >= 0 &&
                    (habit.completionMode != ru.nikita.yourupgrade.data.model.CompletionMode.MEASURABLE ||
                            (habit.targetValue > 0 && todayLog.completedValue / habit.targetValue >= 0.5f))


            var streak = 0
            var checkDate = if (todayDone) today else today.minusDays(1)

            while (!checkDate.isBefore(createdDate)) {
                // 🆕 Согласовано с AchievementChecker
                if (!AchievementChecker.hasEnoughHabitsOnDate(dailyHabits, checkDate)) break

                val dateStr = checkDate.format(dateFormatter)
                val dayLogs = logsByDate[dateStr] ?: emptyList()
                val habitLog = dayLogs.find { it.habitId == habit.id }

                val isDone = when {
                    habitLog == null -> false
                    habitLog.earnedPoints < 0 -> false
                    habit.completionMode == CompletionMode.MEASURABLE -> {
                        val percent = if (habit.targetValue > 0) {
                            habitLog.completedValue / habit.targetValue
                        } else 0f
                        percent >= 0.5f
                    }

                    else -> true
                }

                if (isDone) {
                    streak++
                    checkDate = checkDate.minusDays(1)
                } else
                    break
            }

            maxStreak = maxOf(maxStreak, streak)
        }

        return maxStreak
    }

    private fun isFullDay(
        dailyHabits: List<ru.nikita.yourupgrade.data.local.entity.HabitEntity>,
        logsByDate: Map<String, List<ru.nikita.yourupgrade.data.local.entity.HabitLogEntry>>,
        date: LocalDate
    ): Boolean {
        val dateStr = date.format(dateFormatter)
        val dayLogs = logsByDate[dateStr] ?: emptyList()

        val activeHabits = dailyHabits.filter { habit ->
            val createdDate = Instant.ofEpochMilli(habit.createdAt)
                .atZone(ZoneId.systemDefault()).toLocalDate()
            !createdDate.isAfter(date)
        }

        if (activeHabits.isEmpty()) return false

        // 🆕 День с <4 привычками не считается полным
        if (!AchievementChecker.hasEnoughHabitsOnDate(dailyHabits, date)) return false

        val logs = mutableListOf<String>()

        for (habit in activeHabits) {
            val habitLog = dayLogs.find { it.habitId == habit.id }

            val isDone = when {
                habitLog == null -> {
                    logs.add("  ${habit.name}: НЕТ ЗАПИСИ")
                    false
                }
                habitLog.earnedPoints < 0 -> {
                    logs.add("  ${habit.name}: ШТРАФ (${habitLog.earnedPoints})")
                    false
                }
                habit.completionMode == ru.nikita.yourupgrade.data.model.CompletionMode.MEASURABLE -> {
                    val percent = if (habit.targetValue > 0) {
                        habitLog.completedValue / habit.targetValue
                    } else 0f
                    val done = percent >= 0.5f
                    logs.add("  ${habit.name}: ${habitLog.completedValue}/${habit.targetValue} = ${(percent * 100).toInt()}% → $done")
                    done
                }
                else -> {
                    logs.add("  ${habit.name}: ✓ CHECKABLE")
                    true
                }
            }


            if (!isDone) {
                // Логируем только если день неполный — чтобы увидеть что мешает
                android.util.Log.d("MyLog", "День НЕПОЛНЫЙ из-за:")
                logs.forEach { android.util.Log.d("MyLog", it) }
                return false
            }
        }

        return true
    }
}