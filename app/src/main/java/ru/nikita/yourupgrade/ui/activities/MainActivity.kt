package ru.nikita.yourupgrade.ui.activities

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.navigation.NavOptions
import androidx.navigation.fragment.NavHostFragment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import ru.nikita.yourupgrade.R
import ru.nikita.yourupgrade.alarm.PenaltyChecker
import ru.nikita.yourupgrade.data.calculator.AchievementChecker
import ru.nikita.yourupgrade.data.calculator.AppUsageTracker
import ru.nikita.yourupgrade.data.local.AppDatabase
import ru.nikita.yourupgrade.data.local.entity.AchievementEntity
import ru.nikita.yourupgrade.databinding.ActivityMainBinding
import ru.nikita.yourupgrade.ui.rewards.AchievementDialogFragment
import ru.nikita.yourupgrade.util.PreferencesManager

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: PreferencesManager
    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = PreferencesManager(this)

        requestNotificationPermission()
        setupNavigation()
        trackAppUsage()
        PenaltyChecker.checkAndApplyPenalties(this)
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun setupNavigation() {
        val navHostFragment = supportFragmentManager.findFragmentById(R.id.navHostFragment) as NavHostFragment
        val navController = navHostFragment.navController

        binding.bottomNavigation.onTabSelected = { position ->
            val destinationId = when (position) {
                0 -> R.id.habitsFragment
                1 -> R.id.historyFragment
                2 -> R.id.rewardsFragment
                3 -> R.id.settingsFragment
                else -> R.id.habitsFragment
            }
            navController.navigate(
                destinationId, null, NavOptions.Builder()
                    .setPopUpTo(R.id.nav_graph, false)
                    .setLaunchSingleTop(true)
                    .build()
            )

            setFabActive(false)
        }

        // Синхронизация при навигации назад/вперёд
        navController.addOnDestinationChangedListener { _, destination, _ ->
            binding.bottomNavigation.setActiveByFragment(destination.id)
        }

        // FAB
        binding.fabUser.setOnClickListener {
            navController.navigate(
                R.id.userFragment, null, NavOptions.Builder()
                    .setPopUpTo(R.id.nav_graph, false)
                    .setLaunchSingleTop(true)
                    .build()
            )

            setFabActive(true)
            binding.bottomNavigation.deActiveTab()
        }

        binding.bottomNavigation.selectTab(0)
    }

    private fun setFabActive(isActive: Boolean) {
        val colorId: Int = if (isActive) android.R.color.white else android.R.color.black
        binding.fabUser.imageTintList = ColorStateList.valueOf(this.getColor(colorId))
    }

    private fun trackAppUsage() {
        CoroutineScope(Dispatchers.IO).launch {
            val db = AppDatabase.getDatabase(this@MainActivity)
            val streak = AppUsageTracker.trackAndGetStreak(db)

            // Проверяем ачивки
            AchievementChecker.checkAppUsage(this@MainActivity) { newAchievements ->
                // Показываем результат в зависимости от того что получили
                CoroutineScope(Dispatchers.Main).launch {
                    when {
                        // Есть новая ачивка - показываем её
                        newAchievements.isNotEmpty() -> {
                            showAchievementDialog(newAchievements)
                        }
                        // Нет ачивок, но серия > 1 - показываем серию
                        streak > 1 -> {
                            showStreakToast(streak)
                        }
                        // Первый день
                        else -> {
                            showFirstDayToast()
                        }
                    }
                }
            }
        }
    }

    // 🆕 Показ красивого диалога с конфетти
    private fun showAchievementDialog(achievements: List<AchievementEntity>) {
        val dialog = AchievementDialogFragment().apply {
            this.achievements = achievements
        }
        dialog.show(supportFragmentManager, "achievement")
    }

    private fun showStreakToast(streak: Int) {
        val message = "🔥 $streak ${dayWord(streak)} подряд!"
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun showFirstDayToast() {
        Toast.makeText(this, "🌱 Новый старт! День 1", Toast.LENGTH_SHORT).show()
    }

    private fun dayWord(count: Int): String {
        val lastDigit = count % 10
        val lastTwoDigits = count % 100
        return when {
            lastTwoDigits in 12..14 -> "дней"
            lastDigit == 1 -> "день"
            lastDigit in 2..4 -> "дня"
            else -> "дней"
        }
    }
}