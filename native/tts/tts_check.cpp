// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
//
// Host-side check of the exact TTS stack that ships in the APK (built by `native/build_piper.sh --host`):
//   tts_check <voice.onnx> <voice.onnx.json> <espeak-ng-data> [--exact] [--wav out.wav] < text
// Each input line is synthesized; its phonemes (as sent to the model) and timing are printed, tab separated.
// --exact turns the random noise off, so two runtimes can be compared sample by sample.
#include <chrono>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <fstream>
#include <iostream>
#include <string>
#include <vector>

#include "piper.h"

static void append_utf8(std::string &out, char32_t c) {
    if (c < 0x80) {
        out += static_cast<char>(c);
    } else if (c < 0x800) {
        out += static_cast<char>(0xC0 | (c >> 6));
        out += static_cast<char>(0x80 | (c & 0x3F));
    } else {
        out += static_cast<char>(0xE0 | (c >> 12));
        out += static_cast<char>(0x80 | ((c >> 6) & 0x3F));
        out += static_cast<char>(0x80 | (c & 0x3F));
    }
}

// Phonemes come as groups "<phoneme> <phoneme(pad)> 0"; the first group is the sentence start marker.
static std::string readable(const piper_audio_chunk &chunk) {
    std::string out;
    bool group_start = true;
    for (size_t i = 0; i < chunk.num_phonemes; i++) {
        const char32_t c = chunk.phonemes[i];
        if (c == 0) {
            group_start = true;
        } else if (group_start) {
            if (c != U'^' && c != U'$') append_utf8(out, c);
            group_start = false;
        }
    }
    return out;
}

static void write_wav(const std::string &path, const std::vector<float> &samples, int rate) {
    std::ofstream f(path, std::ios::binary);
    auto u32 = [&](uint32_t v) { f.write(reinterpret_cast<const char *>(&v), 4); };
    auto u16 = [&](uint16_t v) { f.write(reinterpret_cast<const char *>(&v), 2); };
    const auto bytes = static_cast<uint32_t>(samples.size() * 2);
    f << "RIFF";
    u32(36 + bytes);
    f << "WAVEfmt ";
    u32(16);
    u16(1);
    u16(1);
    u32(static_cast<uint32_t>(rate));
    u32(static_cast<uint32_t>(rate) * 2);
    u16(2);
    u16(16);
    f << "data";
    u32(bytes);
    for (float s : samples) {
        const float c = s > 1.0F ? 1.0F : (s < -1.0F ? -1.0F : s);
        u16(static_cast<uint16_t>(static_cast<int16_t>(c * 32767.0F)));
    }
}

int main(int argc, char **argv) {
    if (argc < 4) {
        std::cerr << "usage: tts_check <voice.onnx> <voice.onnx.json> <espeak-ng-data> [--exact] [--wav out.wav] < text\n";
        return 2;
    }
    bool exact = false;
    std::string wav;
    for (int i = 4; i < argc; i++) {
        if (std::strcmp(argv[i], "--exact") == 0) exact = true;
        else if (std::strcmp(argv[i], "--wav") == 0 && i + 1 < argc) wav = argv[++i];
    }
    piper_synthesizer *synth = piper_create(argv[1], argv[2], argv[3]);
    if (synth == nullptr) {
        std::cerr << "cannot load the voice\n";
        return 1;
    }
    piper_synthesize_options options = piper_default_synthesize_options(synth);
    if (exact) options.noise_scale = options.noise_w_scale = 0;

    std::vector<float> all;
    int rate = 0;
    std::string line;
    while (std::getline(std::cin, line)) {
        const auto t0 = std::chrono::steady_clock::now();
        if (piper_synthesize_start(synth, line.c_str(), &options) != PIPER_OK) return 1;
        std::string phonemes;
        size_t count = 0;
        int status;
        do {
            piper_audio_chunk chunk{};
            status = piper_synthesize_next(synth, &chunk);
            if (status < 0) return 1;
            if (chunk.num_phonemes > 0) phonemes += (phonemes.empty() ? "" : " | ") + readable(chunk);
            all.insert(all.end(), chunk.samples, chunk.samples + chunk.num_samples);
            count += chunk.num_samples;
            if (chunk.num_samples > 0) rate = chunk.sample_rate;
        } while (status != PIPER_DONE);
        const double ms = std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - t0).count();
        std::printf("%s\t%s\t%zu samples\t%.0f ms\n", line.c_str(), phonemes.c_str(), count, ms);
    }
    if (!wav.empty()) write_wav(wav, all, rate);
    piper_free(synth);
    return 0;
}
