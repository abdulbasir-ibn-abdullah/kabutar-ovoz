// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.service

/**
 * Jonli sessiya qo'riqchisi (sof; vaqt — millisoniyada, tashqaridan). Pipe'dan [idleMs] davomida bayt kelmasa —
 * bekor qilish; to'xtatilgan/bekor qilingan sessiya [stopMs] ichida tugamasa (bloklangan `read` uyg'onmadi) —
 * majburan yakunlash. Har harakat bir marta qaytariladi.
 */
class StreamWatchdog(startMs: Long, private val idleMs: Long = 10_000, private val stopMs: Long = 5_000) {
    enum class Action { NONE, CANCEL, FORCE_END }

    private var lastBytes = startMs
    private var stoppedAt = -1L
    private var cancelSent = false
    private var endSent = false

    @Synchronized
    fun onBytes(now: Long) {
        lastBytes = now
    }

    @Synchronized
    fun onStop(now: Long) {
        if (stoppedAt < 0) stoppedAt = now
    }

    @Synchronized
    fun check(now: Long): Action = when {
        stoppedAt >= 0 -> if (!endSent && now - stoppedAt >= stopMs) Action.FORCE_END.also { endSent = true } else Action.NONE
        !cancelSent && now - lastBytes >= idleMs -> Action.CANCEL.also { cancelSent = true }
        else -> Action.NONE
    }
}
