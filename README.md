# kabutar-ovoz — "Ovoz ⇄ Matn" (voice to text on the phone)

Free, open-source (GPL-3.0-or-later) Android app, package `uz.oqkabutar.speech`. Speech recognition runs entirely
on the device ([TinyASR](https://github.com/dkaraush/tinyasr)); audio and text never leave the phone. The network is
used once, to download language models.

- **Live mode:** press "speak" and text is typed at the cursor in real time; the language (Uzbek / Russian /
  English) is re-detected at every pause; Uzbek can be written in Latin, the new Latin (2027) or Cyrillic.
- **Service for other apps:** an AIDL service (`ISpeechService`) lets other apps send audio and receive text. The full
  contract is in [`docs/PROTOCOL.md`](docs/PROTOCOL.md). Only trusted callers may bind (signature permission; a
  certificate allowlist is planned, see [`docs/PLAN.md`](docs/PLAN.md)).
- **Models:** downloaded on first use from a host defined by a build-time constant; layout and self-hosting in
  [`docs/MODELS.md`](docs/MODELS.md).

## Build
```bash
bash native/build_tinyasr.sh        # optional: the real engine (Rust + NDK); without it the app uses a STUB engine
./gradlew assembleDebug             # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest         # JVM unit tests, no phone needed
```
Needs JDK 17+, Android SDK (compileSdk 35); for the real engine also Rust >= 1.85 and the Android NDK with CMake 3.22.1.

## Signing
Credentials come only from `./key.properties` (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`) or the
environment variables `KEYSTORE_FILE`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Debug builds fall back to the
debug key (for debug builds the production key is used only with `-PsignDebugWithShared`). A **release build without credentials fails**; pass `-PallowDebugSigning` only for testing. The production
key is kept by the maintainer and is not in this repository.

## License and source
GPL-3.0-or-later; see `LICENSE`, `NOTICE`, `THIRD_PARTY_NOTICES.md`. The corresponding source of the bundled
TinyASR engine is the upstream repository at the pinned commit
[`27a9038`](https://github.com/dkaraush/tinyasr/tree/27a9038d667b49350b529dfcadb45c210f98be75); `native/build_tinyasr.sh`
fetches exactly that commit. Models: TinyASR (GPL-3.0-or-later), Silero VAD (MIT).

---

# Ovoz ⇄ Matn (kabutar-ovoz) — telefonda ovozni matnga o'girish

Ochiq kodli (GPL-3.0, `LICENSE`) alohida Android ilova, paket `uz.oqkabutar.speech`. Mustaqil Gradle loyihasi. Hammasi telefonda: ovoz ham, matn ham hech qayerga yuborilmaydi; internet faqat til
modelini bir marta yuklash uchun.

- **Ekran (jonli rejim):** tahrirlanadigan maydon — "Gapirish" bosilgach matn real vaqtda KURSOR joyiga yozilib
  boradi, faqat qayta bosilganda to'xtaydi; har pauzadan keyin til qayta aniqlanadi (tinylid: o'zbek / rus / ingliz),
  ruscha gap kirillda yoziladi (rus paketi o'rnatilgan bo'lsa). Xatoni tizim klaviaturasi bilan tuzatish yoki kursorni
  o'sha joyga qo'yib (so'zni belgilab) qayta aytish mumkin. "Nusxalash", "Tozalash", "Sozlamalar" (til modellari,
  o'zbek yozuvi lotin/kirill/aralash, mikrofon manbai).
- **Boshqa ilovalar uchun servis:** `ISpeechService` (AIDL, `app/src/main/aidl/...`): audio `content://` URI kiradi, JSON
  matn chiqadi; jonli sessiya pipe orqali. To'liq shartnoma — `docs/PROTOCOL.md`. Ulanish faqat
  `uz.oqkabutar.speech.permission.TRANSCRIBE` (`protectionLevel="signature"`) bilan; ruxsat berilgan chaqiruvchilar
  sertifikat ro'yxati bo'yicha belgilanadi (reja: `docs/PLAN.md`).
- **Dvigatel:** [TinyASR](https://github.com/dkaraush/tinyasr) (GPL-3.0; `uz` modeli: en, uz-Latn, uz-Latin-Russian,
  uz-Cyrl). Native kutubxona yig'ilmagan build — **STUB** (doim sinov matni, `[STUB] ...`).
- **Model:** birinchi ishga tushishda til so'raladi va `ModelCatalog.MODEL_BASE_URL` dan bir marta yuklanadi
  (sha256 tekshiruvi): o'zbek paketi ~39 MB (model + VAD + tinylid), rus/ingliz paketi ~33 MB (ixtiyoriy).
  Joylashuv va o'z serveringizda joylash — `docs/MODELS.md`. Zaxira — "Fayldan o'rnatish".

## Build

Talablar: JDK 17+ (21 tavsiya), Android SDK (compileSdk 35), Haqiqiy dvigatel uchun yana: Rust (`rustup`, ≥ 1.85) va
Android NDK (Android Studio → SDK Manager → NDK + CMake 3.22.1).

```bash
# 1) Haqiqiy dvigatel (ixtiyoriy; bo'lmasa stub). ~1 daqiqa, modellarsiz (~3 MB) klonlaydi.
#    Jonli rejimdan keyin QAYTA ishga tushiring: endi tinylid.h ham prebuilt/include ga ko'chiriladi.
bash native/build_tinyasr.sh
# 2) APK:
./gradlew assembleDebug        # yoki assembleRelease
# APK: app/build/outputs/apk/debug/app-debug.apk
# 3) Unit testlar (jonli mantiq, telefon kerak emas):
./gradlew testDebugUnitTest
```

`local.properties` da `sdk.dir=/home/<siz>/Android/Sdk` bo'lishi kerak (yoki `ANDROID_HOME`).
Gradle chiqishida ikki qator bor: `kabutar-ovoz engine: ...` va `kabutar-ovoz signing: ...`.

### Imzo

Imzo ma'lumotlari FAQAT shu repoda: `./key.properties` (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`) yoki
muhit o'zgaruvchilari `KEYSTORE_FILE`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Debug build — ular bo'lmasa
debug kalit bilan. **Release build ma'lumotsiz XATO bilan to'xtaydi**; faqat sinov uchun `-PallowDebugSigning`.
Ishlab chiqarish kaliti ochiq repoda emas, uni muallif alohida saqlaydi. `key.properties` va `*.jks` `.gitignore`da.

## Telefonda sinash

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

**Model:** odatda ilova o'zi serverdan yuklaydi. **Zaxira (internet yo'q bo'lsa):** TinyASR repozitoriysidan `models/uz.tzf.gz` va `models/silero_vad.onnx.gz` ni
telefonga ko'chiring (masalan `adb push uz.tzf.gz silero_vad.onnx.gz /sdcard/Download/`), keyin ilovada
"Til modeli → Fayldan o'rnatish" bilan ikkalasini birma-bir tanlang (`.gz` ham bo'ladi; faqat katalogdagi sha256
qabul qilinadi). Ikkinchisidan keyin holat qatorida `tinyasr-uz` chiqadi.

**Vaqtlar (logcat):**

```bash
adb logcat -s KabutarSpeech
```

- `KabutarSpeech: service_bind …`, `service_transcribe … decode_ms=… recognize_ms=… total_ms=…` — servis tomoni.
- `KabutarSpeech: engine_load … load_ms=…`, `engine_recognize … audio_ms=… recognize_ms=…` — TinyASR.

## Tuzilma

| Joy | Vazifa |
|---|---|
| `app/src/main/java/.../MainActivity.kt` | yagona ekran |
| `engine/` | `SpeechEngine` interfeysi, `StubEngine`, `TinyAsrEngine` + `TinyAsrNative` (JNI), `EngineProvider` |
| `model/` | `ModelCatalog` (fayllar, sha256, `MODEL_BASE_URL`), `ModelManager` (yuklash, fayldan o'rnatish, o'chirish), `SpeechPrefs` |
| `service/` | `SpeechService` (AIDL), `CallerCheck` (imzo) |
| `live/` | `LiveRecognizer` (jonli sessiya, pauzada til aniqlash, qayta berish), `LiveTextInserter` (kursor joyiga yozish), `NativeLive`, `LiveEditText`, `AsrEvent` |
| `engine/ModelHub.kt` | yuklangan native modellar (fayl tanish va jonli rejim uchun umumiy), bitta `speech-engine` oqimi |
| `audio/` | `MicStream` (16 kHz, 0.32 s bo'laklar), `AudioDecoder` (MediaCodec → 16 kHz mono float) |
| `cpp/` | `tinyasr_jni.c`, `CMakeLists.txt` |
| `native/build_tinyasr.sh` | TinyASR → `native/prebuilt/` |
| `docs/` | PROTOCOL, MODELS, PLAN, DONE, RESEARCH |

## Litsenziya

GPL-3.0-or-later (`LICENSE`, `NOTICE`, `THIRD_PARTY_NOTICES.md`). TinyASR kodi va modellari — GPL-3.0-or-later
(commit `27a9038`, manba: https://github.com/dkaraush/tinyasr/tree/27a9038d667b49350b529dfcadb45c210f98be75);
Silero VAD — MIT; modellar YODAS v3 (CC BY 3.0) asosida o'qitilgan; o'zbek modeli kotib.ai bilan hamkorlikda.
Boshqa ilovalar bu servis bilan faqat Android binder orqali umumiy interfeys bilan gaplashadi.
