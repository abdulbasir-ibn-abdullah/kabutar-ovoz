package uz.oqkabutar.speech.service

import android.content.Context
import android.content.pm.PackageManager
import android.os.Binder
import android.os.Process

/**
 * Servisni kim chaqirayotganini tekshiradi. Ikki qatlam:
 *  1) manifestdagi `signature` ruxsati (tizim ulanishning o'zini to'sadi);
 *  2) shu yerda kodda: chaqiruvchi ilova AYNAN SHU ilova bilan bir xil sertifikat bilan imzolanganmi.
 * Ikkinchi qatlam — ruxsat tizimidagi kutilmagan holatlarga (masalan, eski Android'larda ruxsatni boshqa ilova
 * birinchi e'lon qilgan bo'lsa) qarshi qo'shimcha himoya.
 */
object CallerCheck {
    const val PERMISSION = "uz.oqkabutar.speech.permission.TRANSCRIBE"

    /** Binder oqimida chaqiriladi. Ruxsat bo'lmasa SecurityException (AIDL uni chaqiruvchiga yetkazadi). */
    fun enforce(context: Context) {
        val uid = Binder.getCallingUid()
        if (uid == Process.myUid()) return
        if (context.checkCallingPermission(PERMISSION) != PackageManager.PERMISSION_GRANTED) {
            throw SecurityException("permission_denied")
        }
        if (context.packageManager.checkSignatures(Process.myUid(), uid) != PackageManager.SIGNATURE_MATCH) {
            throw SecurityException("signature_mismatch")
        }
    }

    fun callerName(context: Context): String =
        context.packageManager.getPackagesForUid(Binder.getCallingUid())?.joinToString(",") ?: "uid:${Binder.getCallingUid()}"
}
