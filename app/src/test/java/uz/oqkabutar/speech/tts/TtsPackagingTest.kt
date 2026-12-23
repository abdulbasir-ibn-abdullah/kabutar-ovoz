// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.tts

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import uz.oqkabutar.speech.model.ModelCatalog
import java.io.File

/** Things that must stay in step between Kotlin, the native bridge, the build script and the voice. */
class TtsPackagingTest {
    private val app = if (File("src/main").isDirectory) File(".") else File("app")
    private val root = app.absoluteFile.normalize().parentFile
    private fun read(path: String) = File(root, path).readText()

    @Test fun `voice file is known to the catalog and lives in its own host directory`() {
        val v = ModelCatalog.VOICE_UZ
        assertTrue(v in ModelCatalog.ALL_FILES)
        assertTrue(v.baseUrl.startsWith("https://") && v.baseUrl.endsWith("/"))
        assertEquals("${v.name}.gz", v.remote)
        assertEquals(64, v.sha256.length)
        assertEquals(ModelCatalog.MODEL_BASE_URL, ModelCatalog.VAD.baseUrl)
        assertEquals(ModelCatalog.ALL_FILES.size, ModelCatalog.ALL_FILES.map { it.name }.toSet().size)
        assertTrue(read("docs/MODELS.md").contains(v.sha256))
    }

    @Test fun `bundled voice config is the Uzbek one and knows the sounds of ch`() {
        val config = JSONObject(read("app/src/main/assets/tts/uz_UZ-cv30fd02-medium.onnx.json"))
        assertEquals("uz", config.getJSONObject("espeak").getString("voice"))
        assertEquals(22050, config.getJSONObject("audio").getInt("sample_rate"))
        val ids = config.getJSONObject("phoneme_id_map")
        assertTrue(ids.has("t") && ids.has("ʃ"))
        assertFalse("a literal S would hide the espeak-ng ch bug", ids.has("S"))
    }

    @Test fun `build script keeps the ch fix, its gate and the telemetry-free runtime`() {
        val script = read("native/build_piper.sh")
        assertTrue(script.contains("""for name in ("tS", "dZ", "S", "N", "X")"""))
        assertTrue(script.contains("""if [ "${'$'}CH" != "tʃˈɑj" ]"""))
        assertTrue(script.contains("ORT_VERSION=\"1.22.0\""))
    }

    @Test fun `every native method has a JNI function`() {
        val jni = read("native/tts/tts_jni.cpp")
        val names = Regex("""external fun (\w+)""").findAll(read("app/src/main/java/uz/oqkabutar/speech/tts/TtsNative.kt")).map { it.groupValues[1] }.toList()
        assertEquals(6, names.size)
        for (n in names) assertTrue(n, jni.contains("Java_uz_oqkabutar_speech_tts_TtsNative_$n("))
    }

    @Test fun `log lines in the tts package carry no text`() {
        val files = File(root, "app/src/main/java/uz/oqkabutar/speech/tts").listFiles()!!
        val logs = files.flatMap { f -> f.readLines().filter { it.contains("Log.") && !it.startsWith("import") } }
        assertTrue(logs.isNotEmpty())
        for (l in logs) assertFalse(l, Regex("sentence|text|chunk|message").containsMatchIn(l))
    }

    @Test fun `all three languages have the same strings`() {
        fun keys(dir: String) = Regex("""name="(\w+)"""").findAll(read("app/src/main/res/$dir/strings_tts.xml")).map { it.groupValues[1] }.toList()
        assertEquals(keys("values"), keys("values-uz"))
        assertEquals(keys("values"), keys("values-ru"))
    }

    @Test fun `native code refuses empty files`() {
        val jni = read("native/tts/tts_jni.cpp")
        assertTrue(jni.contains("st_size > 0"))
        assertFalse("access() accepts empty files", jni.contains("access("))
    }

    @Test fun `reading stops when the headphones are pulled out`() {
        assertTrue(read("app/src/main/java/uz/oqkabutar/speech/tts/TtsActivity.kt").contains("ACTION_AUDIO_BECOMING_NOISY"))
    }
}
