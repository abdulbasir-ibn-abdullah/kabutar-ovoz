# Plan

Stages (each ends with a review and a note in `DONE.md`):

1. **[DONE: Stage 2 commit, apiVersion 4]** **Certificate allowlist** for callers: replace the "same signing key" requirement with a SHA-256 allowlist of
   trusted client certificates (website key + Play App Signing key), so Kabutar from the site, from Play, or mixed
   all connect. No debug certificates. Documented in `PROTOCOL.md` ("Trust list v1"). Still to verify on real phones: site/Play install mixes, API 24-27.
2. **Install-reminder support**: make it easy for a client to detect "not installed / too old" without errors
   (`apiVersion`, a public package/intent to open the install page), so the client shows a reminder and plain text input.
3. **[DONE: Stage 4 commit, not yet run on real CI]** **Release CI**: signed release build from CI using secrets held by the maintainer, GitHub Release, download page.
4. **Voice keyboard** (IME) on top of the same engine.
5. **Piper TTS** (Uzbek), in-app screen: done, see `DONE.md`. Left:
   - test on a real phone: first sound delay, speed, memory, sound quality, stop, incoming call, R8 release build;
   - owner: put the voice file and its MODEL_CARD on the server (`MODELS.md`, "Text-to-speech voice");
   - TTS for other apps (Kabutar) over AIDL is NOT started: a new method may only be added at the end of
     `ISpeechService`, off by default, and never active for the client's secret chats.

Verify on device: `stopStream`/`cancelStream` wake a blocked pipe read. `LiveStream.closeIfStuck` closes the
`ParcelFileDescriptor` from another thread while `readLoop` may be blocked in `read()`; closing an fd does not
reliably wake a blocked pipe read. If the client keeps its write end open the session may never end (and later
`startStream` returns `busy`). Not changed yet; fix candidates: close the `AutoCloseInputStream` or poll the fd with a
timeout.

**BLOCKER before any public APK distribution (GPLv3 section 6):** the repository is PRIVATE. It MUST be made public (or the
Corresponding Source otherwise offered at an equally accessible place) first; releases ship a source bundle, but
recipients cannot reach assets of a private repo. Owner setup still pending: Environment `release` (required reviewers,
`v*` tags only) holding the four OVOZ_* secrets, and a `v*` tag ruleset (README, "Release").

**Needs release v0.1.1** (maintainer tags/publishes): the corrected trust list only takes effect in a new APK; builds with the guessed cert would reject Play-installed Kabutar.

Open items: model host redundancy, first real CI run of `release.yml` + on-device test of the R8-minified release APK (with the real engine), a second ABI (x86_64) for emulators.
