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

## Alternatives
No systematic comparison against other on-device engines is recorded here yet.
