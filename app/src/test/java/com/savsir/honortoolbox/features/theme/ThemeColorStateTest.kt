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
    fun `HonorColorPack classify assigns FAB, QS, tabs, controls and keeps protected SystemUI entries`() {
        assertEquals(HonorColorPack.Group.FLOATING, HonorColorPack.classify("framework-res-hnext", "magic_fab_bg_normal"))
        assertEquals(HonorColorPack.Group.FLOATING, HonorColorPack.classify("com.android.settings", "hwfloatingbutton_pressed"))
        assertEquals(HonorColorPack.Group.QUICK_SETTINGS, HonorColorPack.classify("com.android.systemui", "qs_tile_bg"))
        assertNull(HonorColorPack.classify("com.android.systemui", "notification_card_bg"))
        assertEquals(HonorColorPack.Group.TAB_BAR, HonorColorPack.classify("com.hihonor.filemanager", "magic_bottombar_text_on"))
        assertEquals(HonorColorPack.Group.CONTROLS, HonorColorPack.classify("framework-res-hnext", "accent_magic"))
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
    fun `Group QUICK_SETTINGS uses the light-mode Settings icon colours in both modes`() {
        val spec = ActiveColor().withWallpaperSeed(0xFF904B3C.toInt()).toThemeSpec()
        val expected = HonorColorPack.Group.SETTINGS_ICONS.color(spec, Variant.LIGHT)
        assertEquals(HonorColorPack.qsContentColor(expected), HonorColorPack.qsGlyphColor(spec))
        assertEquals(expected, HonorColorPack.Group.QUICK_SETTINGS.color(spec, Variant.LIGHT))
        assertEquals(expected, HonorColorPack.Group.QUICK_SETTINGS.color(spec, Variant.DARK))
    }

    @Test
    fun `Group CONTROLS dark mode retains readable contrast for white switch thumbs`() {
        val spec = ActiveColor().withWallpaperSeed(0xFF904B3C.toInt()).toThemeSpec()
        val darkSwitchTrack = HonorColorPack.Group.CONTROLS.color(spec, Variant.DARK)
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
    fun `Group SETTINGS_ICONS adapts between light and dark modes with contrasting glyph`() {
        val spec = ActiveColor().withWallpaperSeed(0xFF904B3C.toInt()).toThemeSpec()
        val lightPlate = HonorColorPack.Group.SETTINGS_ICONS.color(spec, Variant.LIGHT)
        val darkPlate = HonorColorPack.Group.SETTINGS_ICONS.color(spec, Variant.DARK)
        assertEquals(spec.color(ThemeRole.SETTINGS_ICON, Variant.LIGHT), lightPlate)
        assertEquals(spec.color(ThemeRole.SETTINGS_ICON, Variant.DARK), darkPlate)
        assertNotEquals(lightPlate, darkPlate)
        assertNotEquals(0xFFFFFFFFL, HonorColorPack.qsContentColor(lightPlate))
        assertNotEquals(0xFFFFFFFFL, HonorColorPack.qsContentColor(darkPlate))
        assertTrue(wcagLum(HonorColorPack.qsContentColor(lightPlate)) > wcagLum(lightPlate))
    }

    @Test
    fun `monetIconTones provides distinct vivid backgrounds for both light and dark`() {
        val tones = WallpaperPalette.monetIconTones(0xFF2B4BC8.toInt())
        assertNotEquals(tones.lightBg, tones.lightVividBg)
        assertNotEquals(tones.darkBg, tones.darkVividBg)
        assertEquals(tones.darkFg, tones.darkVividFg)
    }
}
