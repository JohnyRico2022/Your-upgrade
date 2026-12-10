package ru.nikita.yourupgrade.ui.user

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import kotlinx.coroutines.launch
import ru.nikita.yourupgrade.R
import ru.nikita.yourupgrade.databinding.FragmentUserBinding

class UserFragment : Fragment() {

    private var _binding: FragmentUserBinding? = null
    private val binding get() = _binding!!
    private val viewModel: UserViewModel by viewModels()
    private lateinit var categoryAdapter: CategoryAdapter

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentUserBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupCategoriesList()
        observeState()
    }

    private fun setupCategoriesList() {
        categoryAdapter = CategoryAdapter()
        binding.rvCategories.layoutManager = LinearLayoutManager(requireContext())
        binding.rvCategories.adapter = categoryAdapter
        binding.rvCategories.isNestedScrollingEnabled = false
    }

    private fun observeState() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    binding.tvUserName.text = state.userName
                    binding.tvMotivation.text = state.motivationQuote

                    // Крупный уровень
                    binding.tvLevel.text =
                        if (state.currentLevel >= 6) "Master" else state.currentLevel.toString()

                    // Прогресс-бар
                    binding.progressLevel.progress = (state.progressToNextLevel * 100).toInt()
                    binding.tvProgressLabel.text = state.progressLabel

                    // Статистика сегодня
                    binding.tvTodayStats.text = getString(
                        R.string.user_today_daily_format,
                        state.todayDoneCount,
                        state.todayTotalCount
                    )

                    binding.tvWeekStats.visibility = View.VISIBLE
                    binding.tvWeekStats.text = getString(
                        R.string.user_today_weekly_format,
                        state.weekDoneCount,
                        state.weekTotalCount
                    )

                    // Скрываем блок еженедельных, если их нет
                    binding.tvWeekStats.visibility =
                        if (state.weekTotalCount > 0) View.VISIBLE else View.GONE

                    // Категории
                    categoryAdapter.submitList(state.categories)

                    applyLevelBackground(state.currentLevel)
                }
            }
        }
    }

    // Метод смены фона
    private fun applyLevelBackground(level: Int) {
        val backgroundRes = when (level) {
            1 -> R.drawable.bg_level_1  // Бронза
            2 -> R.drawable.bg_level_2  // Серебро
            3 -> R.drawable.bg_level_3  // Золото
            4 -> R.drawable.bg_level_4  // Изумруд
            5 -> R.drawable.bg_level_5  // Рубин
            6 -> R.drawable.bg_level_master  // 🆕 Особый фон для Master
            else -> R.drawable.bg_level_1
        }
        binding.levelBackground.setBackgroundResource(backgroundRes)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}