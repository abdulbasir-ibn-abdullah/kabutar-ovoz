// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.live

import android.content.Context
import android.graphics.Color
import android.text.Spannable
import android.text.style.BackgroundColorSpan
import android.text.style.UnderlineSpan
import android.util.AttributeSet
import android.widget.EditText

/**
 * Tahrirlanadigan matn maydoni: jonli matn kursor joyiga yoziladi ([LiveTextInserter]), foydalanuvchi tizim
 * klaviaturasi bilan tuzatadi. Kursor o'zgarishini [onSelection] orqali bildiradi.
 */
class LiveEditText @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    EditText(context, attrs) {
    var onSelection: (() -> Unit)? = null

    private val underline = UnderlineSpan()
    private val highlight = BackgroundColorSpan(Color.argb(40, 0, 150, 136))

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        super.onSelectionChanged(selStart, selEnd)
        onSelection?.invoke()
    }

    /** [LiveTextInserter] uchun moslagich. */
    val target: TextTarget = object : TextTarget {
        override val text: CharSequence get() = this@LiveEditText.text ?: ""
        override val selStart: Int get() = selectionStart.coerceAtLeast(0)
        override val selEnd: Int get() = selectionEnd.coerceAtLeast(0)

        override fun replace(start: Int, end: Int, with: String) {
            val e = this@LiveEditText.text ?: return
            e.replace(start, end, with)
        }

        override fun select(pos: Int) {
            val len = this@LiveEditText.text?.length ?: 0
            setSelection(pos.coerceIn(0, len))
        }

        override fun markLive(start: Int, end: Int) {
            val e = this@LiveEditText.text ?: return
            e.removeSpan(underline)
            e.removeSpan(highlight)
            if (end > start && end <= e.length) {
                e.setSpan(underline, start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                e.setSpan(highlight, start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
    }
}
