# Third-party notices

## TinyASR (speech recognition engine) — GPL-3.0-or-later
- Source: https://github.com/dkaraush/tinyasr, pinned to commit
  `27a9038d667b49350b529dfcadb45c210f98be75` (see `native/build_tinyasr.sh`).
- The native library built from that commit (`libtinyasr.a`, linked into `libkabutar_speech.so`) is part of every APK
  that includes the real engine. The corresponding source is this repository plus the pinned TinyASR commit above
  (`bash native/build_tinyasr.sh` fetches exactly that commit).
- The speech models (all `models/*.tzf.gz` and `tinylid.bin`; `tinypar` is not downloaded) come from the same
  repository/commit and
  are distributed under the same terms (the README: "including the model files in `models/`"); the app downloads them
  at run time directly from that repository on GitHub (for the Uzbek and English/Russian files, with an unmodified copy
  on oq-kabutar.uz as a fallback). The repository states no separate licence or model card per model.
- Attribution from the TinyASR project: the models were trained primarily on YODAS v3
  (ESPnet, https://huggingface.co/datasets/espnet/yodas3, Creative Commons Attribution 3.0,
  https://creativecommons.org/licenses/by/3.0/; per-source attribution is on the dataset card), and the Uzbek model was
  trained in collaboration with kotib.ai (https://kotib.ai/), which contributed to dataset collection and benchmarking.
  Wording checked against the TinyASR README at the pinned commit; code and models are GPL-3.0-or-later.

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
  contains JSON for Modern C++ and uni-algo; their full licence texts are below.
- **espeak-ng** (https://github.com/espeak-ng/espeak-ng, commit `212928b394a96e8fd2096616bfd54e17845c48f6`) -
  GPL-3.0-or-later; its ucd-tools part includes Unicode data (Unicode license, `espeak-ng-COPYING.UCD.txt`).
  **Modified:** five `ipa` lines are removed from `phsource/ph_kyrgyz` so that Uzbek "ch" is pronounced correctly
  (the same change as piper1-gpl#400). The Uzbek and English pronunciation data in the APK is compiled from this source.
- **ONNX Runtime** 1.22.0 (https://github.com/microsoft/onnxruntime, commit
  `f217402897f40ebba457e2421bc0a4702771968e`) - MIT, Copyright (c) Microsoft Corporation. Microsoft's unmodified
  `libonnxruntime.so` from Maven Central; notices of its own dependencies: `onnxruntime-ThirdPartyNotices.txt`.

### JSON for Modern C++ 3.11.2 (inside libpiper) - MIT
Source: https://github.com/nlohmann/json

```
MIT License

Copyright (c) 2013-2022 Niels Lohmann <https://nlohmann.me>
Copyright (c) 2008-2009 Björn Hoehrmann <bjoern@hoehrmann.de> (UTF-8 decoder)
Copyright (c) 2009 Florian Loitsch <https://florian.loitsch.com/> (Grisu2)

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

### uni-algo (inside libpiper) - public domain or MIT
Source: https://github.com/uni-algo/uni-algo

```
Public Domain License

This is free and unencumbered software released into the public domain.

Anyone is free to copy, modify, publish, use, compile, sell, or distribute this
software, either in source code form or as a compiled binary, for any purpose,
commercial or non-commercial, and by any means.

In jurisdictions that recognize copyright laws, the author or authors of this
software dedicate any and all copyright interest in the software to the public
domain. We make this dedication for the benefit of the public at large and to
the detriment of our heirs and successors. We intend this dedication to be an
overt act of relinquishment in perpetuity of all present and future rights to
this software under copyright law.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN
ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION
WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.

MIT License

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

## Uzbek voice `uz_UZ-cv30fd02-medium` (downloaded by the user, not in the APK; its config file is)
- Piper voice trained on Mozilla Common Voice 27.0 (Uzbek, recordings of one contributor, CC0 1.0), fine-tuned from
  Piper's `hifi_tts_92` voice, which was trained on the Hi-Fi Multi-Speaker English TTS Dataset (Evelina Bakhturina,
  Vitaly Lavrukhin, Boris Ginsburg, Yang Zhang; https://www.openslr.org/109/), CC BY 4.0
  (https://creativecommons.org/licenses/by/4.0/). Model card: `assets/licenses/uz_UZ-cv30fd02-medium-MODEL_CARD.txt`.

## Build-time / platform dependencies
- Android Gradle Plugin, Kotlin Gradle plugin and Kotlin standard library, AndroidX/Android platform libraries
  pulled in by them: Apache License 2.0 (https://www.apache.org/licenses/LICENSE-2.0).
- TinyASR has no third-party Rust crates (`native/tinyasr.Cargo.lock` lists only TinyASR itself; the release job fails if
  that changes). Its library includes parts of the Rust standard library: MIT or Apache License 2.0, Copyright (c) The
  Rust Project Contributors, https://github.com/rust-lang/rust/blob/1.85.0/COPYRIGHT.
- The native libraries include parts of LLVM libc++ from the Android NDK: Apache License 2.0 with LLVM Exceptions,
  https://llvm.org/LICENSE.txt.
- Test-only: JUnit 4.13.2 (EPL-1.0), `org.json:json` (JSON License). Neither is shipped in the APK.
