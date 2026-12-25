// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
// Kabutar (va bir xil kalit bilan imzolangan boshqa ilovalar) uchun ovoz -> matn servisi.
//
// UMUMIY INTERFEYS (GPL chegarasi): audio kiradi, matn (JSON) chiqadi. Ichki tuzilma yoki kod almashilmaydi.
//
// WIRE CONTRACT — a client may hand-write the Binder transactions instead of using the AIDL generator, so the
// format is a public, frozen contract; see docs/PROTOCOL.md. Therefore:
//   * metodlar TARTIBI o'zgarmaydi (tranzaksiya kodi = FIRST_CALL_TRANSACTION + tartib raqami);
//   * yangi metod faqat OXIRIGA qo'shiladi, `apiVersion` oshiriladi;
//   * interfeys deskriptori: "uz.oqkabutar.speech.ISpeechService".
package uz.oqkabutar.speech;

import android.net.Uri;
import android.os.ParcelFileDescriptor;

interface ISpeechService {
    // 1 (FIRST_CALL_TRANSACTION + 0): interfeys versiyasi. 1 — faqat transcribe; 2 — jonli sessiya (startStream...);
    //    3 — setStreamOptions (yozish davomida til/yozuv tanlovi); 4 — sertifikat ruxsat ro'yxati (har tranzaksiya,
    //    apiVersion ham) + sessiyani faqat boshlagan uid boshqaradi + transcribe URI provayderi chaqiruvchiniki bo'lishi shart;
    //    5 — matnni ovoz chiqarib o'qish (startSpeech, stopSpeech).
    int apiVersion();

    // 2 (FIRST_CALL_TRANSACTION + 1): audio faylni matnga o'giradi (sinxron, chaqiruvchi fon oqimida chaqirsin).
    //   audio    — content:// URI; chaqiruvchi o'qish ruxsatini vaqtincha beradi (grantUriPermission).
    //   language — "uz", "ru", "en" yoki "auto".
    // Javob — JSON matn:
    //   {"ok":true,"text":"...","engine":"stub","audio_ms":1234,"decode_ms":12,"recognize_ms":5,"total_ms":20,"peak_db":-12.5}
    //   {"ok":false,"error":"<kod>"}   kodlar: bad_uri, unreadable, no_audio_track, too_long (>5 daqiqa), decode_failed,
    //                                   engine_not_ready, engine_failed, busy
    // Ruxsatsiz chaqiruvchiga SecurityException("caller_not_allowed") qaytadi.
    String transcribe(in Uri audio, String language);

    // --- apiVersion >= 2: jonli sessiya ---

    // 3 (FIRST_CALL_TRANSACTION + 2): jonli tanishni boshlaydi.
    //   pcm      — pipe'ning O'QISH uchi; chaqiruvchi yozish uchiga 16 kHz mono PCM16 little-endian ovoz yozadi.
    //              Chaqiruvchi yozish uchini yopsa (EOF) — sessiya yakunlanadi (stopStream bilan bir xil).
    //   options  — JSON: {"lang":"uz|ru|en","auto":true,"script":"latn|latn2027|cyrl|mixed","context":"chat nomi"}
    //              (hammasi ixtiyoriy; lang — boshlang'ich til, auto=false — til qo'lda tanlangan, aniqlash o'chiq;
    //              script — o'zbek yozuvi, berilmasa ilova sozlamasi).
    //   callback — ISpeechCallback binder'i: hodisalar `oneway onEvent(json)` bilan keladi (pastda).
    // Javob: {"ok":true,"session":"<id>","lang":"uz","auto":true}  (auto — har pauzada til aniqlanadimi)
    //        {"ok":false,"error":"<kod>"}  kodlar: bad_args, busy, no_model, engine_not_ready
    // Hodisalar (ISpeechCallback.onEvent):
    //   {"t":"partial","seg":3,"lang":"ru","text":"..."}  hali yakuniy emas — oldingi partial'ni ALMASHTIRADI
    //   {"t":"commit","seg":3,"lang":"ru","text":"..."}   yakuniy matn — partial o'rnini egallaydi
    //   {"t":"lang","seg":3,"lang":"ru"}                   til almashdi
    //   {"t":"pack_missing","lang":"ru"}                   shu til aniqlandi, modeli o'rnatilmagan
    //   {"t":"error","error":"engine_failed|too_long|too_slow"}  sessiya to'xtadi (keyin "final" keladi)
    //   {"t":"final"}                                      sessiya tugadi, boshqa hodisa kelmaydi
    String startStream(in ParcelFileDescriptor pcm, String options, IBinder callback);

    // 4 (FIRST_CALL_TRANSACTION + 3): yozish tugadi — oxirgi so'zlar yakunlanadi, so'ng "final".
    void stopStream(String session);

    // 5 (FIRST_CALL_TRANSACTION + 4): natijasiz to'xtatish ("final" keladi, commit kelmaydi).
    void cancelStream(String session);

    // --- apiVersion >= 3 ---

    // 6 (FIRST_CALL_TRANSACTION + 5): yozish davomida tanlovni o'zgartirish (oneway emas, darhol qaytadi).
    //   options — {"lang":"auto|uz|ru|en","script":"latn|latn2027|cyrl|mixed"} (ikkalasi ixtiyoriy).
    //   Hozirgacha aytilgan so'zlar yakunlanadi (commit), keyingi ovoz yangi tanlov bilan; til o'zgarsa "lang" hodisasi.
    //   Keyin doim {"t":"mode","auto":true|false,"lang":"uz"} hodisasi — haqiqiy holat (til aniqlash modeli yo'q
    //   bo'lsa auto=false). Qo'lda tanlangan tilning modeli yo'q bo'lsa {"t":"pack_missing","lang":".."}.
    void setStreamOptions(String session, String options);

    // --- apiVersion >= 5: matnni ovoz chiqarib o'qish (o'zbekcha ovoz) ---

    // 7 (FIRST_CALL_TRANSACTION + 6): o'qishni boshlaydi va darhol qaytadi. Bir vaqtda bitta o'qish; shu uid'ning yangi
    //   so'rovi avvalgisini almashtiradi.
    //   text     — ko'pi bilan 10000 belgi (UTF-16), ortig'i too_long.
    //   options  — JSON yoki null: {"focus":"service|client"} (client — audio fokusni chaqiruvchining o'zi olgan).
    //   callback — ISpeechCallback binder'i.
    // Javob: {"ok":true,"session":"<id>"}
    //        {"ok":false,"error":"<kod>"}  kodlar: bad_args, too_long, tts_unavailable, no_voice, nothing_to_read, busy,
    //                                      recording, audio_busy (hodisa kelmaydi)
    // Hodisalar (javobdan OLDIN ham kelishi mumkin); oxirgi uchtasidan aynan bittasi keladi va u — oxirgisi:
    //   {"t":"started","session":"<id>"}
    //   {"t":"done","session":"<id>"}
    //   {"t":"stopped","session":"<id>","reason":"client|replaced|audio_focus|headphones|recording|app|service"}
    //   {"t":"error","session":"<id>","error":"voice_damaged|audio_output|engine_failed"}
    String startSpeech(String text, String options, IBinder callback);

    // 8 (FIRST_CALL_TRANSACTION + 7): ovozni darhol to'xtatadi ("stopped" keladi). Noma'lum/tugagan sessiya — e'tiborsiz.
    void stopSpeech(String session);
}
