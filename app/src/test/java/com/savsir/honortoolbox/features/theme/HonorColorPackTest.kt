package com.savsir.honortoolbox.features.theme

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class HonorColorPackTest {

    @Test
    fun `description hides icon picker entry only when icons are omitted`() {
        val spec = ActiveColor().withWallpaperSeed(0xFF904B3C.toInt()).toThemeSpec("Test")

        val withoutIcons = HonorColorPack.description(spec, HonorColorPack.ALL_REGIONS, withIcons = false)
        assertTrue(withoutIcons.contains("<icon-show>false</icon-show>"))

        val withIcons = HonorColorPack.description(spec, HonorColorPack.ALL_REGIONS, withIcons = true)
        assertFalse(withIcons.contains("<icon-show>"))
    }

    @Test
    fun `kit colours also get the name the newer kit reads`() {
        assertEquals("magic_accent_dark_internal", HonorColorPack.kitInternalName("magic_accent_dark"))
        assertEquals(
            "hwbottomnavigationview_item_content_select_color_internal",
            HonorColorPack.kitInternalName("hwbottomnavigationview_item_content_select_color"),
        )
        assertEquals(null, HonorColorPack.kitInternalName("link_text_color"))
    }

    @Test
    fun `putDirectory icons satisfies ZipFile getEntry without writing a file`() {
        val tempZip = Files.createTempFile("honor-pack-icons", ".hnt").toFile()
        try {
            ZipOutputStream(tempZip.outputStream()).use { zip ->
                zip.putDirectory("icons/")
            }
            ZipFile(tempZip).use { zf ->
                val entry = zf.getEntry("icons")
                assertNotNull(entry)
                assertTrue(entry!!.isDirectory)
                assertEquals(0L, entry.size)
            }
        } finally {
            tempZip.delete()
        }
    }

    @Test
    fun `every clock style asset is a single-line json`() {
        val assets = ClockStyle.entries.flatMap { style -> ClockLayout.entries.map { LockClock(style, it).asset } }.distinct()
        for (asset in assets) {
            val file = listOf(File("src/main/assets/$asset"), File("app/src/main/assets/$asset"))
                .firstOrNull { it.isFile }
            assertNotNull("Expected $asset under src/main/assets", file)
            val text = file!!.readText()
            assertTrue(text.contains("\"selectStyleName\":\"keyguard_clock_style_"))
            assertTrue(text.contains("clockWidgetIds"))
            assertFalse("Expected no trailing newline in $asset", text.endsWith("\n"))
        }
    }

    @Test
    fun `keyguard clock style asset round-trips into lockscreen clock zip entry`() {
        val assetFile = listOf(
            File("src/main/assets/${LockClock(ClockStyle.LARGE).asset}"),
            File("app/src/main/assets/${LockClock(ClockStyle.LARGE).asset}"),
        ).first { it.isFile }
        val expectedBytes = assetFile.readBytes()
        val large = expectedBytes.toString(Charsets.UTF_8)
        assertTrue(large.contains("\"font\":\"HonorDigits_Long.ttf\""))
        assertTrue(large.contains("\"selectStyleName\":\"keyguard_clock_style_8\""))
        // styleType 2 marks Honor's long clock: only the large style may use it
        val compactAsset = LockClock(ClockStyle.COMPACT).asset
        val compact = listOf(File("src/main/assets/$compactAsset"), File("app/src/main/assets/$compactAsset"))
            .first { it.isFile }.readText()
        assertTrue(compact.contains("styleType\\\":1"))

        val tempZip = Files.createTempFile("honor-pack-clock", ".hnt").toFile()
        try {
            ZipOutputStream(tempZip.outputStream()).use { zip ->
                zip.putDirectory("lockscreen/")
                zip.putDirectory("lockscreen/clock/")
                zip.putEntry(HonorColorPack.CLOCK_STYLE_ZIP_PATH, expectedBytes)
            }
            ZipFile(tempZip).use { zf ->
                assertTrue(zf.getEntry("lockscreen/")?.isDirectory == true)
                assertTrue(zf.getEntry("lockscreen/clock/")?.isDirectory == true)
                val clockEntry = zf.getEntry(HonorColorPack.CLOCK_STYLE_ZIP_PATH)
                assertNotNull(clockEntry)
                assertFalse(clockEntry!!.isDirectory)
                val actualBytes = zf.getInputStream(clockEntry).use { it.readBytes() }
                assertArrayEquals(expectedBytes, actualBytes)
            }
        } finally {
            tempZip.delete()
        }
    }
}
