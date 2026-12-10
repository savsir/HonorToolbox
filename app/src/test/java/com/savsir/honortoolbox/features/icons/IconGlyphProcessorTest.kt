package com.savsir.honortoolbox.features.icons

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IconGlyphProcessorTest {

    @Test
    fun tryExtractCleanForeground_whiteSilhouetteWithDropShadow_stripsShadowAndKeepsSolidGlyph() {
        val size = 48
        val px = IntArray(size * size) { 0x00000000 }
        // Dark semi-transparent drop shadow beneath glyph
        for (y in 18 until 38) {
            for (x in 14 until 34) {
                px[y * size + x] = 0x55000000
            }
        }
        // Solid white Xiaomi Home style glyph in center
        for (y in 12 until 32) {
            for (x in 12 until 32) {
                px[y * size + x] = 0xFFFFFFFF.toInt()
            }
        }

        val alpha = IconGlyphProcessor.tryExtractCleanForeground(px, size)
        assertNotNull(alpha)
        alpha!!
        assertEquals(255, alpha[20 * size + 20])
        assertEquals("Drop shadow should be zeroed", 0, alpha[35 * size + 20])
        assertEquals(0, alpha[0])
    }

    @Test
    fun tryExtractCleanForeground_smoothTealGradientLogo_returnsCrispAlpha() {
        val size = 48
        val px = IntArray(size * size) { 0x00000000 }
        // Smooth teal gradient (p95 - p05 < 55) on transparent background (~25% area)
        for (y in 12 until 36) {
            val g = 160 + (y - 12)
            val b = 150 + (y - 12)
            for (x in 12 until 36) {
                px[y * size + x] = (0xFF shl 24) or (0x20 shl 16) or (g shl 8) or b
            }
        }

        val alpha = IconGlyphProcessor.tryExtractCleanForeground(px, size)
        assertNotNull(alpha)
        alpha!!
        assertEquals(255, alpha[24 * size + 24])
        assertEquals(0, alpha[0])
    }

    @Test
    fun tryExtractCleanForeground_multiToneBadge_returnsNullForContrastPipeline() {
        val size = 48
        val px = IntArray(size * size) { 0x00000000 }
        // Dark badge base + bright white "en" lettering (p95 - p05 >= 55)
        for (y in 10 until 38) {
            for (x in 10 until 38) {
                px[y * size + x] = 0xFF331144.toInt()
            }
        }
        for (y in 18 until 30) {
            for (x in 18 until 30) {
                px[y * size + x] = 0xFFFFFFFF.toInt()
            }
        }

        assertNull(IconGlyphProcessor.tryExtractCleanForeground(px, size))
    }

    @Test
    fun tryExtractCleanForeground_fullBleedPlate_returnsNull() {
        val size = 48
        val px = IntArray(size * size) { 0xFF00AA88.toInt() }
        assertNull(IconGlyphProcessor.tryExtractCleanForeground(px, size))
    }

    @Test
    fun tryExtractCleanForeground_gearWithSmallContrastingInnerSymbol_returnsNull() {
        val size = 48
        val px = IntArray(size * size) { 0x00000000 }
        // Solid orange gear (~35% of total image)
        for (y in 10 until 38) {
            for (x in 10 until 38) {
                px[y * size + x] = 0xFFCC6600.toInt()
            }
        }
        // Small white inner symbol (~2% of solid pixels -> outside p05..p95)
        for (y in 22 until 26) {
            for (x in 22 until 26) {
                px[y * size + x] = 0xFFFFFFFF.toInt()
            }
        }

        assertNull(IconGlyphProcessor.tryExtractCleanForeground(px, size))
    }

    @Test
    fun legacyMono_coloredGearWithSmallWhiteInnerSymbol_preservesInnerSymbol() {
        val size = 48
        val px = IntArray(size * size) { 0x00000000 }
        // Solid teal/orange gear body (~98% of opaque pixels)
        for (y in 10 until 38) {
            for (x in 10 until 38) {
                px[y * size + x] = 0xFF207090.toInt()
            }
        }
        // Thin contrasting white inner symbol (~2% of opaque pixels)
        for (y in 22 until 26) {
            for (x in 22 until 26) {
                px[y * size + x] = 0xFFFFFFFF.toInt()
            }
        }

        val alpha = IconGlyphProcessor.generateLegacyMono(px, size)
        assertEquals(0, alpha[0])
        assertTrue("Gear body must become clear (< 16), got ${alpha[12 * size + 24]}", alpha[12 * size + 24] < 16)
        assertEquals("White inner symbol must stay solid", 255, alpha[24 * size + 24])
    }

    @Test
    fun adaptiveMono_lightGlyphOnDarkColoredPlate_keepsGlyphBrightAndBackgroundClear() {
        val bitmapSize = 72
        val iconSize = 48
        val cropOffset = (bitmapSize - iconSize) / 2 // 12
        val red = 0xFFCC1122.toInt()
        val white = 0xFFFFFFFF.toInt()

        val flat = IntArray(bitmapSize * bitmapSize) { red }
        for (y in (cropOffset + 16) until (cropOffset + 32)) {
            for (x in (cropOffset + 16) until (cropOffset + 32)) {
                flat[y * bitmapSize + x] = white
            }
        }

        val alpha = IconGlyphProcessor.generateAdaptiveMono(flat, bitmapSize, iconSize)
        assertEquals(iconSize * iconSize, alpha.size)
        assertEquals(0, alpha[0])
        assertEquals(0, alpha[iconSize - 1])
        assertEquals(255, alpha[24 * iconSize + 24])
    }

    @Test
    fun adaptiveMono_tealPlateWithWhiteLogoAndDropShadow_doesNotWashOutToGrey() {
        val bitmapSize = 72
        val iconSize = 48
        val cropOffset = (bitmapSize - iconSize) / 2
        val teal = 0xFF1CB89B.toInt()
        val darkShadow = 0xFF08221D.toInt()
        val white = 0xFFFFFFFF.toInt()

        val flat = IntArray(bitmapSize * bitmapSize) { teal }
        // Subtle dark shadow band (< 2% outlier pixels) + white center logo
        for (x in (cropOffset + 16) until (cropOffset + 32)) {
            flat[(cropOffset + 32) * bitmapSize + x] = darkShadow
        }
        for (y in (cropOffset + 16) until (cropOffset + 32)) {
            for (x in (cropOffset + 16) until (cropOffset + 32)) {
                flat[y * bitmapSize + x] = white
            }
        }

        val alpha = IconGlyphProcessor.generateAdaptiveMono(flat, bitmapSize, iconSize)
        assertTrue("Teal background must stay clear, got ${alpha[0]}", alpha[0] < 16)
        assertEquals(255, alpha[24 * iconSize + 24])
    }

    @Test
    fun adaptiveMono_whitePlateWithTealLogoAndTinyShadow_rendersTealLogoSolidNotGreyish() {
        val bitmapSize = 72
        val iconSize = 48
        val cropOffset = (bitmapSize - iconSize) / 2
        val white = 0xFFFFFFFF.toInt()
        val teal = 0xFF1DB99C.toInt()
        val black = 0xFF000000.toInt()

        val flat = IntArray(bitmapSize * bitmapSize) { white }
        // Transparent outer corners should be ignored
        flat[0] = 0x00000000
        flat[bitmapSize - 1] = 0x00000000
        // Tiny black detail/shadow pixel (~1% outlier)
        for (y in (cropOffset + 31) until (cropOffset + 32)) {
            for (x in (cropOffset + 18) until (cropOffset + 30)) {
                flat[y * bitmapSize + x] = black
            }
        }
        // Main teal logo
        for (y in (cropOffset + 14) until (cropOffset + 31)) {
            for (x in (cropOffset + 14) until (cropOffset + 34)) {
                flat[y * bitmapSize + x] = teal
            }
        }

        val alpha = IconGlyphProcessor.generateAdaptiveMono(flat, bitmapSize, iconSize)
        // Outer white corner of cropped viewport stays transparent (cropped from index cropOffset, cropOffset)
        assertEquals(0, alpha[1 * iconSize + 1])
        assertTrue("Teal logo must be boosted to solid (>= 240), got ${alpha[20 * iconSize + 24]}", alpha[20 * iconSize + 24] >= 240)
    }

    @Test
    fun adaptiveMono_purpleGradientPlateWithWhiteBadge_suppressesMidtoneGlow() {
        val bitmapSize = 72
        val iconSize = 48
        val cropOffset = (bitmapSize - iconSize) / 2
        val flat = IntArray(bitmapSize * bitmapSize) { i ->
            val y = i / bitmapSize
            val lum = 80 + ((y * 40) / bitmapSize)
            (0xFF shl 24) or (lum shl 16) or ((lum / 2) shl 8) or (lum + 20)
        }
        for (y in (cropOffset + 12) until (cropOffset + 36)) {
            for (x in (cropOffset + 12) until (cropOffset + 36)) {
                flat[y * bitmapSize + x] = 0xFFB060B0.toInt()
            }
        }
        for (y in (cropOffset + 18) until (cropOffset + 30)) {
            for (x in (cropOffset + 18) until (cropOffset + 30)) {
                flat[y * bitmapSize + x] = 0xFFFFFFFF.toInt()
            }
        }

        val alpha = IconGlyphProcessor.generateAdaptiveMono(flat, bitmapSize, iconSize)
        assertTrue("Background edge should be suppressed", alpha[0] < 16)
        assertEquals(255, alpha[24 * iconSize + 24])
    }

    @Test
    fun legacyMono_roundedSquareTealPlateWithTransparentCorners_rendersWhiteLogoCrisply() {
        val size = 48
        val px = IntArray(size * size) { 0x00000000 }
        // Rounded-square teal plate (4..43, corners transparent)
        for (y in 4 until 44) {
            for (x in 4 until 44) {
                val inCorner = (x < 9 || x >= 39) && (y < 9 || y >= 39)
                if (!inCorner) {
                    px[y * size + x] = 0xFF1DB99C.toInt()
                }
            }
        }
        // White centered symbol
        for (y in 16 until 32) {
            for (x in 16 until 32) {
                px[y * size + x] = 0xFFFFFFFF.toInt()
            }
        }

        val alpha = IconGlyphProcessor.generateLegacyMono(px, size)
        assertEquals("Transparent corner must remain 0", 0, alpha[0])
        assertTrue("Teal plate rim must become clear (< 16), got ${alpha[6 * size + 24]}", alpha[6 * size + 24] < 16)
        assertEquals(255, alpha[24 * size + 24])
    }

    @Test
    fun legacyMono_roundedSquareWhitePlateWithTealLogo_flipsAndBoostsTealLogo() {
        val size = 48
        val px = IntArray(size * size) { 0x00000000 }
        // Rounded-square white plate (4..43, corners transparent)
        for (y in 4 until 44) {
            for (x in 4 until 44) {
                val inCorner = (x < 9 || x >= 39) && (y < 9 || y >= 39)
                if (!inCorner) {
                    px[y * size + x] = 0xFFFFFFFF.toInt()
                }
            }
        }
        // Teal logo + tiny black shadow line
        for (y in 16 until 32) {
            for (x in 16 until 32) {
                px[y * size + x] = 0xFF1DB99C.toInt()
            }
        }
        for (x in 18 until 30) {
            px[32 * size + x] = 0xFF000000.toInt()
        }

        val alpha = IconGlyphProcessor.generateLegacyMono(px, size)
        assertEquals(0, alpha[0])
        assertEquals("White rim should flip to 0", 0, alpha[6 * size + 24])
        assertTrue("Teal logo should boost to >= 240, got ${alpha[24 * size + 24]}", alpha[24 * size + 24] >= 240)
    }

    @Test
    fun legacyMono_fullBleedLightPlate_flipsDarkSymbol() {
        val size = 48
        val px = IntArray(size * size) { 0xFFFFFFFF.toInt() }
        for (y in 14 until 34) {
            for (x in 14 until 34) {
                px[y * size + x] = 0xFF101010.toInt()
            }
        }

        val alpha = IconGlyphProcessor.generateLegacyMono(px, size)
        assertEquals(size * size, alpha.size)
        assertEquals(0, alpha[0])
        assertEquals(255, alpha[24 * size + 24])
    }

    @Test
    fun legacyMono_transparentFlatSilhouette_preservesAlphaUnchanged() {
        val size = 48
        val px = IntArray(size * size) { 0x00000000 }
        for (y in 12 until 36) {
            for (x in 12 until 36) {
                px[y * size + x] = 0xFF224488.toInt()
            }
        }

        val alpha = IconGlyphProcessor.generateLegacyMono(px, size)
        assertEquals(0, alpha[0])
        assertEquals(255, alpha[24 * size + 24])
    }
}
