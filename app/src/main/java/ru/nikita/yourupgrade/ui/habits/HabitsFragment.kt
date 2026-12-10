package ru.nikita.yourupgrade.ui.habits

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import nl.dionsegijn.konfetti.core.Party
import nl.dionsegijn.konfetti.core.Position
import nl.dionsegijn.konfetti.core.emitter.Emitter
import ru.nikita.yourupgrade.data.local.entity.HabitEntity
import ru.nikita.yourupgrade.data.local.entity.HabitLogEntry
import ru.nikita.yourupgrade.data.local.entity.SkillCategoryEntity
import ru.nikita.yourupgrade.data.model.CompletionMode
import ru.nikita.yourupgrade.databinding.FragmentHabitsBinding
import java.util.concurrent.TimeUnit
import androidx.navigation.fragment.findNavController
import ru.nikita.yourupgrade.R
import ru.nikita.yourupgrade.data.local.entity.AchievementEntity
import ru.nikita.yourupgrade.ui.common.ConfirmDialogFragment
import ru.nikita.yourupgrade.ui.rewards.AchievementDialogFragment
import ru.nikita.yourupgrade.util.FeedbackManager
import java.time.LocalDate
import java.time.format.DateTimeFormatter

class HabitsFragment : Fragment() {

    private var _binding: FragmentHabitsBinding? = null
    private val binding get() = _binding!!
    private val viewModel: HabitsViewModel by viewModels()
    private lateinit var dailyAdapter: HabitAdapter
    private lateinit var weeklyAdapter: HabitAdapter

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHabitsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupAdapters()
        setupToggleGroup()
        setupFab()
        observeData()

        viewModel.onAchievementsEarned = { achievements ->
            showAchievementDialog(achievements)
        }
    }

    private fun setupAdapters() {
        dailyAdapter = HabitAdapter(
            onItemClick = { habit ->
                // 🎯 Переход на детали — используем ID destination напрямую
                val bundle = Bundle().apply {
                    //todo вынести в ключи
                    putLong("habitId", habit.id)
                }
                findNavController().navigate(
                    R.id.habitDetailFragment,
                    bundle
                )
            },
            onMarkDone = { habit ->
                viewModel.toggleHabitCompletion(habit.id)
                launchConfetti()                 // Конфетти при отметке!
                FeedbackManager.onHabitMarked()  // Воспроизводим звук и вибрацию
            },
            onRequestUnmark = { habit ->
                // 🆕 Показываем диалог здесь, во Fragment
                showUnmarkHabitDialog(habit)
            },
            onProgressClick = { habit -> showInputValueDialog(habit) }
        )

        weeklyAdapter = HabitAdapter(
            onItemClick = { habit ->
                // 🆕 Переход на экран деталей
                val bundle = Bundle().apply {
                    putLong("habitId", habit.id)
                }
                findNavController().navigate(
                    R.id.habitDetailFragment,
                    bundle
                )
            },
            onMarkDone = { habit ->
                viewModel.toggleHabitCompletion(habit.id)
                launchConfetti()                 // Конфетти при отметке!
                FeedbackManager.onHabitMarked()  // Воспроизводим звук и вибрацию
            },
            onRequestUnmark = { habit ->
                //   showUnmarkHabitDialog(habit)  // 🆕 Тот же диалог
            },
            onProgressClick = { habit -> showInputValueDialog(habit) }
        )

        binding.rvDailyHabits.layoutManager = LinearLayoutManager(requireContext())
        binding.rvDailyHabits.adapter = dailyAdapter

        binding.rvWeeklyHabits.layoutManager = LinearLayoutManager(requireContext())
        binding.rvWeeklyHabits.adapter = weeklyAdapter
    }

    private fun launchConfetti() {
        val party = Party(
            speed = 0f,
            maxSpeed = 30f,
            damping = 0.9f,
            spread = 360,
            colors = listOf(0xfce18a, 0xff726d, 0xf4306d, 0xb48def, 0x4CAF50),
            emitter = Emitter(duration = 200, TimeUnit.MILLISECONDS).max(80),
            position = Position.Relative(
                x = 0.5,
                y = 0.3
            )
        )

        binding.konfettiView.start(party)
    }

    // 🆕 Метод показа диалога ачивок
    private fun showAchievementDialog(achievements: List<AchievementEntity>) {
        // FeedbackManager.onAchievementEarned()  // звук + вибрация

        val dialog = AchievementDialogFragment().apply {
            this.achievements = achievements
        }
        dialog.show(childFragmentManager, "achievement")
    }

    private fun showInputValueDialog(habit: HabitUiItem) {

        Log.d("MyLog", "в диалоге ")
        val dialog = InputValueDialogFragment().apply {
            this.habitName = habit.name
            this.targetValue = habit.targetValue
            this.currentValue = habit.completedValue

            this.onValueEntered = { value ->
                viewModel.saveMeasurableValue(habit.id, value)
                launchConfetti()  // конфетти
                FeedbackManager.onHabitMarked() // Воспроизводим звук и вибрацию
            }
        }
        dialog.show(childFragmentManager, "input_value")
    }

    private fun showUnmarkHabitDialog(habit: HabitUiItem) {
        val todayStr = viewModel.selectedDate.value.format(
            java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd")
        )

        val dialog = ConfirmDialogFragment.newInstance(
            emoji = "↩️",
            title = "Отменить отметку?",
            message = "Отметка привычки '${habit.name}' за этот день будет удалена.",
            confirmText = "Отменить",
            cancelText = "Оставить",
            confirmColorRes = R.color.warning_orange
        )
        dialog.onConfirm = {
            viewModel.toggleHabitCompletion(habit.id)  // Переключаем (снимет отметку)
        }
        dialog.show(childFragmentManager, "unmark_habit")
    }

    private fun setupToggleGroup() {
        // По умолчанию активны ежедневные
        binding.buttonDaily.isChecked = true

        binding.toggleHabits.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isChecked) {
                when (checkedId) {
                    binding.buttonDaily.id -> showDaily()
                    binding.buttonWeekly.id -> showWeekly()
                }
            }
        }
    }


    private fun showDaily() {
        binding.dailyFrame.visibility = View.VISIBLE
        binding.weeklyFrame.visibility = View.GONE
    }

    private fun showWeekly() {
        binding.dailyFrame.visibility = View.GONE
        binding.weeklyFrame.visibility = View.VISIBLE
    }

    private fun setupFab() {
        binding.fabAddHabit.setOnClickListener {
            showAddDialog()
        }
    }

    private fun showAddDialog() {
        viewLifecycleOwner.lifecycleScope.launch {
            // Загружаем категории перед показом диалога
            val categories = viewModel.getCategories()

            val dialog = AddHabitDialogFragment().apply {
                setCategories(categories)  // 🆕 Передаём категории

                onHabitCreated = { name, categoryId, type, mode, target, unit, description ->
                    viewModel.addHabit(name, categoryId, type, mode, target, unit, description)
                }
            }
            dialog.show(childFragmentManager, "add_habit")
        }
    }

    private fun observeData() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {

                launch {
                    combine(
                        viewModel.dailyHabits,
                        viewModel.categories,
                        viewModel.logsForDate,
                        ::toUiItemsWithStatus
                    ).collect { uiItems ->
                        dailyAdapter.submitList(uiItems)
                        binding.tvEmptyDaily.visibility =
                            if (uiItems.isEmpty()) View.VISIBLE else View.GONE
                    }
                }

                launch {
                    combine(
                        viewModel.weeklyHabits,
                        viewModel.categories,
                        viewModel.logsForWeek,
                        ::toWeeklyUiItems
                    ).collect { uiItems ->
                        weeklyAdapter.submitList(uiItems)
                        binding.tvEmptyWeekly.visibility =
                            if (uiItems.isEmpty()) View.VISIBLE else View.GONE
                    }
                }

                launch {
                    viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                        viewModel.fullDayEvent.collect { isFullDay ->
                            if (isFullDay) {
                                Toast.makeText(
                                    requireContext(),
                                    "🎉 Все привычки на сегодня выполнены! Отличный день!",
                                    Toast.LENGTH_LONG
                                ).show()
                                viewModel.clearFullDayEvent()
                            }
                        }
                    }
                }
            }
        }
    }

    private fun toUiItemsWithStatus(
        habits: List<HabitEntity>,
        categories: List<SkillCategoryEntity>,
        logs: List<HabitLogEntry>
    ): List<HabitUiItem> {
        val categoryMap = categories.associateBy { it.id }
        val logMap = logs.associateBy { it.habitId }

        val items = habits.map { habit ->
            val category = categoryMap[habit.categoryId]
            val log = logMap[habit.id]

            val isDone = log != null
            val completedValue = when (habit.completionMode) {
                CompletionMode.CHECKABLE -> if (isDone) 1f else 0f
                CompletionMode.MEASURABLE -> log?.completedValue ?: 0f
            }

            HabitUiItem(
                id = habit.id,
                name = habit.name,
                categoryName = category?.name ?: "Без категории",
                categoryEmoji = category?.iconEmoji ?: "📌",
                type = habit.type,
                completionMode = habit.completionMode,
                targetValue = habit.targetValue,
                isDoneToday = isDone,
                completedValue = completedValue,
                unit = habit.unit
            )
        }

        return items.sortedWith(
            compareBy<HabitUiItem> { it.isFullyDone }
                .thenBy { it.name.lowercase() }
        )
    }

    private fun toWeeklyUiItems(
        habits: List<HabitEntity>,
        categories: List<SkillCategoryEntity>,
        weekLogs: List<HabitLogEntry>
    ): List<HabitUiItem> {
        val categoryMap = categories.associateBy { it.id }
        val logsByHabit = weekLogs.groupBy { it.habitId }

        val todayStr = LocalDate.now().format(
            DateTimeFormatter.ofPattern("yyyy-MM-dd")
        )

        val items = habits.map { habit ->
            val category = categoryMap[habit.categoryId]
            val habitLogs = logsByHabit[habit.id] ?: emptyList()

            // 🆕 Сумма за всю неделю
            val completedValue = habitLogs.sumOf { it.completedValue.toDouble() }.toFloat()

            // 🆕 Отдельно: есть ли отметка именно сегодня
            val todayLog = habitLogs.find { it.date == todayStr }
            val isDoneToday = todayLog != null

            HabitUiItem(
                id = habit.id,
                name = habit.name,
                categoryName = category?.name ?: "Без категории",
                categoryEmoji = category?.iconEmoji ?: "📌",
                type = habit.type,
                completionMode = habit.completionMode,
                targetValue = habit.targetValue,
                isDoneToday = isDoneToday,
                completedValue = completedValue,  // 🆕 накопленное за неделю
                unit = habit.unit
            )
        }

        return items.sortedWith(
            compareBy<HabitUiItem> { it.isFullyDone }
                .thenBy { it.name.lowercase() }
        )
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}