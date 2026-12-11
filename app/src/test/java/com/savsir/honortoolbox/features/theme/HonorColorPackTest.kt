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

        val withoutIcons = HonorColorPack.description(spec, HonorColorPack.ACCENT_GROUPS, withIcons = false)
        assertTrue(withoutIcons.contains("<icon-show>false</icon-show>"))

        val withIcons = HonorColorPack.description(spec, HonorColorPack.ACCENT_GROUPS, withIcons = true)
        assertFalse(withIcons.contains("<icon-show>"))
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
    fun `keyguard clock style asset exists and round-trips into lockscreen clock zip entry`() {
        val candidates = listOf(
            File("src/main/assets/${HonorColorPack.CLOCK_STYLE_ASSET}"),
            File("app/src/main/assets/${HonorColorPack.CLOCK_STYLE_ASSET}"),
        )
        val assetFile = candidates.firstOrNull { it.isFile }
        assertNotNull("Expected ${HonorColorPack.CLOCK_STYLE_ASSET} under src/main/assets", assetFile)

        val expectedBytes = assetFile!!.readBytes()
        val text = expectedBytes.toString(Charsets.UTF_8)
        assertTrue(text.contains("\"selectStyleName\":\"keyguard_clock_style_8\""))
        assertTrue(text.contains("\"font\":\"HonorDigits_Long.ttf\""))
        assertFalse("Expected no trailing newline in ${HonorColorPack.CLOCK_STYLE_ASSET}", text.endsWith("\n"))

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
