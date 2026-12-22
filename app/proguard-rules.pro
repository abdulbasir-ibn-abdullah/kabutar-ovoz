# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 kabutar-ovoz contributors
# R8 rules for the release build.

# JNI: libkabutar_speech.so binds natives by symbol name (Java_uz_oqkabutar_speech_engine_TinyAsrNative_<method>);
# renaming the class or its native methods would cause UnsatisfiedLinkError. tinyasr_jni.c uses no RegisterNatives and
# its only FindClass/GetMethodID targets are JDK classes (java/lang/IllegalStateException, java/lang/String).
-keepclasseswithmembernames class * { native <methods>; }
-keep class uz.oqkabutar.speech.engine.TinyAsrNative { *; }
-keep class uz.oqkabutar.speech.live.NativeLive { *; }

# Public AIDL contract (docs/PROTOCOL.md): clients bind by interface; keep generated stubs/proxies and parcels intact.
-keep class uz.oqkabutar.speech.ISpeechService { *; }
-keep class uz.oqkabutar.speech.ISpeechService$** { *; }
-keep class uz.oqkabutar.speech.ISpeechCallback { *; }
-keep class uz.oqkabutar.speech.ISpeechCallback$** { *; }

# Manifest components (also kept by AAPT rules; explicit for clarity).
-keep class uz.oqkabutar.speech.service.SpeechService { *; }
-keep class uz.oqkabutar.speech.MainActivity { *; }

# Kotlin metadata / readable stack traces for crash reports.
-keepattributes SourceFile,LineNumberTable,*Annotation*
-renamesourcefileattribute SourceFile
