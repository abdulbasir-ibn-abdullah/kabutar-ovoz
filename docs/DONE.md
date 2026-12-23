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
  (`tools/check_tts.sh`), NOT on a phone; the voice file is not on the server yet.

Not yet done: see `PLAN.md`.
