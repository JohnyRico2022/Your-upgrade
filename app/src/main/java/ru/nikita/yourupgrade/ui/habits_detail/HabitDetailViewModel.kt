package ru.nikita.yourupgrade.ui.habits_detail

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import ru.nikita.yourupgrade.data.local.AppDatabase
import ru.nikita.yourupgrade.data.local.entity.HabitEntity
import ru.nikita.yourupgrade.data.local.entity.HabitLogEntry
import ru.nikita.yourupgrade.data.local.entity.SkillCategoryEntity
import ru.nikita.yourupgrade.data.model.CompletionMode
import ru.nikita.yourupgrade.data.model.HabitType
import ru.nikita.yourupgrade.data.model.LogStatus
import ru.nikita.yourupgrade.data.repository.HabitRepository
import ru.nikita.yourupgrade.ui.habits.DayCompletionStatus
import ru.nikita.yourupgrade.ui.habits.DayStatusUiItem
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.WeekFields

// 🆕 Результат определения статуса для одного дня
data class DayResult(
    val status: DayCompletionStatus,
    val completedValue: Float
)

class HabitDetailViewModel(application: Application) : AndroidViewModel(application) {

    private val repository: HabitRepository
    private val dateFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    private val displayDateFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")
    private val _habitId = MutableStateFlow<Long>(-1L)
    private val _weekOffset = MutableStateFlow(0)
    private val db = AppDatabase.getDatabase(application)

    val habit: StateFlow<HabitEntity?> = _habitId.flatMapLatest { id ->
        if (id == -1L) flowOf(null)
        else db.habitDao().getHabitByIdFlow(id)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val weekLogs: StateFlow<List<HabitLogEntry>> = combine(_habitId, _weekOffset) { id, offset ->
        id to offset
    }.flatMapLatest { (id, offset) ->
        if (id == -1L) {
            flowOf(emptyList())
        } else {
            val monday = LocalDate.now().with(DayOfWeek.MONDAY).plusWeeks(offset.toLong())
            val sunday = monday.plusDays(6)
            repository.getLogsForHabitInRange(
                id,
                monday.format(dateFormatter),
                sunday.format(dateFormatter)
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val weekOffset: StateFlow<Int> = _weekOffset.asStateFlow()

    init {
        repository = HabitRepository(
            db.habitDao(),
            db.categoryDao(),
            db.habitLogDao(),
            db.achievementDao()
        )
    }

    fun setHabitId(id: Long) {
        _habitId.value = id
    }

    fun previousWeek() {
        _weekOffset.value -= 1
    }

    fun nextWeek() {
        if (_weekOffset.value < 0) {
            _weekOffset.value += 1
        }
    }

    fun getWeekTitle(): String {
        return if (_weekOffset.value == 0) {
            "Текущая неделя"
        } else {
            val monday =
                LocalDate.now().with(DayOfWeek.MONDAY).plusWeeks(_weekOffset.value.toLong())
            val weekNumber = monday.get(WeekFields.ISO.weekOfWeekBasedYear())
            "Неделя $weekNumber"
        }
    }

    fun getWeekRangeLabel(): String {
        val monday = LocalDate.now().with(DayOfWeek.MONDAY).plusWeeks(_weekOffset.value.toLong())
        val sunday = monday.plusDays(6)
        return "${monday.format(displayDateFormatter)} - ${sunday.format(displayDateFormatter)}"
    }

    /**
     * Строит список статусов для 7 дней текущей/выбранной недели.
     */
    fun buildWeekStatuses(habit: HabitEntity, logs: List<HabitLogEntry>): List<DayStatusUiItem> {
        val monday = LocalDate.now().with(DayOfWeek.MONDAY).plusWeeks(_weekOffset.value.toLong())
        val today = LocalDate.now()
        val dayNames = listOf("ПН", "ВТ", "СР", "ЧТ", "ПТ", "СБ", "ВС")

        val createdDate = Instant.ofEpochMilli(habit.createdAt)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()

        val logMap = logs.associateBy { it.date }

        // Для недельных: предварительно считаем накопленные значения (один проход)
        val weeklyAccumulatedByDay = if (habit.type == HabitType.WEEKLY) {
            precalculateWeeklyAccumulated(monday, logMap, today)
        } else {
            emptyMap()
        }

        return (0..6).map { index ->
            val date = monday.plusDays(index.toLong())
            val dateStr = date.format(dateFormatter)
            val log = logMap[dateStr]

            val result = when (habit.type) {
                HabitType.DAILY -> getDailyStatus(habit, date, log, createdDate, today)
                HabitType.WEEKLY -> getWeeklyStatus(
                    habit, date, createdDate, today,
                    weeklyAccumulatedByDay[dateStr] ?: 0f
                )
            }

            DayStatusUiItem(
                dayShortName = dayNames[index],
                date = dateStr,
                status = result.status,
                completedValue = result.completedValue,
                targetValue = habit.targetValue,
                isToday = date == today,
                completionMode = habit.completionMode
            )
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // ОБЩИЕ ПРОВЕРКИ (применяются к обоим типам)
    // ═══════════════════════════════════════════════════════════════

    /**
     * Возвращает null если день "особый" (будущее или до создания).
     * Иначе возвращает DayResult для дальнейшей обработки по типу.
     */
    private fun getCommonStatus(
        date: LocalDate,
        createdDate: LocalDate,
        today: LocalDate
    ): DayResult? {
        if (date.isAfter(today)) return DayResult(DayCompletionStatus.NOT_CREATED, 0f)
        if (date.isBefore(createdDate)) return DayResult(DayCompletionStatus.NOT_CREATED, 0f)
        return null  // Продолжаем проверять по типу
    }

    // ═══════════════════════════════════════════════════════════════
    // ЕЖЕДНЕВНЫЕ ПРИВЫЧКИ
    // ═══════════════════════════════════════════════════════════════

    /**
     * ЕЖЕДНЕВНЫЕ: каждый день независим.
     * - CHECKABLE: есть запись = DONE, нет = MISSED
     * - MEASURABLE: проверяем процент от цели за этот день
     */
    private fun getDailyStatus(
        habit: HabitEntity,
        date: LocalDate,
        log: HabitLogEntry?,
        createdDate: LocalDate,
        today: LocalDate
    ): DayResult {
        // Общие проверки
        getCommonStatus(date, createdDate, today)?.let { return it }

        // Нет записи → пропуск
        if (log == null) return DayResult(DayCompletionStatus.MISSED, 0f)

        // Штраф начислен
        if (log.earnedPoints < 0) {
            return DayResult(DayCompletionStatus.MISSED, log.completedValue)
        }

        return when (habit.completionMode) {
            CompletionMode.CHECKABLE -> {
                DayResult(DayCompletionStatus.DONE, 1f)
            }

            CompletionMode.MEASURABLE -> {
                val percent = if (habit.targetValue > 0) {
                    log.completedValue / habit.targetValue
                } else 0f

                val status = when {
                    percent >= 1.0f -> DayCompletionStatus.DONE
                    percent >= 0.5f -> DayCompletionStatus.PARTIAL
                    else -> DayCompletionStatus.MISSED
                }
                DayResult(status, log.completedValue)
            }
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // ЕЖЕНЕДЕЛЬНЫЕ ПРИВЫЧКИ
    // ═══════════════════════════════════════════════════════════════

    /**
     * ЕЖЕНЕДЕЛЬНЫЕ: накопительный прогресс за неделю.
     * - CHECKABLE: accum >= 1 = DONE, иначе PARTIAL
     * - MEASURABLE: percent >= 1 = DONE, > 0 = PARTIAL, 0 = PARTIAL (показываем 0/X)
     */
    private fun getWeeklyStatus(
        habit: HabitEntity,
        date: LocalDate,
        createdDate: LocalDate,
        today: LocalDate,
        accumulatedValue: Float
    ): DayResult {
        // Общие проверки
        getCommonStatus(date, createdDate, today)?.let { return it }

        return when (habit.completionMode) {
            CompletionMode.CHECKABLE -> {
                val status = if (accumulatedValue >= 1f) {
                    DayCompletionStatus.DONE
                } else {
                    DayCompletionStatus.PARTIAL
                }
                DayResult(status, accumulatedValue)
            }

            CompletionMode.MEASURABLE -> {
                val percent = if (habit.targetValue > 0) {
                    accumulatedValue / habit.targetValue
                } else 0f

                // 🆕 Единая логика с ежедневными
                val status = when {
                    percent >= 1.0f -> DayCompletionStatus.DONE        // 100%+ → зелёный
                    percent >= 0.5f -> DayCompletionStatus.PARTIAL     // 50-99% → жёлтый
                    else -> DayCompletionStatus.MISSED                 // 0-49% → красный
                }
                DayResult(status, accumulatedValue)
            }
        }
    }

    /**
     * Предварительный подсчёт накопленного прогресса за неделю.
     * Один проход по логам + заполнение дней между отметками.
     * Возвращает Map<дата, накопленное значение на конец этого дня>
     */
    private fun precalculateWeeklyAccumulated(
        monday: LocalDate,
        logMap: Map<String, HabitLogEntry>,
        today: LocalDate
    ): Map<String, Float> {
        val result = mutableMapOf<String, Float>()
        var accumulated = 0f

        for (dayOffset in 0..6) {
            val date = monday.plusDays(dayOffset.toLong())

            if (date.isAfter(today)) {
                break
            }

            val dateStr = date.format(dateFormatter)
            val log = logMap[dateStr]

            // 🆕 Для WEEKLY: исключаем только штрафные записи (LogStatus.MISSED)
            // Обычные отметки считаем независимо от earnedPoints
            if (log != null && log.status != LogStatus.MISSED) {
                accumulated += log.completedValue
            }

            result[dateStr] = accumulated
        }

        return result
    }

    // ═══════════════════════════════════════════════════════════════
    // ДРУГИЕ МЕТОДЫ (без изменений)
    // ═══════════════════════════════════════════════════════════════

    fun renameHabit(newName: String) {
        viewModelScope.launch {
            val habit = habit.value ?: return@launch
            val updated = habit.copy(name = newName)
            repository.updateHabit(updated)
        }
    }

    suspend fun getCategories(): List<SkillCategoryEntity> {
        return repository.getAllCategoriesSync()
    }

    fun updateHabit(updatedHabit: HabitEntity) {
        viewModelScope.launch {
            repository.updateHabit(updatedHabit)
        }
    }


    /**
     * Считает текущую серию и рекорд для привычки.
     * Для DAILY: считает дни подряд
     * Для WEEKLY: считает недели подряд
     */
    suspend fun calculateHabitStreak(habit: HabitEntity): Pair<Int, Int> {
        return when (habit.type) {
            HabitType.DAILY -> calculateDailyStreak(habit)
            HabitType.WEEKLY -> calculateWeeklyStreak(habit)
        }
    }

    /**
     * ЕЖЕДНЕВНЫЕ: считаем дни подряд
     */
    private suspend fun calculateDailyStreak(habit: HabitEntity): Pair<Int, Int> {
        val allLogs = db.habitLogDao().getAllLogsSync()
        val habitLogs = allLogs.filter { it.habitId == habit.id && it.earnedPoints >= 0 }

        if (habitLogs.isEmpty()) return Pair(0, 0)

        val createdDate = Instant.ofEpochMilli(habit.createdAt)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()

        val today = LocalDate.now()
        val logMap = habitLogs.associateBy { it.date }

        // Считаем текущую серию (от сегодня назад)
        var currentStreak = 0
        var checkDate = today

        while (!checkDate.isBefore(createdDate)) {
            val dateStr = checkDate.format(dateFormatter)
            val log = logMap[dateStr]

            val isDone = when {
                log == null -> false
                log.earnedPoints < 0 -> false
                habit.completionMode == CompletionMode.MEASURABLE -> {
                    val percent = if (habit.targetValue > 0) {
                        log.completedValue / habit.targetValue
                    } else 0f
                    percent >= 0.5f
                }
                else -> true
            }

            if (isDone) {
                currentStreak++
                checkDate = checkDate.minusDays(1)
            } else {
                break
            }
        }

        // Считаем максимальную серию за всё время
        var maxStreak = 0
        var tempStreak = 0
        checkDate = createdDate

        while (!checkDate.isAfter(today)) {
            val dateStr = checkDate.format(dateFormatter)
            val log = logMap[dateStr]

            val isDone = when {
                log == null -> false
                log.earnedPoints < 0 -> false
                habit.completionMode == CompletionMode.MEASURABLE -> {
                    val percent = if (habit.targetValue > 0) {
                        log.completedValue / habit.targetValue
                    } else 0f
                    percent >= 0.5f
                }
                else -> true
            }

            if (isDone) {
                tempStreak++
                maxStreak = maxOf(maxStreak, tempStreak)
            } else {
                tempStreak = 0
            }

            checkDate = checkDate.plusDays(1)
        }

        return Pair(currentStreak, maxStreak)
    }

    /**
     * ЕЖЕНЕДЕЛЬНЫЕ: считаем недели подряд
     */
    private suspend fun calculateWeeklyStreak(habit: HabitEntity): Pair<Int, Int> {
        val allLogs = db.habitLogDao().getAllLogsSync()

        // 🆕 Берём ВСЕ записи, включая старые с отрицательными баллами
        // Фильтр по статусу будет внутри, при расчёте прогресса
        val habitLogs = allLogs.filter { it.habitId == habit.id }

        android.util.Log.d("WeeklyStreak", "Всего логов для привычки: ${habitLogs.size}")

        if (habitLogs.isEmpty()) return Pair(0, 0)

        val createdDate = Instant.ofEpochMilli(habit.createdAt)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()

        val today = LocalDate.now()

        // Группируем логи по неделям
        val logsByWeek = habitLogs.groupBy { log ->
            LocalDate.parse(log.date, dateFormatter).with(DayOfWeek.MONDAY)
        }

        // Для каждой недели считаем сумму ТОЛЬКО обычных записей (не штрафов)
        val weekResults = mutableMapOf<LocalDate, Float>()
        for ((weekMonday, weekLogs) in logsByWeek) {
            val weekTotal = weekLogs
                .filter { it.status != LogStatus.MISSED }  // 🆕 исключаем только штрафы
                .sumOf { it.completedValue.toDouble() }
                .toFloat()
            weekResults[weekMonday] = weekTotal
            android.util.Log.d("WeeklyStreak", "Неделя $weekMonday: $weekTotal (записей: ${weekLogs.size}, без штрафов: ${weekLogs.count { it.status != LogStatus.MISSED }})")
        }

        // ... остальной код без изменений ...

        fun isWeekDone(weekMonday: LocalDate): Boolean {
            val weekTotal = weekResults[weekMonday] ?: 0f
            return when (habit.completionMode) {
                CompletionMode.CHECKABLE -> weekTotal >= 1f
                CompletionMode.MEASURABLE -> {
                    val percent = if (habit.targetValue > 0) {
                        weekTotal / habit.targetValue
                    } else 0f
                    percent >= 0.5f
                }
            }
        }

        // ТЕКУЩАЯ СЕРИЯ
        var currentStreak = 0
        var checkWeek = today.with(DayOfWeek.MONDAY)
        val firstWeek = createdDate.with(DayOfWeek.MONDAY)

        if (!isWeekDone(checkWeek)) {
            checkWeek = checkWeek.minusWeeks(1)
        }

        while (!checkWeek.isBefore(firstWeek)) {
            if (isWeekDone(checkWeek)) {
                currentStreak++
                checkWeek = checkWeek.minusWeeks(1)
            } else {
                break
            }
        }

        android.util.Log.d("WeeklyStreak", "Текущая серия: $currentStreak")

        // МАКСИМАЛЬНАЯ СЕРИЯ
        var maxStreak = 0
        var tempStreak = 0
        checkWeek = firstWeek
        val lastWeek = today.with(DayOfWeek.MONDAY)

        while (!checkWeek.isAfter(lastWeek)) {
            if (isWeekDone(checkWeek)) {
                tempStreak++
                maxStreak = maxOf(maxStreak, tempStreak)
            } else {
                tempStreak = 0
            }
            checkWeek = checkWeek.plusWeeks(1)
        }

        android.util.Log.d("WeeklyStreak", "Максимальная серия: $maxStreak")

        return Pair(currentStreak, maxStreak)
    }
}