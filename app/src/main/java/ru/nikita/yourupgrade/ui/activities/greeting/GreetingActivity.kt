package ru.nikita.yourupgrade.ui.activities.greeting

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.viewpager2.widget.ViewPager2
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import ru.nikita.yourupgrade.R
import ru.nikita.yourupgrade.databinding.ActivityGreetingBinding
import ru.nikita.yourupgrade.ui.activities.MainActivity
import ru.nikita.yourupgrade.util.PreferencesManager

class GreetingActivity : AppCompatActivity() {
    private lateinit var binding: ActivityGreetingBinding
    private lateinit var prefs: PreferencesManager
    private val dots = mutableListOf<View>()

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        applyTheme()
        super.onCreate(savedInstanceState)
        binding = ActivityGreetingBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = PreferencesManager(this)

        // Если не первый запуск — сразу в Main
        if (!prefs.isFirstLaunch) {
            navigateToMain()
            return
        }

        setupViewPager()
        setupIndicator()
    }

    private fun setupViewPager() {
        val adapter = GreetingPagerAdapter(
            onSkipClick = {
                // 🆕 Пропуск → сразу на финальный экран
                binding.viewPager.setCurrentItem(4, true)
            },
            onStartTrainingClick = {
                // 🆕 Начать обучение → экран 1
                binding.viewPager.setCurrentItem(1, true)
            },
            onNextClick = {
                val nextItem = binding.viewPager.currentItem + 1
                if (nextItem < 5) {  // 🆕 Теперь 5 экранов
                    binding.viewPager.setCurrentItem(nextItem, true)
                }
            },
            onStartClick = { name, gender ->
                //   prefs.saveUserName(name)
                prefs.userName = name
                prefs.saveUserGender(gender.name)
                prefs.setGreetingCompleted(true)

                startActivity(Intent(this, MainActivity::class.java))
                finish()
            }
        )

        binding.viewPager.adapter = adapter
        binding.viewPager.isUserInputEnabled = false


        binding.viewPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                updateIndicator(position)
                // 🆕 Запускаем анимацию когда страница становится активной
                binding.viewPager.post {
                    adapter.animatePage(position)
                }
            }
        })
    }



    private fun setupIndicator() {
        binding.indicatorContainer.removeAllViews()
        dots.clear()

        for (i in 0 until 5) {  // 🆕 5 точек
            val dot = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    dpToPx(8),
                    dpToPx(8)
                ).apply {
                    marginEnd = dpToPx(8)
                }
                background = ContextCompat.getDrawable(
                    this@GreetingActivity,
                    R.drawable.dot_inactive
                )
            }
            binding.indicatorContainer.addView(dot)
            dots.add(dot)
        }

        updateIndicator(0)
    }

    private fun updateIndicator(position: Int) {
        dots.forEachIndexed { index, dot ->
            val isActive = index == position
            val width = if (isActive) dpToPx(24) else dpToPx(8)

            dot.layoutParams.width = width
            dot.requestLayout()

            dot.background = ContextCompat.getDrawable(
                this,
                if (isActive) R.drawable.dot_active else R.drawable.dot_inactive
            )

            dot.animate()
                .setDuration(300)
                .start()
        }
    }

    private fun dpToPx(dp: Int): Int {
        return (dp * resources.displayMetrics.density).toInt()
    }


    private fun applyTheme() {
        val prefs = PreferencesManager(this)
        when (prefs.themeMode) {
            "light" -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
            "dark" -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
            else -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
        }
    }

    private fun navigateToMain() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}