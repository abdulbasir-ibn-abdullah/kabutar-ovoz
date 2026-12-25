# Research notes

## Why TinyASR
- Runs fully on-device on a phone CPU with small models (~39 MB for the Uzbek model), real-time capable with a VAD.
- Has an Uzbek model (Latin, Cyrillic, mixed Latin/Russian) and a C API (`tinyasr.h`) that is easy to wrap with JNI.
- Pinned to commit `27a9038d667b49350b529dfcadb45c210f98be75`; the library API version at that commit is 9.
- Language identification (`tinylid`, 78 languages) is used after every pause to switch between uz / ru / en.

## Licenses
- TinyASR code and models: GPL-3.0-or-later, so this app is GPL-3.0-or-later; a client app that only talks to the
  service over Binder with the public protocol does not link the GPL code.
- Silero VAD: MIT (copyright text in `THIRD_PARTY_NOTICES.md`).
- Training data attribution: YODAS v3 (CC BY 3.0); Uzbek model made with kotib.ai (per TinyASR README).
- Licence wording verified against the TinyASR LICENSE/README at the pinned commit.
- TODO: ONNX Runtime and Rust-crate notices, YODAS wording (see `THIRD_PARTY_NOTICES.md`).

## All-language models (2026-12-25)
- The pinned commit has 38 recognition models (`models/*.tzf.gz`, 28-40 MB each compressed, about 1.35 GB together),
  plus Silero VAD, tinylid and tinypar. Ordinary git blobs, served as binary by `raw.githubusercontent.com` (no LFS).
- Source chosen: GitHub raw at the pinned commit, not our server (owner's request: usable without Kabutar), for every
  speech file including Uzbek. A HuggingFace copy exists (`TelegramMessenger/TinyASR`); not used.
- The engine needs only the model file and Silero VAD; languages are codes written inside the model. All 38 files were
  loaded with the library built from the pinned commit on a PC (x86-64). Recognition quality of the other languages was
  not tested, nor any of them on a phone.
- Licence: GPL-3.0-or-later for the repository including `models/`. Unclear: no per-model licence or card; the training
  data note (YODAS v3, CC BY 3.0, "per-source attribution is on the dataset card") is general.

## Alternatives
No systematic comparison against other on-device engines is recorded here yet.

## Text-to-speech runtime (2026-12-23)

Voice: `uz_UZ-cv30fd02-medium` (Piper VITS, 22,050 Hz, 63 MB), chosen by the owner. Its model card requires
Piper >= 1.9.0: older espeak-ng data prints Uzbek "ch" as `tS`; the voice has no `S`, so "ch" is spoken as "t".

| Option | License | Network / telemetry | Verdict |
|---|---|---|---|
| **libpiper from [piper1-gpl](https://github.com/OHF-Voice/piper1-gpl) v1.9.2** (`d38c23a`), built with the NDK | GPL-3.0-or-later (same as this app) | none | **chosen** |
| [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) v2.0.4 prebuilt Android libraries | Apache-2.0 (with a GPL espeak-ng fork inside) | not examined further | rejected: its own espeak-ng fork, where we would have to verify and maintain the "ch" fix; a large prebuilt binary with ASR, diarization etc. that this app does not need |
| Own VITS code on top of ONNX Runtime | - | - | rejected: would re-implement what libpiper already does and tests |

**Why libpiper:** it is the reference implementation for this voice, it contains the "ch" fix (piper1-gpl#400), and it is
small. Only its three needed parts are built: `piper.cpp`, `chinese_phonemizer.cpp` (required by `piper.cpp`) and
espeak-ng `212928b` (the commit Piper itself pins). OpenJTalk (Japanese, 107 MB dictionary) is replaced by a stub.

**ONNX Runtime: 1.22.0, on purpose** (MIT; `onnxruntime-android-1.22.0.aar` from Maven Central, sha256 pinned; only
`libonnxruntime.so` and the headers are used, not the Java part). What was found in the official Android archives:

| Version | arm64 library | Telemetry |
|---|---|---|
| 1.22.0 (default of libpiper 1.9.2) | 18.2 MB | no telemetry strings except the unused interface class; no socket functions imported |
| 1.27.0 | 28.0 MB | telemetry flush code present |
| 1.32.0 (newest) | 36.3 MB | 1DS telemetry client; the AAR manifest adds a `TelemetryInitializer` provider and network permissions |

**Do not upgrade ONNX Runtime without repeating this check.** The app promises that text never leaves the phone.

Other checks: all libraries have 16 KB aligned segments (the build script enforces it); minSdk 24 (the AAR says 24);
arm64-v8a only, like TinyASR. The APK grows by about 20 MB (18.2 MB ONNX Runtime, 1.3 MB libpiper + espeak-ng, 0.5 MB data).

**espeak-ng needs its English dictionary too:** for symbols and unreadable words it switches to English, and crashes
(segmentation fault) if that dictionary is missing. Both dictionaries are shipped, the JNI code checks that the files
exist, and `TtsText` lets only characters through that these two can read.

**Numbers:** espeak-ng reads Uzbek numbers digit by digit, so `TtsNumbers` writes them as words first.

**Verified on the PC** (Linux x86-64, same libpiper / espeak-ng / ONNX Runtime versions, `native/build_piper.sh --host`):
- `tools/check_tts.sh`: "choy" -> `tʃˈɑj`, "uch" -> `ˈʊtʃ`, and all pairs of the characters the app can send, without a crash.
- 13 test lines against the official Python `piper-tts` 1.9.2 with noise off: identical phonemes, identical audio length
  (918,784 samples), largest sample difference 0.00005.
- Round trip: synthesized sentences recognized by TinyASR's Uzbek model; every "ch" came back as "ch"
  ("Choyxonada choy ichdik, keyin uchta choynak sotib oldik").

Not verified: the arm64 library on a real phone (speed, memory, sound).

**Voice license** (following Piper's `docs/LICENSING.md`): the recordings are CC0 (Mozilla Common Voice 27.0); the base
voice `hifi_tts_92` was trained from scratch on Hi-Fi TTS (CC BY 4.0), so attribution must travel with the voice. The
chain does not include the restricted Lessac voice. Piper makes no license grant for voices itself and asks
redistributors to keep the `MODEL_CARD`: it is in the APK (`assets/licenses/`) and is hosted next to the voice file.
