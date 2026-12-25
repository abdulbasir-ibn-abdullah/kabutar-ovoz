# Plan

Stages (each ends with a review and a note in `DONE.md`):

1. **[DONE: Stage 2 commit, apiVersion 4]** **Certificate allowlist** for callers: replace the "same signing key" requirement with a SHA-256 allowlist of
   trusted client certificates (website key + Play App Signing key), so Kabutar from the site, from Play, or mixed
   all connect. No debug certificates. Documented in `PROTOCOL.md` ("Trust list v1"). Still to verify on real phones: site/Play install mixes, API 24-27.
2. **Install-reminder support**: make it easy for a client to detect "not installed / too old" without errors
   (`apiVersion`, a public package/intent to open the install page), so the client shows a reminder and plain text input.
3. **[DONE: Stage 4 commit, not yet run on real CI]** **Release CI**: signed release build from CI using secrets held by the maintainer, GitHub Release, download page.
4. **[RELEASED v0.2.0]** **Voice keyboard** (IME). Checked on an A25 (Android 16): shows, mic starts, "Keyboard" returns to the previous one. Not checked: real dictation.
5. **[RELEASED v0.2.0]** **Piper TTS** (Uzbek), in-app screen, see `DONE.md`. Download and playback checked on the A25. Left:
   - test on a real phone: first sound delay, speed, memory, sound quality, stop, incoming call, R8 release build;
   - **[CODE DONE, not released, not run on a phone]** TTS for other apps (Kabutar) over AIDL: `startSpeech` /
     `stopSpeech`, apiVersion 5, see `PROTOCOL.md` "Reading aloud". Left:
     - the Kabutar client (never for secret chats: the service cannot see the chat type);
     - phone test: audio focus asked by the bound service on Android 15+ against `{"focus":"client"}`, incoming call,
       unplugged headphones, killing or unbinding the client, dictation during reading, opening the voice screen from
       the client, R8 release build.

6. **[CODE DONE, not released, not run on a phone]** **Automatic Uzbek download** when the app is opened, see
   `MODELS.md`. Phone test: first open on Wi-Fi and mobile data, cancel, no network, leaving the app or switching the
   screen off during the download, delete and reopen, opening from Kabutar. Known limits:
   - a cancel and the pause before a retry are kept in memory only, so they are lost when the process dies and the next
     opening may start the download again (a deliberate deletion is stored and stays);
   - two copies of the read-aloud screen at once (split screen, or opened from two apps): only the newest one gets
     updates, the older copy stops updating until it is opened again.

7. **[CODE DONE, not released, not run on a phone]** **Language window** with every TinyASR model (see `MODELS.md`).
   Phone test: download/cancel/no network/full disk, select a language and dictate (app and keyboard), delete the
   selected one, that Kabutar still gets Uzbek while another language is selected, raw.githubusercontent.com speed and
   availability from Uzbekistan. Also: the published privacy policy must name GitHub (`PLAY.md` section 5).

Verify on device: the live-stream watchdog (`StreamWatchdog`) ends a session whose blocked pipe read does not wake
when another thread closes the `ParcelFileDescriptor`.

**Google Play (0.2.0):** everything the owner has to do is in `PLAY.md`: signing key decision before the first upload,
privacy policy URL, graphics, phone test (Android 15/16 insets), closed test.
The repository is public (checked 2026-12-23); keep it so while builds are distributed (GPLv3 section 6).

**Release hardening, not done:** build the native parts in a job without the `release` environment and hand them to `sign`
as an artifact. Today `sign` compiles pinned third-party sources on the same runner that later receives the signing key
(the key is visible only to the Gradle step, but earlier code on the runner could tamper with that step). The change also
moves source packing and the clean-checkout checks, so it needs a real CI dry run and a test tag before it is trusted.

Open items: model host redundancy, first real CI run of `release.yml` + on-device test of the R8-minified release APK (with the real engine), a second ABI (x86_64) for emulators.
