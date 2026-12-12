@file:SuppressLint("RestrictedApi")

package com.savsir.honortoolbox.features.theme

import android.annotation.SuppressLint
import androidx.annotation.StringRes
import com.google.android.material.color.utilities.Hct
import com.google.android.material.color.utilities.MaterialDynamicColors
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.str

/**
 * How [RegionPalette.suggest] spreads colours over the [ThemeRegion]s, starting from the main
 * colour: Material You's own secondary/tertiary tones, or hues turned around the colour wheel.
 */
enum class RegionHarmony(val id: String, @StringRes private val labelRes: Int) {
    TONAL("tonal", R.string.region_harmony_tonal),
    ANALOG("analog", R.string.region_harmony_analog),
    COMPLEMENTARY("complementary", R.string.region_harmony_complementary),
    TRIADIC("triadic", R.string.region_harmony_triadic);

    val label: String get() = str(labelRes)

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id }
    }
}

object RegionPalette {

    /** Which of the three suggested colours each region takes: 0 the main colour, 1 and 2 the others. */
    private val SLOTS: Map<ThemeRegion, Int> = mapOf(
        ThemeRegion.QS_TILES to 0,
        ThemeRegion.SETTINGS_ICONS to 0,
        ThemeRegion.SWITCHES to 0,
        ThemeRegion.BUTTONS to 0,
        ThemeRegion.OTHER to 0,
        ThemeRegion.QS_SLIDERS to 1,
        ThemeRegion.PROGRESS to 1,
        ThemeRegion.TOP_TABS to 1,
        ThemeRegion.BOTTOM_TABS to 2,
        ThemeRegion.FLOATING to 2,
        ThemeRegion.TEXT_HIGHLIGHT to 2,
    )

    /**
     * Suggested colours for every region, all with `manual = false`. Slot 0 is the main colour
     * ([light]/[dark]) itself; the other two are Material You's tertiary and secondary tones of
     * [seed] for [RegionHarmony.TONAL], else the main colour's hue turned by the harmony's angles,
     * keeping its chroma and tone so they read alike.
     */
    fun suggest(
        light: Long,
        dark: Long,
        seed: Int,
        style: MonetTheme.Style,
        harmony: RegionHarmony,
    ): Map<ThemeRegion, RegionColor> {
        val slots: List<Pair<Long, Long>> = when (harmony) {
            RegionHarmony.TONAL -> {
                val m = MaterialDynamicColors()
                val ls = WallpaperPalette.schemeFor(seed, false, style)
                val ds = WallpaperPalette.schemeFor(seed, true, style)
                fun pair(pick: (MaterialDynamicColors) -> com.google.android.material.color.utilities.DynamicColor) =
                    argb(pick(m).getArgb(ls)) to argb(pick(m).getArgb(ds))
                listOf(light to dark, pair { it.tertiary() }, pair { it.secondary() })
            }
            RegionHarmony.ANALOG -> rotations(light, dark, 30.0, -30.0)
            RegionHarmony.COMPLEMENTARY -> rotations(light, dark, 180.0, 150.0)
            RegionHarmony.TRIADIC -> rotations(light, dark, 120.0, 240.0)
        }
        return SLOTS.mapValues { (_, slot) -> slots[slot].let { (l, d) -> RegionColor(l, d, manual = false) } }
    }

    private fun rotations(light: Long, dark: Long, vararg degrees: Double): List<Pair<Long, Long>> =
        listOf(light to dark) + degrees.map { turn(light, it) to turn(dark, it) }

    /** [argb] with its HCT hue turned by [degrees]; chroma kept at least 24 so it stays a colour. */
    private fun turn(argb: Long, degrees: Double): Long {
        val hct = Hct.fromInt((argb or 0xFF000000L).toInt())
        val hue = ((hct.hue + degrees) % 360.0 + 360.0) % 360.0
        return argb(Hct.from(hue, hct.chroma.coerceAtLeast(24.0), hct.tone).toInt())
    }

    private fun argb(c: Int): Long = c.toLong() and 0xFFFFFFFFL
}
