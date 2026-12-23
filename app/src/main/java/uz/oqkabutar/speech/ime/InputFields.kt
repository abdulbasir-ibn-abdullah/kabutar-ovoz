// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.ime

import android.text.InputType
import android.view.inputmethod.EditorInfo

/** Enter tugmasi nima qiladi. */
sealed class EnterKey {
    data class Action(val id: Int) : EnterKey()
    object Newline : EnterKey()
}

/** Matn maydoni xususiyatlari (`EditorInfo`) bo'yicha sof qarorlar. */
object InputFields {
    fun isPassword(inputType: Int): Boolean {
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return when (inputType and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_TEXT -> variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
    }

    fun enterKey(imeOptions: Int, actionLabel: CharSequence?, actionId: Int): EnterKey {
        if (imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) return EnterKey.Newline
        if (actionLabel != null && actionId != 0) return EnterKey.Action(actionId)
        val action = imeOptions and EditorInfo.IME_MASK_ACTION
        return if (action == EditorInfo.IME_ACTION_NONE || action == EditorInfo.IME_ACTION_UNSPECIFIED) {
            EnterKey.Newline
        } else {
            EnterKey.Action(action)
        }
    }
}
