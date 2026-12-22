package uz.oqkabutar.speech.service

import android.app.Service
import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import org.json.JSONObject
import uz.oqkabutar.speech.ISpeechService
import uz.oqkabutar.speech.audio.AudioDecoder
import uz.oqkabutar.speech.engine.EngineProvider
import uz.oqkabutar.speech.model.ModelManager
import java.util.concurrent.locks.ReentrantLock

/**
 * Kabutar uchun bound service (AIDL `ISpeechService`).
 *
 * Himoya: manifestda `uz.oqkabutar.speech.permission.TRANSCRIBE` (protectionLevel="signature") +
 * [CallerCheck] (kodda imzo solishtirish). Ovoz va matn telefondan chiqmaydi: bu ilovada INTERNET bilan faqat
 * model yuklanadi (4-bosqich), servis tarmoqqa hech narsa yubormaydi.
 *
 * Vaqtlar logcat'da: `adb logcat -s KabutarSpeech`.
 */
class SpeechService : Service() {
    companion object {
        const val TAG = "KabutarSpeech"
        const val API_VERSION = 3 // 2 — jonli sessiya (startStream/stopStream/cancelStream); 3 — setStreamOptions
        private const val MAX_SECONDS = 5 * 60 // 5 daqiqadan uzun ovoz rad etiladi (too_long); natija massivi ~19 MB
    }

    private val engineLock = ReentrantLock()
    private var createdAt = 0L

    /** Faol jonli sessiya (bir vaqtda bitta). */
    private val streamLock = Any()
    private var stream: LiveStream? = null

    override fun onCreate() {
        super.onCreate()
        createdAt = SystemClock.elapsedRealtime()
        Log.i(TAG, "service_create")
    }

    override fun onBind(intent: Intent?): IBinder {
        Log.i(TAG, "service_bind since_create_ms=${SystemClock.elapsedRealtime() - createdAt}")
        return binder
    }

    override fun onUnbind(intent: Intent?): Boolean {
        Log.i(TAG, "service_unbind")
        // Chaqiruvchi uzildi — jonli sessiya natijasiz to'xtaydi.
        synchronized(streamLock) { stream }?.cancel()
        return false
    }

    private val binder = object : ISpeechService.Stub() {
        override fun apiVersion(): Int {
            CallerCheck.enforce(this@SpeechService)
            return API_VERSION
        }

        override fun transcribe(audio: Uri?, language: String?): String {
            CallerCheck.enforce(this@SpeechService)
            val caller = CallerCheck.callerName(this@SpeechService)
            val t0 = SystemClock.elapsedRealtime()
            if (audio == null || audio.scheme != ContentResolver.SCHEME_CONTENT) return error("bad_uri")
            val lang = language?.takeIf { it in setOf("uz", "ru", "en", "auto") } ?: "uz"

            // Bir vaqtda bitta tanish (model xotirasi bitta); navbatda uzoq kutmaymiz.
            if (!engineLock.tryLock(30, java.util.concurrent.TimeUnit.SECONDS)) return error("busy")
            try {
                val samples = try {
                    contentResolver.openFileDescriptor(audio, "r").use { pfd ->
                        if (pfd == null) return error("unreadable")
                        AudioDecoder.decodeToMono16k(pfd.fileDescriptor, MAX_SECONDS)
                    }
                } catch (e: AudioDecoder.DecodeException) {
                    return error(e.code)
                } catch (e: SecurityException) {
                    return error("unreadable")
                } catch (e: java.io.FileNotFoundException) {
                    return error("unreadable")
                } catch (e: Exception) {
                    Log.w(TAG, "decode_failed", e)
                    return error("decode_failed")
                }
                val decodeMs = SystemClock.elapsedRealtime() - t0
                uz.oqkabutar.speech.audio.DebugWav.save(applicationContext, "service", samples, AudioDecoder.TARGET_RATE)

                val engine = EngineProvider.get(applicationContext)
                if (!engine.isReady()) return error("engine_not_ready")
                val t = try {
                    engine.transcribe(samples, AudioDecoder.TARGET_RATE, lang)
                } catch (e: Exception) {
                    Log.w(TAG, "engine_failed", e)
                    return error("engine_failed")
                }
                val totalMs = SystemClock.elapsedRealtime() - t0
                Log.i(
                    TAG,
                    "service_transcribe caller=$caller engine=${t.engineId} audio_ms=${t.audioMs} " +
                        "decode_ms=$decodeMs recognize_ms=${t.recognizeMs} total_ms=$totalMs",
                )
                return JSONObject()
                    .put("ok", true)
                    .put("text", t.text)
                    .put("engine", t.engineId)
                    .put("audio_ms", t.audioMs)
                    .put("decode_ms", decodeMs)
                    .put("recognize_ms", t.recognizeMs)
                    .put("total_ms", totalMs)
                    .put("peak_db", t.peakDb)
                    .toString()
            } finally {
                engineLock.unlock()
            }
        }

        override fun startStream(pcm: ParcelFileDescriptor?, options: String?, callback: IBinder?): String {
            try {
                CallerCheck.enforce(this@SpeechService)
            } catch (e: SecurityException) {
                runCatching { pcm?.close() } // ruxsatsiz chaqiruvchining pipe'i ochiq qolmasin
                throw e
            }
            return this@SpeechService.startStream(pcm, options, callback)
        }

        override fun stopStream(session: String?) {
            CallerCheck.enforce(this@SpeechService)
            current(session)?.stop()
        }

        override fun cancelStream(session: String?) {
            CallerCheck.enforce(this@SpeechService)
            current(session)?.cancel()
        }

        override fun setStreamOptions(session: String?, options: String?) {
            CallerCheck.enforce(this@SpeechService)
            val opts = runCatching { JSONObject(options ?: "{}") }.getOrNull() ?: return
            current(session)?.setOptions(opts)
        }
    }

    private fun startStream(pcm: ParcelFileDescriptor?, options: String?, callback: IBinder?): String {
        if (pcm == null || callback == null) {
            runCatching { pcm?.close() }
            return streamError("bad_args")
        }
        val opts = try {
            JSONObject(options ?: "{}")
        } catch (e: Exception) {
            JSONObject()
        }
        val lang = opts.optString("lang").takeIf { it in setOf("uz", "ru", "en") } ?: "uz"
        if (ModelManager.installedPack(applicationContext) == null) {
            pcm.close()
            return streamError("no_model")
        }
        val s = synchronized(streamLock) {
            if (stream != null) null else LiveStream(this, pcm, callback) { done -> synchronized(streamLock) { if (stream === done) stream = null } }
                .also { stream = it }
        }
        if (s == null) {
            pcm.close()
            return streamError("busy")
        }
        // Kabutar o'z sozlamasidan o'zbek yozuvini yuborishi mumkin (bo'lmasa — shu ilovaning sozlamasi).
        val script = opts.optString("script").takeIf { it.isNotEmpty() }
        val autoDetect = opts.optBoolean("auto", true)
        // tinylid yo'q bo'lsa (paket eski versiyada o'rnatilgan) — fonda yuklanadi, keyingi yozuvdan til aniqlanadi.
        if (!ModelManager.hasLid(applicationContext)) {
            val app = applicationContext
            kotlin.concurrent.thread(name = "speech-lid") { ModelManager.ensureLid(app) }
        }
        val err = s.start(lang, script, autoDetect)
        if (err != null) {
            synchronized(streamLock) { if (stream === s) stream = null }
            runCatching { pcm.close() }
            return streamError(err)
        }
        Log.i(TAG, "service_stream_start caller=${CallerCheck.callerName(this)} session=${s.id}")
        return JSONObject().put("ok", true).put("session", s.id).put("lang", s.lang).put("auto", s.auto).toString()
    }

    private fun current(session: String?): LiveStream? =
        synchronized(streamLock) { stream?.takeIf { it.id == session } }

    private fun streamError(code: String): String {
        Log.i(TAG, "service_stream error=$code")
        return JSONObject().put("ok", false).put("error", code).toString()
    }

    private fun error(code: String): String {
        Log.i(TAG, "service_transcribe error=$code")
        return JSONObject().put("ok", false).put("error", code).toString()
    }
}
