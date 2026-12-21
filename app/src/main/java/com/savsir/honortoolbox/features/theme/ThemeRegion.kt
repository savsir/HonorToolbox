package com.savsir.honortoolbox.features.theme

import androidx.annotation.StringRes
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.str
import org.json.JSONObject

/** Headings the [ThemeRegion]s are listed under. */
enum class RegionCategory(@StringRes private val labelRes: Int) {
    CONTROL_CENTER(R.string.region_cat_control_center),
    CONTROLS(R.string.region_cat_controls),
    NAVIGATION(R.string.region_cat_navigation),
    SETTINGS(R.string.region_cat_settings),
    TEXT(R.string.region_cat_text);

    val label: String get() = str(labelRes)
}

/**
 * How the Control Center's "on" colours read: [DARK] takes the light-mode tone of the colour (the
 * light-mode Settings icon plate, with pale glyphs), [LIGHT] the plate tone of the light themed
 * icons ([WallpaperPalette.lightIconTone], with deep same-hue glyphs). [variant] is the palette the
 * single-variant regions read from.
 */
enum class ControlCenterTone(val id: String, @StringRes private val labelRes: Int, val variant: Variant) {
    DARK("dark", R.string.cc_tone_dark, Variant.LIGHT),
    LIGHT("light", R.string.cc_tone_light, Variant.DARK);

    val label: String get() = str(labelRes)

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id }
    }
}

/**
 * A part of the system UI that can take its own colour in the Honor colour theme
 * ([HonorColorPack]), like Theme Park's per-area colours. Without an entry in
 * [ThemeSpec.regions] a region follows [fallbackRole].
 *
 * [singleVariant] regions live in the Control Center, which mixes day and night resources on dark
 * frosted glass even in light mode, so both modes share one colour: the dark or the light tone,
 * as [ThemeSpec.controlCenterTone] says.
 * [whiteContentContrast] is set for regions drawn with fixed white glyphs (FABs): their colour
 * is darkened, hue kept, until white reads on it.
 */
enum class ThemeRegion(
    val id: String,
    val category: RegionCategory,
    @StringRes private val labelRes: Int,
    @StringRes private val descriptionRes: Int,
    val fallbackRole: ThemeRole,
    val singleVariant: Boolean = false,
    val whiteContentContrast: Double? = null,
) {
    QS_TILES("qsTiles", RegionCategory.CONTROL_CENTER, R.string.region_qs_tiles, R.string.region_qs_tiles_desc, ThemeRole.SETTINGS_ICON, singleVariant = true),
    QS_SLIDERS("qsSliders", RegionCategory.CONTROL_CENTER, R.string.region_qs_sliders, R.string.region_qs_sliders_desc, ThemeRole.SETTINGS_ICON, singleVariant = true),
    SWITCHES("switches", RegionCategory.CONTROLS, R.string.region_switches, R.string.region_switches_desc, ThemeRole.SETTINGS_ICON),
    PROGRESS("progress", RegionCategory.CONTROLS, R.string.region_progress, R.string.region_progress_desc, ThemeRole.ACCENT),
    BOTTOM_TABS("bottomTabs", RegionCategory.NAVIGATION, R.string.region_bottom_tabs, R.string.region_bottom_tabs_desc, ThemeRole.ACCENT),
    TOP_TABS("topTabs", RegionCategory.NAVIGATION, R.string.region_top_tabs, R.string.region_top_tabs_desc, ThemeRole.ACCENT),
    FLOATING("floating", RegionCategory.NAVIGATION, R.string.role_floating, R.string.region_floating_desc, ThemeRole.FLOATING, whiteContentContrast = 3.2),
    SETTINGS_ICONS("settingsIcons", RegionCategory.SETTINGS, R.string.role_settings_icon, R.string.region_settings_icons_desc, ThemeRole.SETTINGS_ICON),
    BUTTONS("buttons", RegionCategory.TEXT, R.string.region_buttons, R.string.region_buttons_desc, ThemeRole.ACCENT),
    TEXT_HIGHLIGHT("textHighlight", RegionCategory.TEXT, R.string.region_text, R.string.region_text_desc, ThemeRole.ACCENT),
    OTHER("other", RegionCategory.TEXT, R.string.region_other, R.string.region_other_desc, ThemeRole.ACCENT);

    val label: String get() = str(labelRes)
    val description: String get() = str(descriptionRes)

    /**
     * The colour chosen for this region in [variant], before any contrast fix: the user's or
     * suggested colour, else [fallbackRole]. Unset Quick Settings tiles follow the Settings icon
     * plate of the [ControlCenterTone]'s mode in both modes, and unset sliders follow the tiles. On
     * the light tone anything but a hand-picked colour is brought to the light themed icons' plate
     * tone, so the tiles match the app icons. Unset switches follow the Settings icon plate of each
     * mode, so their knob (painted in the icons' glyph colour) reads like a Material You switch.
     */
    fun baseColor(theme: ThemeSpec, variant: Variant): Long {
        val v = if (singleVariant) theme.controlCenterTone.variant else variant
        // Switches only keep a hand-picked colour: themes saved with an older harmony suggestion
        // for them fall back to the Settings icon plate too
        theme.regions[this]?.takeIf { it.manual || this != SWITCHES }?.let {
            return if (singleVariant && !it.manual) theme.controlCenterColor(it.get(v)) else it.get(v)
        }
        return when (this) {
            QS_TILES -> theme.controlCenterColor(SETTINGS_ICONS.baseColor(theme, v))
            QS_SLIDERS -> QS_TILES.baseColor(theme, v)
            SWITCHES -> SETTINGS_ICONS.baseColor(theme, v)
            else -> theme.color(fallbackRole, v)
        }
    }

    /** [argb], read from the [ControlCenterTone]'s palette, as the Control Center shows it. */
    private fun ThemeSpec.controlCenterColor(argb: Long): Long =
        if (controlCenterTone == ControlCenterTone.LIGHT) WallpaperPalette.lightIconTone(argb) else argb

    /**
     * Glyph colour of the light themed icons for this Control Center region, or null when the
     * region does not wear their plate: on the dark [ControlCenterTone] or with a hand-picked colour.
     */
    fun lightIconGlyph(theme: ThemeSpec): Long? = lightIconSource(theme)?.let(WallpaperPalette::lightIconGlyphTone)

    /** The night colour [baseColor] makes the light icon plate from; the plate itself has lost chroma. */
    private fun lightIconSource(theme: ThemeSpec): Long? {
        if (theme.controlCenterTone != ControlCenterTone.LIGHT) return null
        theme.regions[this]?.let { return if (it.manual) null else it.dark }
        return when (this) {
            QS_TILES -> SETTINGS_ICONS.baseColor(theme, Variant.DARK)
            QS_SLIDERS -> QS_TILES.lightIconSource(theme)
            else -> null
        }
    }

    /** The colour this region is written with in [variant]. */
    fun color(theme: ThemeSpec, variant: Variant): Long {
        val base = baseColor(theme, variant)
        return whiteContentContrast?.let { HonorColorPack.darkForWhite(base, it) } ?: base
    }

    companion object {
        fun of(id: String) = entries.firstOrNull { it.id == id }

        fun toJson(regions: Map<ThemeRegion, RegionColor>): JSONObject = JSONObject().apply {
            regions.forEach { (region, c) ->
                put(
                    region.id,
                    JSONObject()
                        .put("light", ThemeSpec.toHex(c.light))
                        .put("dark", ThemeSpec.toHex(c.dark))
                        .put("manual", c.manual),
                )
            }
        }

        fun fromJson(o: JSONObject?): Map<ThemeRegion, RegionColor> {
            if (o == null) return emptyMap()
            return o.keys().asSequence().mapNotNull { k ->
                val region = of(k) ?: return@mapNotNull null
                val c = o.optJSONObject(k) ?: return@mapNotNull null
                val light = ThemeSpec.parseHex(c.optString("light")) ?: return@mapNotNull null
                val dark = ThemeSpec.parseHex(c.optString("dark")) ?: light
                region to RegionColor(light, dark, c.optBoolean("manual", true))
            }.toMap()
        }
    }
}

/**
 * A region's own colour pair. [manual] is a colour the user picked; otherwise it came from a
 * [RegionHarmony] suggestion and follows the main colour when that changes.
 */
data class RegionColor(val light: Long, val dark: Long, val manual: Boolean) {
    fun get(variant: Variant): Long = if (variant == Variant.DARK) dark else light
}
