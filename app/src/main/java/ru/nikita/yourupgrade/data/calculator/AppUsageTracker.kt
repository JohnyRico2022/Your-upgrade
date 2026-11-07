package ru.nikita.yourupgrade.data.calculator

import ru.nikita.yourupgrade.data.local.AppDatabase
import ru.nikita.yourupgrade.data.local.entity.AppUsageEntity
import java.time.LocalDate
import java.time.format.DateTimeFormatter

object AppUsageTracker {

    private val dateFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")

    /**
     * Записывает заход и возвращает текущую серию дней подряд.
     */
    suspend fun trackAndGetStreak(db: AppDatabase): Int {
        val today = LocalDate.now()
        val todayStr = today.format(dateFormatter)

        // 1. Записываем заход (если ещё не было)
        if (db.appUsageDao().getUsageByDate(todayStr) == null) {
            db.appUsageDao().insertUsage(AppUsageEntity(date = todayStr))
        }

        // 2. Читаем все даты одним запросом
        val dates = db.appUsageDao().getAllUsageDates().toSet()

        // 3. Считаем серию назад от сегодня
        return calculateStreak(dates, today)
    }

    /**
     * Читает текущую серию без записи захода (для экрана ачивок).
     */
    suspend fun getCurrentStreak(db: AppDatabase): Int {
        val dates = db.appUsageDao().getAllUsageDates().toSet()
        return calculateStreak(dates, LocalDate.now())
    }

    private fun calculateStreak(dates: Set<String>, today: LocalDate): Int {
        var streak = 0
        var checkDate = today

        while (dates.contains(checkDate.format(dateFormatter))) {
            streak++
            checkDate = checkDate.minusDays(1)
        }

        return streak
    }
}