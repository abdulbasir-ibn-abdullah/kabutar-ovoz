// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.ime

import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InputFieldsTest {
    private val text = InputType.TYPE_CLASS_TEXT

    @Test fun allPasswordVariantsAreDetected() {
        listOf(
            text or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            text or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            text or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD,
            text or InputType.TYPE_TEXT_VARIATION_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
        ).forEach { assertTrue("inputType=$it", InputFields.isPassword(it)) }
    }

    @Test fun ordinaryFieldsAreNotPasswords() {
        listOf(
            0,
            text,
            text or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            text or InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            text or InputType.TYPE_TEXT_VARIATION_URI,
            text or InputType.TYPE_TEXT_FLAG_MULTI_LINE,
            InputType.TYPE_CLASS_NUMBER,
            InputType.TYPE_CLASS_PHONE,
            InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_TIME,
        ).forEach { assertFalse("inputType=$it", InputFields.isPassword(it)) }
    }

    @Test fun enterFollowsEditorAction() {
        listOf(
            EditorInfo.IME_ACTION_GO, EditorInfo.IME_ACTION_SEARCH, EditorInfo.IME_ACTION_SEND,
            EditorInfo.IME_ACTION_NEXT, EditorInfo.IME_ACTION_DONE, EditorInfo.IME_ACTION_PREVIOUS,
        ).forEach { assertEquals(EnterKey.Action(it), InputFields.enterKey(it or EditorInfo.IME_FLAG_NO_FULLSCREEN, null, 0)) }
    }

    @Test fun enterIsNewlineWithoutAction() {
        assertEquals(EnterKey.Newline, InputFields.enterKey(EditorInfo.IME_ACTION_NONE, null, 0))
        assertEquals(EnterKey.Newline, InputFields.enterKey(EditorInfo.IME_ACTION_UNSPECIFIED, null, 0))
        assertEquals(
            EnterKey.Newline,
            InputFields.enterKey(EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_ENTER_ACTION, null, 0),
        )
    }

    @Test fun customActionLabelWins() {
        assertEquals(EnterKey.Action(42), InputFields.enterKey(EditorInfo.IME_ACTION_UNSPECIFIED, "Post", 42))
    }
}
