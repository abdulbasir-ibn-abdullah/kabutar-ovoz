// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
//
// JNI bridge: uz.oqkabutar.speech.tts.TtsNative -> libpiper. espeak-ng keeps global state, so every call must come
// from the single TTS thread (TtsEngine). No text, phonemes or audio are ever logged here.
#include <jni.h>
#include <sys/stat.h>

#include <exception>
#include <string>

#include "piper.h"

namespace {

struct Voice {
    piper_synthesizer *synth = nullptr;
    int sample_rate = 0;
    bool done = true; // nothing left to synthesize
};

void fail(JNIEnv *env, const char *code) {
    if (env->ExceptionCheck()) return;
    jclass cls = env->FindClass("java/lang/IllegalStateException");
    if (cls != nullptr) env->ThrowNew(cls, code);
}

std::string to_string(JNIEnv *env, jstring value) {
    const char *chars = env->GetStringUTFChars(value, nullptr);
    if (chars == nullptr) return {};
    std::string out(chars);
    env->ReleaseStringUTFChars(value, chars);
    return out;
}

// A cut-off copy can leave an empty file, which the libraries below do not survive.
bool usable(const std::string &path) {
    struct stat info{};
    return stat(path.c_str(), &info) == 0 && S_ISREG(info.st_mode) && info.st_size > 0;
}

// espeak_Initialize() calls exit() when its data is missing, and a missing dictionary (Uzbek, or English, which it
// uses for symbols) crashes it later. Either would kill the app: check the files first.
bool has_espeak_data(const std::string &dir) {
    for (const char *name : {"phontab", "phonindex", "phondata", "intonations", "uz_dict", "en_dict", "lang/trk/uz",
                             "lang/gmw/en"}) {
        if (!usable(dir + "/" + name)) return false;
    }
    return true;
}

} // namespace

extern "C" {

JNIEXPORT jstring JNICALL Java_uz_oqkabutar_speech_tts_TtsNative_version(JNIEnv *env, jclass) {
    return env->NewStringUTF(piper_version());
}

JNIEXPORT jlong JNICALL Java_uz_oqkabutar_speech_tts_TtsNative_load(JNIEnv *env, jclass, jstring model, jstring config,
                                                                   jstring espeak_data) {
    const std::string model_path = to_string(env, model);
    const std::string config_path = to_string(env, config);
    const std::string data_path = to_string(env, espeak_data);
    if (!usable(model_path) || !usable(config_path)) {
        fail(env, "voice_missing");
        return 0;
    }
    if (!has_espeak_data(data_path)) {
        fail(env, "espeak_data_missing");
        return 0;
    }
    try {
        piper_synthesizer *synth = piper_create(model_path.c_str(), config_path.c_str(), data_path.c_str());
        if (synth == nullptr) {
            fail(env, "voice_not_loaded");
            return 0;
        }
        auto *voice = new Voice();
        voice->synth = synth;
        return reinterpret_cast<jlong>(voice);
    } catch (const std::exception &) {
        fail(env, "voice_not_loaded"); // damaged model or config
        return 0;
    }
}

JNIEXPORT void JNICALL Java_uz_oqkabutar_speech_tts_TtsNative_free(JNIEnv *, jclass, jlong handle) {
    auto *voice = reinterpret_cast<Voice *>(handle);
    if (voice == nullptr) return;
    piper_free(voice->synth);
    delete voice;
}

// `text` is real UTF-8 (String.toByteArray), not JNI's modified UTF-8.
JNIEXPORT void JNICALL Java_uz_oqkabutar_speech_tts_TtsNative_start(JNIEnv *env, jclass, jlong handle, jbyteArray text) {
    auto *voice = reinterpret_cast<Voice *>(handle);
    const jsize length = env->GetArrayLength(text);
    std::string utf8(static_cast<size_t>(length), '\0');
    env->GetByteArrayRegion(text, 0, length, reinterpret_cast<jbyte *>(&utf8[0]));
    voice->done = true;
    try {
        if (piper_synthesize_start(voice->synth, utf8.c_str(), nullptr) != PIPER_OK) {
            fail(env, "synthesis_failed");
            return;
        }
        voice->done = false;
    } catch (const std::exception &) {
        fail(env, "synthesis_failed");
    }
}

// Next piece of audio (mono float), or null when the text is finished.
JNIEXPORT jfloatArray JNICALL Java_uz_oqkabutar_speech_tts_TtsNative_next(JNIEnv *env, jclass, jlong handle) {
    auto *voice = reinterpret_cast<Voice *>(handle);
    try {
        while (!voice->done) {
            piper_audio_chunk chunk{};
            const int status = piper_synthesize_next(voice->synth, &chunk);
            if (status < 0) {
                voice->done = true;
                fail(env, "synthesis_failed");
                return nullptr;
            }
            voice->done = status == PIPER_DONE;
            if (chunk.num_samples == 0) continue;
            voice->sample_rate = chunk.sample_rate;
            const auto count = static_cast<jsize>(chunk.num_samples);
            jfloatArray out = env->NewFloatArray(count);
            if (out != nullptr) env->SetFloatArrayRegion(out, 0, count, chunk.samples);
            return out;
        }
    } catch (const std::exception &) {
        voice->done = true;
        fail(env, "synthesis_failed");
    }
    return nullptr;
}

// Sample rate of the audio returned by the last next() call (0 before the first one).
JNIEXPORT jint JNICALL Java_uz_oqkabutar_speech_tts_TtsNative_sampleRate(JNIEnv *, jclass, jlong handle) {
    return reinterpret_cast<Voice *>(handle)->sample_rate;
}

} // extern "C"
