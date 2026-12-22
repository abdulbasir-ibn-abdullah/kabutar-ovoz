# libkabutar_speech.so: JNI ko'prigi + TinyASR statik kutubxonasi (native/build_tinyasr.sh yig'adi).
# Gradle buni FAQAT native/prebuilt/<abi>/libtinyasr.a mavjud bo'lsa ulaydi (aks holda ilova stub bilan).
cmake_minimum_required(VERSION 3.22.1)
project(kabutar_speech C)

set(PREBUILT ${CMAKE_CURRENT_SOURCE_DIR}/../../../../native/prebuilt)

add_library(tinyasr STATIC IMPORTED)
set_target_properties(tinyasr PROPERTIES IMPORTED_LOCATION ${PREBUILT}/${ANDROID_ABI}/libtinyasr.a)

add_library(kabutar_speech SHARED tinyasr_jni.c)
target_include_directories(kabutar_speech PRIVATE ${PREBUILT}/include)
target_compile_options(kabutar_speech PRIVATE -O2 -Wall)
target_link_libraries(kabutar_speech tinyasr log dl m)
# Android 15+ 16 KB sahifa talabi; ishlatilmagan kod kesiladi.
target_link_options(kabutar_speech PRIVATE "-Wl,-z,max-page-size=16384" "-Wl,--gc-sections")
