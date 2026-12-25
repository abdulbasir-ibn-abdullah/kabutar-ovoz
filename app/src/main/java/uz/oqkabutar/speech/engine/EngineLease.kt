// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.engine

import uz.oqkabutar.speech.tts.TtsFloor

/**
 * Jonli tanish uchun yagona o'rin: ilova ekrani, AIDL jonli sessiyasi va ovozli klaviatura dvigatelni BIR VAQTDA
 * ishlatmaydi — ikkinchisi "band" holatini oladi.
 * [onAcquired] o'rin olingach, qulfdan tashqarida chaqiriladi.
 */
open class LeaseSlot(private val onAcquired: () -> Unit = {}) {
    class Lease internal constructor()

    private var holder: Lease? = null

    /** Null — band. */
    fun tryAcquire(): Lease? {
        val lease = synchronized(this) { if (holder == null) Lease().also { holder = it } else null }
        if (lease != null) onAcquired()
        return lease
    }

    val isHeld: Boolean @Synchronized get() = holder != null

    /** Eski yoki null [lease] yangi egasini bo'shatmaydi. */
    @Synchronized
    fun release(lease: Lease?) {
        if (lease != null && holder === lease) holder = null
    }
}

/** Yozish boshlansa o'qib berish to'xtaydi: aks holda mikrofon ilovaning o'z ovozini eshitadi. */
object EngineLease : LeaseSlot({ TtsFloor.interrupt("recording") })
