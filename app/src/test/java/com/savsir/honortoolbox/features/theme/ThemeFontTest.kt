package com.savsir.honortoolbox.features.theme

import com.savsir.honortoolbox.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer

class ThemeFontTest {

    private val pixel = File("src/main/assets/${ThemeFont.PIXEL_ASSET}").readBytes()

    /** A font file of 4-byte tables named [tags], starting with [version]. */
    private fun font(vararg tags: String, version: Int = 0x00010000): ByteArray {
        val data = ByteBuffer.allocate(12 + tags.size * 20)
        data.putInt(version).putShort(tags.size.toShort()).position(12)
        tags.forEachIndexed { i, tag ->
            data.put(tag.toByteArray()).putInt(0).putInt(12 + tags.size * 16 + i * 4).putInt(4)
        }
        return data.array()
    }

    @Test
    fun `the Pixel font and a plain TrueType font are taken`() {
        assertNull(fontProblem(pixel))
        assertTrue(hasVariations(pixel))
        val plain = font("cmap", "head", "name")
        assertNull(fontProblem(plain))
        assertFalse(hasVariations(plain))
    }

    @Test
    fun `only TrueType is taken`() {
        assertEquals(R.string.font_only_ttf, fontProblem(font("cmap", "head", "name", version = 0x4F54544F))) // OTTO
        assertEquals(R.string.font_only_ttf, fontProblem(font("cmap", "head", "name", version = 0x74746366))) // ttcf
        assertEquals(R.string.font_only_ttf, fontProblem("not a font".toByteArray()))
        assertEquals(R.string.font_only_ttf, fontProblem(ByteArray(0)))
    }

    @Test
    fun `a damaged font is refused`() {
        assertEquals(R.string.font_broken, fontProblem(font("cmap", "head")))
        assertEquals(R.string.font_broken, fontProblem(pixel.copyOf(pixel.size / 2)))
        assertEquals(R.string.font_broken, fontProblem(pixel.copyOf(20)))
        assertEquals(R.string.font_broken, fontProblem(pixel.copyOf(6)))
    }

    @Test
    fun `an unknown choice is the original font`() {
        ThemeFont.entries.forEach { assertEquals(it, ThemeFont.of(it.id)) }
        assertEquals(ThemeFont.ORIGINAL, ThemeFont.of(null))
        assertEquals(ThemeFont.ORIGINAL, ThemeFont.of("gone"))
    }
}
