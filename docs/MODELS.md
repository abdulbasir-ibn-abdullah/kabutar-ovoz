# Model hosting

The app downloads its models once, on first use (language choice), and verifies every file with SHA-256 after
decompression. Nothing else needs the network.

Base URL (a **build-time constant**, `ModelCatalog.MODEL_BASE_URL`; forks may change it and host their own copy):

    https://oq-kabutar.uz/speech-models/tinyasr-27a9038/

Layout (flat directory, gzip-compressed files taken unmodified from the TinyASR repository, commit `27a9038`):

| File | Purpose | sha256 of the decompressed file |
|---|---|---|
| `uz.tzf.gz` | Uzbek ASR model (en, uz-Latn, uz-Latin-Russian, uz-Cyrl), ~39 MB | `1d792a99...86058a` (full value in `ModelCatalog.kt`) |
| `en-ru-uk.tzf.gz` | English/Russian/Ukrainian ASR model, ~38 MB | `78ab8bfd...b7ee69` |
| `silero_vad.onnx.gz` | Silero VAD (MIT) | `f6f4407b...e09b31` |
| `tinylid.bin.gz` | language identification (78 languages), ~4 MB | `fd453584...3e64bc` |
| `tinypar.tpar.gz` | TinyASR `tinypar` model (hosted; not yet referenced by the app's catalog), 809036 bytes decompressed | `0a1d94dd4580a67ba3a38946ff66681e2640bf02e411604410a12b6103896ac9` |

The authoritative checksums are the constants in `app/src/main/java/uz/oqkabutar/speech/model/ModelCatalog.kt`.

## Self-hosting
1. Obtain the files from the TinyASR repository at the pinned commit (`models/*.gz`).
2. Serve them from any static HTTPS host in one directory with the names above.
3. Change `MODEL_BASE_URL` and rebuild. If the models change, update the sha256/size constants too.

Offline fallback: Settings -> language models -> "Install from file" accepts the same files (`.gz` or raw); files are
recognised by their sha256.
