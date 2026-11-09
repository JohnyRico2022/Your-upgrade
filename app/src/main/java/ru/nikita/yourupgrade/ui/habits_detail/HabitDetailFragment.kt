package ru.nikita.yourupgrade.ui.habits_detail

import android.graphics.Typeface
import android.os.Bundle
import android.view.GestureDetector
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.View.GONE
import android.view.ViewGroup
import android.widget.PopupMenu
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import ru.nikita.yourupgrade.R
import ru.nikita.yourupgrade.data.local.entity.HabitEntity
import ru.nikita.yourupgrade.data.model.CompletionMode
import ru.nikita.yourupgrade.data.model.HabitType
import ru.nikita.yourupgrade.databinding.FragmentHabitDetailBinding
import ru.nikita.yourupgrade.ui.habits.DayCompletionStatus

class HabitDetailFragment : Fragment() {

    private var _binding: FragmentHabitDetailBinding? = null
    private val binding get() = _binding!!
    private val viewModel: HabitDetailViewModel by viewModels()
    private lateinit var dayAdapter: DayStatusAdapter
    private lateinit var gestureDetector: GestureDetector

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHabitDetailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        //todo вынести в ключи
        val habitId = arguments?.getLong("habitId", -1L) ?: -1L
        if (habitId == -1L) {
            parentFragmentManager.popBackStack()
            return
        }

        viewModel.setHabitId(habitId)

        setupWeekRecyclerView()
        setupNavigationButtons()
        observeData()
    }

    private fun setupWeekRecyclerView() {
        dayAdapter = DayStatusAdapter()
        binding.rvWeekDays.layoutManager = LinearLayoutManager(
            requireContext(),
            LinearLayoutManager.HORIZONTAL,
            false
        )
        binding.rvWeekDays.adapter = dayAdapter
    }

    private fun setupNavigationButtons() {
        binding.arrowLeft.setOnClickListener {
            viewModel.previousWeek()
        }
        binding.arrowRight.setOnClickListener {
            viewModel.nextWeek()
        }
    }

    private fun observeData() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    viewModel.habit,
                    viewModel.weekLogs,
                    viewModel.weekOffset
                ) { habit, logs, offset ->
                    if (habit != null) {
                        /** Заголовок */
                        binding.tvHabitName.text = habit.name

                        binding.btnMenu.setOnClickListener {
                            showHabitMenu()
                        }

                        /** Описание */
                        val description = habit.description.ifEmpty {
                            getString(R.string.habit_detail_default_description)
                        }
                        binding.tvDescription.text = description

                        /** Диапазон дат */
                        binding.tvWeekRange.text = viewModel.getWeekRangeLabel()

                        /** Категория */
                        val typeLabel = when (habit.type) {
                            HabitType.DAILY -> getString(R.string.habit_detail_type_daily)
                            HabitType.WEEKLY -> getString(R.string.habit_detail_type_weekly)
                        }
                        binding.tvCategoryInfo.text = typeLabel

                        /** Цель */
                        binding.tvTargetInfo.text = when (habit.completionMode) {
                            CompletionMode.MEASURABLE -> getString(
                                R.string.habit_detail_mode_measurable_format,
                                habit.targetValue.toLong(),
                                habit.unit
                            )

                            CompletionMode.CHECKABLE -> getString(R.string.habit_detail_mode_checkable)
                        }

                        /** Заголовок недели */
                        binding.tvWeekTitle.text = viewModel.getWeekTitle()

                        /** Блокировка кнопки вперёд на текущей неделе */
                        val isCurrentWeek = offset == 0
                        binding.arrowRight.isEnabled = !isCurrentWeek
                        binding.arrowRight.alpha = if (isCurrentWeek) 0.3f else 1.0f

                        /** Дни недели */
                        val weekStatuses = viewModel.buildWeekStatuses(habit, logs)
                        dayAdapter.submitList(weekStatuses)

                        /** Сводка */
                        val doneCount = weekStatuses.count {
                            it.status == DayCompletionStatus.DONE ||
                                    it.status == DayCompletionStatus.PARTIAL
                        }
                        val totalDays = weekStatuses.count {
                            it.status != DayCompletionStatus.NOT_CREATED
                        }

                        binding.tvWeekSummary.text = resources.getQuantityString(
                            R.plurals.habit_detail_week_summary_format,
                            totalDays,
                            doneCount,
                            totalDays
                        )

                        if (habit.type == HabitType.WEEKLY)
                            binding.tvWeekSummary.visibility = GONE


                        // 🆕 Отображаем стрик
                        val (currentStreak, maxStreak) = viewModel.calculateHabitStreak(habit)
                        binding.tvCurrentStreak.text = currentStreak.toString()
                        binding.tvMaxStreak.text = maxStreak.toString()

                        // 🆕 Правильное склонение в зависимости от типа привычки
                        val unitWord = when (habit.type) {
                            HabitType.DAILY -> getDayWord(currentStreak)
                            HabitType.WEEKLY -> getWeekWord(currentStreak)
                        }
                        binding.tvCurrentStreakLabel.text = "Текущий: $unitWord"

                        val maxUnitWord = when (habit.type) {
                            HabitType.DAILY -> getDayWord(maxStreak)
                            HabitType.WEEKLY -> getWeekWord(maxStreak)
                        }
                        binding.tvMaxStreakLabel.text = "Рекорд: $maxUnitWord"

                    }
                }.collect { }
            }
        }
    }

    private fun getDayWord(count: Int): String {
        val lastDigit = count % 10
        val lastTwoDigits = count % 100

        return when {
            lastTwoDigits in 12..14 -> "дней"
            lastDigit == 1 -> "день"
            lastDigit in 2..4 -> "дня"
            else -> "дней"
        }
    }

    private fun getWeekWord(count: Int): String {
        val lastDigit = count % 10
        val lastTwoDigits = count % 100

        return when {
            lastTwoDigits in 12..14 -> "недель"
            lastDigit == 1 -> "неделя"
            lastDigit in 2..4 -> "недели"
            else -> "недель"
        }
    }

    private fun showHabitMenu() {
        val popup = PopupMenu(requireContext(), binding.btnMenu)
        popup.menu.add(0, 1, 0, getString(R.string.habit_detail_menu_rename))
        //  popup.menu.add(0, 2, 1, getString(R.string.habit_detail_menu_delete))

        popup.setOnMenuItemClickListener { menuItem ->
            when (menuItem.itemId) {
                1 -> {
                    val habit = viewModel.habit.value
                    if (habit != null) showRenameDialog(habit)
                    true
                }

                /*  2 -> {
                      //todo  В будущие релизы
                      Toast.makeText(requireContext(), "Скоро будет", Toast.LENGTH_SHORT).show()
                      true
                  }*/

                else -> false
            }
        }

        popup.show()
    }

    private fun showRenameDialog(habit: HabitEntity) {
        viewLifecycleOwner.lifecycleScope.launch {
            val categories = viewModel.getCategories()

            val dialog = RenameHabitDialogFragment().apply {
                this.habitName = habit.name
                this.currentCategoryId = habit.categoryId
                this.categories = categories

                onHabitUpdated = { newName, newCategoryId, newDescription ->
                    viewModel.updateHabit(
                        habit.copy(
                            name = newName,
                            categoryId = newCategoryId,
                            description = newDescription
                        )
                    )
                }
            }
            dialog.show(childFragmentManager, "rename_habit")
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}