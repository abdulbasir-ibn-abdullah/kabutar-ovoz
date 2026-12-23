// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.ime

import android.view.inputmethod.InputConnection

/** [ImeEditor] — bitta [InputConnection] ustida (sessiya boshida olinadi, boshqa maydonga yozib bo'lmaydi). */
class ConnectionEditor(private val ic: InputConnection) : ImeEditor {
    override fun textBefore(n: Int): CharSequence? = ic.getTextBeforeCursor(n, 0)
    override fun textAfter(n: Int): CharSequence? = ic.getTextAfterCursor(n, 0)
    override fun hasSelection(): Boolean = !ic.getSelectedText(0).isNullOrEmpty()
    override fun setComposing(text: String) {
        ic.setComposingText(text, 1)
    }

    override fun commit(text: String, cursorAtEnd: Boolean) {
        ic.commitText(text, if (cursorAtEnd) 1 else 0)
    }

    override fun finishComposing() {
        ic.finishComposingText()
    }

    /** Bir nechta o'zgarish maydonga bitta bo'lib ko'rinadi. */
    fun batch(block: () -> Unit) {
        ic.beginBatchEdit()
        try {
            block()
        } finally {
            ic.endBatchEdit()
        }
    }
}
