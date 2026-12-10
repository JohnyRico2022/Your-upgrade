package ru.nikita.yourupgrade.ui.activities.greeting

import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.util.TypedValueCompat.dpToPx
import androidx.recyclerview.widget.RecyclerView
import ru.nikita.yourupgrade.R
import ru.nikita.yourupgrade.databinding.ItemFinalSlideBinding
import ru.nikita.yourupgrade.databinding.ItemInfoSlideBinding
import ru.nikita.yourupgrade.databinding.ItemWelcomeSlideBinding

class GreetingPagerAdapter(
    private val onSkipClick: () -> Unit,
    private val onStartTrainingClick: () -> Unit,
    private val onNextClick: () -> Unit,
    private val onStartClick: (name: String, gender: Gender) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private val infoViewHolders = mutableMapOf<Int, InfoViewHolder>()

    enum class Gender { MALE, FEMALE }

    companion object {
        const val TYPE_WELCOME = 0
        const val TYPE_INFO = 1
        const val TYPE_FINAL = 2
    }

    private val slidesData = listOf(
        SlideData(
            R.string.greeting_s1_c1_title, R.string.greeting_s1_c1_text,
            R.string.greeting_s1_c2_title, R.string.greeting_s1_c2_text,
            R.string.greeting_s1_c3_title, R.string.greeting_s1_c3_text,
            R.string.greeting_s1_next
        ),
        SlideData(
            R.string.greeting_s2_c1_title, R.string.greeting_s2_c1_text,
            R.string.greeting_s2_c2_title, R.string.greeting_s2_c2_text,
            R.string.greeting_s2_c3_title, R.string.greeting_s2_c3_text,
            R.string.greeting_s2_next
        ),
        SlideData(
            R.string.greeting_s3_c1_title, R.string.greeting_s3_c1_text,
            R.string.greeting_s3_c2_title, R.string.greeting_s3_c2_text,
            R.string.greeting_s3_c3_title, R.string.greeting_s3_c3_text,
            R.string.greeting_s3_next
        )
    )

    override fun getItemCount() = 5

    override fun getItemViewType(position: Int) = when (position) {
        0 -> TYPE_WELCOME
        in 1..3 -> TYPE_INFO
        else -> TYPE_FINAL
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return when (viewType) {
            TYPE_WELCOME -> {
                val binding = ItemWelcomeSlideBinding.inflate(
                    LayoutInflater.from(parent.context), parent, false
                )
                WelcomeViewHolder(binding)
            }
            TYPE_INFO -> {
                val binding = ItemInfoSlideBinding.inflate(
                    LayoutInflater.from(parent.context), parent, false
                )
                InfoViewHolder(binding)
            }
            else -> {
                val binding = ItemFinalSlideBinding.inflate(
                    LayoutInflater.from(parent.context), parent, false
                )
                FinalViewHolder(binding)
            }
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (holder) {
            is WelcomeViewHolder -> holder.bind()
            is InfoViewHolder -> {
                infoViewHolders[position] = holder
                holder.bind(slidesData[position - 1])
            }
            is FinalViewHolder -> holder.bind()
        }
    }

    override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
        super.onViewRecycled(holder)
        if (holder is InfoViewHolder) {
            infoViewHolders.entries.removeAll { it.value === holder }
        }
    }

    fun animatePage(position: Int) {
        if (position in 1..3) {
            infoViewHolders[position]?.restartAnimation()
        }
    }

    inner class WelcomeViewHolder(
        private val binding: ItemWelcomeSlideBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind() {
            binding.btnSkip.setOnClickListener { onSkipClick() }
            binding.btnStartTraining.setOnClickListener { onStartTrainingClick() }
        }
    }

    inner class InfoViewHolder(
        private val binding: ItemInfoSlideBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(data: SlideData) {
            val context = binding.root.context

            // Заполняем карточки из ресурсов
            binding.tvCard1Title.setText(data.card1TitleRes)
            binding.tvCard1Text.setText(data.card1TextRes)
            binding.tvCard2Title.setText(data.card2TitleRes)
            binding.tvCard2Text.setText(data.card2TextRes)
            binding.tvCard3Title.setText(data.card3TitleRes)
            binding.tvCard3Text.setText(data.card3TextRes)
            binding.btnNext.setText(data.nextButtonRes)

            binding.btnNext.setOnClickListener { onNextClick() }

            // 🆕 Сбрасываем состояние карточек
            resetCardsState()

            // 🆕 Запускаем анимацию после того как view будет готов
            binding.root.post {
                animateCardsIn()
            }
        }

        // 🆕 Публичный метод для повторного запуска анимации
        fun restartAnimation() {
            resetCardsState()
            binding.root.post {
                animateCardsIn()
            }
        }

        private fun resetCardsState() {
            val cards = listOf(binding.card1, binding.card2, binding.card3)
            cards.forEach { card ->
                card.animate().cancel()
                card.alpha = 0f
                card.translationY = 50 * card.resources.displayMetrics.density
            }
            binding.btnNext.isEnabled = false
            binding.btnNext.alpha = 0.5f
        }

        private fun animateCardsIn() {
            val cards = listOf(binding.card1, binding.card2, binding.card3)

            cards.forEachIndexed { index, card ->
                card.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(1_000)
                    .setStartDelay(index * 1_000L)
                    .withEndAction {
                        if (index == 2) {
                            binding.btnNext.isEnabled = true
                            binding.btnNext.alpha = 1f
                        }
                    }
                    .start()
            }
        }
    }
    inner class FinalViewHolder(
        private val binding: ItemFinalSlideBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind() {
            var selectedGender: Gender? = null

            binding.etName.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    updateButtonState(s?.toString() ?: "", selectedGender)
                }
                override fun afterTextChanged(s: Editable?) {}
            })

            binding.rgGender.setOnCheckedChangeListener { _, checkedId ->
                selectedGender = when (checkedId) {
                    binding.rbMale.id -> Gender.MALE
                    binding.rbFemale.id -> Gender.FEMALE
                    else -> null
                }
                updateButtonState(binding.etName.text?.toString() ?: "", selectedGender)
            }

            binding.btnStart.setOnClickListener {
                val name = binding.etName.text?.toString()?.trim() ?: ""
                val gender = selectedGender ?: Gender.MALE
                onStartClick(name, gender)
            }
        }

        private fun updateButtonState(name: String, gender: Gender?) {
            val isValid = name.length >= 2 && gender != null
            binding.btnStart.isEnabled = isValid
            binding.btnStart.alpha = if (isValid) 1f else 0.5f
        }
    }

    data class SlideData(
        val card1TitleRes: Int, val card1TextRes: Int,
        val card2TitleRes: Int, val card2TextRes: Int,
        val card3TitleRes: Int, val card3TextRes: Int,
        val nextButtonRes: Int
    )
}