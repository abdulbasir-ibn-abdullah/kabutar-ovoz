// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.model

import android.content.Context
import android.net.Uri
import android.util.Log
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

/**
 * Model fayllari: ilovaning shaxsiy papkasi `files/models/` (boshqa ilovalar ko'rmaydi, zaxiraga tushmaydi).
 * Yuklash serverdan BIR MARTA (sha256 + hajm tekshiruvi bilan), yoki sinov uchun fayldan.
 * Tarmoqqa faqat shu yerda chiqiladi; ovoz/matn hech qachon yuborilmaydi.
 */
object ModelManager {
    private const val TAG = "KabutarSpeech"
    private const val PREFS = "speech_models"
    private const val KEY_PACK = "pack"
    private const val KEY_ASKED = "asked"
    private const val SPACE_RESERVE = 20L * 1024 * 1024

    class ModelException(val code: String) : Exception(code)

    fun dir(ctx: Context): File = File(ctx.filesDir, "models").apply { mkdirs() }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun isPresent(ctx: Context, f: ModelFile): Boolean = File(dir(ctx), f.name).let { it.isFile && it.length() == f.size }

    /** Asosiy (birinchi tanlangan) va fayllari to'liq bo'lgan model, yoki null. Fayl tanish shuni ishlatadi. */
    fun installedPack(ctx: Context): ModelPack? {
        val pack = ModelCatalog.pack(prefs(ctx).getString(KEY_PACK, null)) ?: return installedPacks(ctx).firstOrNull()
        return if (isInstalled(ctx, pack)) pack else installedPacks(ctx).firstOrNull()
    }

    /** Paket ishlatishga tayyormi (model + VAD fayllari to'liq). */
    fun isInstalled(ctx: Context, pack: ModelPack): Boolean = isPresent(ctx, pack.asr) && isPresent(ctx, ModelCatalog.VAD)

    /** O'rnatilgan hamma paketlar (jonli rejim tilga qarab ulardan tanlaydi). */
    fun installedPacks(ctx: Context): List<ModelPack> = ModelCatalog.PACKS.filter { isInstalled(ctx, it) }

    fun hasLid(ctx: Context): Boolean = isPresent(ctx, ModelCatalog.LID) && isPresent(ctx, ModelCatalog.VAD)

    fun asrFile(ctx: Context, pack: ModelPack) = File(dir(ctx), pack.asr.name)
    fun vadFile(ctx: Context) = File(dir(ctx), ModelCatalog.VAD.name)
    fun lidFile(ctx: Context) = File(dir(ctx), ModelCatalog.LID.name)

    // --- Text-to-speech voice: one optional file, downloaded only when the user asks for it (TtsActivity) ---

    fun file(ctx: Context, f: ModelFile) = File(dir(ctx), f.name)
    fun hasVoice(ctx: Context): Boolean = isPresent(ctx, ModelCatalog.VOICE_UZ)
    fun deleteVoice(ctx: Context) = file(ctx, ModelCatalog.VOICE_UZ).delete()

    /** Background thread. Error codes as in [download], plus no_space. */
    fun downloadVoice(ctx: Context, progress: (Int) -> Unit) {
        if (!hasVoice(ctx) && dir(ctx).usableSpace < ModelCatalog.VOICE_UZ.size + SPACE_RESERVE) throw ModelException("no_space")
        downloadFiles(ctx, listOf(ModelCatalog.VOICE_UZ), progress)
        progress(100)
    }

    /** Paket modelini o'chiradi (VAD/tinylid boshqa paketga ham kerak — qoladi). */
    fun delete(ctx: Context, pack: ModelPack) {
        File(dir(ctx), pack.asr.name).delete()
        if (prefs(ctx).getString(KEY_PACK, null) == pack.id) prefs(ctx).edit().remove(KEY_PACK).apply()
    }

    /** Birinchi ishga tushishda tanlov oynasi bir marta chiqadi. */
    fun wasAsked(ctx: Context) = prefs(ctx).getBoolean(KEY_ASKED, false)
    fun markAsked(ctx: Context) = prefs(ctx).edit().putBoolean(KEY_ASKED, true).apply()

    /**
     * Serverdan yuklaydi (fon oqimida chaqiring): paket modeli + yetishmayotgan VAD va tinylid. progress(0..100).
     * Asosiy paket hali yo'q bo'lsa shu paket asosiy bo'ladi.
     * Xato kodlari: http_<kod>, network, too_big, bad_checksum.
     */
    fun download(ctx: Context, pack: ModelPack, progress: (Int) -> Unit) {
        // Fondagi tinylid yuklash bilan bir xil .part faylga yozilmasin.
        synchronized(lidLock) { downloadFiles(ctx, listOf(ModelCatalog.VAD, ModelCatalog.LID, pack.asr), progress) }
        if (installedPackOrNull(ctx) == null) select(ctx, pack)
        progress(100)
    }

    /**
     * Til avtomatik aniqlash modeli (tinylid, ~4 MB) yo'q bo'lsa yuklaydi. Paketlar tinylid qo'shilishidan OLDIN
     * (yoki "Fayldan o'rnatish" bilan) o'rnatilgan bo'lsa u yo'q bo'ladi — shunda til hech qachon almashmasdi
     * (2026-12-21 telefon sinovi). Fon oqimida. true — tayyor.
     */
    fun ensureLid(ctx: Context): Boolean = synchronized(lidLock) {
        if (hasLid(ctx)) return true
        return try {
            downloadFiles(ctx, listOf(ModelCatalog.VAD, ModelCatalog.LID)) {}
            Log.i(TAG, "model_download lid_ready")
            hasLid(ctx)
        } catch (e: Exception) {
            Log.w(TAG, "lid download failed: ${e.message}")
            false
        }
    }

    private val lidLock = Any()

    private fun downloadFiles(ctx: Context, wanted: List<ModelFile>, progress: (Int) -> Unit) {
        val files = wanted.filter { !isPresent(ctx, it) }
        val total = files.sumOf { it.size }.coerceAtLeast(1)
        var done = 0L
        for (f in files) {
            val url = URL(f.baseUrl + f.remote)
            Log.i(TAG, "model_download start file=${f.name}")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = true
            }
            try {
                val code = try {
                    conn.responseCode
                } catch (e: Exception) {
                    throw ModelException("network")
                }
                if (code != 200) throw ModelException("http_$code")
                val base = done
                conn.inputStream.use { raw ->
                    val input = if (f.remote.endsWith(".gz")) GZIPInputStream(BufferedInputStream(raw), 64 * 1024) else raw
                    writeVerified(ctx, input, f) { written -> progress(((base + written) * 100 / total).toInt()) }
                }
                done += f.size
            } catch (e: ModelException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "model_download failed", e)
                throw ModelException("network")
            } finally {
                conn.disconnect()
            }
        }
    }

    /**
     * Sinov uchun: foydalanuvchi tanlagan fayldan (.tzf yoki .tzf.gz, silero_vad.onnx(.gz)) o'rnatish.
     * Fayl FAQAT sha256'i katalogdagi biriga to'g'ri kelsa qabul qilinadi. Qaytaradi: tanilgan fayl.
     */
    fun importFrom(ctx: Context, uri: Uri): ModelFile {
        val tmp = File(dir(ctx), "import.part")
        try {
            val sha = ctx.contentResolver.openInputStream(uri)?.use { raw ->
                val bin = BufferedInputStream(raw, 64 * 1024)
                bin.mark(2)
                val gz = bin.read() == 0x1f && bin.read() == 0x8b
                bin.reset()
                val input: InputStream = if (gz) GZIPInputStream(bin, 64 * 1024) else bin
                copyHashed(input, tmp, ModelCatalog.ALL_FILES.maxOf { it.size }) {}
            } ?: throw ModelException("unreadable")
            val match = ModelCatalog.ALL_FILES.firstOrNull { it.sha256 == sha && it.size == tmp.length() }
                ?: throw ModelException("unknown_file")
            if (!tmp.renameTo(File(dir(ctx), match.name))) throw ModelException("io")
            ModelCatalog.PACKS.firstOrNull { it.asr == match }?.let { if (installedPackOrNull(ctx) == null) select(ctx, it) }
            Log.i(TAG, "model_import file=${match.name}")
            return match
        } finally {
            tmp.delete()
        }
    }

    private fun installedPackOrNull(ctx: Context): ModelPack? =
        ModelCatalog.pack(prefs(ctx).getString(KEY_PACK, null))?.takeIf { isInstalled(ctx, it) }

    private fun select(ctx: Context, pack: ModelPack) {
        prefs(ctx).edit().putString(KEY_PACK, pack.id).apply()
    }

    private fun writeVerified(ctx: Context, input: InputStream, f: ModelFile, onBytes: (Long) -> Unit) {
        val part = File(dir(ctx), f.name + ".part")
        try {
            val sha = copyHashed(input, part, f.size, onBytes)
            if (part.length() != f.size || sha != f.sha256) throw ModelException("bad_checksum")
            val target = File(dir(ctx), f.name)
            target.delete()
            if (!part.renameTo(target)) throw ModelException("io")
        } finally {
            part.delete()
        }
    }

    /** Nusxalaydi va sha256 hisoblaydi; [maxBytes] dan oshsa to'xtaydi. */
    private fun copyHashed(input: InputStream, out: File, maxBytes: Long, onBytes: (Long) -> Unit): String {
        val md = MessageDigest.getInstance("SHA-256")
        var written = 0L
        var lastReport = 0L
        out.outputStream().use { os ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                written += n
                if (written > maxBytes) throw ModelException("too_big")
                md.update(buf, 0, n)
                os.write(buf, 0, n)
                if (written - lastReport > 512 * 1024) {
                    lastReport = written
                    onBytes(written)
                }
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
