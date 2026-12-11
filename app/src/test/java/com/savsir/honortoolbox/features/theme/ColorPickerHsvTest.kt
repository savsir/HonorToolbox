package com.savsir.honortoolbox.features.theme

import org.junit.Assert.assertEquals
import org.junit.Test

class ColorPickerHsvTest {

    @Test
    fun `primary and secondary colors round-trip between ARGB and HSV`() {
        val samples = listOf(
            0xFFFF0000L to 0f,
            0xFFFFFF00L to 60f,
            0xFF00FF00L to 120f,
            0xFF00FFFFL to 180f,
            0xFF0000FFL to 240f,
            0xFFFF00FFL to 300f,
        )
        for ((argb, expectedHue) in samples) {
            val hsv = HsvColor.fromArgb(argb)
            assertEquals(expectedHue, hsv.hue, 0.01f)
            assertEquals(1f, hsv.saturation, 0.01f)
            assertEquals(1f, hsv.value, 0.01f)
            assertEquals(argb, hsv.toArgb())
        }
    }

    @Test
    fun `honor blue round-trips accurately`() {
        val honorBlue = 0xFF2B4BC8L
        val hsv = HsvColor.fromArgb(honorBlue)
        assertEquals(honorBlue, hsv.toArgb())
    }

    @Test
    fun `hue at 360 converts to red without losing 360 state`() {
        val at360 = HsvColor(hue = 360f, saturation = 1f, value = 1f)
        assertEquals(360f, at360.hue, 0.001f)
        assertEquals(0f, at360.normalizedHue(), 0.001f)
        assertEquals(0xFFFF0000L, at360.toArgb())
    }

    @Test
    fun `achromatic colors preserve fallback hue`() {
        val white = HsvColor.fromArgb(0xFFFFFFFFL, fallbackHue = 215f)
        assertEquals(215f, white.hue, 0.001f)
        assertEquals(0f, white.saturation, 0.001f)
        assertEquals(1f, white.value, 0.001f)
        assertEquals(0xFFFFFFFFL, white.toArgb())

        val grey = HsvColor.fromArgb(0xFF808080L, fallbackHue = 140f)
        assertEquals(140f, grey.hue, 0.001f)
        assertEquals(0f, grey.saturation, 0.001f)
        assertEquals(0xFF808080L, grey.toArgb())

        val black = HsvColor.fromArgb(0xFF000000L, fallbackHue = 310f)
        assertEquals(310f, black.hue, 0.001f)
        assertEquals(0f, black.saturation, 0.001f)
        assertEquals(0f, black.value, 0.001f)
        assertEquals(0xFF000000L, black.toArgb())
    }

    @Test
    fun `alpha channel round-trips and includeAlpha false forces opaque`() {
        val semi = 0x802B4BC8L
        val hsv = HsvColor.fromArgb(semi)
        assertEquals(0x80, hsv.alpha)
        assertEquals(semi, hsv.toArgb(includeAlpha = true))
        assertEquals(0xFF2B4BC8L, hsv.toArgb(includeAlpha = false))
    }

    @Test
    fun `out-of-range inputs are clamped and wrapped safely`() {
        val wrapped = HsvColor(hue = -60f, saturation = 1.5f, value = 1.2f, alpha = 300)
        assertEquals(300f, wrapped.normalizedHue(), 0.001f)
        assertEquals(0xFFFF00FFL, wrapped.toArgb(includeAlpha = true))

        val zeroed = HsvColor(hue = 720f, saturation = -0.5f, value = -1f, alpha = -10)
        assertEquals(0f, zeroed.normalizedHue(), 0.001f)
        assertEquals(0x00000000L, zeroed.toArgb(includeAlpha = true))
    }
}
