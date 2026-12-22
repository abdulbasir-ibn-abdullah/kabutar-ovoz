# Done

- Imported from the Kabutar monorepo directory `speech-pack/` at commit `b06eb48` and cleaned for public release:
  removed the parent-directory signing coupling, private paths and dev hooks; renamed to kabutar-ovoz; added NOTICE,
  third-party notices, SPDX headers, docs (PROTOCOL, MODELS), CI.
- Functionality carried over: live speech-to-text screen, file transcription, AIDL service (apiVersion 3), model
  download with sha256 verification, language detection (tinylid), Uzbek script options (latn / latn2027 / cyrl / mixed).
- Tested on a real phone in the monorepo before the import (owner's report).

Not yet done: see `PLAN.md`.
