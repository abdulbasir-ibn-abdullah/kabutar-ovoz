// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.release

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Google Play requirements that a later edit could silently undo. */
class PlayReadinessTest {
    private val app = if (File("src/main").isDirectory) File(".") else File("app")
    private val root = app.absoluteFile.normalize().parentFile
    private fun read(path: String) = File(root, path).readText()

    private val gradle = read("app/build.gradle.kts")

    private fun number(name: String) =
        Regex("""\b$name\s*=\s*(\d+)""").find(gradle)!!.groupValues[1].toInt()

    @Test fun `target and compile SDK meet the Play requirement`() {
        assertTrue(number("targetSdk") >= 36)
        assertTrue(number("compileSdk") >= number("targetSdk"))
    }

    @Test fun `the app bundle keeps every language for the in-app language switch`() {
        assertTrue(Regex("""language\s*\{\s*enableSplit\s*=\s*false""").containsMatchIn(gradle))
    }

    @Test fun `every screen and the keyboard handle edge-to-edge insets in code`() {
        val layouts = File(root, "app/src/main/res/layout").listFiles()!!
        layouts.forEach { assertFalse(it.name, it.readText().contains("fitsSystemWindows")) }
        val sources = File(root, "app/src/main/java").walk().filter { it.extension == "kt" }.map { it.readText() }.toList()
        val screens = sources.sumOf { Regex("""setContentView\(R\.layout\.|View\.inflate\(.*R\.layout\.""").findAll(it).count() }
        val handled = sources.sumOf { Regex("""SystemInsets\.apply\(""").findAll(it).count() }
        assertEquals(layouts.count { !it.name.startsWith("item_") }, screens) // item_*: list rows
        assertEquals(screens, handled)
        assertFalse(read("app/src/main/res/values/themes.xml").contains("OptOutEdgeToEdge"))
    }

    @Test fun `release workflow builds, checks and attaches both the APK and the bundle`() {
        val yml = read(".github/workflows/release.yml")
        assertTrue(yml.contains(":app:assembleRelease :app:bundleRelease"))
        assertTrue(yml.contains("tools/verify_aab.sh"))
        assertTrue(yml.contains("tools/check_contents.sh \"\$apk\""))
        assertTrue(yml.contains("tools/check_contents.sh \"\$aab\" base/"))
        assertTrue(yml.contains("kabutar-ovoz-\${VER_NAME}.apk"))
        assertTrue(yml.contains("\$bundle.sha256"))
    }

    @Test fun `no permission beyond microphone and internet`() {
        val permissions = Regex("""uses-permission android:name="([^"]+)"""")
            .findAll(read("app/src/main/AndroidManifest.xml")).map { it.groupValues[1] }.toSet()
        assertEquals(setOf("android.permission.RECORD_AUDIO", "android.permission.INTERNET"), permissions)
    }
}
