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

    @Test
    fun adaptiveMono_isoluminantRedOnBlue_extractsCrispRedGlyph() {
        val bitmapSize = 72
        val iconSize = 48
        val cropOffset = (bitmapSize - iconSize) / 2
        val blue = 0xFF2244DD.toInt()
        val red = 0xFFDD2222.toInt()

        val flat = IntArray(bitmapSize * bitmapSize) { blue }
        for (y in (cropOffset + 14) until (cropOffset + 34)) {
            for (x in (cropOffset + 14) until (cropOffset + 34)) {
                flat[y * bitmapSize + x] = red
            }
        }

        val alpha = IconGlyphProcessor.generateAdaptiveMono(flat, bitmapSize, iconSize)
        assertTrue("Blue background must stay clear (< 16), got ${alpha[0]}", alpha[0] < 16)
        assertTrue("Isoluminant red glyph must stay solid (>= 230), got ${alpha[24 * iconSize + 24]}", alpha[24 * iconSize + 24] >= 230)
    }

    @Test
    fun adaptiveMono_multicolorYellowAndDarkBlueOnWhite_keepsYellowSolid() {
        val bitmapSize = 72
        val iconSize = 48
        val cropOffset = (bitmapSize - iconSize) / 2
        val white = 0xFFFFFFFF.toInt()
        val darkBlue = 0xFF112288.toInt()
        val brightYellow = 0xFFFBBC05.toInt()

        val flat = IntArray(bitmapSize * bitmapSize) { white }
        for (y in (cropOffset + 12) until (cropOffset + 36)) {
            for (x in (cropOffset + 12) until (cropOffset + 24)) {
                flat[y * bitmapSize + x] = darkBlue
            }
            for (x in (cropOffset + 24) until (cropOffset + 36)) {
                flat[y * bitmapSize + x] = brightYellow
            }
        }

        val alpha = IconGlyphProcessor.generateAdaptiveMono(flat, bitmapSize, iconSize)
        assertEquals(0, alpha[0])
        assertTrue("Dark blue half must be solid (>= 200), got ${alpha[24 * iconSize + 18]}", alpha[24 * iconSize + 18] >= 200)
        assertTrue("Yellow half must remain solid (>= 200), got ${alpha[24 * iconSize + 30]}", alpha[24 * iconSize + 30] >= 200)
    }

    @Test
    fun adaptiveMono_midtoneBackgroundWithBothWhiteAndBlackDetails_keepsBothSides() {
        val bitmapSize = 72
        val iconSize = 48
        val cropOffset = (bitmapSize - iconSize) / 2
        val midGreen = 0xFF229944.toInt()
        val white = 0xFFFFFFFF.toInt()
        val black = 0xFF080808.toInt()

        val flat = IntArray(bitmapSize * bitmapSize) { midGreen }
        for (y in (cropOffset + 12) until (cropOffset + 36)) {
            for (x in (cropOffset + 12) until (cropOffset + 24)) {
                flat[y * bitmapSize + x] = white
            }
            for (x in (cropOffset + 24) until (cropOffset + 36)) {
                flat[y * bitmapSize + x] = black
            }
        }

        val alpha = IconGlyphProcessor.generateAdaptiveMono(flat, bitmapSize, iconSize)
        assertTrue("Midtone background must stay clear (< 16), got ${alpha[0]}", alpha[0] < 16)
        assertTrue("White half must stay solid (>= 210), got ${alpha[24 * iconSize + 18]}", alpha[24 * iconSize + 18] >= 210)
        assertTrue("Black half must stay solid (>= 210), got ${alpha[24 * iconSize + 30]}", alpha[24 * iconSize + 30] >= 210)
    }

    @Test
    fun tryExtractCleanForeground_multicolorFloatingLogo_returnsSolidSilhouette() {
        val size = 48
        val px = IntArray(size * size) { 0x00000000 }
        // 4-colour floating logo on transparent canvas (Google/Slack style)
        for (y in 12 until 24) {
            for (x in 12 until 24) px[y * size + x] = 0xFFEA4335.toInt()
            for (x in 24 until 36) px[y * size + x] = 0xFFFBBC05.toInt()
        }
        for (y in 24 until 36) {
            for (x in 12 until 24) px[y * size + x] = 0xFF34A853.toInt()
            for (x in 24 until 36) px[y * size + x] = 0xFF4285F4.toInt()
        }

        val alpha = IconGlyphProcessor.tryExtractCleanForeground(px, size)
        assertNotNull("Floating multicolour logo should keep clean foreground alpha", alpha)
        alpha!!
        assertEquals(0, alpha[0])
        assertEquals(255, alpha[16 * size + 16])
        assertEquals(255, alpha[16 * size + 30])
        assertEquals(255, alpha[30 * size + 16])
        assertEquals(255, alpha[30 * size + 30])
    }

    @Test
    fun tryExtractCleanForeground_frostedGlassTranslucentLayers_liftsSemiTransparentLayer() {
        val size = 48
        val px = IntArray(size * size) { 0x00000000 }
        // Dark drop shadow below
        for (y in 26 until 38) {
            for (x in 14 until 34) px[y * size + x] = 0x55000000
        }
        // Solid foreground part
        for (y in 12 until 24) {
            for (x in 12 until 26) px[y * size + x] = 0xFFFFFFFF.toInt()
        }
        // Frosted-glass semi-transparent white layer (a=128)
        for (y in 14 until 28) {
            for (x in 24 until 36) px[y * size + x] = 0x80FFFFFF.toInt()
        }

        val alpha = IconGlyphProcessor.tryExtractCleanForeground(px, size)
        assertNotNull(alpha)
        alpha!!
        assertEquals("Dark shadow should be stripped", 0, alpha[34 * size + 20])
        assertEquals(255, alpha[16 * size + 16])
        assertTrue("Frosted layer should be boosted (>= 165), got ${alpha[20 * size + 32]}", alpha[20 * size + 32] >= 165)
    }

    @Test
    fun adaptiveMono_strongDiagonalGradientBackground_cancelsGradientAndKeepsLogo() {
        val bitmapSize = 72
        val iconSize = 48
        val cropOffset = (bitmapSize - iconSize) / 2
        val flat = IntArray(bitmapSize * bitmapSize) { i ->
            val x = i % bitmapSize
            val y = i / bitmapSize
            val r = (40 + (x * 160) / bitmapSize).coerceIn(0, 255)
            val g = (30 + (y * 150) / bitmapSize).coerceIn(0, 255)
            val b = (160 - (x * 100) / bitmapSize).coerceIn(0, 255)
            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        for (y in (cropOffset + 16) until (cropOffset + 32)) {
            for (x in (cropOffset + 16) until (cropOffset + 32)) {
                flat[y * bitmapSize + x] = 0xFFFFFFFF.toInt()
            }
        }

        val alpha = IconGlyphProcessor.generateAdaptiveMono(flat, bitmapSize, iconSize)
        assertTrue("Top-left gradient edge must be clear (< 20), got ${alpha[0]}", alpha[0] < 20)
        assertTrue("Top-right gradient edge must be clear (< 20), got ${alpha[iconSize - 1]}", alpha[iconSize - 1] < 20)
        assertTrue("Bottom-left gradient edge must be clear (< 20), got ${alpha[(iconSize - 1) * iconSize]}", alpha[(iconSize - 1) * iconSize] < 20)
        assertTrue("Bottom-right gradient edge must be clear (< 20), got ${alpha[iconSize * iconSize - 1]}", alpha[iconSize * iconSize - 1] < 20)
        assertEquals(255, alpha[24 * iconSize + 24])
    }

    @Test
    fun legacyMono_shapedSmartwatchSilhouette_preservesOuterWatchAndCarvesInnerScreen() {
        val size = 48
        val px = IntArray(size * size) { 0x00000000 }
        val watchBody = 0xFF282828.toInt()
        val screenBright = 0xFF00DDFF.toInt()

        // Narrow top & bottom watch straps
        for (y in 2 until 46) {
            for (x in 19 until 29) {
                px[y * size + x] = watchBody
            }
        }
        // Wider central watch case
        for (y in 12 until 36) {
            for (x in 10 until 38) {
                px[y * size + x] = watchBody
            }
        }
        // Contrasting inner screen detail
        for (y in 17 until 31) {
            for (x in 16 until 32) {
                px[y * size + x] = screenBright
            }
        }

        val alpha = IconGlyphProcessor.generateLegacyMono(px, size)
        assertEquals(0, alpha[0])
        assertTrue("Top watch strap must be preserved (>= 240), got ${alpha[6 * size + 24]}", alpha[6 * size + 24] >= 240)
        assertTrue("Watch case bezel must be preserved (>= 240), got ${alpha[24 * size + 12]}", alpha[24 * size + 12] >= 240)
        assertTrue("Inner screen should be carved as negative space (< 40), got ${alpha[24 * size + 24]}", alpha[24 * size + 24] < 40)
    }

    @Test
    fun legacyMono_coloredLogoWithDarkDropShadow_stripsShadowAndKeepsLogo() {
        val size = 48
        val px = IntArray(size * size) { 0x00000000 }
        // Dark drop shadow under a coloured logo
        for (y in 18 until 38) {
            for (x in 14 until 34) {
                px[y * size + x] = 0x55000000
            }
        }
        // Solid orange/teal logo (median luma ~145 >= 140)
        for (y in 12 until 32) {
            for (x in 12 until 32) {
                px[y * size + x] = 0xFFEE8822.toInt()
            }
        }

        val alpha = IconGlyphProcessor.generateLegacyMono(px, size)
        assertEquals("Drop shadow must be stripped", 0, alpha[35 * size + 20])
        assertEquals(255, alpha[20 * size + 20])
    }

    @Test
    fun adaptiveMono_thinStrokeGlyph_remainsVisibleAndCrisp() {
        val bitmapSize = 72
        val iconSize = 48
        val cropOffset = (bitmapSize - iconSize) / 2
        val flat = IntArray(bitmapSize * bitmapSize) { 0xFF1A3A6A.toInt() }
        // 1-px thin square outline inside the crop (~1.5% area)
        for (i in 16 until 32) {
            flat[(cropOffset + 16) * bitmapSize + (cropOffset + i)] = 0xFFFFFFFF.toInt()
            flat[(cropOffset + 31) * bitmapSize + (cropOffset + i)] = 0xFFFFFFFF.toInt()
            flat[(cropOffset + i) * bitmapSize + (cropOffset + 16)] = 0xFFFFFFFF.toInt()
            flat[(cropOffset + i) * bitmapSize + (cropOffset + 31)] = 0xFFFFFFFF.toInt()
        }

        val alpha = IconGlyphProcessor.generateAdaptiveMono(flat, bitmapSize, iconSize)
        assertTrue("Background must stay clear (< 16), got ${alpha[0]}", alpha[0] < 16)
        assertTrue("Thin stroke must stay solid (>= 200), got ${alpha[16 * iconSize + 24]}", alpha[16 * iconSize + 24] >= 200)
    }

    @Test
    fun legacyMono_impossibleLowContrastPattern_edgeFallbackRecoversVisibleMask() {
        val size = 48
        // Near-identical background and textured centre with tiny subtle RGB edges
        val px = IntArray(size * size) { 0xFF7A7A7A.toInt() }
        for (y in 14 until 34) {
            for (x in 14 until 34) {
                val delta = if ((x + y) % 2 == 0) 6 else -6
                val v = 0x7A + delta
                px[y * size + x] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
            }
        }

        val alpha = IconGlyphProcessor.generateLegacyMono(px, size)
        assertTrue("Edge fallback should yield a healthy non-blank non-solid mask", IconGlyphProcessor.isMaskHealthy(alpha))
    }

    @Test
    fun validateAndNormalizeMonochrome_dimAlphaLiftedAndOpaqueColorBlockRejected() {
        val size = 48
        // 1. Valid monochrome with dim 128 alpha should lift to >= 235
        val dimMono = IntArray(size * size) { 0x00000000 }
        for (y in 14 until 34) {
            for (x in 14 until 34) {
                dimMono[y * size + x] = 0x80FFFFFF.toInt()
            }
        }
        val normalized = IconGlyphProcessor.validateAndNormalizeMonochrome(dimMono, size)
        assertNotNull(normalized)
        assertTrue("Dim monochrome should lift to >= 235, got ${normalized!![24 * size + 24]}", normalized[24 * size + 24] >= 235)
        assertEquals(0, normalized[0])

        // 2. Broken full-colour block (~70% coverage with high colour variance) must be rejected
        val broken = IntArray(size * size) { 0x00000000 }
        for (y in 4 until 44) {
            for (x in 4 until 44) {
                broken[y * size + x] = if (x < 24) 0xFFFF2222.toInt() else 0xFF2244FF.toInt()
            }
        }
        assertNull(IconGlyphProcessor.validateAndNormalizeMonochrome(broken, size))
    }

    @Test
    fun findOpticalBounds_offCenterGlyph_returnsTightBox() {
        val size = 48
        val alpha = IntArray(size * size)
        for (y in 6 until 20) {
            for (x in 22 until 40) {
                alpha[y * size + x] = 220
            }
        }
        val bounds = IconGlyphProcessor.findOpticalBounds(alpha, size)
        assertNotNull(bounds)
        bounds!!
        assertEquals(22, bounds.minX)
        assertEquals(6, bounds.minY)
        assertEquals(39, bounds.maxX)
        assertEquals(19, bounds.maxY)
        assertEquals(18, bounds.width)
        assertEquals(14, bounds.height)
    }
}
