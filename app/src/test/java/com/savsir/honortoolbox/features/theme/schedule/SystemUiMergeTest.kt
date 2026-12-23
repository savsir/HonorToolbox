package com.savsir.honortoolbox.features.theme.schedule

import com.savsir.honortoolbox.features.theme.putEntry
import com.savsir.honortoolbox.features.theme.putStoredEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class SystemUiMergeTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val icon = "res/drawable-xxhdpi/ic_statusbar_battery_charge.png"

    private fun module(vararg files: Pair<String, String>): ByteArray = ByteArrayOutputStream().also { bytes ->
        ZipOutputStream(bytes).use { zip -> files.forEach { (path, text) -> zip.putEntry(path, text.toByteArray()) } }
    }.toByteArray()

    private fun theme(vararg modules: Pair<String, ByteArray>): File = folder.newFile().also { file ->
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.putEntry("description.xml", "<HnTheme/>".toByteArray())
            zip.putStoredEntry("icons", "icons".toByteArray())
            modules.forEach { (name, data) -> zip.putStoredEntry(name, data) }
        }
    }

    private fun systemUiOf(theme: File): Map<String, String> = ZipFile(theme).use { zip ->
        val files = HashMap<String, String>()
        ZipInputStream(zip.getInputStream(zip.getEntry("com.android.systemui"))).use { inner ->
            generateSequence { inner.nextEntry }.forEach { if (!it.isDirectory) files[it.name] = inner.readBytes().decodeToString() }
        }
        files
    }

    private fun colors(vararg values: Pair<String, String>) =
        values.joinToString("", "<resources>", "</resources>") { (name, color) -> """<color name="$name">$color</color>""" }

    @Test
    fun `status icons join the system ui module and the rest stays`() {
        val target = File(folder.root, "merged.hnt")
        val xml = colors("qs_bg_tint_on" to "#111111")
        val source = theme(
            "com.android.systemui" to module("theme.xml" to xml, icon to "old"),
            "com.android.systemui.status" to module(icon to "new"),
        )

        assertTrue(mergeSystemUi(source, target))

        assertEquals(mapOf("theme.xml" to xml, icon to "new"), systemUiOf(target))
        ZipFile(target).use { zip ->
            val icons = zip.getEntry("icons")
            assertEquals(ZipEntry.STORED, icons.method)
            assertEquals("icons", zip.getInputStream(icons).readBytes().decodeToString())
            assertEquals("<HnTheme/>", zip.getInputStream(zip.getEntry("description.xml")).readBytes().decodeToString())
        }
    }

    @Test
    fun `a theme with only status icons gets a system ui module`() {
        val target = File(folder.root, "merged.hnt")

        assertTrue(mergeSystemUi(theme("com.android.systemui.status" to module(icon to "new")), target))

        assertEquals(mapOf(icon to "new"), systemUiOf(target))
    }

    @Test
    fun `a theme without parts is left alone`() {
        val target = File(folder.root, "merged.hnt")

        assertFalse(mergeSystemUi(theme("com.android.systemui" to module("theme.xml" to colors())), target))

        assertFalse(target.exists())
    }

    @Test
    fun `a later module's colour wins and the others are kept`() {
        val target = File(folder.root, "merged.hnt")
        val source = theme(
            "com.android.systemui" to module("theme.xml" to colors("a" to "#111111", "b" to "#222222")),
            "com.android.systemui.control" to module("theme.xml" to colors("b" to "#333333", "c" to "#444444")),
        )

        assertTrue(mergeSystemUi(source, target))

        val values = Regex("""name="(\w)">(#\d+)<""").findAll(systemUiOf(target).getValue("theme.xml"))
            .associate { it.groupValues[1] to it.groupValues[2] }
        assertEquals(mapOf("a" to "#111111", "b" to "#333333", "c" to "#444444"), values)
    }
}
