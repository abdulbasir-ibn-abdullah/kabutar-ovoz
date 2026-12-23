# Plan

Stages (each ends with a review and a note in `DONE.md`):

1. **[DONE: Stage 2 commit, apiVersion 4]** **Certificate allowlist** for callers: replace the "same signing key" requirement with a SHA-256 allowlist of
   trusted client certificates (website key + Play App Signing key), so Kabutar from the site, from Play, or mixed
   all connect. No debug certificates. Documented in `PROTOCOL.md` ("Trust list v1"). Still to verify on real phones: site/Play install mixes, API 24-27.
2. **Install-reminder support**: make it easy for a client to detect "not installed / too old" without errors
   (`apiVersion`, a public package/intent to open the install page), so the client shows a reminder and plain text input.
3. **[DONE: Stage 4 commit, not yet run on real CI]** **Release CI**: signed release build from CI using secrets held by the maintainer, GitHub Release, download page.
4. **[CODE DONE, phone test pending]** **Voice keyboard** (IME) on top of the same engine.
5. **Piper TTS** (Uzbek), in-app screen: done, see `DONE.md`. Left:
   - test on a real phone: first sound delay, speed, memory, sound quality, stop, incoming call, R8 release build;
   - owner: put the voice file and its MODEL_CARD on the server (`MODELS.md`, "Text-to-speech voice");
   - TTS for other apps (Kabutar) over AIDL is NOT started: a new method may only be added at the end of
     `ISpeechService`, off by default, and never active for the client's secret chats.

Verify on device: the live-stream watchdog (`StreamWatchdog`) ends a session whose blocked pipe read does not wake
when another thread closes the `ParcelFileDescriptor`.

**Google Play (0.2.0):** everything the owner has to do is in `PLAY.md`: signing key decision before the first upload,
voice files on the server, privacy policy URL, graphics, phone test (Android 15/16 insets), closed test.
The repository is public (checked 2026-12-23); keep it so while builds are distributed (GPLv3 section 6).

Open items: model host redundancy, first real CI run of `release.yml` + on-device test of the R8-minified release APK (with the real engine), a second ABI (x86_64) for emulators.
