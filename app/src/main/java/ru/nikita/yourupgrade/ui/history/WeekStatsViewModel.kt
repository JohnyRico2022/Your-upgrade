package ru.nikita.yourupgrade.ui.history

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.nikita.yourupgrade.data.calculator.PointsCalculator
import ru.nikita.yourupgrade.data.local.AppDatabase
import ru.nikita.yourupgrade.data.model.CompletionMode
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.WeekFields
import ru.nikita.yourupgrade.data.model.HabitType
import ru.nikita.yourupgrade.data.model.LogStatus

class WeekStatsViewModel(application: Application) : AndroidViewModel(application) {

    //todo нужно через репозиторий
    private val db = AppDatabase.getDatabase(application)
    private val dateFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")

    // 🆕 По умолчанию показываем ПРЕДЫДУЩУЮ неделю
    private val _weekStart = MutableStateFlow(
        LocalDate.now().with(DayOfWeek.MONDAY)
    )

    private val _uiState = MutableStateFlow(WeekStatsUiState())
    val uiState: StateFlow<WeekStatsUiState> = _uiState.asStateFlow()

    init {
        loadWeekStats()
    }

    // 🆕 Переход на предыдущую неделю
    fun previousWeek() {
        _weekStart.value = _weekStart.value.minusWeeks(1)
        loadWeekStats()
    }

    private fun isCurrentWeek(weekStart: LocalDate): Boolean {
        val currentWeekStart = LocalDate.now().with(DayOfWeek.MONDAY)
        return weekStart.isEqual(currentWeekStart)
    }


    // 🆕 Переход на следующую неделю (но не дальше предыдущей от текущей)
    fun nextWeek() {
        val currentWeekStart = LocalDate.now().with(DayOfWeek.MONDAY)
        val nextWeek = _weekStart.value.plusWeeks(1)

        // Нельзя уйти дальше текущей недели
        if (!nextWeek.isAfter(currentWeekStart)) {
            _weekStart.value = nextWeek
            loadWeekStats()
        }
    }

    fun canGoNext(): Boolean {
        val currentWeekStart = LocalDate.now().with(DayOfWeek.MONDAY)
        return _weekStart.value.isBefore(currentWeekStart)
    }

    // Выбор дня
    fun selectDay(index: Int) {
        _uiState.value = _uiState.value.copy(selectedDayIndex = index)
    }

    // Загрузка статистики за неделю
    private fun loadWeekStats() {
        viewModelScope.launch {
            val state = withContext(Dispatchers.IO) {
                buildWeekStats(_weekStart.value)
            }
            _uiState.value = state
        }
    }

    private suspend fun buildWeekStats(weekStart: LocalDate): WeekStatsUiState {
        val weekEnd = weekStart.plusDays(6)

        // Номер недели (ISO, понедельник — первый день)
        val weekFields = WeekFields.ISO
        val weekNumber = weekStart.get(weekFields.weekOfWeekBasedYear())

        // Получаем все привычки
        val allHabits = db.habitDao().getAllHabitsSync()
        val dailyHabits = allHabits.filter { it.type == HabitType.DAILY && it.isActive }

        // Получаем категории
        val categories = db.categoryDao().getAllCategoriesSync()
        val categoryMap = categories.associateBy { it.id }

        // Получаем все логи за неделю одним запросом
        val weekStartStr = weekStart.format(dateFormatter)
        val weekEndStr = weekEnd.format(dateFormatter)
        val weekLogs = db.habitLogDao().getLogsForDateRangeSync(weekStartStr, weekEndStr)

        val logsByDate = weekLogs.groupBy { it.date }

        // 🆕 Выносим выше — понадобится для фильтрации dayPoints
        val dailyHabitsIds = allHabits.filter { it.type == HabitType.DAILY }.map { it.id }.toSet()
        val weeklyHabitsIds = allHabits.filter { it.type == HabitType.WEEKLY }.map { it.id }.toSet()

        // Строим статистику по дням
        val dayNames = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")
        val days = (0..6).map { index ->
            val date = weekStart.plusDays(index.toLong())
            val dateStr = date.format(dateFormatter)
            val dayLogs = logsByDate[dateStr] ?: emptyList()

            Log.d("MyLog", "--- День: $dateStr, логов: ${dayLogs.size} ---")

            // Считаем баллы за день (включая штрафы)
            // 🆕 Считаем баллы за день ТОЛЬКО для ежедневных привычек
            val dayPoints = dayLogs
                .filter { it.habitId in dailyHabitsIds }
                .sumOf { it.earnedPoints.toDouble() }
                .toFloat()

            // Статус каждой привычки
            val habitStatuses = dailyHabits.map { habit ->
                val createdDate = java.time.Instant.ofEpochMilli(habit.createdAt)
                    .atZone(java.time.ZoneId.systemDefault())
                    .toLocalDate()

                val habitLog = dayLogs.find { it.habitId == habit.id }

                val status = when {
                    // Привычка ещё не была создана
                    createdDate.isAfter(date) -> DayHabitStatus.NOT_CREATED

                    // Есть запись о штрафе или нет записи вообще
                    habitLog == null -> DayHabitStatus.MISSED
                    habitLog.earnedPoints < 0 -> DayHabitStatus.MISSED

                    // Измеряемая < 50%
                    habit.completionMode == CompletionMode.MEASURABLE -> {
                        val percent = if (habit.targetValue > 0) {
                            habitLog.completedValue / habit.targetValue
                        } else 0f
                        if (percent >= 0.5f) DayHabitStatus.DONE else DayHabitStatus.MISSED
                    }

                    // Галочная с записью
                    else -> DayHabitStatus.DONE
                }

                HabitDayStatus(
                    habitId = habit.id,
                    habitName = habit.name,
                    categoryEmoji = categoryMap[habit.categoryId]?.iconEmoji ?: "📌",
                    status = status,
                    earnedPoints = habitLog?.earnedPoints ?: 0f
                )
            }

            DayStats(
                date = date,
                dayShortName = dayNames[index],
                points = dayPoints,
                habits = habitStatuses
            )
        }

        var dailyPoints = 0f
        var weeklyPoints = 0f

        val weeklyLogsByHabit = weekLogs
            .filter { it.habitId in weeklyHabitsIds }
            .groupBy { it.habitId }

        for ((habitId, habitLogs) in weeklyLogsByHabit) {
            val habit = allHabits.find { it.id == habitId } ?: continue

            // Сумма за неделю (без штрафных записей)
            val weekTotal = habitLogs
                .filter { it.status != LogStatus.MISSED }
                .sumOf { it.completedValue.toDouble() }
                .toFloat()

            // Баллы по итогам недели
            val weekPoints = PointsCalculator.calculatePoints(
                completionMode = habit.completionMode,
                completedValue = weekTotal,
                targetValue = habit.targetValue,
                habitType = HabitType.WEEKLY
            )

            weeklyPoints += weekPoints
        }

        for (log in weekLogs) {
            when (log.habitId) {
                in dailyHabitsIds -> dailyPoints += log.earnedPoints
                //in weeklyHabitsIds -> weeklyPoints += log.earnedPoints
            }
        }

        val achievementPoints = db.achievementDao().getPointsForDateRange(weekStartStr, weekEndStr)
        val totalPoints = dailyPoints + weeklyPoints + achievementPoints

        val isCurrent = isCurrentWeek(weekStart)

        return WeekStatsUiState(
            weekNumber = weekNumber,
            weekStart = weekStart,
            weekEnd = weekEnd,
            days = days,
            isCurrentWeek = isCurrent,
            totalPoints = totalPoints,
            selectedDayIndex = -1,
            dailyHabitsPoints = dailyPoints,
            weeklyHabitsPoints = weeklyPoints,
            achievementPoints = achievementPoints
        )
    }
}