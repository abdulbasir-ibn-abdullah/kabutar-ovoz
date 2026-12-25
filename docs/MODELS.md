# Model hosting

The app downloads its models once and verifies every file with SHA-256 after decompression. Nothing else needs the network.

**Uzbek comes by itself (owner's decision, 2026-12-25):** opening the app (or its read-aloud screen from a client app)
downloads whatever is missing of the Uzbek recognition pack (with VAD and language identification) and the Uzbek voice,
about 98 MB in total, on any network and without asking. The screen shows the size, the progress and a cancel button.
Parts whose native engine is not in the build are skipped. A cancelled download does not restart until the app is
opened anew from its icon (or after 30 minutes without any screen of the app); a client app that opens the
read-aloud screen does not undo a cancel, the download dialog opens instead; without a network the next return to the
app tries again; after a transfer that broke off there is a pause first (2 minutes, doubling up to 30), because that
file starts from zero; other errors (checksum, disk, server) wait until the app is opened anew. The cancel, the pause
and the wait after an error are kept in memory only: if Android ends the app's process, the next opening of any of
these screens, also from a client app, may start the download again. Finished files are kept. A pack or voice that the user deleted is not downloaded again until the user installs it by hand. Other
languages: Settings -> Language models. The sizes shown are `ModelFile.download` (the .gz on the host); update them with the files.

Base URL (a **build-time constant**, `ModelCatalog.MODEL_BASE_URL`): the upstream developer's repository, pinned to
the commit the library is built from (`ModelCatalog.UPSTREAM_COMMIT`), over HTTPS:

    https://raw.githubusercontent.com/dkaraush/tinyasr/27a9038d667b49350b529dfcadb45c210f98be75/models/

**Fallback:** if GitHub fails (no connection, HTTP error, broken transfer, wrong content), the files our server already
served to earlier versions (`uz.tzf`, `en-ru-uk.tzf`, `silero_vad.onnx`, `tinylid.bin`) are fetched from
`ModelCatalog.FALLBACK_BASE_URL` (`https://oq-kabutar.uz/speech-models/tinyasr-27a9038/`) with the same size and
SHA-256 check. Keep those files there. The other models come from GitHub only. The files are ordinary git blobs (not LFS pointers); the app
requests `<name>.gz`, unpacks while downloading and accepts only the listed size and SHA-256. There is no resume: an
interrupted file starts again, finished files stay.

**Language window** (Settings -> Language models, or the button on the main screen): all 38 recognition models of the
commit. The list with sizes, checksums and the language codes inside each model is `model/LanguageCatalog.kt` (the two
built-in packs are in `ModelCatalog.kt`). A user downloads, selects and removes them; only Uzbek is ever downloaded
without a tap. Choosing a language fixes it for the app's screen and voice keyboard (no automatic detection); the
service for client apps keeps using only the built-in packs. Reading aloud is Uzbek only.

When the pinned commit changes, regenerate the catalog: download every `models/*.gz`, compute both sizes and SHA-256,
and read the language codes by loading each model with that commit's library (`tinyasr_lang`).

The files the automatic download and "self-hosting" use (commit `27a9038`):

| File | Purpose | sha256 of the decompressed file |
|---|---|---|
| `uz.tzf.gz` | Uzbek ASR model (en, uz-Latn, uz-Latin-Russian, uz-Cyrl), ~39 MB | `1d792a998e99f902e9fb5222efcbf9c0672bcd933f7b547f796dc5e29586058a` |
| `en-ru-uk.tzf.gz` | English/Russian/Ukrainian ASR model, ~38 MB | `78ab8bfdf294829dcc804ec9403283bb9ce4e69483ea59812c49ea5934b7ee69` |
| `silero_vad.onnx.gz` | Silero VAD (MIT) | `f6f4407b41e05e277e7f5cfd9b9ae957b1dfe763c6076a934734c0b448e09b31` |
| `tinylid.bin.gz` | language identification (78 languages), ~4 MB | `fd4535843d26625a3267b5ca269e145007c62188da718672930bb409653e64bc` |
| `tinypar.tpar.gz` | TinyASR `tinypar` model (hosted; not yet referenced by the app's catalog), 809036 bytes decompressed | `0a1d94dd4580a67ba3a38946ff66681e2640bf02e411604410a12b6103896ac9` |

### Text-to-speech voice (optional, separate directory)

Base URL: `ModelCatalog.VOICE_BASE_URL`:

    https://oq-kabutar.uz/speech-models/piper-uz-cv30fd02/

| File | Purpose | sha256 of the decompressed file |
|---|---|---|
| `uz_UZ-cv30fd02-medium.onnx.gz` | Uzbek Piper voice, 63,221,984 bytes (58 MB compressed) | `17f58be9ccfdb33330a7cee6ebb4729458779f62fe030f8d1147f6135ba65e27` |

It is downloaded together with the Uzbek pack, or by hand on the text-to-speech screen. Host exactly two files: this one and
`MODEL_CARD.txt` (the app does not read it, but it carries the required CC BY 4.0 attribution). The voice
config (`.onnx.json`) and the espeak-ng pronunciation data are inside the APK, because they must match the app's native
library. Prepare the file with `bash tools/pack_voice.sh <uz_UZ-cv30fd02-medium.onnx> <target-dir>` (checks the sha256,
compresses, adds `MODEL_CARD.txt`, sets 0755/0644; uploads nothing) and copy both files to the directory above. Any gzip of the right file works: the
app checks only the decompressed content.

The authoritative checksums are the constants in `app/src/main/java/uz/oqkabutar/speech/model/ModelCatalog.kt`.

## Self-hosting (our fallback host, and forks)
1. Obtain the files: `bash tools/fetch_models.sh <target-dir>` downloads them from the TinyASR repository at the pinned
   commit (`models/*.gz`), verifies the sha256 of each .gz and of the decompressed content, and installs them with
   0755/0644 permissions (`--dry-run` prints the plan without touching the network).
2. Serve them from any static HTTPS host in one directory with the names above.
3. Change `MODEL_BASE_URL` and rebuild. If the models change, update the sha256/size constants too.

Offline fallback: Settings -> language models -> "Install from file" accepts the same files (`.gz` or raw); files are
recognised by their sha256.
The voice is installed the same way: Read text aloud -> Voice -> "Install from file" (`.onnx` or `.onnx.gz`).
