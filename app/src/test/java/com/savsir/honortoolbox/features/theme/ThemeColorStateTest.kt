package com.savsir.honortoolbox.features.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeColorStateTest {

    @Test
    fun `withWallpaperSeed and withStyle update light and dark colours`() {
        val initial = ActiveColor()
        val picked = initial.withWallpaperSeed(0xFF2E7D32.toInt())
        assertTrue(picked.hasUserSelection)
        assertEquals(0xFF2E7D32.toInt(), picked.seed)

        val vibrant = picked.withStyle(MonetTheme.Style.VIBRANT, exact = false)
        assertEquals(MonetTheme.Style.VIBRANT, vibrant.style)
        assertNotEquals(picked.light, vibrant.light)
    }

    @Test
    fun `withPickedColor keeps exact variant when rooted and derives dark when non-root`() {
        val seedBase = ActiveColor()
        val nonRoot = seedBase.withPickedColor(0xFFC62828, editingDark = false, exact = false)
        assertEquals(0xFFC62828, nonRoot.light)
        assertEquals(0xFFC62828.toInt(), nonRoot.seed)
        assertNotEquals(0xFFC62828, nonRoot.dark)

        val rootDark = nonRoot.withPickedColor(0xFFFF8A80, editingDark = true, exact = true)
        assertEquals(0xFFC62828, rootDark.light)
        assertEquals(0xFFFF8A80, rootDark.dark)
    }

    @Test
    fun `toThemeSpec applies active accent to main roles and computes surface roles`() {
        val active = ActiveColor().withPickedColor(0xFF00897B, editingDark = false, exact = false)
        val spec = active.toThemeSpec("Özel")
        assertEquals("Özel", spec.name)
        assertEquals(active.light, spec.color(ThemeRole.ACCENT, Variant.LIGHT))
        assertEquals(active.light, spec.color(ThemeRole.CONTROL_CENTER, Variant.LIGHT))
        assertEquals(active.light, spec.color(ThemeRole.SETTINGS_ICON, Variant.LIGHT))
        assertEquals(active.light, spec.color(ThemeRole.FLOATING, Variant.LIGHT))
        assertEquals(active.dark, spec.color(ThemeRole.ACCENT, Variant.DARK))
        assertEquals(active.dark, spec.color(ThemeRole.FLOATING, Variant.DARK))
        // Surface roles are derived from the seed rather than staying stuck on the default blue palette
        assertNotEquals(ThemeSpec.DEFAULT_LIGHT[ThemeRole.PAGE], spec.color(ThemeRole.PAGE, Variant.LIGHT))
    }

    @Test
    fun `HonorColorPack classify assigns each colour to its region and keeps protected SystemUI entries`() {
        fun classify(module: String, name: String) = HonorColorPack.classify(module, name)
        assertEquals(ThemeRegion.FLOATING, classify("framework-res-hnext", "magic_fab_bg_normal"))
        assertEquals(ThemeRegion.FLOATING, classify("com.android.settings", "hwfloatingbutton_pressed"))
        assertEquals(ThemeRegion.QS_TILES, classify("com.android.systemui", "qs_tile_bg"))
        assertEquals(ThemeRegion.QS_SLIDERS, classify("com.android.systemui", "hncentralslider_progress_color"))
        assertNull(classify("com.android.systemui", "notification_card_bg"))
        assertEquals(ThemeRegion.BOTTOM_TABS, classify("com.hihonor.filemanager", "magic_bottombar_text_on"))
        assertEquals(ThemeRegion.TOP_TABS, classify("framework-res-hnext", "hwsubtab_indicator_color"))
        assertEquals(ThemeRegion.SWITCHES, classify("framework-res-hnext", "accent_magic"))
        assertEquals(ThemeRegion.PROGRESS, classify("framework-res-hnext", "magic_color_progress"))
        assertEquals(ThemeRegion.BUTTONS, classify("framework-res-hnext", "hwbutton_gradient_end_color"))
        assertEquals(ThemeRegion.TEXT_HIGHLIGHT, classify("com.android.settings", "link_text_color"))
        assertNull(classify("com.hihonor.contacts", "magic_toolbar_text"))
        assertNull(classify("framework-res-hnext", "magic_appbar_title_dark"))
        assertEquals(Variant.DARK, HonorColorPack.variantFor("hwbottomnavigationview_item_active_dark", Variant.LIGHT))
        assertEquals(Variant.LIGHT, HonorColorPack.variantFor("hwbottomnavigationview_item_active", Variant.LIGHT))
        assertEquals(Variant.DARK, HonorColorPack.variantFor("magic_bottombar_icon_on_translucent", Variant.LIGHT))
        assertEquals(ThemeRegion.OTHER, classify("framework-res-hnext", "magic_functional_blue"))
    }

    private fun wcagLum(argb: Long): Double {
        fun lin(c: Long): Double = ((c and 0xFF) / 255.0).let {
            if (it <= 0.03928) it / 12.92 else Math.pow((it + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * lin(argb shr 16) + 0.7152 * lin(argb shr 8) + 0.0722 * lin(argb)
    }

    @Test
    fun `qsContentColor uses a pale Monet tone on dark tiles and dark on-primary on pastel tiles`() {
        val dark = 0xFF904B3CL
        val onDark = HonorColorPack.qsContentColor(dark)
        assertNotEquals(0xFFFFFFFFL, onDark)
        val darkContrast = (wcagLum(onDark) + 0.05) / (wcagLum(dark) + 0.05)
        assertTrue("Expected contrast >= 4.5 on a dark tile, got $darkContrast", darkContrast >= 4.5)
        val pastel = 0xFFFFB4A4L
        val onPastel = HonorColorPack.qsContentColor(pastel)
        assertNotEquals(0xFFFFFFFFL, onPastel)
        val fgLum = wcagLum(onPastel)
        val bgLum = wcagLum(pastel)
        val contrast = (maxOf(fgLum, bgLum) + 0.05) / (minOf(fgLum, bgLum) + 0.05)
        assertTrue("Expected dark foreground luminance < 0.05, got $fgLum", fgLum < 0.05)
        assertTrue("Expected contrast >= 7.0, got $contrast", contrast >= 7.0)
    }

    @Test
    fun `unset QS regions use the light-mode Settings icon colours in both modes`() {
        val spec = ActiveColor().withWallpaperSeed(0xFF904B3C.toInt()).toThemeSpec()
        val expected = ThemeRegion.SETTINGS_ICONS.color(spec, Variant.LIGHT)
        assertEquals(HonorColorPack.qsContentColor(expected), HonorColorPack.qsGlyphColor(spec))
        assertEquals(expected, ThemeRegion.QS_TILES.color(spec, Variant.LIGHT))
        assertEquals(expected, ThemeRegion.QS_TILES.color(spec, Variant.DARK))
        assertEquals(expected, ThemeRegion.QS_SLIDERS.color(spec, Variant.DARK))
    }

    @Test
    fun `light Control Center tone uses the light themed icon tone with deep glyphs`() {
        val spec = ActiveColor().withWallpaperSeed(0xFF904B3C.toInt())
            .withControlCenterTone(ControlCenterTone.LIGHT).toThemeSpec()
        val expected = WallpaperPalette.atTone(ThemeRegion.SETTINGS_ICONS.color(spec, Variant.DARK), 90)
        // Same plate as the light app icons, give or take the rounding of an 8-bit colour
        val icon = WallpaperPalette.monetIconTones(0xFF904B3C.toInt())
        listOf(icon.lightBg to expected, icon.lightFg to HonorColorPack.qsGlyphColor(spec)).forEach { (want, got) ->
            listOf(16, 8, 0).forEach { shift ->
                assertEquals(((want shr shift) and 0xFF).toFloat(), ((got shr shift) and 0xFF).toFloat(), 3f)
            }
        }
        assertEquals(expected, ThemeRegion.QS_TILES.color(spec, Variant.LIGHT))
        assertEquals(expected, ThemeRegion.QS_TILES.color(spec, Variant.DARK))
        assertEquals(expected, ThemeRegion.QS_SLIDERS.color(spec, Variant.LIGHT))
        val glyph = HonorColorPack.qsGlyphColor(spec)
        assertEquals(glyph, HonorColorPack.sliderGlyphColor(spec))
        assertTrue(wcagLum(glyph) < wcagLum(expected))
        val contrast = (wcagLum(expected) + 0.05) / (wcagLum(glyph) + 0.05)
        assertTrue("Expected contrast >= 4.5, got $contrast", contrast >= 4.5)
        assertEquals(ControlCenterTone.LIGHT, ThemeSpec.fromJson(spec.toJson()).controlCenterTone)
    }

    @Test
    fun `vivid Control Center tones match the vivid themed icons`() {
        val icon = WallpaperPalette.monetIconTones(0xFF904B3C.toInt())
        listOf(
            Triple(ControlCenterTone.LIGHT_VIVID, icon.lightVividBg, icon.lightVividFg),
            Triple(ControlCenterTone.DARK_VIVID, icon.darkVividBg, icon.darkVividFg),
        ).forEach { (tone, plate, glyph) ->
            val spec = ActiveColor().withWallpaperSeed(0xFF904B3C.toInt()).withControlCenterTone(tone).toThemeSpec()
            val tile = ThemeRegion.QS_TILES.color(spec, Variant.LIGHT)
            listOf(plate to tile, glyph to HonorColorPack.qsGlyphColor(spec)).forEach { (want, got) ->
                listOf(16, 8, 0).forEach { shift ->
                    assertEquals(((want shr shift) and 0xFF).toFloat(), ((got shr shift) and 0xFF).toFloat(), 3f)
                }
            }
            assertEquals(tile, ThemeRegion.QS_TILES.color(spec, Variant.DARK))
            assertEquals(tile, ThemeRegion.QS_SLIDERS.color(spec, Variant.LIGHT))
            assertEquals(tone, ThemeSpec.fromJson(spec.toJson()).controlCenterTone)
        }
    }

    @Test
    fun `light Control Center tone keeps a hand-picked colour as it is`() {
        val spec = ActiveColor().withWallpaperSeed(0xFF904B3C.toInt())
            .withControlCenterTone(ControlCenterTone.LIGHT)
            .withRegionColor(ThemeRegion.QS_TILES, 0xFF2E7D32, editingDark = false, exact = false)
            .toThemeSpec()
        assertEquals(0xFF2E7D32, ThemeRegion.QS_TILES.color(spec, Variant.LIGHT))
        assertEquals(0xFF2E7D32, ThemeRegion.QS_SLIDERS.color(spec, Variant.LIGHT))
        assertEquals(HonorColorPack.qsContentColor(0xFF2E7D32), HonorColorPack.qsGlyphColor(spec))
        assertEquals(HonorColorPack.qsContentColor(0xFF2E7D32), HonorColorPack.sliderGlyphColor(spec))
    }

    @Test
    fun `SWITCHES dark mode retains readable contrast for white switch thumbs`() {
        val spec = ActiveColor().withWallpaperSeed(0xFF904B3C.toInt()).toThemeSpec()
        val darkSwitchTrack = ThemeRegion.SWITCHES.color(spec, Variant.DARK)
        val contrastWithWhite = 1.05 / (wcagLum(darkSwitchTrack) + 0.05)
        assertTrue("Expected >= 3.0 contrast against white thumb, got $contrastWithWhite", contrastWithWhite >= 3.0)
    }

    @Test
    fun `light mode WallpaperPalette cards are subtly tinted and distinct from page`() {
        val lightRoles = WallpaperPalette.roleColors(0xFF904B3C.toInt(), dark = false)
        val card = lightRoles.getValue(ThemeRole.CARD)
        val page = lightRoles.getValue(ThemeRole.PAGE)
        assertNotEquals(0xFFFFFFFFL, card)
        assertNotEquals(card, page)
    }

    @Test
    fun `SETTINGS_ICONS adapts between light and dark modes with contrasting glyph`() {
        val spec = ActiveColor().withWallpaperSeed(0xFF904B3C.toInt()).toThemeSpec()
        val lightPlate = ThemeRegion.SETTINGS_ICONS.color(spec, Variant.LIGHT)
        val darkPlate = ThemeRegion.SETTINGS_ICONS.color(spec, Variant.DARK)
        assertEquals(spec.color(ThemeRole.SETTINGS_ICON, Variant.LIGHT), lightPlate)
        assertEquals(spec.color(ThemeRole.SETTINGS_ICON, Variant.DARK), darkPlate)
        assertNotEquals(lightPlate, darkPlate)
        assertNotEquals(0xFFFFFFFFL, HonorColorPack.qsContentColor(lightPlate))
        assertNotEquals(0xFFFFFFFFL, HonorColorPack.qsContentColor(darkPlate))
        assertTrue(wcagLum(HonorColorPack.qsContentColor(lightPlate)) > wcagLum(lightPlate))
    }

    @Test
    fun `icon plate style survives the theme file and defaults to flat`() {
        val gradient = ActiveColor().withIconPlate(IconPlate.GRADIENT).toThemeSpec("t")
        assertEquals(IconPlate.GRADIENT, ThemeSpec.fromJson(gradient.toJson()).iconPlate)

        val flat = ActiveColor().toThemeSpec("t")
        assertTrue("iconPlate" !in flat.toJson())
        assertEquals(IconPlate.FLAT, ThemeSpec.fromJson(flat.toJson()).iconPlate)
    }

    @Test
    fun `gradient icon plate is lighter at the top and keeps the glyph readable`() {
        for (plate in listOf(0xFF2B4BC8, 0xFFB7C4FF, 0xFF904B3C, 0xFF2E7D32, 0xFF7A7A7A, 0xFF000000)) {
            assertEquals(plate to plate, HonorColorPack.iconPlateColors(plate, IconPlate.FLAT))
            val (top, bottom) = HonorColorPack.iconPlateColors(plate, IconPlate.GRADIENT)
            assertEquals(plate, bottom)
            assertTrue(wcagLum(top) >= wcagLum(bottom))
            val glyph = wcagLum(HonorColorPack.qsContentColor(plate))
            val contrast = (maxOf(glyph, wcagLum(top)) + 0.05) / (minOf(glyph, wcagLum(top)) + 0.05)
            assertTrue("%08X: %.2f".format(plate, contrast), contrast >= 3.0)
        }
    }

    @Test
    fun `monetIconTones provides distinct vivid backgrounds for both light and dark`() {
        val tones = WallpaperPalette.monetIconTones(0xFF2B4BC8.toInt())
        assertNotEquals(tones.lightBg, tones.lightVividBg)
        assertNotEquals(tones.darkBg, tones.darkVividBg)
        assertEquals(tones.darkFg, tones.darkVividFg)
    }

    @Test
    fun `a region colour overrides its role and survives the theme file`() {
        val spec = ActiveColor().withWallpaperSeed(0xFF2B4BC8.toInt()).toThemeSpec()
            .withRegionColor(ThemeRegion.PROGRESS, 0xFFC62828, editingDark = false, exact = false)
            .withRegionColor(ThemeRegion.PROGRESS, 0xFFFF8A80, editingDark = true, exact = true)
        assertEquals(0xFFC62828, ThemeRegion.PROGRESS.color(spec, Variant.LIGHT))
        assertEquals(0xFFFF8A80, ThemeRegion.PROGRESS.color(spec, Variant.DARK))
        assertEquals(spec.color(ThemeRole.ACCENT, Variant.LIGHT), ThemeRegion.TOP_TABS.color(spec, Variant.LIGHT))

        val back = ThemeSpec.fromJson(spec.toJson())
        assertEquals(spec.regions, back.regions)
    }

    @Test
    fun `a theme file without regions still opens`() {
        val json = ThemeSpec.default("Eski").toJson()
        assertTrue(ThemeSpec.fromJson(json).regions.isEmpty())
    }

    @Test
    fun `harmony suggestions follow the main colour but keep hand-picked regions`() {
        val active = ActiveColor().withPickedColor(0xFF00897B, editingDark = false, exact = false)
            .withHarmony(RegionHarmony.COMPLEMENTARY)
            .withRegionColor(ThemeRegion.FLOATING, 0xFFFFB300, editingDark = false, exact = false)
        val tabs = active.regions.getValue(ThemeRegion.BOTTOM_TABS)
        assertTrue(!tabs.manual)
        assertNotEquals(active.light, tabs.light)
        assertEquals(active.light, active.regions.getValue(ThemeRegion.QS_TILES).light)

        val recoloured = active.withPickedColor(0xFF6A1B9A, editingDark = false, exact = false)
        assertNotEquals(tabs.light, recoloured.regions.getValue(ThemeRegion.BOTTOM_TABS).light)
        assertEquals(0xFFFFB300, recoloured.regions.getValue(ThemeRegion.FLOATING).light)

        val cleared = recoloured.withoutRegions()
        assertTrue(cleared.regions.isEmpty())
        assertNull(cleared.harmony)
    }
}
