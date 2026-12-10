package ru.nikita.yourupgrade.ui.common

import android.app.Dialog
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.fragment.app.DialogFragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import ru.nikita.yourupgrade.R
import ru.nikita.yourupgrade.databinding.DialogConfirmBinding

class ConfirmDialogFragment : DialogFragment() {

    // Параметры через companion
    companion object {
        private const val ARG_EMOJI = "emoji"
        private const val ARG_TITLE = "title"
        private const val ARG_MESSAGE = "message"
        private const val ARG_CONFIRM_TEXT = "confirm_text"
        private const val ARG_CANCEL_TEXT = "cancel_text"
        private const val ARG_CONFIRM_COLOR = "confirm_color"

        /**
         * Универсальная фабрика для создания диалога.
         * @param confirmColorRes Цвет кнопки подтверждения (R.color...)
         */
        fun newInstance(
            emoji: String,
            title: String,
            message: String,
            confirmText: String = "Подтвердить",
            cancelText: String = "Отмена",
            confirmColorRes: Int = R.color.error_red
        ): ConfirmDialogFragment {
            return ConfirmDialogFragment().apply {
                arguments = Bundle().apply {
                    putString(ARG_EMOJI, emoji)
                    putString(ARG_TITLE, title)
                    putString(ARG_MESSAGE, message)
                    putString(ARG_CONFIRM_TEXT, confirmText)
                    putString(ARG_CANCEL_TEXT, cancelText)
                    putInt(ARG_CONFIRM_COLOR, confirmColorRes)
                }
            }
        }
    }

    // Колбэки
    var onConfirm: (() -> Unit)? = null
    var onCancel: (() -> Unit)? = null

    private var _binding: DialogConfirmBinding? = null
    private val binding get() = _binding!!

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        _binding = DialogConfirmBinding.inflate(layoutInflater)

        // Заполняем данные
        val emoji = arguments?.getString(ARG_EMOJI) ?: "⚠️"
        val title = arguments?.getString(ARG_TITLE) ?: ""
        val message = arguments?.getString(ARG_MESSAGE) ?: ""
        val confirmText = arguments?.getString(ARG_CONFIRM_TEXT) ?: "Подтвердить"
        val cancelText = arguments?.getString(ARG_CANCEL_TEXT) ?: "Отмена"
        val confirmColorRes = arguments?.getInt(ARG_CONFIRM_COLOR) ?: R.color.error_red

        binding.tvDialogEmoji.text = emoji
        binding.tvDialogTitle.text = title
        binding.tvDialogMessage.text = message
        binding.btnDialogConfirm.text = confirmText
        binding.btnDialogCancel.text = cancelText

        // Цвет кнопки подтверждения
        val confirmColor = ContextCompat.getColor(requireContext(), confirmColorRes)
        binding.btnDialogConfirm.setBackgroundColor(confirmColor)
        binding.btnDialogConfirm.setTextColor(
            ContextCompat.getColor(requireContext(), android.R.color.white)
        )

        // Обработчики
        binding.btnDialogConfirm.setOnClickListener {
            onConfirm?.invoke()
            dismiss()
        }

        binding.btnDialogCancel.setOnClickListener {
            onCancel?.invoke()
            dismiss()
        }

        // 🆕 ИСПРАВЛЕНО: создаём диалог БЕЗ setBackground(null)
        return MaterialAlertDialogBuilder(requireContext())
            .setView(binding.root)
            .create()
            .apply {
                // Прозрачный фон устанавливаем ПОСЛЕ создания
                window?.setBackgroundDrawableResource(android.R.color.transparent)
                window?.setDimAmount(0.6f)  // Затемнение фона
            }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}