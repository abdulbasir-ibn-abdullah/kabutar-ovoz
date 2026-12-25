# Done

- Imported from the Kabutar monorepo directory `speech-pack/` at commit `b06eb48` and cleaned for public release:
  removed the parent-directory signing coupling, private paths and dev hooks; renamed to kabutar-ovoz; added NOTICE,
  third-party notices, SPDX headers, docs (PROTOCOL, MODELS), CI.
- Functionality carried over: live speech-to-text screen, file transcription, AIDL service (apiVersion 3), model
  download with sha256 verification, language detection (tinylid), Uzbek script options (latn / latn2027 / cyrl / mixed).
- Tested on a real phone in the monorepo before the import (owner's report).
- Stage 2: certificate-allowlist caller trust (apiVersion 4): custom signature permission removed, per-transaction
  `CallerCheck` (every package of the uid, current signer SHA-256), session-owner and URI-authority checks,
  `docs/PROTOCOL.md` "Trust list v1" (parsed by a release test), debug-only dev callers via source sets,
  `tools/fetch_models.sh` model-hosting helper. JVM tests only; real-phone matrix still open.
- Stage 2 security review fixes: fail-closed `enforce` (any exception -> `caller_not_allowed`), isolated/SDK-sandbox
  uids denied, build fails if a production-signed debug build sets `-PspeechDevCallers`, per-uid denial log rate limit,
  `.pentest` no longer trusts the Play key, structural test that every AIDL method calls `CallerCheck.enforce`,
  backslash stripped from dev-callers property; "Known limits" notes the bind-without-permission behaviour.
- Stage 4: `release.yml` (tag `v*` -> signed APK, cert-fingerprint check, sha256, SOURCE-OFFER, draft GitHub Release;
  manual dry run), R8 enabled for release with keep rules (`app/proguard-rules.pro`), versionName/versionCode from
  `-PverName/-PverCode`, README "Release" section. Verified locally: minifyReleaseWithR8 + assembleRelease (lint
  skipped offline), unit tests. Not run: a real CI run, a minified build with the real engine on a device.
- **Trust list fix (2026-12-22):** replaced the unverified guessed Play App Signing SHA-256 with the real one read from Play Console > App integrity; the guess is removed everywhere; tests assert it is untrusted and that `.pentest` stays upload-key only.
- **Text-to-speech, Uzbek (2026-12-23):** separate screen (`tts/TtsActivity`): type or paste text (Latin, 2027 Latin or
  Cyrillic), listen, stop. Piper voice through libpiper 1.9.2 + espeak-ng with the "ch" fix + ONNX Runtime 1.22.0
  (`native/build_piper.sh`, reasons in `RESEARCH.md`). Off until the user downloads the voice (58 MB) or installs it from
  a file. Builds without the native part show "no speech engine". AIDL and trust lists unchanged. Checked on the PC only
  (`tools/check_tts.sh`), NOT on a phone. The voice file and its `MODEL_CARD.txt` are on the server (checked 2026-12-23).
- **Text-to-speech review fixes (2026-12-23):** Licences screen (settings, voice dialog) with every text in
  `assets/licenses/`, voice credits with links; one install at a time with its own temporary file, synced before the rename, free-space
  check, clean-up after a killed process (`ModelStore`); unpacked espeak-ng data is compared with the APK once per process
  (`BundledData`); empty files refused in JNI; no speech without audio focus, stop on ducking and on unplugged
  headphones; voice memory freed a minute after leaving the screen or under memory pressure; a voice that does not load
  is checked and deleted only if its sha256 is wrong. JVM tests only, no phone run.

- **Voice keyboard (IME), not yet tried on a phone:** `ime/VoiceIme` (mic, Auto/UZ/RU/EN, Uzbek script, "Keyboard"
  button back to the previous keyboard, space, backspace with repeat, enter following the editor action), partial text
  as composing text, no recording in password fields, recording stops on hide / screen off / field change; setup screen
  `ime/VoiceSetupActivity`. App screen, AIDL live stream and keyboard share one engine lease (`EngineLease`), so
  `startStream` also answers `busy` while the app or the keyboard is recording. Spacing rules moved to `live/TextJoin`.
  Covered by JVM tests only (text state machine, password detection, enter action, lease, cycles).
  - Voice-subtype jump from another keyboard's mic key (`res/xml/method.xml`), **expectation only, unverified**: may
    work with HeliBoard, OpenBoard and AOSP-based keyboards; not expected with Gboard, Samsung Keyboard or SwiftKey,
    which use their own voice input.

- Keyboard security-review fixes: bounded audio queue, recording stops when the app clears the field, after 60 s of
  silence and keeps the screen on only while recording; AIDL live-stream watchdog; no exception messages that could
  carry recognized text in logs; setup screen not exported; locale-only UI override. JVM tests only, no phone run.

Not yet done: see `PLAN.md`.

## Trust list v2 (2026-12-23): correction
The 2026-12-22 entry calling 11C80697... a guess is WRONG: it is Kabutar's original Play App Signing key, read from a Play-installed APK. Play Console shows it under previous keys. Never remove it. v0.1.0/v0.1.1 refuse Play-installed Kabutar; fixed for v0.1.2. Verify certificates from an installed APK, not only the Console.
Open (unverified): if Android ever reports two current signers for Play's post-quantum upgrade, SignerDigests denies it (multi_signer); test on such a device before that rollout.

## Google Play preparation (2026-12-23)
- `release.yml` also builds a signed AAB (same key), verifies its signature (`tools/verify_aab.sh`) and contents
  (`tools/check_contents.sh`, used for APK and AAB, includes 16 KB alignment) and attaches it with its sha256.
- compileSdk/targetSdk 36 (AGP 8.9.2 already supports it); insets handled in code (`ui/SystemInsets`), which also
  restores the layout padding that `fitsSystemWindows` replaced; language split disabled in the bundle.
- `PLAY.md`: listing, release notes, Data safety, privacy policy draft, signing decision.
- Checked on the PC only (tests, debug-signed release build). NOT run: real CI, any phone or emulator.

## v0.2.0 released (2026-12-23)

Signed APK and AAB built by CI, published, served from the site. On an A25 with Kabutar 1.2.2 from Play, Kabutar shows the speech app as ready. Not tested: real dictation, sound quality, TTS during a call, API 24-27.

## Reading aloud for client apps, apiVersion 5 (2026-12-25, not released)
- `startSpeech(text, options, callback)` and `stopSpeech(session)` appended to `ISpeechService`; trust lists unchanged.
  `CallerCheck.enforce` on both, session owned by the starting uid, at most 10000 characters, exactly one end event.
- One voice at a time in the whole app (`tts/SpeechFloor`): this app's screen takes over from a client; a client gets
  `busy` while the screen reads. Starting any recognition stops speech, also on this app's screen (`EngineLease`).
- Stops on client death, unbind, audio focus loss and unplugged headphones. The client may hold the focus itself
  (`{"focus":"client"}`) because Android 15+ can refuse it to a bound service.
- `TtsActivity` is exported with the action `uz.oqkabutar.speech.action.VOICE`, so a client can offer the voice download.
- JVM tests only (session rules, wire format, documented codes). NOT run on a phone, no real Binder call was made.

## Automatic Uzbek download (2026-12-25, not released)
- Opening the app, or the read-aloud screen from a client app, downloads the missing Uzbek recognition pack (VAD and
  language id included) and voice, about 98 MB, on any network and without a question (owner's decision). The first-run
  language dialog is gone; Settings -> Language models is unchanged. Rules: `MODELS.md`; code: `model/AutoInstall*.kt`.
- Total size, progress and cancel on both screens. No new permission. sha256 check and atomic install are the old ones.
- Deleting a pack or the voice is now remembered. Deletions made with 0.2.0 or older were not recorded, so after the
  update those files are downloaded once more.
- There is no foreground service: if Android ends the process in the background, the file in progress starts over at the
  next open; finished files stay.
- JVM tests only (what is missing, when it may start, progress, cancel, failure). NOT run on a phone.

## Review fixes for the two entries above (2026-12-25, not released)
- Recording on the app screen now holds the native models (`SessionHold`); the automatic download could free them.
- A reading that starts while the last client unbinds, or after the service is destroyed, ends with `stopped`/`service`.
- Broken transfers are `interrupted` (growing pause), disk errors `io`/`no_space`; cancel closes the connection.
- Two copies of the read-aloud screen no longer disturb each other (`ScreenSlot`, `singleTop`); Play refuses while
  something is being recorded.
- Without a recognition model `transcribe` answers `engine_not_ready`, never the stub's test sentence.
- JVM tests only, no phone run.

## Language window: all TinyASR models (2026-12-25, not released)
- Button on the main screen (and Settings -> Language models): all 38 recognition models of the pinned commit with size
  and state (chosen / used by automatic mode / downloaded / available); download with cancel, choose a language, delete,
  install from file. Catalog: `model/LanguageCatalog.kt`.
- Speech files (Uzbek too) now come from the TinyASR repository on GitHub; for the files our server already hosted it
  stays as a fallback (same SHA-256). The Uzbek voice still comes from our server (not part of that repository).
- A chosen language is used by the app screen and voice keyboard only; the service for client apps and AIDL are unchanged.
- Checked: JVM tests; every model loads with the pinned library on a PC. NOT run on a phone.
