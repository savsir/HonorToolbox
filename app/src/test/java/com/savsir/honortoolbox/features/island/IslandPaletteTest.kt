package com.savsir.honortoolbox.features.island

import com.savsir.honortoolbox.features.theme.HsvColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandPaletteTest {

    private val black = 0xFF000000.toInt()
    private val white = 0xFFFFFFFF.toInt()
    private val red = 0xFFE02020.toInt()
    private val blue = 0xFF2040E0.toInt()

    @Test
    fun `the cover's hues win over the black island around it`() {
        val pixels = IntArray(1000) { if (it < 100) red else if (it < 160) blue else black }
        val hues = IslandPalette.fromPixels(pixels).map { HsvColor.fromArgb(it).hue }
        assertEquals(4, hues.size)
        assertTrue(hues.any { it < 10f || it > 350f })
        assertTrue(hues.any { it in 220f..240f })
    }

    @Test
    fun `a picture without colour gives a pale light`() {
        val colors = IslandPalette.fromPixels(IntArray(1000) { if (it % 2 == 0) black else white })
        assertEquals(4, colors.size)
        assertTrue(colors.all { HsvColor.fromArgb(it).saturation < 0.25f })
    }

    @Test
    fun `one colour is spread to its neighbours`() {
        val colors = IslandPalette.around(0xFFFF0000L)
        assertEquals(0xFFFF0000L, colors[0])
        assertEquals(4, colors.toSet().size)
    }
}
