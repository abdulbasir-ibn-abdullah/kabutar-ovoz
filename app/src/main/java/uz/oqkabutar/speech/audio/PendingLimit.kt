// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.audio

import java.util.concurrent.atomic.AtomicInteger

/** Worker navbatida tanilishini kutayotgan ovoz bo'laklari chegarasi (sekin telefonda xotira cheksiz o'smasin). */
class PendingLimit(private val max: Int) {
    private val count = AtomicInteger()

    /** false — navbat to'la (bo'lak qabul qilinmadi). */
    fun tryEnter(): Boolean {
        if (count.incrementAndGet() <= max) return true
        count.decrementAndGet()
        return false
    }

    fun leave() {
        count.decrementAndGet()
    }
}
