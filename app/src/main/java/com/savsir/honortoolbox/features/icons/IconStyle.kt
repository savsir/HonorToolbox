package com.savsir.honortoolbox.features.icons

import android.content.Context
import android.graphics.Matrix
import android.graphics.Path
import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.material3.MaterialShapes
import androidx.core.content.edit
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.rectangle
import androidx.graphics.shapes.toPath
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.features.theme.ActiveColor
import com.savsir.honortoolbox.features.theme.MonetTheme
import com.savsir.honortoolbox.features.theme.WallpaperPalette
import com.savsir.honortoolbox.str

/** Outline of every generated icon. */
enum class IconShape(@StringRes private val labelRes: Int, polygon: () -> RoundedPolygon) {
    SQUIRCLE(R.string.shape_squircle, { RoundedPolygon.rectangle(2f, 2f, rounding = CornerRounding(0.62f, smoothing = 1f)).normalized() }),
    CIRCLE(R.string.shape_circle, { MaterialShapes.Circle }),
    ROUNDED_SQUARE(R.string.shape_rounded_square, { RoundedPolygon.rectangle(2f, 2f, rounding = CornerRounding(0.42f, smoothing = 0.6f)).normalized() }),
    COOKIE_4(R.string.shape_cookie_4, { MaterialShapes.Cookie4Sided }),
    COOKIE_6(R.string.shape_cookie_6, { MaterialShapes.Cookie6Sided }),
    COOKIE_7(R.string.shape_cookie_7, { MaterialShapes.Cookie7Sided }),
    COOKIE_9(R.string.shape_cookie_9, { MaterialShapes.Cookie9Sided }),
    COOKIE_12(R.string.shape_cookie_12, { MaterialShapes.Cookie12Sided }),
    CLOVER_4(R.string.shape_clover_4, { MaterialShapes.Clover4Leaf }),
    CLOVER_8(R.string.shape_clover_8, { MaterialShapes.Clover8Leaf }),
    SUNNY(R.string.shape_sunny, { MaterialShapes.Sunny }),
    VERY_SUNNY(R.string.shape_very_sunny, { MaterialShapes.VerySunny }),
    SOFT_BURST(R.string.shape_soft_burst, { MaterialShapes.SoftBurst }),
    FLOWER(R.string.shape_flower, { MaterialShapes.Flower }),
    PUFFY(R.string.shape_puffy, { MaterialShapes.Puffy }),
    PUFFY_DIAMOND(R.string.shape_puffy_diamond, { MaterialShapes.PuffyDiamond }),
    PENTAGON(R.string.shape_pentagon, { MaterialShapes.Pentagon }),
    GEM(R.string.shape_gem, { MaterialShapes.Gem }),
    ARCH(R.string.shape_arch, { MaterialShapes.Arch }),
    GHOSTISH(R.string.shape_ghostish, { MaterialShapes.Ghostish });

    val label: String get() = str(labelRes)

    val polygon: RoundedPolygon by lazy(polygon)

    /** Normalized width and height fractions in (0..1] for fitting glyphs inside non-square shapes (e.g. PUFFY). */
    val safeSpan: Pair<Float, Float> by lazy {
        val b = this.polygon.calculateBounds()
        val bw = (b[2] - b[0]).coerceAtLeast(1e-4f)
        val bh = (b[3] - b[1]).coerceAtLeast(1e-4f)
        val m = maxOf(bw, bh)
        (bw / m) to (bh / m)
    }

    /** The outline filling a [size]×[size] square, inset by [margin] on every side. */
    fun path(size: Float, margin: Float = 0f): Path {
        val p = polygon.toPath()
        val b = polygon.calculateBounds()
        val inner = size - 2 * margin
        val scale = inner / maxOf(b[2] - b[0], b[3] - b[1])
        val m = Matrix()
        m.setTranslate(-(b[0] + b[2]) / 2f, -(b[1] + b[3]) / 2f)
        m.postScale(scale, scale)
        m.postTranslate(size / 2f, size / 2f)
        p.transform(m)
        return p
    }

    /** The same outline as an SVG document, which MagicOS's launcher reads as `icon_path.svg`. */
    fun svg(size: Int, margin: Float): String {
        val b = polygon.calculateBounds()
        val inner = size - 2 * margin
        val scale = inner / maxOf(b[2] - b[0], b[3] - b[1])
        val cx = (b[0] + b[2]) / 2f
        val cy = (b[1] + b[3]) / 2f
        fun x(v: Float) = "%.2f".format(java.util.Locale.US, (v - cx) * scale + size / 2f)
        fun y(v: Float) = "%.2f".format(java.util.Locale.US, (v - cy) * scale + size / 2f)
        val d = StringBuilder()
        polygon.cubics.forEachIndexed { i, c ->
            if (i == 0) d.append("M ${x(c.anchor0X)} ${y(c.anchor0Y)} ")
            d.append("C ${x(c.control0X)} ${y(c.control0Y)} ${x(c.control1X)} ${y(c.control1Y)} ${x(c.anchor1X)} ${y(c.anchor1Y)} ")
        }
        d.append("Z")
        // Plain pixel sizes and a black fill, as in the icon packs Theme Manager ships.
        return """<svg width="$size" height="$size" viewBox="0 0 $size $size" fill="none" xmlns="http://www.w3.org/2000/svg">
<path d="$d" fill="black" style="fill:black;fill-opacity:1;"/>
</svg>
"""
    }

    companion object {
        fun of(name: String?) = entries.firstOrNull { it.name == name } ?: SQUIRCLE
    }
}

/** Where the two icon colours come from. */
enum class IconPalette(@StringRes private val labelRes: Int) {
    LIGHT(R.string.variant_light_title),
    DARK(R.string.variant_dark_title),
    CUSTOM(R.string.icons_palette_custom);

    val label: String get() = str(labelRes)

    companion object {
        fun of(name: String?) = entries.firstOrNull { it.name == name } ?: LIGHT
    }
}

/** Everything that decides how the generated icons look. Colours are ARGB. */
data class IconStyle(
    val shape: IconShape = IconShape.SQUIRCLE,
    val palette: IconPalette = IconPalette.LIGHT,
    val vivid: Boolean = false,
    val customBackground: Long = 0xFFD8E2FF,
    val customForeground: Long = 0xFF2B4BC8,
    /** Use the app's own themed (monochrome) icon when it has one, as Pixel does. */
    val useAppMonochrome: Boolean = true,
    /** Size of the drawn glyph relative to the icon, for glyphs this app extracts itself. */
    val glyphScale: Float = 1.0f,
    /** Optional Monet seed colour (ARGB); null uses the phone's current system palette. */
    val monetSeed: Int? = null,
    val monetStyle: MonetTheme.Style = MonetTheme.Style.TONAL_SPOT,
) {
    val paletteSummary: String
        get() = if (palette != IconPalette.CUSTOM && vivid) str(R.string.icons_palette_vivid, palette.label) else palette.label

    /** Background and foreground colours (ARGB ints) for this style on this phone. */
    fun colors(context: Context, shared: ActiveColor? = null): Pair<Int, Int> {
        if (palette == IconPalette.CUSTOM) return customBackground.toInt() to customForeground.toInt()
        val (effectiveSeed, effectiveStyle) = when {
            monetSeed != null -> monetSeed to monetStyle
            shared?.hasUserSelection == true -> shared.effectiveSeed() to shared.style
            else -> null to monetStyle
        }
        effectiveSeed?.let { seed ->
            val tones = WallpaperPalette.monetIconTones(seed, effectiveStyle)
            return when {
                palette == IconPalette.LIGHT && !vivid -> tones.lightBg to tones.lightFg
                palette == IconPalette.LIGHT && vivid -> tones.lightVividBg to tones.lightVividFg
                palette == IconPalette.DARK && !vivid -> tones.darkBg to tones.darkFg
                else -> tones.darkVividBg to tones.darkVividFg
            }
        }
        // The Material You palette the system generated (also from a seed this app set).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            fun c(id: Int) = context.getColor(id)
            return when {
                palette == IconPalette.LIGHT && !vivid ->
                    c(android.R.color.system_accent1_100) to c(android.R.color.system_accent1_700)
                palette == IconPalette.LIGHT && vivid ->
                    c(android.R.color.system_accent1_300) to c(android.R.color.system_accent1_900)
                palette == IconPalette.DARK && !vivid ->
                    c(android.R.color.system_neutral2_800) to c(android.R.color.system_accent1_100)
                else ->
                    c(android.R.color.system_accent1_800) to c(android.R.color.system_accent1_100)
            }
        }
        return when {
            palette == IconPalette.LIGHT && !vivid -> 0xFFDCE1FF.toInt() to 0xFF2B4BC8.toInt()
            palette == IconPalette.LIGHT && vivid -> 0xFF9AA8FF.toInt() to 0xFF00105C.toInt()
            palette == IconPalette.DARK && !vivid -> 0xFF2E3038.toInt() to 0xFFDCE1FF.toInt()
            else -> 0xFF1F3388.toInt() to 0xFFDCE1FF.toInt()
        }
    }

    fun save(context: Context) = prefs(context).edit {
        putString("shape", shape.name)
        putString("palette", palette.name)
        putBoolean("vivid", vivid)
        putLong("bg", customBackground)
        putLong("fg", customForeground)
        putBoolean("mono", useAppMonochrome)
        putFloat("scale", glyphScale)
        putInt("scale_ver", SCALE_VERSION)
        if (monetSeed != null) {
            putBoolean("has_monet_seed", true)
            putInt("monet_seed", monetSeed)
        } else {
            putBoolean("has_monet_seed", false)
        }
        putString("monet_style", monetStyle.id)
    }

    companion object {
        const val MIN_GLYPH_SCALE = 0.75f
        const val MAX_GLYPH_SCALE = 1.25f
        private const val SCALE_VERSION = 3

        private fun prefs(context: Context) = context.getSharedPreferences("icons", Context.MODE_PRIVATE)

        fun load(context: Context): IconStyle {
            val p = prefs(context)
            val d = IconStyle()
            val savedScale = p.getFloat("scale", d.glyphScale)
            val scale = if (p.getInt("scale_ver", 1) < SCALE_VERSION) {
                d.glyphScale
            } else {
                savedScale.coerceIn(MIN_GLYPH_SCALE, MAX_GLYPH_SCALE)
            }
            val monetSeed = if (p.getBoolean("has_monet_seed", false)) {
                p.getInt("monet_seed", 0xFF4285F4.toInt())
            } else {
                null
            }
            val monetStyleId = p.getString("monet_style", null)
            val monetStyle = MonetTheme.Style.entries.firstOrNull { it.id == monetStyleId } ?: MonetTheme.Style.TONAL_SPOT
            val rawPalette = p.getString("palette", null)
            val migratedVivid = rawPalette == "VIVID"
            val palette = if (migratedVivid) IconPalette.LIGHT else IconPalette.of(rawPalette)
            val vivid = if (migratedVivid) true else p.getBoolean("vivid", d.vivid)
            return IconStyle(
                shape = IconShape.of(p.getString("shape", null)),
                palette = palette,
                vivid = vivid,
                customBackground = p.getLong("bg", d.customBackground),
                customForeground = p.getLong("fg", d.customForeground),
                useAppMonochrome = p.getBoolean("mono", d.useAppMonochrome),
                glyphScale = scale,
                monetSeed = monetSeed,
                monetStyle = monetStyle,
            )
        }
    }
}
