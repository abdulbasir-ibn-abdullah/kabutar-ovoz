// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.engine

/**
 * Jonli tanish uchun yagona o'rin: ilova ekrani, AIDL jonli sessiyasi va ovozli klaviatura dvigatelni BIR VAQTDA
 * ishlatmaydi — ikkinchisi "band" holatini oladi.
 */
open class LeaseSlot {
    class Lease internal constructor()

    private var holder: Lease? = null

    /** Null — band. */
    @Synchronized
    fun tryAcquire(): Lease? = if (holder == null) Lease().also { holder = it } else null

    /** Eski yoki null [lease] yangi egasini bo'shatmaydi. */
    @Synchronized
    fun release(lease: Lease?) {
        if (lease != null && holder === lease) holder = null
    }
}

object EngineLease : LeaseSlot()
