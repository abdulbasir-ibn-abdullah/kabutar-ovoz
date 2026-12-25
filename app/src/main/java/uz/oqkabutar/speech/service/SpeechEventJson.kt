// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.service

import org.json.JSONObject

/** Events of a reading session (docs/PROTOCOL.md "Reading aloud"). They never contain the text. */
object SpeechEventJson {
    fun started(session: String): String = event("started", session).toString()
    fun done(session: String): String = event("done", session).toString()
    fun stopped(session: String, reason: String): String = event("stopped", session).put("reason", reason).toString()
    fun error(session: String, code: String): String = event("error", session).put("error", code).toString()

    private fun event(type: String, session: String) = JSONObject().put("t", type).put("session", session)
}
