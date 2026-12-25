# kabutar-ovoz — "Ovoz ⇄ Matn" (voice to text on the phone)

Free, open-source (GPL-3.0-or-later) Android app, package `uz.oqkabutar.speech`. Speech recognition runs entirely
on the device ([TinyASR](https://github.com/dkaraush/tinyasr)); audio and text never leave the phone. The network is
used only to download language models (from the TinyASR repository on GitHub; our server is the fallback for Uzbek and
English/Russian) and the Uzbek voice.

- **Live mode:** press "speak" and text is typed at the cursor in real time; the language (Uzbek / Russian /
  English) is re-detected at every pause; Uzbek can be written in Latin, the new Latin (2027) or Cyrillic.
- **Other languages:** the language window lists every TinyASR model (38 of them); download, select and remove them.
  Recognition only: reading aloud is Uzbek.
- **Voice keyboard:** speak into any app's text field; a "Keyboard" button brings your usual keyboard back (there is
  no letter layout). Turn it on in Settings → Voice keyboard. Recording is off in password fields.
- **Read text aloud (Uzbek):** a separate screen speaks typed or pasted text with a [Piper](https://github.com/OHF-Voice/piper1-gpl)
  voice, on the device. The voice (58 MB) is downloaded with the Uzbek model.
- **Service for other apps:** an AIDL service (`ISpeechService`) lets other apps send audio and receive text. The full
  contract is in [`docs/PROTOCOL.md`](docs/PROTOCOL.md). Only trusted callers are served: a certificate allowlist
  ("Trust list v1") is checked on every call.
- **Models:** speech models come straight from the upstream repository at the pinned commit, checked by SHA-256; see
  [`docs/MODELS.md`](docs/MODELS.md). The TinyASR models are by the TinyASR project (GPL-3.0-or-later), trained mainly on
  YODAS v3 (CC BY 3.0), the Uzbek one with kotib.ai.

## Build
```bash
bash native/build_tinyasr.sh        # optional: the real engine (Rust + NDK); without it the app uses a STUB engine
bash native/build_piper.sh          # optional: text-to-speech (NDK + a host C++ compiler); without it that screen is disabled
./gradlew assembleDebug             # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest         # JVM unit tests, no phone needed
```
Needs JDK 17+, Android SDK (compileSdk 36); for the real engine also Rust >= 1.85 and the Android NDK with CMake 3.22.1.

## Signing
Credentials come only from `./key.properties` (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`) or the
environment variables `KEYSTORE_FILE`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Debug builds fall back to the
debug key (for debug builds the production key is used only with `-PsignDebugWithShared`). A **release build without credentials fails**; pass `-PallowDebugSigning` only for testing. The production
key is kept by the maintainer and is not in this repository.

## License and source
GPL-3.0-or-later; see `LICENSE`, `NOTICE`, `THIRD_PARTY_NOTICES.md`. The corresponding source of the bundled
TinyASR engine is the upstream repository at the pinned commit
[`27a9038`](https://github.com/dkaraush/tinyasr/tree/27a9038d667b49350b529dfcadb45c210f98be75); `native/build_tinyasr.sh`
fetches exactly that commit. Models: TinyASR (GPL-3.0-or-later), Silero VAD (MIT). Text-to-speech: libpiper and
espeak-ng (GPL-3.0-or-later) and ONNX Runtime (MIT), pinned in `native/build_piper.sh`.

---

# Ovoz ⇄ Matn (kabutar-ovoz) — telefonda ovozni matnga o'girish

Ochiq kodli (GPL-3.0, `LICENSE`) alohida Android ilova, paket `uz.oqkabutar.speech`. Mustaqil Gradle loyihasi. Hammasi telefonda: ovoz ham, matn ham hech qayerga yuborilmaydi; internet faqat til
modeli (GitHub) va o'zbekcha ovozni yuklash uchun.

- **Ekran (jonli rejim):** tahrirlanadigan maydon — "Gapirish" bosilgach matn real vaqtda KURSOR joyiga yozilib
  boradi, faqat qayta bosilganda to'xtaydi; har pauzadan keyin til qayta aniqlanadi (tinylid: o'zbek / rus / ingliz),
  ruscha gap kirillda yoziladi (rus paketi o'rnatilgan bo'lsa). Xatoni tizim klaviaturasi bilan tuzatish yoki kursorni
  o'sha joyga qo'yib (so'zni belgilab) qayta aytish mumkin. "Nusxalash", "Tozalash", "Sozlamalar" (til modellari,
  o'zbek yozuvi lotin/kirill/aralash, mikrofon manbai).
- **Ovozli klaviatura:** istalgan ilovaning matn maydoniga gapirib yozish; harf terish uchun "Klaviatura" tugmasi
  odatdagi klaviaturani qaytaradi. Yoqish: Sozlamalar → Ovozli klaviatura. Parol maydonida yozilmaydi.
- **Boshqa ilovalar uchun servis:** `ISpeechService` (AIDL, `app/src/main/aidl/...`): audio `content://` URI kiradi, JSON
  matn chiqadi; jonli sessiya pipe orqali. To'liq shartnoma — `docs/PROTOCOL.md`. Har chaqiruv
  sertifikat ruxsat ro'yxati bo'yicha tekshiriladi (`docs/PROTOCOL.md`, "Trust list v1").
- **Dvigatel:** [TinyASR](https://github.com/dkaraush/tinyasr) (GPL-3.0; `uz` modeli: en, uz-Latn, uz-Latin-Russian,
  uz-Cyrl). Native kutubxona yig'ilmagan build — debug'da **STUB** (doim sinov matni, `[STUB] ...`), release'da `engine_not_ready`.
- **Model:** o'zbekcha model va ovoz ilova ochilganda o'zi (~98 MB, bekor qilish mumkin), boshqa tillar "Til modellari" oynasidan; nutq modellari TinyASR repozitoriysidan (GitHub, qotirilgan commit) bir marta yuklanadi
  (sha256 tekshiruvi): o'zbek paketi ~40 MB (model + VAD + tinylid), boshqa modellar 30–40 MB (ixtiyoriy).
  Joylashuv va o'z serveringizda joylash — `docs/MODELS.md`. Zaxira — "Fayldan o'rnatish".

## Build

Talablar: JDK 17+ (21 tavsiya), Android SDK (compileSdk 36), Haqiqiy dvigatel uchun yana: Rust (`rustup`, ≥ 1.85) va
Android NDK (Android Studio → SDK Manager → NDK + CMake 3.22.1).

```bash
# 1) Haqiqiy dvigatel (ixtiyoriy; bo'lmasa stub). ~1 daqiqa, modellarsiz (~3 MB) klonlaydi.
#    Jonli rejimdan keyin QAYTA ishga tushiring: endi tinylid.h ham prebuilt/include ga ko'chiriladi.
bash native/build_tinyasr.sh
# 1b) O'zbekcha ovozda o'qish (ixtiyoriy; bo'lmasa o'sha ekran o'chiq). Host C/C++ kompilyatori ham kerak.
bash native/build_piper.sh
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

## Release

Releases are built and signed by `.github/workflows/release.yml` (the signing key never leaves GitHub Secrets).

> **GPL-3.0:** the APK and the AAB statically link GPL-3.0 TinyASR. Keep this repository public (or offer the
> Corresponding Source at an equally accessible place) for as long as any build is distributed (GPLv3 section 6).
> Google Play submission: [`docs/PLAY.md`](docs/PLAY.md).

**One-time owner setup (GitHub settings; not done by the workflow):**
1. Create the GitHub **Environment** `release`: *Required reviewers* = the owner, *Deployment branches and tags* =
   selected tags `v*` only.
2. Move the four secrets **into that environment** (and delete them from repository secrets):
   `OVOZ_KEYSTORE_B64` (the release keystore, `base64 -w0 release.jks`), `OVOZ_KEYSTORE_PASSWORD`, `OVOZ_KEY_ALIAS`,
   `OVOZ_KEY_PASSWORD`. Never commit or paste them anywhere.
3. Add a **tag ruleset** for `v*`: only the owner may create, update or delete such tags (keep agent/bot tokens out).
   The workflow also refuses to sign a tagged commit that is not an ancestor of `origin/main`.

**Cutting a release:** merge to `main`, then `git tag v0.2.0 && git push origin v0.2.0` (format
`v<major>.<minor>.<patch>`: no leading zeros, no suffix, not `v0.0.0`; checked by `tools/release_version.sh`).
versionName = `0.2.0`, versionCode = `major*10000 + minor*100 + patch` (`200`; minor/patch <= 99, major <= 200). Flow:
1. `verify` job (no secrets): version check, unit tests.
2. `sign` job (environment `release`, waits for your approval): builds the real TinyASR engine from scratch (no cache;
   `cargo build --locked`; pinned Rust 1.85.0), builds the R8-minified release APK and app bundle (AAB, for Google Play) (credentials exist only in that one
   Gradle step), checks the signer certificate of both, checks that the native engines are in both (16 KB aligned) and that Gradle did not
   report the STUB engine, and packages: the APK, the AAB, their `.sha256`, `SHA256SUMS`, the R8 `mapping.txt`, `SOURCE-OFFER.txt`, the
   GPL text (`LICENSE-GPL-3.0.txt`), `NOTICE.txt`, `THIRD_PARTY_NOTICES.md` and the **source bundle**
   (`...-source.tar.gz` = `git archive` of the tag incl. build script and `native/tinyasr.Cargo.lock`;
   `tinyasr-<commit>-source.tar.gz` = TinyASR at the pinned commit; TinyASR has no third-party crates, the job fails if
   that changes; `piper1-gpl-`, `espeak-ng-` and `onnxruntime-<commit>-source.tar.gz` from `tools/pack_tts_source.sh`).
   The text-to-speech engine is built by `native/build_piper.sh` in the same job; a release without it is refused.
3. `release` job: creates a **draft** GitHub Release (`--verify-tag`, target = the built commit). Releases are ALWAYS
   drafts: review it and publish it by hand. There is no publish switch. A manual run on a branch is a dry run:
   debug-signed, no secrets, no release.

Actions are pinned by full commit SHA (comment = tag; re-verify with `gh api repos/<owner>/<repo>/git/ref/tags/<tag>`,
dereferencing annotated tags, when bumping).

**Rebuilding with your own key:** the GPL lets anyone rebuild and sign this app with their own key; such a build is
legitimate, but Kabutar will not trust it (it only trusts the certificate below) and it cannot be installed over the
original without uninstalling it first (different signature).

**Verify a downloaded APK:**

```bash
sha256sum -c kabutar-ovoz-0.2.0.apk.sha256
apksigner verify --print-certs kabutar-ovoz-0.2.0.apk | grep 'certificate SHA-256'
# must equal 8C:E9:81:CC:85:FC:87:62:D3:56:01:46:6E:CB:A5:45:4F:78:5F:AF:97:3D:D6:1E:AC:26:02:E5:04:07:E8:4D
```

**Hosting the models (forks):** `bash tools/fetch_models.sh <dir>` fetches the five TinyASR model files at the pinned commit,
verifies both sha256 values and lays them out for a static HTTPS host (`docs/MODELS.md`; point
`ModelCatalog.MODEL_BASE_URL` at it).

The Kabutar app trusts only this certificate for the service (see `docs/PROTOCOL.md`, "Trust list v1" for the caller
side); an APK signed with any other key will not be accepted by Kabutar.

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
| `tts/` | matnni ovozda o'qish: `TtsActivity` (ekran), `TtsText`/`TtsNumbers` (matnni tayyorlash), `TtsSpeaker` (sintez + ijro), `TtsEngine`/`TtsNative` (libpiper) |
| `audio/` | `MicStream` (16 kHz, 0.32 s bo'laklar), `AudioDecoder` (MediaCodec → 16 kHz mono float) |
| `cpp/` | `tinyasr_jni.c`, `CMakeLists.txt` |
| `native/build_tinyasr.sh` | TinyASR → `native/prebuilt/` |
| `native/build_piper.sh`, `native/tts/` | Piper + espeak-ng + ONNX Runtime → `native/prebuilt-tts/`; `--host` + `tools/check_tts.sh` — telefonsiz talaffuz tekshiruvi |
| `docs/` | PROTOCOL, MODELS, PLAN, DONE, RESEARCH |

## Litsenziya

GPL-3.0-or-later (`LICENSE`, `NOTICE`, `THIRD_PARTY_NOTICES.md`). TinyASR kodi va modellari — GPL-3.0-or-later
(commit `27a9038`, manba: https://github.com/dkaraush/tinyasr/tree/27a9038d667b49350b529dfcadb45c210f98be75);
Silero VAD — MIT; modellar YODAS v3 (CC BY 3.0) asosida o'qitilgan; o'zbek modeli kotib.ai bilan hamkorlikda.
Boshqa ilovalar bu servis bilan faqat Android binder orqali umumiy interfeys bilan gaplashadi.
