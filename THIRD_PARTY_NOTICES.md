# Third-party notices

## TinyASR (speech recognition engine) — GPL-3.0-or-later
- Source: https://github.com/dkaraush/tinyasr, pinned to commit
  `27a9038d667b49350b529dfcadb45c210f98be75` (see `native/build_tinyasr.sh`).
- The native library built from that commit (`libtinyasr.a`, linked into `libkabutar_speech.so`) is part of every APK
  that includes the real engine. The corresponding source is this repository plus the pinned TinyASR commit above
  (`bash native/build_tinyasr.sh` fetches exactly that commit).
- The speech models (`uz.tzf`, `en-ru-uk.tzf`, `tinylid.bin`, `tinypar.tpar`) come from the same repository/commit and
  are distributed under the same terms; they are downloaded at run time from the host in `docs/MODELS.md`.
- Attribution from the TinyASR project: the models are trained on data derived from YODAS v3
  (Creative Commons Attribution 3.0, https://creativecommons.org/licenses/by/3.0/), and the Uzbek model was
  made in collaboration with kotib.ai. (Verified against the TinyASR README and LICENSE at the pinned commit: GPL-3.0-or-later for code and models.)

## Silero VAD (voice activity detection model `silero_vad.onnx`) — MIT
Source: https://github.com/snakers4/silero-vad

```
MIT License

Copyright (c) 2020-present Silero Team

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

## Build-time / platform dependencies
- Android Gradle Plugin, Kotlin Gradle plugin and Kotlin standard library, AndroidX/Android platform libraries
  pulled in by them: Apache License 2.0 (https://www.apache.org/licenses/LICENSE-2.0).
- ONNX runtime inside TinyASR is compiled from the pinned TinyASR commit and follows its licensing.
- Test-only: JUnit 4.13.2 (EPL-1.0), `org.json:json` (JSON License). Neither is shipped in the APK.

## TODO before the first public release
- ONNX Runtime (MIT): add its copyright/licence notice (and those of its bundled dependencies).
- Rust crates statically linked into `libtinyasr.a`: generate the notice list (`cargo about` / `cargo license`) and add it.
- YODAS v3 / kotib.ai attribution: have the owner confirm the final wording.
