// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
// JNI ko'prigi: Kotlin (uz.oqkabutar.speech.engine.TinyAsrNative) <-> TinyASR C API (include/tinyasr.h).
// Litsenziya: GPL-3.0-or-later (TinyASR bilan bir xil). Bu kod faqat ovoz paketi ilovasida ishlaydi.
#define _GNU_SOURCE
#include <jni.h>
#include <sched.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

#include "tinyasr.h"
#include "tinylid.h"

#ifdef __ANDROID__
#include <android/log.h>
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "KabutarSpeech", __VA_ARGS__)
#else
#define LOGI(...) ((void)0)
#endif

// Katta (tez) yadrolarni topadi: cpu_capacity eng kattasiga >= 90% bo'lganlar (tinyasr.h tavsiyasi).
static int big_cores(cpu_set_t *set) {
    int cap[CPU_SETSIZE], n = 0, max = 0, big = 0;
    for (; n < CPU_SETSIZE; n++) {
        char path[64];
        snprintf(path, sizeof path, "/sys/devices/system/cpu/cpu%d/cpu_capacity", n);
        FILE *f = fopen(path, "r");
        if (f == NULL) break;
        if (fscanf(f, "%d", &cap[n]) != 1) cap[n] = 0;
        fclose(f);
        if (cap[n] > max) max = cap[n];
    }
    CPU_ZERO(set);
    for (int i = 0; i < n; i++) {
        if (max > 0 && cap[i] * 10 >= max * 9) {
            CPU_SET(i, set);
            big++;
        }
    }
    return big;
}

static void throw_state(JNIEnv *env, const char *msg) {
    jclass ex = (*env)->FindClass(env, "java/lang/IllegalStateException");
    if (ex != NULL) (*env)->ThrowNew(env, ex, msg);
}

JNIEXPORT jint JNICALL Java_uz_oqkabutar_speech_engine_TinyAsrNative_version(JNIEnv *env, jclass cls) {
    (void)env;
    (void)cls;
    return (jint)tinyasr_version();
}

JNIEXPORT jlong JNICALL Java_uz_oqkabutar_speech_engine_TinyAsrNative_load(JNIEnv *env, jclass cls, jstring asr,
                                                                            jstring vad) {
    (void)cls;
    if (asr == NULL || vad == NULL) {
        throw_state(env, "null_path");
        return 0;
    }
    const char *a = (*env)->GetStringUTFChars(env, asr, NULL);
    const char *v = (*env)->GetStringUTFChars(env, vad, NULL);
    char err[512] = {0};
    tinyasr_models *m = (a && v) ? tinyasr_load_file(a, v, err, sizeof err) : NULL;
    if (a) (*env)->ReleaseStringUTFChars(env, asr, a);
    if (v) (*env)->ReleaseStringUTFChars(env, vad, v);
    if (m == NULL) {
        throw_state(env, err[0] ? err : "load_failed");
        return 0;
    }
    cpu_set_t set;
    int big = big_cores(&set);
    if (big <= 0) {
        // cpu_capacity yo'q (eski/EAS'siz yadro): yadrolar soniga qarab ehtiyotkor son, qotirishsiz.
        long n = sysconf(_SC_NPROCESSORS_ONLN);
        big = n >= 8 ? 4 : (n >= 4 ? 2 : 1);
    }
    tinyasr_set_threads(m, (uint32_t)big);
    LOGI("tinyasr_load version=%u big_cores=%d langs=%u", tinyasr_version(), big, tinyasr_lang_count(m));
    return (jlong)(intptr_t)m;
}

JNIEXPORT void JNICALL Java_uz_oqkabutar_speech_engine_TinyAsrNative_free(JNIEnv *env, jclass cls, jlong handle) {
    (void)env;
    (void)cls;
    tinyasr_free((tinyasr_models *)(intptr_t)handle);
}

JNIEXPORT jobjectArray JNICALL Java_uz_oqkabutar_speech_engine_TinyAsrNative_langs(JNIEnv *env, jclass cls,
                                                                                    jlong handle) {
    (void)cls;
    const tinyasr_models *m = (const tinyasr_models *)(intptr_t)handle;
    uint32_t n = tinyasr_lang_count(m);
    jclass str = (*env)->FindClass(env, "java/lang/String");
    jobjectArray out = (*env)->NewObjectArray(env, (jsize)n, str, NULL);
    for (uint32_t i = 0; out != NULL && i < n; i++) {
        const char *code = tinyasr_lang(m, i);
        jstring s = (*env)->NewStringUTF(env, code ? code : "");
        (*env)->SetObjectArrayElement(env, out, (jsize)i, s);
        (*env)->DeleteLocalRef(env, s);
    }
    return out;
}

// O'suvchi bufer: bo'laklar JSON massivlarini bitta massivga yig'adi: [[...],[...]].
typedef struct {
    char *p;
    size_t len, cap;
    int failed;
} buf_t;

static void buf_put(buf_t *b, const char *s, size_t n) {
    if (b->failed) return;
    if (b->len + n + 1 > b->cap) {
        size_t cap = b->cap ? b->cap : 4096;
        while (b->len + n + 1 > cap) cap *= 2;
        char *p = (char *)realloc(b->p, cap);
        if (p == NULL) {
            b->failed = 1;
            return;
        }
        b->p = p;
        b->cap = cap;
    }
    memcpy(b->p + b->len, s, n);
    b->len += n;
    b->p[b->len] = 0;
}

static void drain(tinyasr_file *f, buf_t *b, int *count) {
    const char *r;
    while ((r = tinyasr_file_next(f)) != NULL) {
        if (*count > 0) buf_put(b, ",", 1);
        buf_put(b, r, strlen(r));
        (*count)++;
    }
}

// pcm: 16 kHz mono float [-1, 1]; langs: "uz-Latn", "ru", "en,ru" yoki NULL (modelning hamma tillari).
// Natija: UTF-8 JSON baytlari — bo'laklar massivi, har biri tinyasr_file_next massivi ({"text","start","end"}).
JNIEXPORT jbyteArray JNICALL Java_uz_oqkabutar_speech_engine_TinyAsrNative_transcribe(JNIEnv *env, jclass cls,
                                                                                       jlong handle, jfloatArray pcm,
                                                                                       jstring langs, jint beam) {
    (void)cls;
    tinyasr_models *m = (tinyasr_models *)(intptr_t)handle;
    if (m == NULL || pcm == NULL) {
        throw_state(env, "not_loaded");
        return NULL;
    }
    // Chaqiruvchi oqim (Kotlin'dagi alohida "speech-engine" oqimi) katta yadrolarga qotiriladi; qo'shimcha oqimlar
    // shu affinity'ni meros oladi.
    cpu_set_t set;
    if (big_cores(&set) > 0) sched_setaffinity(0, sizeof set, &set);

    const char *l = langs ? (*env)->GetStringUTFChars(env, langs, NULL) : NULL;
    tinyasr_file *f = tinyasr_file_new(m, l, beam < 0 ? 0u : (uint32_t)beam);
    if (l) (*env)->ReleaseStringUTFChars(env, langs, l);
    if (f == NULL) {
        throw_state(env, "file_new_failed");
        return NULL;
    }

    jsize n = (*env)->GetArrayLength(env, pcm);
    jfloat *p = (*env)->GetFloatArrayElements(env, pcm, NULL);
    if (p == NULL) {
        tinyasr_file_free(f);
        throw_state(env, "no_memory");
        return NULL;
    }
    buf_t b = {0};
    int count = 0;
    buf_put(&b, "[", 1);
    const jsize chunk = 16000; // 1 s
    for (jsize off = 0; off < n; off += chunk) {
        jsize len = (n - off) < chunk ? (n - off) : chunk;
        tinyasr_file_push(f, (const float *)(p + off), (size_t)len);
        drain(f, &b, &count);
    }
    tinyasr_file_finish(f);
    drain(f, &b, &count);
    buf_put(&b, "]", 1);
    (*env)->ReleaseFloatArrayElements(env, pcm, p, JNI_ABORT);
    tinyasr_file_free(f);

    if (b.failed) {
        free(b.p);
        throw_state(env, "no_memory");
        return NULL;
    }
    jbyteArray out = (*env)->NewByteArray(env, (jsize)b.len);
    if (out != NULL) (*env)->SetByteArrayRegion(env, out, 0, (jsize)b.len, (const jbyte *)b.p);
    free(b.p);
    return out;
}

// ---------------------------------------------------------------------------------------------------------------
// Jonli sessiya (tinyasr_session_*). Sessiya bir oqimli: Kotlin hamma chaqiruvni bitta "speech-engine" oqimida qiladi.
// Qaytgan JSON — tinyasr hodisalari massivi (commit / partial / eou / language), UTF-8 baytlar.

static jbyteArray json_bytes(JNIEnv *env, const char *json) {
    if (json == NULL) json = "[]";
    size_t n = strlen(json);
    jbyteArray out = (*env)->NewByteArray(env, (jsize)n);
    if (out != NULL) (*env)->SetByteArrayRegion(env, out, 0, (jsize)n, (const jbyte *)json);
    return out;
}

// Oqim bir marta qotiriladi (har 0.32 s bo'lakda sysfs o'qilmasin). Hamma chaqiruv bitta "speech-engine" oqimida.
static void pin_big_cores(void) {
    static __thread int pinned = 0;
    if (pinned) return;
    pinned = 1;
    cpu_set_t set;
    if (big_cores(&set) > 0) sched_setaffinity(0, sizeof set, &set);
}

JNIEXPORT jlong JNICALL Java_uz_oqkabutar_speech_engine_TinyAsrNative_sessionNew(JNIEnv *env, jclass cls, jlong handle,
                                                                                  jstring langs, jstring startLang,
                                                                                  jint beam) {
    (void)cls;
    const tinyasr_models *m = (const tinyasr_models *)(intptr_t)handle;
    if (m == NULL) {
        throw_state(env, "not_loaded");
        return 0;
    }
    pin_big_cores();
    const char *l = langs ? (*env)->GetStringUTFChars(env, langs, NULL) : NULL;
    if (langs && l == NULL) return 0; // OutOfMemoryError allaqachon ko'tarilgan
    const char *st = startLang ? (*env)->GetStringUTFChars(env, startLang, NULL) : NULL;
    if (startLang && st == NULL) {
        if (l) (*env)->ReleaseStringUTFChars(env, langs, l);
        return 0;
    }
    // clock=NULL: kutubxona o'z soatini ishlatadi; low_cpu=0.
    tinyasr_session *s = tinyasr_session_new(m, l, st, NULL, beam < 0 ? 0u : (uint32_t)beam, 0);
    if (l) (*env)->ReleaseStringUTFChars(env, langs, l);
    if (st) (*env)->ReleaseStringUTFChars(env, startLang, st);
    if (s == NULL) throw_state(env, "session_new_failed");
    return (jlong)(intptr_t)s;
}

JNIEXPORT jbyteArray JNICALL Java_uz_oqkabutar_speech_engine_TinyAsrNative_sessionPush(JNIEnv *env, jclass cls,
                                                                                        jlong session, jfloatArray pcm,
                                                                                        jint n) {
    (void)cls;
    tinyasr_session *s = (tinyasr_session *)(intptr_t)session;
    if (s == NULL || pcm == NULL) {
        throw_state(env, "no_session");
        return NULL;
    }
    jsize len = (*env)->GetArrayLength(env, pcm);
    if (n < 0 || n > len) n = len;
    jfloat *p = (*env)->GetFloatArrayElements(env, pcm, NULL);
    if (p == NULL) {
        throw_state(env, "no_memory");
        return NULL;
    }
    const char *json = tinyasr_session_push(s, (const float *)p, (size_t)n);
    (*env)->ReleaseFloatArrayElements(env, pcm, p, JNI_ABORT);
    return json_bytes(env, json);
}

JNIEXPORT jbyteArray JNICALL Java_uz_oqkabutar_speech_engine_TinyAsrNative_sessionFinish(JNIEnv *env, jclass cls,
                                                                                          jlong session) {
    (void)cls;
    tinyasr_session *s = (tinyasr_session *)(intptr_t)session;
    if (s == NULL) {
        throw_state(env, "no_session");
        return NULL;
    }
    return json_bytes(env, tinyasr_session_finish(s));
}

JNIEXPORT void JNICALL Java_uz_oqkabutar_speech_engine_TinyAsrNative_sessionFree(JNIEnv *env, jclass cls,
                                                                                  jlong session) {
    (void)env;
    (void)cls;
    tinyasr_session_free((tinyasr_session *)(intptr_t)session);
}

// ---------------------------------------------------------------------------------------------------------------
// Til aniqlash (tinylid). Model o'qilgandan keyin o'zgarmaydi; baribir hamma chaqiruv "speech-engine" oqimida.

static uint8_t *read_all(const char *path, size_t *len) {
    FILE *f = fopen(path, "rb");
    if (f == NULL) return NULL;
    if (fseek(f, 0, SEEK_END) != 0) {
        fclose(f);
        return NULL;
    }
    long sz = ftell(f);
    if (sz <= 0 || fseek(f, 0, SEEK_SET) != 0) {
        fclose(f);
        return NULL;
    }
    uint8_t *buf = (uint8_t *)malloc((size_t)sz);
    if (buf != NULL && fread(buf, 1, (size_t)sz, f) != (size_t)sz) {
        free(buf);
        buf = NULL;
    }
    fclose(f);
    if (buf != NULL) *len = (size_t)sz;
    return buf;
}

JNIEXPORT jlong JNICALL Java_uz_oqkabutar_speech_engine_TinyAsrNative_lidLoad(JNIEnv *env, jclass cls, jstring lid,
                                                                               jstring vad) {
    (void)cls;
    if (lid == NULL || vad == NULL) {
        throw_state(env, "null_path");
        return 0;
    }
    const char *a = (*env)->GetStringUTFChars(env, lid, NULL);
    if (a == NULL) return 0; // OutOfMemoryError allaqachon ko'tarilgan
    const char *v = (*env)->GetStringUTFChars(env, vad, NULL);
    if (v == NULL) {
        (*env)->ReleaseStringUTFChars(env, lid, a);
        return 0;
    }
    size_t alen = 0, vlen = 0;
    uint8_t *ab = read_all(a, &alen);
    uint8_t *vb = read_all(v, &vlen);
    (*env)->ReleaseStringUTFChars(env, lid, a);
    (*env)->ReleaseStringUTFChars(env, vad, v);
    TinylidModel *m = ab ? tinylid_load(ab, alen) : NULL; // baytlar nusxalanadi
    int vad_ok = (m != NULL && vb != NULL) ? tinylid_set_vad(m, vb, vlen) == 0 : 0;
    free(ab);
    free(vb);
    if (m == NULL || !vad_ok) {
        if (m != NULL) tinylid_free(m);
        throw_state(env, m == NULL ? "lid_load_failed" : "lid_vad_failed");
        return 0;
    }
    LOGI("tinylid_load langs=%u", tinylid_num_languages(m));
    return (jlong)(intptr_t)m;
}

JNIEXPORT void JNICALL Java_uz_oqkabutar_speech_engine_TinyAsrNative_lidFree(JNIEnv *env, jclass cls, jlong handle) {
    (void)env;
    (void)cls;
    tinylid_free((TinylidModel *)(intptr_t)handle);
}

JNIEXPORT jobjectArray JNICALL Java_uz_oqkabutar_speech_engine_TinyAsrNative_lidLanguages(JNIEnv *env, jclass cls,
                                                                                         jlong handle) {
    (void)cls;
    const TinylidModel *m = (const TinylidModel *)(intptr_t)handle;
    uint32_t n = tinylid_num_languages(m);
    jclass str = (*env)->FindClass(env, "java/lang/String");
    jobjectArray out = (*env)->NewObjectArray(env, (jsize)n, str, NULL);
    for (uint32_t i = 0; out != NULL && i < n; i++) {
        const char *code = tinylid_language(m, i);
        jstring s = (*env)->NewStringUTF(env, code ? code : "");
        (*env)->SetObjectArrayElement(env, out, (jsize)i, s);
        (*env)->DeleteLocalRef(env, s);
    }
    return out;
}

// pcm: 16 kHz mono float. Avval faqat nutq ajratiladi (tinylid_speech, Silero VAD), keyin ehtimollar hisoblanadi va
// `langs` ("uz,ru,en") bilan cheklanadi. Natija: tinylid_num_languages() + 1 float; oxirgisi — nutq uzunligi (s).
// Nutq juda kam (< 0.3 s) bo'lsa ehtimollar 0, faqat uzunlik qaytadi.
JNIEXPORT jfloatArray JNICALL Java_uz_oqkabutar_speech_engine_TinyAsrNative_lidPredict(JNIEnv *env, jclass cls,
                                                                                      jlong handle, jfloatArray pcm,
                                                                                      jint n, jstring langs) {
    (void)cls;
    const TinylidModel *m = (const TinylidModel *)(intptr_t)handle;
    if (m == NULL || pcm == NULL) {
        throw_state(env, "lid_not_loaded");
        return NULL;
    }
    uint32_t k = tinylid_num_languages(m);
    jsize len = (*env)->GetArrayLength(env, pcm);
    if (n < 0 || n > len) n = len;
    float *speech = (float *)malloc(sizeof(float) * (size_t)(n > 0 ? n : 1));
    float *probs = (float *)calloc((size_t)k + 1, sizeof(float));
    jfloat *p = (*env)->GetFloatArrayElements(env, pcm, NULL);
    if (speech == NULL || probs == NULL || p == NULL) {
        free(speech);
        free(probs);
        if (p) (*env)->ReleaseFloatArrayElements(env, pcm, p, JNI_ABORT);
        throw_state(env, "no_memory");
        return NULL;
    }
    pin_big_cores();
    int64_t got = tinylid_speech(m, (const float *)p, (size_t)n, speech);
    (*env)->ReleaseFloatArrayElements(env, pcm, p, JNI_ABORT);
    float speech_s = got > 0 ? (float)got / 16000.0f : 0.0f;
    if (got >= 4800) { // >= 0.3 s
        if (tinylid_predict(m, speech, (size_t)got, 16000, 0, probs) == 0 && langs != NULL) {
            const char *l = (*env)->GetStringUTFChars(env, langs, NULL);
            if (l == NULL) { // OutOfMemoryError ko'tarilgan
                free(speech);
                free(probs);
                return NULL;
            }
            tinylid_restrict(m, probs, l, probs);
            (*env)->ReleaseStringUTFChars(env, langs, l);
        }
    }
    probs[k] = speech_s;
    free(speech);
    jfloatArray out = (*env)->NewFloatArray(env, (jsize)k + 1);
    if (out != NULL) (*env)->SetFloatArrayRegion(env, out, 0, (jsize)k + 1, probs);
    free(probs);
    return out;
}
