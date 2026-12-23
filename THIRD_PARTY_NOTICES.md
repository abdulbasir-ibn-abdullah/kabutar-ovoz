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

## Text-to-speech engine
Built by `native/build_piper.sh` from pinned sources; part of every APK that includes text-to-speech. The full license
texts are inside the APK (`assets/licenses/`) and every release has the source archives attached.

- **libpiper** ([piper1-gpl](https://github.com/OHF-Voice/piper1-gpl) 1.9.2, commit
  `d38c23a6bfcd8f35341a01f44136883a622402bd`) - GPL-3.0-or-later. Compiled unmodified, without its Japanese part. It
  contains JSON for Modern C++ (MIT, Copyright (c) 2013-2022 Niels Lohmann) and uni-algo (public domain or MIT).
- **espeak-ng** (https://github.com/espeak-ng/espeak-ng, commit `212928b394a96e8fd2096616bfd54e17845c48f6`) -
  GPL-3.0-or-later; its ucd-tools part includes Unicode data (Unicode license, `espeak-ng-COPYING.UCD.txt`).
  **Modified:** five `ipa` lines are removed from `phsource/ph_kyrgyz` so that Uzbek "ch" is pronounced correctly
  (the same change as piper1-gpl#400). The Uzbek and English pronunciation data in the APK is compiled from this source.
- **ONNX Runtime** 1.22.0 (https://github.com/microsoft/onnxruntime, commit
  `f217402897f40ebba457e2421bc0a4702771968e`) - MIT, Copyright (c) Microsoft Corporation. Microsoft's unmodified
  `libonnxruntime.so` from Maven Central; notices of its own dependencies: `onnxruntime-ThirdPartyNotices.txt`.

## Uzbek voice `uz_UZ-cv30fd02-medium` (downloaded by the user, not in the APK; its config file is)
- Piper voice trained on Mozilla Common Voice 27.0 (Uzbek, recordings of one contributor, CC0 1.0), fine-tuned from
  Piper's `hifi_tts_92` voice, which was trained on the Hi-Fi Multi-Speaker English TTS Dataset (Evelina Bakhturina,
  Vitaly Lavrukhin, Boris Ginsburg, Yang Zhang; https://www.openslr.org/109/), CC BY 4.0
  (https://creativecommons.org/licenses/by/4.0/). Model card: `assets/licenses/uz_UZ-cv30fd02-medium-MODEL_CARD.txt`.

## Build-time / platform dependencies
- Android Gradle Plugin, Kotlin Gradle plugin and Kotlin standard library, AndroidX/Android platform libraries
  pulled in by them: Apache License 2.0 (https://www.apache.org/licenses/LICENSE-2.0).
- ONNX runtime inside TinyASR is compiled from the pinned TinyASR commit and follows its licensing.
- Test-only: JUnit 4.13.2 (EPL-1.0), `org.json:json` (JSON License). Neither is shipped in the APK.

## TODO before the first public release
- ONNX Runtime (MIT): add its copyright/licence notice (and those of its bundled dependencies).
- Rust crates statically linked into `libtinyasr.a`: generate the notice list (`cargo about` / `cargo license`) and add it.
- YODAS v3 / kotib.ai attribution: have the owner confirm the final wording.
