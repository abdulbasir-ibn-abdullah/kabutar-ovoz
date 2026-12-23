# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 kabutar-ovoz contributors
#
# Text-to-speech native part: libpiper (piper1-gpl) + espeak-ng + the JNI bridge. Driven by native/build_piper.sh,
# which fetches the pinned sources and passes the paths:
#   PIPER_DIR   piper1-gpl checkout          ESPEAK_DIR  patched espeak-ng checkout
#   ORT_LIB     libonnxruntime.so            ORT_INCLUDE its headers
# Android: libkabutar_tts.so (JNI). Host: tts_check, a command-line tool that runs the SAME libpiper/espeak-ng/ONNX
# Runtime versions so that pronunciation and audio can be checked without a phone.
#
# libpiper's own CMakeLists.txt is not used: it also builds OpenJTalk (Japanese), which an Uzbek voice never needs.
# The upstream .cpp files are compiled unmodified; japanese_stub.cpp only satisfies the linker.
cmake_minimum_required(VERSION 3.22.1)
project(kabutar_tts C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
foreach(var PIPER_DIR ESPEAK_DIR ORT_LIB ORT_INCLUDE PIPER_VERSION)
    if(NOT ${var})
        message(FATAL_ERROR "${var} is not set (run native/build_piper.sh)")
    endif()
endforeach()

# --- espeak-ng: only text -> phonemes; no audio output, no optional synthesizers (same options as libpiper) ---
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(ENABLE_TESTS OFF CACHE BOOL "" FORCE)
foreach(opt USE_ASYNC USE_MBROLA USE_LIBSONIC USE_LIBPCAUDIO USE_KLATT USE_SPEECHPLAYER)
    set(${opt} OFF CACHE BOOL "" FORCE)
endforeach()
# espeak-ng downloads libsonic when it is not found, even though USE_LIBSONIC is OFF. These values stop that: the
# build uses only the sources fetched (and verified) by build_piper.sh.
set(SONIC_LIB "unused" CACHE STRING "" FORCE)
set(SONIC_INC "${ESPEAK_DIR}" CACHE STRING "" FORCE)
set(FETCHCONTENT_FULLY_DISCONNECTED ON CACHE BOOL "" FORCE)
# espeak-ng truncates data paths longer than 160 bytes on non-Linux libcs; libpiper raises the limit the same way.
add_compile_definitions(N_PATH_HOME=4096)
add_subdirectory(${ESPEAK_DIR} espeak-ng EXCLUDE_FROM_ALL)

# --- libpiper ---
add_library(piper STATIC
    ${PIPER_DIR}/libpiper/src/piper.cpp
    ${PIPER_DIR}/libpiper/src/chinese_phonemizer.cpp
    japanese_stub.cpp)
target_include_directories(piper PUBLIC ${PIPER_DIR}/libpiper/include ${PIPER_DIR}/libpiper/src)
target_include_directories(piper SYSTEM PUBLIC ${ORT_INCLUDE})
target_compile_definitions(piper PRIVATE PIPER_VERSION="${PIPER_VERSION}")
add_library(onnxruntime SHARED IMPORTED)
set_target_properties(onnxruntime PROPERTIES IMPORTED_LOCATION ${ORT_LIB})
# LINK_ONLY: espeak-ng also exports src/include/compat, whose wctype.h/endian.h shims must not shadow the C++ library's.
target_include_directories(piper PUBLIC ${ESPEAK_DIR}/src/include)
target_compile_definitions(piper PRIVATE LIBESPEAK_NG_EXPORT=1)
target_link_libraries(piper PUBLIC onnxruntime INTERFACE $<LINK_ONLY:espeak-ng>)

if(ANDROID)
    add_library(kabutar_tts SHARED tts_jni.cpp)
    target_compile_options(kabutar_tts PRIVATE -Wall -Wextra -fvisibility=hidden)
    target_link_libraries(kabutar_tts PRIVATE piper log)
    # 16 KB pages (Android 15+). Only the JNI functions are exported.
    target_link_options(kabutar_tts PRIVATE "-Wl,-z,max-page-size=16384" "-Wl,--gc-sections" "-Wl,--exclude-libs,ALL")
else()
    add_executable(tts_check tts_check.cpp)
    target_compile_options(tts_check PRIVATE -Wall -Wextra)
    target_link_libraries(tts_check PRIVATE piper)
endif()
