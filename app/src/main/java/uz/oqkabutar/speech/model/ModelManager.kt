// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.model

import android.content.Context
import android.net.Uri
import android.util.Log
import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.GZIPInputStream
import java.util.zip.ZipException

/**
 * Model fayllari: ilovaning shaxsiy papkasi `files/models/` (boshqa ilovalar ko'rmaydi, zaxiraga tushmaydi).
 * Yuklash serverdan BIR MARTA (sha256 + hajm tekshiruvi bilan), yoki sinov uchun fayldan.
 * Tarmoqqa faqat shu yerda chiqiladi; ovoz/matn hech qachon yuborilmaydi.
 */
object ModelManager {
    private const val TAG = "KabutarSpeech"
    private const val PREFS = "speech_models"
    private const val KEY_PACK = "pack"
    private const val KEY_REMOVED = "removed_" // + file name: deleted by the user, never downloaded by itself

    private const val KEY_CHOICE = "choice"

    class ModelException(val code: String) : Exception(code)

    private val lidClaimed = AtomicBoolean()

    /** True once per process: the automatic fetch of a missing tinylid is not repeated at every return to the app. */
    fun claimLidDownload(): Boolean = lidClaimed.compareAndSet(false, true)

    @Volatile private var opened: ModelStore? = null

    /** One store per process. Opening it removes leftovers of a killed process before any install can start. */
    private fun store(ctx: Context): ModelStore = opened ?: synchronized(this) {
        opened ?: ModelStore(File(ctx.applicationContext.filesDir, "models").apply { mkdirs() }).also {
            it.cleanStale()
            opened = it
        }
    }

    fun dir(ctx: Context): File = store(ctx).dir.apply { mkdirs() }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isPresent(ctx: Context, f: ModelFile): Boolean = File(dir(ctx), f.name).let { it.isFile && it.length() == f.size }

    /** Asosiy (birinchi tanlangan) va fayllari to'liq bo'lgan model, yoki null. Fayl tanish shuni ishlatadi. */
    fun installedPack(ctx: Context): ModelPack? {
        val pack = ModelCatalog.pack(prefs(ctx).getString(KEY_PACK, null)) ?: return installedPacks(ctx).firstOrNull()
        return if (isInstalled(ctx, pack)) pack else installedPacks(ctx).firstOrNull()
    }

    /** Paket ishlatishga tayyormi (model + VAD fayllari to'liq). */
    fun isInstalled(ctx: Context, pack: ModelPack): Boolean = isPresent(ctx, pack.asr) && isPresent(ctx, ModelCatalog.VAD)

    /** The language fixed in the language window, or null (automatic). Never used for client apps. */
    fun choice(ctx: Context): LanguageChoice? = LanguageChoice.parse(prefs(ctx).getString(KEY_CHOICE, null))
        ?.takeIf { c -> ModelCatalog.pack(c.packId)?.let { isInstalled(ctx, it) } == true }

    fun setChoice(ctx: Context, choice: LanguageChoice?) =
        prefs(ctx).edit().apply { if (choice == null) remove(KEY_CHOICE) else putString(KEY_CHOICE, choice.encode()) }.apply()

    /** Can the app's own screen and keyboard recognize anything? */
    fun appReady(ctx: Context): Boolean = choice(ctx) != null || installedPack(ctx) != null

    /** O'rnatilgan hamma paketlar (jonli rejim tilga qarab ulardan tanlaydi). */
    fun installedPacks(ctx: Context): List<ModelPack> = ModelCatalog.PACKS.filter { isInstalled(ctx, it) }

    fun hasLid(ctx: Context): Boolean = isPresent(ctx, ModelCatalog.LID) && isPresent(ctx, ModelCatalog.VAD)

    fun asrFile(ctx: Context, pack: ModelPack) = File(dir(ctx), pack.asr.name)
    fun vadFile(ctx: Context) = File(dir(ctx), ModelCatalog.VAD.name)
    fun lidFile(ctx: Context) = File(dir(ctx), ModelCatalog.LID.name)

    /** Did the user delete this file on purpose? Installing it again forgets that. */
    fun isRemoved(ctx: Context, f: ModelFile): Boolean = prefs(ctx).getBoolean(KEY_REMOVED + f.name, false)

    private fun setRemoved(ctx: Context, f: ModelFile, removed: Boolean) =
        prefs(ctx).edit().apply { if (removed) putBoolean(KEY_REMOVED + f.name, true) else remove(KEY_REMOVED + f.name) }.apply()

    // --- Text-to-speech voice: one optional file (TtsActivity, AutoInstaller) ---

    fun file(ctx: Context, f: ModelFile) = File(dir(ctx), f.name)
    fun hasVoice(ctx: Context): Boolean = isPresent(ctx, ModelCatalog.VOICE_UZ)

    fun deleteVoice(ctx: Context) {
        setRemoved(ctx, ModelCatalog.VOICE_UZ, true)
        file(ctx, ModelCatalog.VOICE_UZ).delete()
    }

    /** For a voice that did not load (background thread). True: the file was damaged and is gone now. */
    fun deleteVoiceIfDamaged(ctx: Context): Boolean = store(ctx).deleteIfDamaged(ModelCatalog.VOICE_UZ)

    /** Background thread. Error codes as in [download]. */
    fun downloadVoice(ctx: Context, signal: CancelSignal = CancelSignal(), progress: (Int) -> Unit) {
        store(ctx).exclusive { downloadFiles(ctx, listOf(ModelCatalog.VOICE_UZ), signal, progress) }
        progress(100)
    }

    /** Paket modelini o'chiradi (VAD/tinylid boshqa paketga ham kerak — qoladi). */
    fun delete(ctx: Context, pack: ModelPack) {
        setRemoved(ctx, pack.asr, true)
        File(dir(ctx), pack.asr.name).delete()
        if (prefs(ctx).getString(KEY_PACK, null) == pack.id) prefs(ctx).edit().remove(KEY_PACK).apply()
        if (LanguageChoice.parse(prefs(ctx).getString(KEY_CHOICE, null))?.packId == pack.id) setChoice(ctx, null)
    }

    /**
     * TinyASR repozitoriysidan yuklaydi (fon oqimida chaqiring): paket modeli + yetishmayotgan VAD (ichki paketlarda
     * tinylid ham). progress(0..100).
     * Asosiy paket hali yo'q bo'lsa shu paket asosiy bo'ladi.
     * Xato kodlari: http_<kod>, network (ulanmadi), interrupted (yarmida uzildi), no_space, io (disk), too_big, bad_checksum.
     */
    fun download(ctx: Context, pack: ModelPack, signal: CancelSignal = CancelSignal(), progress: (Int) -> Unit) {
        store(ctx).exclusive { downloadFiles(ctx, LanguageChoice.filesFor(pack), signal, progress) }
        if (pack in ModelCatalog.PACKS && installedPackOrNull(ctx) == null) select(ctx, pack)
        progress(100)
    }

    /**
     * Til avtomatik aniqlash modeli (tinylid, ~4 MB) yo'q bo'lsa yuklaydi. Paketlar tinylid qo'shilishidan OLDIN
     * (yoki "Fayldan o'rnatish" bilan) o'rnatilgan bo'lsa u yo'q bo'ladi — shunda til hech qachon almashmasdi
     * (2026-12-21 telefon sinovi). Fon oqimida. true — tayyor.
     */
    fun ensureLid(ctx: Context): Boolean = store(ctx).exclusive {
        if (hasLid(ctx)) return@exclusive true
        try {
            downloadFiles(ctx, listOf(ModelCatalog.VAD, ModelCatalog.LID), CancelSignal()) {}
            Log.i(TAG, "model_download lid_ready")
            hasLid(ctx)
        } catch (e: Exception) {
            Log.w(TAG, "lid download failed: ${e.message}")
            false
        }
    }

    /** Reading failed after the server had answered. Disk errors have their own code already ([ModelStore]). */
    internal fun transferCode(e: Exception): String = when (e) {
        is ZipException -> "bad_checksum" // not our file at all; trying again soon would only cost data
        is IOException -> "interrupted"
        else -> "error"
    }

    private fun downloadFiles(ctx: Context, wanted: List<ModelFile>, signal: CancelSignal, progress: (Int) -> Unit) {
        val files = wanted.filter { !isPresent(ctx, it) }
        if (files.isNotEmpty()) store(ctx).requireSpace(files.sumOf { it.size })
        val total = files.sumOf { it.size }.coerceAtLeast(1)
        var done = 0L
        for (f in files) {
            progress((done * 100 / total).toInt()) // also lets a cancelled download end before it connects
            val base = done
            firstWorking(f.urls, { signal.isCancelled }) { url ->
                downloadOne(ctx, f, URL(url), signal) { written -> progress(((base + written) * 100 / total).toInt()) }
            }
            setRemoved(ctx, f, false)
            done += f.size
        }
    }

    private fun downloadOne(ctx: Context, f: ModelFile, url: URL, signal: CancelSignal, onBytes: (Long) -> Unit) {
        Log.i(TAG, "model_download start file=${f.name} host=${url.host}")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
        }
        try {
            signal.onCancel { conn.disconnect() } // wakes a connect or read that would wait up to 30 s
            val code = try {
                conn.responseCode
            } catch (e: Exception) {
                throw ModelException("network")
            }
            if (code != 200) throw ModelException("http_$code")
            conn.inputStream.use { raw ->
                val input = if (f.remote.endsWith(".gz")) GZIPInputStream(BufferedInputStream(raw), 64 * 1024) else raw
                store(ctx).install(input, listOf(f), "bad_checksum", onBytes)
            }
        } catch (e: ModelException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "model_download failed", e)
            throw ModelException(transferCode(e))
        } finally {
            signal.onCancel(null)
            conn.disconnect()
        }
    }

    /**
     * Sinov uchun: foydalanuvchi tanlagan fayldan (.tzf yoki .tzf.gz, silero_vad.onnx(.gz)) o'rnatish.
     * Fayl FAQAT sha256'i [expected] dagi biriga to'g'ri kelsa qabul qilinadi. Qaytaradi: tanilgan fayl.
     */
    fun importFrom(ctx: Context, uri: Uri, expected: List<ModelFile>): ModelFile = store(ctx).exclusive {
        store(ctx).requireSpace(expected.maxOf { it.size })
        val match = ctx.contentResolver.openInputStream(uri)?.use { raw ->
            val bin = BufferedInputStream(raw, 64 * 1024)
            bin.mark(2)
            val gz = bin.read() == 0x1f && bin.read() == 0x8b
            bin.reset()
            val input: InputStream = if (gz) GZIPInputStream(bin, 64 * 1024) else bin
            store(ctx).install(input, expected, "unknown_file")
        } ?: throw ModelException("unreadable")
        setRemoved(ctx, match, false)
        ModelCatalog.PACKS.firstOrNull { it.asr == match }?.let { if (installedPackOrNull(ctx) == null) select(ctx, it) }
        Log.i(TAG, "model_import file=${match.name}")
        match
    }

    private fun installedPackOrNull(ctx: Context): ModelPack? =
        ModelCatalog.pack(prefs(ctx).getString(KEY_PACK, null))?.takeIf { isInstalled(ctx, it) }

    private fun select(ctx: Context, pack: ModelPack) {
        prefs(ctx).edit().putString(KEY_PACK, pack.id).apply()
    }
}
