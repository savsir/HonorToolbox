@file:SuppressLint("RestrictedApi")

package com.savsir.honortoolbox.features.theme

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.os.Process
import com.google.android.material.color.utilities.Hct
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.features.icons.IconPack
import com.savsir.honortoolbox.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipOutputStream

/**
 * Builds a MagicOS colour theme (.hnt) from a [ThemeSpec], for Honor's own apps, which ignore
 * Monet and runtime overlays and take their colours from the theme Theme Manager applied.
 *
 * The colour names come from `assets/hnt_colors.json`, made by `tools/extract_hnt_colors.py` from
 * a theme known to recolour the system blue (Sand). Layout of the result:
 * - `description.xml` (`<HnTheme>`) and `preview/` with the gallery [HonorPackPreviews] draws;
 *   the `preview/` directory entry itself is required.
 * - One nested zip per package (plus `framework-res`, `framework-res-hnext`, `stock`) holding
 *   `theme.xml`, `night/theme.xml` and, for MagicUI kit colours inside that app,
 *   `framework-res-hnext/theme.xml` and its `night/` twin: `<resources><color name=…>`, by
 *   resource name. Files under `night/` get the dark variant.
 * - Settings icons: the list icons as images, plate in the theme colour (a gradient or flat, see
 *   [IconPlate]) with a pale or deep glyph, painted from the masks in `assets/hnt_icons/` (made by
 *   `tools/extract_hnt_icons.py` from the stock apps' own icons) and written under every drawable
 *   name and folder `hnt_icons.json` lists. Icons it does not name still follow: their plate
 *   colours are set by name in [SETTINGS_ICON_COLORS].
 * - Blue the template theme missed: colours in [EXTRA_COLORS], tab animations in [BLANK_TAB_ANIMS].
 * - Each colour goes to a [ThemeRegion] ([classify]) and takes that region's colour.
 * - `wallpaper/` with the user's current wallpaper as [WALLPAPER_FILES]. Applied as a whole theme,
 *   MagicOS reads the home wallpaper from the theme (the dark-mode one on every switch to dark),
 *   so without it the wallpaper falls back to the stock one and can't be kept.
 * - `lockscreen/clock/keyguard_clock_style.json`: the chosen [LockClock]'s asset, with [fillClockJson]
 *   placeholders filled; [LockClock.font], when set, beside it as [clockFontFile].
 * - [STATUS_ICONS_MODULE]: the [StatusBarIcons] asset, as is; left out for [StatusBarIcons.ORIGINAL].
 * - [FONT_ZIP_PATH]: the [ThemeFont], left out (folder and all) for [ThemeFont.ORIGINAL].
 * - `icons` and `com.hihonor.android.launcher` when an icon bundle is supplied, or an empty
 *   `icons/` directory entry plus `<icon-show>false</icon-show>` when none is set so Theme
 *   Manager accepts the package without touching the user's current icons.
 */
object HonorColorPack {

    /** The name a theme gets when the user keeps the suggested one; its file is [FILE_NAME]. */
    const val DEFAULT_TITLE = "HonorToolbox Colors"
    private const val FILE_NAME = "HonorToolbox_Colors.hnt"
    const val MAX_TITLE_LENGTH = 40

    /**
     * The file a theme named [title] is written to, so each name is its own theme in Theme Manager
     * and building under the same name again replaces it. Characters other than letters and digits
     * become `_` (the name goes through the shell); the CRC of the full name keeps names that only
     * differ in those characters apart. [DEFAULT_TITLE] keeps the file earlier versions wrote.
     */
    fun fileNameFor(title: String): String {
        if (title == DEFAULT_TITLE) return FILE_NAME
        val safe = title.map { if (it.isLetterOrDigit()) it else '_' }.joinToString("").take(32).trim('_')
        val crc = CRC32().apply { update(title.toByteArray()) }.value
        return "HonorToolbox_${safe}_%08x.hnt".format(crc)
    }
    internal const val CLOCK_STYLE_ZIP_PATH = "lockscreen/clock/keyguard_clock_style.json"

    /** Where the clock layout and a [LockClock.font] go in the theme; unpacked under `/data/themes/<user>/`. */
    private const val CLOCK_DIR = "lockscreen/clock/"

    /** A [LockClock.font]'s file name in [CLOCK_DIR] for [tag] ([clockTag]). */
    internal fun clockFontFile(tag: String, style: ClockStyle = ClockStyle.METRO) =
        "HonorToolbox${style.id.replaceFirstChar { it.uppercaseChar() }}_$tag.ttf"

    /** `UserHandle.PER_USER_RANGE`: an app uid divided by it is the user id. */
    private const val PER_USER_RANGE = 100_000

    /**
     * The system font. Theme Manager looks for this name whatever the font is, checks the file
     * ([fontProblem]) and applies it with the theme.
     */
    internal const val FONT_ZIP_PATH = "fonts/DroidSansChinese.ttf"

    /** The theme module SystemUI's status bar icons come from. */
    internal const val STATUS_ICONS_MODULE = "com.android.systemui.status"

    /** Where MagicOS looks for the home wallpaper of the applied theme: light mode, then dark mode. */
    private val WALLPAPER_FILES = listOf("wallpaper/home_wallpaper_0.jpg", "wallpaper/home_dark_wallpaper_0.jpg")

    /**
     * Every region. Page, card and bar backgrounds are never themed: apps' glass bars, the gradient
     * under them and the search bar take their tint from `magic_toolbar_bg`, and users want stock
     * backgrounds (Dark_Olive-style surface colours in `framework-res-hnext` still tinted them).
     */
    val ALL_REGIONS: Set<ThemeRegion> = ThemeRegion.entries.toSet()

    /** Modules whose colours all belong to the quick settings / control center. */
    private val QS_MODULES = setOf("com.android.systemui", "com.hihonor.controlcenter", "com.hihonor.desktop.systemui")

    /**
     * Left as they are in the system UI: notification and card backgrounds and the palette they
     * are drawn from, which turned lock screen notifications the theme colour.
     */
    private val SYSTEM_UI_KEEP = listOf(
        "notification", "listcard", "launchercard", "capsule", "cust_default_monet", "magic_color_1", "magic_color_2",
    )

    private const val SYSTEM_UI = "com.android.systemui"

    /**
     * MagicUI kit colours that are neutral text in stock (black/white titles, toolbar text and the
     * toolbar's overflow icon, unselected tab titles), which the template theme happened to tint.
     * They are never recoloured: an accent there paints whole titles and the "more" icon.
     */
    private val NEUTRAL_KEEP = setOf(
        "magic_appbar_title", "magic_appbar_title_dark", "magic_appbar_title_translucent",
        "magic_toolbar_text", "magic_toolbar_text_dark", "magic_toolbar_text_translucent",
        "action_bar_title_magic", "action_bar_title_magic_dark", "hwtoolbar_title_magic_emphasize",
        "magic_color_text_primary",
        "sub_tab_title_magic", "sub_tab_title_magic_dark", "sub_tab_title_magic_emphasize",
        "sub_tab_title_normal_magic_dark", "sub_tab_title_normal_magic_emphasize",
        "sub_tab_title_normal_pressed_magic_dark", "sub_tab_title_normal_pressed_magic_emphasize",
        "btn_text_color_normal_magic_dark", "btn_text_color_disabled_normal_magic_dark",
    )

    /**
     * Colours apps read in day and night mode alike: the stock app has one value with no night
     * variant, so the theme engine never consults the night file for them. Stock picks a mid tone
     * (`#005EFF`) that reads on both the light and the dark glass bar, so they get the region's
     * colour at [SHARED_TONE] in every file (the Phone app's selected bottom tab).
     */
    private val MODE_SHARED = setOf("hwbottomnavigationview_item_content_select_color")
    private const val SHARED_TONE = 58.0

    /** [argb]'s hue and chroma at [SHARED_TONE]. */
    private fun sharedTone(argb: Long): Long {
        val hct = Hct.fromInt((argb or 0xFF000000L).toInt())
        return Hct.from(hct.hue, hct.chroma, SHARED_TONE).toInt().toLong() and 0xFFFFFFFFL
    }

    /**
     * The palette a colour is written from. MagicUI names ending in `_dark` are the tone for dark
     * surfaces and night mode (stock: the light blue), and apps read them from the day file too.
     * Names ending in `_translucent` paint the liquid-glass bars (e.g. the Phone app's bottom tabs)
     * and have one stock value for both modes, a light tone (white, light blue) that reads on the
     * glass, so the night file is never consulted for them. Both take the dark (light-toned)
     * palette in every file; the rest follow the file they are in.
     */
    internal fun variantFor(name: String, fileVariant: Variant): Variant {
        val n = name.lowercase()
        return if (n.endsWith("_dark") || n.endsWith("_translucent")) Variant.DARK else fileVariant
    }

    /**
     * The name that carries the kit colour [name] in apps built with the newer MagicUI kit (Gallery,
     * Calendar, Honor ID), or null when [name] is not a kit colour. On Android 17 those apps declare
     * the colour as a selector (`res/color-v37/<name>.xml`) around `<name>_internal`. The theme
     * engine ignores the selector's own name but themes the plain colour inside it, so without this
     * name the app stays blue (the Gallery's selected bottom tab). Apps with the older kit have no
     * such colour and skip it.
     */
    internal fun kitInternalName(name: String): String? =
        if (name.startsWith("magic_") || name in KIT_WRAPPED) "${name}_internal" else null

    /** Colours the newer kit wraps besides its `magic_` ones, see [kitInternalName]. */
    private val KIT_WRAPPED = setOf(
        "hwbottomnavigationview_item_content_select_color",
        "hwbottomnavigationview_item_content_select_color_dark",
        "hnsnackbar_btn_color",
    )

    /** The app's own colour files, as opposed to the MagicUI kit ones under `framework-res-hnext/`. */
    private val MAIN_FILES = setOf("theme.xml", "night/theme.xml")

    /**
     * Icon inside an "on" quick settings tile circle, tinted via [qsGlyphColor]. SystemUI picks the
     * name per tile (`HnQsColorConfig`): most take `color1`; mobile data, eye comfort and battery
     * saver `color4` (stock green); sound `color8` (red); flashlight and airplane mode `color11`
     * (yellow); dark mode `black`.
     */
    private val QS_ON_ICONS = listOf(
        "qs_tile_tint_on",
        "qs_tile_tint_on_color1",
        "qs_tile_tint_on_color4",
        "qs_tile_tint_on_color8",
        "qs_tile_tint_on_color11",
        "qs_tile_tint_on_black",
    )

    /**
     * Fill of the Control Center's brightness and volume sliders (`hncentralslider_progress_color`,
     * a selector over `hnnotification_brightness_slider_color` at `central_slider_process_alpha`
     * 0.95, stock #FAFAFA). The selector is overridden by its own name, so they take the "on" tile
     * colour like the tiles.
     */
    private val QS_SLIDER_FILLS = listOf(
        "hncentralslider_progress_color",
        "hnnotification_brightness_slider_color",
    )
    private const val QS_SLIDER_FILL_ALPHA = "F2"

    /**
     * Icons sitting on the slider fill: volume (stock `qs_tile_tint_on_color1`, which the template
     * set to the tile colour itself, so it vanished on a white fill) and brightness (stock yellow
     * `qs_tile_tint_on_color11`). Tinted via [qsGlyphColor] like an "on" tile's glyph.
     */
    private val QS_SLIDER_ICONS = listOf(
        "hncontroller_volume_icon_color",
        "hncontroller_brightness_icon_color",
    )

    /**
     * Do Not Disturb / focus mode glyph colours, picked per mode from `ZenModeInteractor.ICON_COLOR`
     * (MagicUI kit, `framework-res-hnext`). Written only to SystemUI's own kit file so the mode
     * colour picker in Settings keeps its colours; tinted via [qsGlyphColor].
     */
    private val ZEN_ICON_COLORS = listOf(
        "gray", "blue", "purple", "light_blue", "light_green", "pink", "orange", "orange_yellow", "yellow", "green",
    ).map { "zen_mode_icon_color_$it" }

    /**
     * Inactive row icon of the volume panel without transparent (glass) mode
     * (`HnVolumePanelDialog.mInactiveTint`): the selector `volume_dialog_icon_color` over stock
     * black `icon_volume_dialog_color`, tinted via [volumePanelGlyph].
     *
     * Since MagicOS 11.0.0.139 only streams without a colour of their own ([STREAM_ICONS])
     * take it. Not themable for those: with transparent mode on, the colour is written in code
     * (`TransparentModeConst.getVolumeIconColor`, #F2F2F2 fading to #8C8C8C as the fill covers it)
     * and laid over the icon with `setImageTintList`, so neither a colour name nor an image
     * reaches it. That grey is meant for the stock near-white fill, hence [volumePanelFill].
     */
    private val VOLUME_PANEL_ICONS = listOf("volume_dialog_icon_color", "icon_volume_dialog_color")

    /**
     * Per-stream icon colours of the volume panel (`StreamIconColorProvider`), read by name in
     * transparent mode too; stock gives each stream its own, here all take [volumePanelGlyph]. Ring,
     * alarm and voice are also read by the Control Center's volume slider (`QsVolumeContainer`). The
     * code names white `icon_notification_vibrate_color` for zero volume, silent and vibrate; it is
     * left alone, though a muted notification row was seen in its stream colour on the phone.
     */
    private val STREAM_ICONS = listOf(
        "icon_music_color",
        "icon_ring_color",
        "icon_alarm_color",
        "icon_notification_color",
        "icon_voice_color",
        "icon_voice_bluetooth_color",
        "icon_voice_tts_color",
        "icon_voice_accessibility_color",
    )

    /** Rough stand-in for the panel's dark glass track, whose real colour follows what is behind it. */
    private const val VOLUME_TRACK_GLASS = 0xFF404040L

    /** Volume panel colour named `volume_image_color`, kept in step with [volumePanelFill]. */
    private const val VOLUME_PANEL_FILL = "volume_image_color"

    /**
     * The volume panel's slider fill: a shape in `hncentralslider_progress_color`, the colour the
     * Control Center sliders share, scaled by the `hncentralslider_volume_track*` layer lists the
     * volume dialogs and the brightness dialog use. Replaced by a [volumePanelFill] PNG so only
     * those take the pastel. The layer centres it vertically at its own size, so the PNG is larger
     * than any slider and the slider's rounded clip trims it.
     */
    private const val VOLUME_FILL_DRAWABLE = "fg_volume_hncentralslider"
    private const val VOLUME_FILL_PX = 1080

    private val SYSTEM_UI_HNEXT_FILES = setOf("framework-res-hnext/theme.xml", "night/framework-res-hnext/theme.xml")

    /** Text sitting on dark frosted glass cards (Wi-Fi/BT large tiles, media player): always white. */
    private val QS_GLASS_TEXT = listOf(
        "qs_tint_on_textcolor",
        "qs_large_tile_text_color",
    )

    /**
     * Glyph colour on an "on" Quick Settings tile (and the focus mode icons): pale on
     * [ControlCenterTone.DARK], the matching themed icons' glyph colour on the others. A hand-picked
     * tile colour gets a glyph that reads on it.
     */
    fun qsGlyphColor(theme: ThemeSpec): Long = controlCenterGlyph(theme, ThemeRegion.QS_TILES)

    /** Icon colour on the Control Center slider fill. */
    fun sliderGlyphColor(theme: ThemeSpec): Long = controlCenterGlyph(theme, ThemeRegion.QS_SLIDERS)

    /**
     * Icon colour of the volume panel, one for every stream: a mid tone readable on
     * [volumePanelFill], on the Control Center slider's fill and, at a low level, on the bare track.
     */
    private fun volumePanelGlyph(theme: ThemeSpec): Long = toneReadableOn(
        theme, volumePanelFill(theme), ThemeRegion.QS_SLIDERS.color(theme, Variant.LIGHT), VOLUME_TRACK_GLASS,
    )

    /** The slider colour's hue at the HCT tone whose lowest contrast against [backgrounds] is highest. */
    private fun toneReadableOn(theme: ThemeSpec, vararg backgrounds: Long): Long {
        val hct = Hct.fromInt((ThemeRegion.QS_SLIDERS.color(theme, Variant.LIGHT) or 0xFF000000L).toInt())
        val lums = backgrounds.map { luminance(it) }
        return (10..98 step 2)
            .map { Hct.from(hct.hue, hct.chroma.coerceAtMost(48.0), it.toDouble()).toInt().toLong() and 0xFFFFFFFFL }
            .maxBy { c ->
                val lum = luminance(c)
                lums.minOf { (maxOf(lum, it) + 0.05) / (minOf(lum, it) + 0.05) }
            }
    }

    private fun controlCenterGlyph(theme: ThemeSpec, region: ThemeRegion): Long =
        region.iconGlyph(theme) ?: qsContentColor(region.color(theme, Variant.LIGHT))

    /**
     * Fill of the volume panel's slider: a pastel (HCT tone 90) of the slider colour, whatever the
     * [ControlCenterTone]. In transparent mode the panel's icons take a fixed white-to-grey colour
     * made for the stock #FAFAFA fill, which looked faded and out of place on a deep fill.
     */
    fun volumePanelFill(theme: ThemeSpec): Long {
        val hct = Hct.fromInt((ThemeRegion.QS_SLIDERS.color(theme, Variant.LIGHT) or 0xFF000000L).toInt())
        return Hct.from(hct.hue, hct.chroma.coerceAtMost(36.0), 90.0).toInt().toLong() and 0xFFFFFFFFL
    }

    /**
     * The three tones of a [ClockStyle.METRO] digit, lightest first: the theme accent's hue at HCT
     * tones 90, 75 and 55, like the wallpaper shades of Pixel's Metro clock. Chroma is capped so a
     * loud accent still reads as one soft family.
     */
    fun metroTones(theme: ThemeSpec): List<Long> {
        val hct = Hct.fromInt((theme.color(ThemeRole.ACCENT, Variant.LIGHT) or 0xFF000000L).toInt())
        return listOf(90.0 to 24.0, 75.0 to 36.0, 55.0 to 40.0).map { (tone, maxChroma) ->
            Hct.from(hct.hue, hct.chroma.coerceAtMost(maxChroma), tone).toInt().toLong() and 0xFFFFFFFFL
        }
    }

    /**
     * The colours a [style]'s font layers are painted with, all from the theme accent: [metroTones]
     * for [ClockStyle.METRO], one light tone for a one-layer style. A two-layer style has two for
     * the hour, then two for the minute: the same pair, swapped between the rows. It is a light
     * and a deeper tone for [ClockStyle.OVERLAP], a dark and a light one for [ClockStyle.BUBBLE].
     */
    fun clockTones(theme: ThemeSpec, style: ClockStyle): List<Long> {
        val accent = Hct.fromInt((theme.color(ThemeRole.ACCENT, Variant.LIGHT) or 0xFF000000L).toInt())
        fun tone(tone: Double, maxChroma: Double) =
            Hct.from(accent.hue, accent.chroma.coerceAtMost(maxChroma), tone).toInt().toLong() and 0xFFFFFFFFL
        return when {
            style == ClockStyle.OVERLAP -> {
                val light = tone(95.0, 14.0)
                val deep = tone(80.0, 40.0)
                listOf(light, deep, deep, light)
            }
            style == ClockStyle.BUBBLE -> {
                val dark = tone(40.0, 48.0)
                val light = tone(90.0, 24.0)
                listOf(dark, light, light, dark)
            }
            style.isPixel -> listOf(tone(90.0, 24.0))
            else -> metroTones(theme)
        }
    }

    /**
     * A short id of what a clock draws: its [font] bytes, [tones], and the [clock]'s alignment,
     * size, style (for [ClockStyle.isPixel]) and grid mode (`"grid:4,2:v5"` for [LockClock.isGrid42] to invalidate any cached
     * `"5,4"` or earlier `"4,2"` style). SystemUI keeps the widgets of a clock style it has built, keyed by style
     * name, and the font by file path: applying a theme with the same names but a new font, new
     * tones or a new placement only resizes the old digits. So the style name and the font file
     * both carry this id, and change whenever the look does.
     */
    internal fun clockTag(font: ByteArray?, tones: List<Long>, clock: LockClock = LockClock.DEFAULT): String {
        val crc = CRC32()
        font?.let(crc::update)
        tones.forEach { crc.update(it.toString(16).toByteArray()) }
        // Centred and medium hash as before, so those clocks keep their tag
        clock.effectiveAlign.takeIf { it != ClockAlign.CENTER }?.let { crc.update(it.id.toByteArray()) }
        clock.effectiveSize.takeIf { it != ClockSize.MEDIUM }?.let { crc.update("size:${it.id}".toByteArray()) }
        if (clock.style.isPixel) crc.update("style:${clock.style.id}".toByteArray())
        if (clock.isGrid42) crc.update("grid:4,2:v5".toByteArray())
        return "%08x".format(crc.value)
    }

    /**
     * [json] (a clock style asset) with its placeholders filled: `@TONE0@`, `@TONE1@`… by [tones]
     * as `#RRGGBB`, `@STYLE@` by the style's id, `@TAG@` (the style name's end) by [tag], `@FONT_FILE@` by [clockFontFile] and
     * `@FONT_PATH@` by where that file lands for [userId]; SystemUI opens that path itself
     * (`pathFlag` `product_fonts`). `@ALIGN@`, `@X_COORD@` and `@MARGIN_X@` place the [clock]
     * ([LockClock.isGrid42] uses `"4,2"` positioning via [ClockAlign.grid42X] with zero side
     * margin); `@FONT_SIZE@`, `@ROW@`, `@GRID@`, `@WHOLE_GRID@` and `@BATTERY_TOP@` size it ([LockClock.metrics]).
     * Assets without placeholders come back unchanged.
     */
    internal fun fillClockJson(json: String, tones: List<Long>, tag: String, userId: Int, clock: LockClock): String {
        val fontFile = clockFontFile(tag, clock.style)
        val align = clock.effectiveAlign
        val m = clock.metrics
        val isGrid42 = clock.isGrid42
        var out = json
            .replace("@ALIGN@", align.gravity)
            .replace("@X_COORD@", (if (isGrid42) align.grid42X else 0).toString())
            .replace("@MARGIN_X@", (if (isGrid42) 0 else align.marginDp).toString())
            .replace("@FONT_SIZE@", m.fontSp.toString())
            .replace("@ROW@", m.rowDp.toString())
            .replace("@BATTERY_TOP@", m.batteryTopDp.toString())
            .replace("@WHOLE_GRID@", (m.gridRows + 1.648).toBigDecimal().stripTrailingZeros().toPlainString())
            .replace("@GRID@", m.gridRows.toString())
            .replace("@FONT_PATH@", "/data/themes/$userId/$CLOCK_DIR$fontFile")
            .replace("@FONT_FILE@", fontFile)
            .replace("@STYLE@", clock.style.id)
            .replace("@TAG@", tag)
        tones.forEachIndexed { i, argb -> out = out.replace("@TONE$i@", "#%06X".format(argb and 0xFFFFFF)) }
        return out
    }

    /**
     * Foreground colour (icon glyph and text) on a plate painted [tileBg]: a Quick Settings "on"
     * tile or a Settings list icon. Like Pixel's Material You icons it is a same-hue Monet tone,
     * never plain white or black: dark plates get a pale primaryContainer-like tone (HCT tone 95,
     * raised until it reads at 4.5:1), light/pastel plates a deep onPrimary-like tone (tone 12).
     */
    fun qsContentColor(tileBg: Long): Long {
        val c = tileBg or 0xFF000000L
        val hct = Hct.fromInt(c.toInt())
        val chroma = hct.chroma.coerceAtMost(36.0)
        if (luminance(c) > 0.20) {
            return Hct.from(hct.hue, hct.chroma.coerceAtMost(48.0), 12.0).toInt().toLong() and 0xFFFFFFFFL
        }
        val bgLum = luminance(c)
        for (tone in listOf(95.0, 97.0)) {
            val fg = Hct.from(hct.hue, chroma, tone).toInt().toLong() and 0xFFFFFFFFL
            if ((luminance(fg) + 0.05) / (bgLum + 0.05) >= 4.5) return fg
        }
        return Hct.from(hct.hue, chroma.coerceAtMost(8.0), 99.0).toInt().toLong() and 0xFFFFFFFFL
    }

    /** How far the top of a gradient icon plate goes towards white, about as far as stock's. */
    private const val PLATE_LIGHTEN = 0.3

    /**
     * Top and bottom colour of a Settings icon plate: [plate] at the bottom and, on
     * [IconPlate.GRADIENT], a lighter one at the top, held back where the glyph would drop below 3:1.
     */
    internal fun iconPlateColors(plate: Long, style: IconPlate): Pair<Long, Long> {
        if (style == IconPlate.FLAT) return plate to plate
        val glyphLum = luminance(qsContentColor(plate))
        val top = generateSequence(PLATE_LIGHTEN) { it - 0.05 }.takeWhile { it > 0.01 }
            .map { blend(plate, 0xFFFFFFFF, it) }
            .firstOrNull {
                val lum = luminance(it)
                (maxOf(lum, glyphLum) + 0.05) / (minOf(lum, glyphLum) + 0.05) >= 3.0
            }
        return (top ?: plate) to plate
    }

    private enum class Shade { LIGHTER, BASE }

    /**
     * Plate colours of the Settings list icons (MagicOS 11), read from the apps' drawables: in
     * Settings a gradient per colour family (`gradient_<family>_start` → `_end`), in System
     * Manager solid palette colours. The template theme set only the blue family, so only some
     * icons followed it.
     */
    private val SETTINGS_ICON_COLORS: Map<String, Map<String, Shade>> = mapOf(
        "com.android.settings" to listOf("blue", "cyan", "gray", "green", "orange", "orange_red", "purple", "sky_blue")
            .flatMap { listOf("gradient_${it}_start" to Shade.LIGHTER, "gradient_${it}_end" to Shade.BASE) }.toMap(),
        "com.hihonor.systemmanager" to mapOf(
            "magic_color_4" to Shade.BASE, "magic_color_9" to Shade.BASE, "custom_color_8C93B0" to Shade.BASE,
        ),
    )

    /**
     * A colour the template lacks, with its alpha in the light and the night file. [variant], when
     * set, is the region tone written to both files.
     */
    private class ExtraColor(val name: String, val region: ThemeRegion, val alpha: String = "", val variant: Variant? = null)

    /**
     * Colours the template theme left blue, so they are not in `hnt_colors.json`, read from the
     * apps: the Themes app's selected tab icons (`ic_tabbar_*_on`), and the highlighted text
     * (connected network or device, section titles) of the Wi-Fi and Bluetooth lists opened from
     * the Control Center: `hnnotification_accent_trans_mode` in Settings, which draws them, and
     * `dialog_list_item_chosen_color_trans_mode` in SystemUI (both stock #8FB6FF). They sit on dark
     * frosted glass in both modes, so they take the night (pastel) tone of the text colour.
     *
     * Not themable: the Clock's big "+" (`float_add`) is an `HnTransRelativeLayout` whose glass
     * colour the app writes in code (`BlurParam.setColors`, #2771FF light, #3D7FFF night), so no
     * colour name reaches it.
     */
    private val EXTRA_COLORS: Map<String, List<ExtraColor>> = mapOf(
        "com.hihonor.android.thememanager" to listOf(ExtraColor("bottom_nav_icon_color", ThemeRegion.BOTTOM_TABS)),
        "com.android.settings" to listOf(
            ExtraColor("hnnotification_accent_trans_mode", ThemeRegion.TEXT_HIGHLIGHT, variant = Variant.DARK),
        ),
        SYSTEM_UI to listOf(
            ExtraColor("dialog_list_item_chosen_color_trans_mode", ThemeRegion.TEXT_HIGHLIGHT, variant = Variant.DARK),
        ),
    )

    /**
     * Tab icons whose selection animation is a vector with the blue written in (`#256FFF`), not a
     * colour resource, given to `HwBottomNavigationView.setSvgAnimResource`: Files' `_local` set
     * and Docs' (Office launcher). An empty image in their place is not an
     * AnimatedVectorDrawable, so the bar skips the animation and keeps its static icon, tinted
     * with the (themed) active colour. Game Center's tab icons come from its server and can't be
     * themed.
     */
    private val BLANK_TAB_ANIMS: Map<String, List<String>> = mapOf(
        "com.hihonor.filemanager" to listOf(
            "anim_icsvg_hnfiles_new_time_filled_local", "anim_icsvg_hnfiles_new_folder_filled_local",
            "anim_icsvg_hnfiles_time_filled_local", "anim_icsvg_hnfiles_folder_filled_local",
            "anim_icsvg_hnfiles_file_filled_local", "anim_icsvg_hncontact_new_star_filled",
        ),
        "com.hihonor.hnofficelauncher" to listOf("anim_bottom_myfile", "anim_bottom_recently"),
    )

    /**
     * The uikit switch knob drawables [switchThumbs] replaces: the knob itself and the selector
     * the switch style names as its thumb (the engine may only theme the drawable a view asks for,
     * not one nested in a selector), and the knob's 20dp size at xxhdpi.
     */
    private val THUMB_DRAWABLES = listOf("hwswitch_thumb", "hwswitch_selector_inner_magic")
    private const val THUMB_PX = 60

    /** `hnswitch_thumb_outline` in the light and the night resources. */
    private const val THUMB_OUTLINE_LIGHT = 0x0C000000L
    private const val THUMB_OUTLINE_DARK = 0x19000000L

    /** Control Center slider and volume panel fills, apart from the tiles. */
    private val QS_SLIDER_NAMES = QS_SLIDER_FILLS + VOLUME_PANEL_FILL
    private val BOTTOM_TAB_WORDS = listOf("bottomnavigation", "bottombar", "bottom_nav")
    private val TOP_TAB_WORDS = listOf("subtab", "tab_")
    private val FAB_WORDS = listOf("fab", "floatingbutton")
    private val PROGRESS_WORDS = listOf("progress", "seekbar", "slider", "loading")

    /** Switches, checkboxes and the kit accent MagicUI draws them with. */
    private val SWITCH_WORDS = listOf(
        "switch", "checkbox", "check_box", "radio",
        "accent_magic", "magic_accent", "activated", "magic_control", "magic_primary", "master_color",
    )
    private val BUTTON_WORDS = listOf("button", "dialog", "popup")
    private val TEXT_WORDS = listOf("link", "cursor", "highlight", "edittext", "search", "_text_on", "text_actived", "toolbar")

    /**
     * The region a colour belongs to, or null for one never changed. Names are matched most
     * specific first: one kit colour (say `magic_accent`) can paint more than one kind of element
     * in an app, and it can only take one region's colour.
     */
    fun classify(module: String, name: String): ThemeRegion? {
        val n = name.lowercase()
        return when {
            SETTINGS_ICON_COLORS[module]?.containsKey(name) == true -> ThemeRegion.SETTINGS_ICONS
            name in NEUTRAL_KEEP -> null
            module in QS_MODULES && SYSTEM_UI_KEEP.any { it in n } -> null
            module in QS_MODULES && name in QS_SLIDER_NAMES -> ThemeRegion.QS_SLIDERS
            module in QS_MODULES || n.startsWith("qs_") || "tile" in n -> ThemeRegion.QS_TILES
            BOTTOM_TAB_WORDS.any { it in n } -> ThemeRegion.BOTTOM_TABS
            TOP_TAB_WORDS.any { it in n } -> ThemeRegion.TOP_TABS
            FAB_WORDS.any { it in n } -> ThemeRegion.FLOATING
            PROGRESS_WORDS.any { it in n } -> ThemeRegion.PROGRESS
            SWITCH_WORDS.any { it in n } -> ThemeRegion.SWITCHES
            BUTTON_WORDS.any { it in n } -> ThemeRegion.BUTTONS
            TEXT_WORDS.any { it in n } -> ThemeRegion.TEXT_HIGHLIGHT
            else -> ThemeRegion.OTHER
        }
    }

    /** The template: per module, per theme file, the colour names and their alpha. */
    private class Template(val modules: Map<String, Map<String, List<Pair<String, String>>>>)

    /** Icon masks: the drawable folders to write to, and per module, mask → drawable file names. */
    private class IconTemplate(val dirs: List<String>, val modules: Map<String, Map<String, List<String>>>)

    @Volatile private var template: Template? = null
    @Volatile private var iconTemplate: IconTemplate? = null

    private fun iconTemplate(context: Context): IconTemplate = iconTemplate ?: synchronized(this) {
        iconTemplate ?: loadIconTemplate(context).also { iconTemplate = it }
    }

    private fun loadIconTemplate(context: Context): IconTemplate {
        val root = JSONObject(context.assets.open("hnt_icons.json").bufferedReader().use { it.readText() })
        fun strings(a: org.json.JSONArray) = List(a.length()) { a.getString(it) }
        val modules = root.getJSONObject("modules")
        return IconTemplate(strings(root.getJSONArray("dirs")), modules.keys().asSequence().associateWith { pkg ->
            val masks = modules.getJSONObject(pkg)
            masks.keys().asSequence().associateWith { strings(masks.getJSONArray(it)) }
        })
    }

    /**
     * A mask from `assets/hnt_icons/` as a PNG: grey 0 is the plate, painted from [plate]'s first
     * colour at the top to its second at the bottom, grey 255 the glyph painted [glyph]; alpha kept.
     */
    private fun paintIcon(context: Context, key: String, plate: Pair<Long, Long>, glyph: Long): ByteArray {
        val options = BitmapFactory.Options().apply { inPremultiplied = false }
        val mask = context.assets.open("hnt_icons/$key.png").use { BitmapFactory.decodeStream(it, null, options) }
            ?: error("hnt_icons/$key.png")
        val w = mask.width
        val h = mask.height
        val px = IntArray(w * h)
        mask.getPixels(px, 0, w, 0, 0, w, h)
        mask.recycle()
        val rows = IntArray(h) { y -> blend(plate.first, plate.second, y / (h - 1.0).coerceAtLeast(1.0)).toInt() }
        val gr = (glyph shr 16 and 0xFF).toInt()
        val gg = (glyph shr 8 and 0xFF).toInt()
        val gb = (glyph and 0xFF).toInt()
        for (i in px.indices) {
            val p = px[i]
            val t = p and 0xFF
            val base = rows[i / w]
            fun ch(b: Int, g: Int): Int {
                val delta = (g - b) * t
                val rounded = (delta + if (delta >= 0) 127 else -127) / 255
                return (b + rounded).coerceIn(0, 255)
            }
            px[i] = (p and -0x1000000) or (ch(base shr 16 and 0xFF, gr) shl 16) or
                (ch(base shr 8 and 0xFF, gg) shl 8) or ch(base and 0xFF, gb)
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(px, 0, w, 0, 0, w, h)
        return ByteArrayOutputStream().also { out.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
            .also { out.recycle() }
    }

    /** The Settings icon images of each module: path in the module's zip → PNG, per day/night mode. */
    private fun settingsIcons(context: Context, theme: ThemeSpec): Map<String, List<Pair<String, ByteArray>>> {
        val icons = iconTemplate(context)
        val lightPlate = ThemeRegion.SETTINGS_ICONS.color(theme, Variant.LIGHT)
        val lightGlyph = qsContentColor(lightPlate)
        val darkPlate = ThemeRegion.SETTINGS_ICONS.color(theme, Variant.DARK)
        val darkGlyph = qsContentColor(darkPlate)
        val lightColors = iconPlateColors(lightPlate, theme.iconPlate)
        val darkColors = iconPlateColors(darkPlate, theme.iconPlate)
        val dayDirs = icons.dirs.filter { !it.contains("-night") }
        val nightDirs = (icons.dirs.filter { it.contains("-night") } + dayDirs.map { "night/$it" }).distinct()
        val paintedLight = HashMap<String, ByteArray>()
        val paintedDark = HashMap<String, ByteArray>()
        return icons.modules.mapValues { (_, masks) ->
            masks.flatMap { (key, names) ->
                val lightPng = paintedLight.getOrPut(key) { paintIcon(context, key, lightColors, lightGlyph) }
                val darkPng = paintedDark.getOrPut(key) { paintIcon(context, key, darkColors, darkGlyph) }
                // A .webp name gets PNG data too: the theme engine decodes whatever is there
                dayDirs.flatMap { dir -> names.map { "$dir/$it" to lightPng } } +
                    nightDirs.flatMap { dir -> names.map { "$dir/$it" to darkPng } }
            }
        }
    }

    /**
     * The uikit `HwSwitch` knob (`hwswitch_thumb`, a 20dp vector: a faint outline ring around a
     * white disc filled with `magic_color_fg_inverse`) painted per mode in the glyph colour a
     * Settings list icon would have on the switch's track colour (by default the Settings icon
     * plate itself), like Material You's onPrimary thumb, for every module whose template has
     * `hnswitch_` colours. The disc's colour name is shared with other inverse foregrounds, so the
     * drawable is replaced instead; the "|" mark on it is drawn in code and keeps following the track.
     */
    private fun switchThumbs(modules: Map<String, Map<String, List<Pair<String, String>>>>, theme: ThemeSpec): Map<String, List<Pair<String, ByteArray>>> {
        val light = paintThumb(qsContentColor(ThemeRegion.SWITCHES.color(theme, Variant.LIGHT)), THUMB_OUTLINE_LIGHT)
        val dark = paintThumb(qsContentColor(ThemeRegion.SWITCHES.color(theme, Variant.DARK)), THUMB_OUTLINE_DARK)
        // Only the xxhdpi folders: a PNG in plain res/drawable/ (where the stock XML lives) is
        // taken as mdpi and drawn three times too big; without it the engine falls back to the
        // theme's density folder and decodes the PNG at 480dpi
        val files = THUMB_DRAWABLES.flatMap { name ->
            listOf(
                "res/drawable-xxhdpi/$name.png" to light,
                "res/drawable-night-xxhdpi/$name.png" to dark,
                "night/res/drawable-xxhdpi/$name.png" to dark,
            )
        }
        return modules.filterValues { byPath -> byPath.values.any { set -> set.any { it.first.startsWith("hnswitch_") } } }
            .mapValues { files }
    }

    /** [VOLUME_FILL_DRAWABLE] as a solid [volumePanelFill] PNG, in the same folders as [switchThumbs]. */
    private fun volumeFill(theme: ThemeSpec): Map<String, List<Pair<String, ByteArray>>> {
        val bitmap = Bitmap.createBitmap(VOLUME_FILL_PX, VOLUME_FILL_PX, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(((QS_SLIDER_FILL_ALPHA.toLong(16) shl 24) or (volumePanelFill(theme) and 0xFFFFFF)).toInt())
        val png = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        bitmap.recycle()
        val files = listOf("res/drawable-xxhdpi", "res/drawable-night-xxhdpi", "night/res/drawable-xxhdpi")
            .map { "$it/$VOLUME_FILL_DRAWABLE.png" to png }
        return mapOf(SYSTEM_UI to files)
    }

    /** [THUMB_PX] square PNG of the knob: the outline disc, then the fill inset by a twentieth. */
    private fun paintThumb(fill: Long, outline: Long): ByteArray {
        val bitmap = Bitmap.createBitmap(THUMB_PX, THUMB_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val c = THUMB_PX / 2f
        paint.color = outline.toInt()
        canvas.drawCircle(c, c, c, paint)
        // The vector's ring is cut out, not drawn under the disc: clear it so the outline stays faint
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        canvas.drawCircle(c, c, c * 0.9f, paint)
        paint.xfermode = null
        paint.color = fill.toInt()
        canvas.drawCircle(c, c, c * 0.9f, paint)
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
            .also { bitmap.recycle() }
    }

    private fun template(context: Context): Template = template ?: synchronized(this) {
        template ?: loadTemplate(context).also { template = it }
    }

    private fun loadTemplate(context: Context): Template {
        val root = JSONObject(context.assets.open("hnt_colors.json").bufferedReader().use { it.readText() })
        val names = root.getJSONArray("names").let { a -> List(a.length()) { a.getString(it) } }
        val sets = root.getJSONArray("sets").let { a ->
            List(a.length()) { i ->
                val row = a.getJSONArray(i)
                List(row.length()) { j -> row.getJSONArray(j).let { names[it.getInt(0)] to it.getString(1) } }
            }
        }
        val modules = root.getJSONObject("modules")
        return Template(modules.keys().asSequence().associateWith { pkg ->
            val files = modules.getJSONObject(pkg)
            files.keys().asSequence().associateWith { path -> sets[files.getInt(path)] }
        })
    }

    /**
     * Writes the theme to this app's external files folder, where the shell can read it.
     * [wallpaper] (JPEG) becomes the theme's home wallpaper in both modes; null leaves it out.
     * When [iconBundle] is provided, the themed icons and launcher module are packed inside too.
     * [clock] is the lock screen clock layout, [statusIcons] the status bar icons,
     * [font] the system font file (null leaves fonts out of the theme). [title] is the name Theme Manager shows; it also
     * picks the file ([fileNameFor]).
     */
    suspend fun build(
        context: Context,
        theme: ThemeSpec,
        groups: Set<ThemeRegion>,
        wallpaper: ByteArray?,
        iconBundle: IconPack.IconsBundle? = null,
        clock: LockClock = LockClock.DEFAULT,
        title: String = DEFAULT_TITLE,
        statusIcons: StatusBarIcons = StatusBarIcons.ORIGINAL,
        font: ByteArray? = null,
    ): File = withContext(Dispatchers.Default) {
        require(groups.isNotEmpty()) { str(R.string.pack_need_group) }
        val modules = template(context).modules
        val icons = listOfNotNull(
            settingsIcons(context, theme).takeIf { ThemeRegion.SETTINGS_ICONS in groups },
            blankTabAnims().takeIf { ThemeRegion.BOTTOM_TABS in groups },
            switchThumbs(modules, theme).takeIf { ThemeRegion.SWITCHES in groups },
            volumeFill(theme).takeIf { ThemeRegion.QS_SLIDERS in groups },
        ).flatMap { it.entries }.groupBy({ it.key }, { it.value }).mapValues { (_, lists) -> lists.flatten() }
        val file = File(context.getExternalFilesDir(null), fileNameFor(title))
        ZipOutputStream(file.outputStream().buffered()).use { zip ->
            zip.putEntry("description.xml", description(theme, groups, withIcons = iconBundle != null, brief = brief(groups, iconBundle != null), title = title).toByteArray())
            zip.putDirectory("preview/")
            HonorPackPreviews.all(context, theme, wallpaper, clock, iconBundle?.previewIcons.orEmpty())
                .forEach { (path, jpg) -> zip.putEntry(path, jpg) }
            if (wallpaper != null) {
                zip.putDirectory("wallpaper/")
                WALLPAPER_FILES.forEach { zip.putEntry(it, wallpaper) }
            }
            zip.putDirectory("lockscreen/")
            zip.putDirectory("lockscreen/clock/")
            val clockJson = context.assets.open(clock.asset).use { it.readBytes() }.decodeToString()
            val clockFont = clock.font?.let { font -> context.assets.open(font).use { it.readBytes() } }
            val tones = clockTones(theme, clock.style)
            val tag = clockTag(clockFont, tones, clock)
            zip.putEntry(CLOCK_STYLE_ZIP_PATH, fillClockJson(clockJson, tones, tag, Process.myUid() / PER_USER_RANGE, clock).toByteArray())
            if (clockFont != null) zip.putEntry("$CLOCK_DIR${clockFontFile(tag, clock.style)}", clockFont)
            statusIcons.asset?.let { asset ->
                zip.putStoredEntry(STATUS_ICONS_MODULE, context.assets.open(asset).use { it.readBytes() })
            }
            if (font != null) {
                zip.putDirectory("fonts/")
                zip.putEntry(FONT_ZIP_PATH, font)
            }
            if (iconBundle != null) {
                zip.putStoredEntry("icons", iconBundle.iconsZip)
                zip.putStoredEntry(IconPack.LAUNCHER, iconBundle.launcherZip)
            } else {
                // Theme Manager skips a full theme without an `icons` entry ("zip file dir error"),
                // while a file entry overwrites the user's icons with an empty zip (square icons).
                // A directory entry satisfies `ZipFile.getEntry("icons") != null`, uploads no file in
                // `PluginApplyManager.scanFiles`, and lets `ThemeFileManager.restoreResources` keep
                // the user's current icons untouched.
                zip.putDirectory("icons/")
            }
            for (module in (modules.keys + SETTINGS_ICON_COLORS.keys + EXTRA_COLORS.keys + icons.keys).toSortedSet()) {
                if (iconBundle != null && module == IconPack.LAUNCHER) continue
                val inner = module(module, modules[module].orEmpty(), icons[module].orEmpty(), theme, groups) ?: continue
                zip.putEntry(module, inner)
            }
        }
        file
    }

    /** [BLANK_TAB_ANIMS] as a transparent 1×1 PNG each, at the stock path with `.xml` → `.png`. */
    private fun blankTabAnims(): Map<String, List<Pair<String, ByteArray>>> {
        val bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        val png = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        bitmap.recycle()
        return BLANK_TAB_ANIMS.mapValues { (_, names) -> names.map { "res/drawable/$it.png" to png } }
    }

    /** One package's nested zip, or null when nothing in it is in [groups]. */
    private fun module(
        module: String,
        files: Map<String, List<Pair<String, String>>>,
        images: List<Pair<String, ByteArray>>,
        theme: ThemeSpec,
        groups: Set<ThemeRegion>,
    ): ByteArray? {
        val entries = mutableListOf<Pair<String, ByteArray>>()
        val iconColors = SETTINGS_ICON_COLORS[module]?.takeIf { ThemeRegion.SETTINGS_ICONS in groups }.orEmpty()
        val extras = EXTRA_COLORS[module].orEmpty().filter { it.region in groups }
        val extraMain = iconColors.isNotEmpty() || extras.isNotEmpty()
        val qsTiles = module == SYSTEM_UI && ThemeRegion.QS_TILES in groups
        val qsSliders = module == SYSTEM_UI && ThemeRegion.QS_SLIDERS in groups
        val qsSystemUi = qsTiles || qsSliders
        val paths = files.keys + (if (extraMain) MAIN_FILES else emptySet()) +
            (if (qsSystemUi) MAIN_FILES + SYSTEM_UI_HNEXT_FILES else emptySet())
        for (path in paths) {
            val variant = if (path.startsWith("night/")) Variant.DARK else Variant.LIGHT
            val emitted = HashSet<String>()
            // SystemUI colours set here win over the template's value for the same name
            val forced = HashMap<String, Pair<String, Long>>()
            if (qsSliders && path in MAIN_FILES) {
                val fill = ThemeRegion.QS_SLIDERS.color(theme, variant)
                val onFill = sliderGlyphColor(theme)
                QS_SLIDER_FILLS.forEach { forced[it] = QS_SLIDER_FILL_ALPHA to fill }
                QS_SLIDER_ICONS.forEach { forced[it] = "" to onFill }
                val volumeFill = volumePanelFill(theme)
                forced[VOLUME_PANEL_FILL] = "" to volumeFill
                val onVolumeFill = volumePanelGlyph(theme)
                (VOLUME_PANEL_ICONS + STREAM_ICONS).forEach { forced[it] = "" to onVolumeFill }
            }
            if (qsTiles && path in SYSTEM_UI_HNEXT_FILES) {
                val onTile = qsGlyphColor(theme)
                ZEN_ICON_COLORS.forEach { forced[it] = "" to onTile }
            }
            val lines = files[path].orEmpty().flatMap { (name, alpha) ->
                forced[name]?.let { (a, c) -> emitted += name; return@flatMap listOf(colorLine(name, a, c)) }
                val region = classify(module, name)?.takeIf { it in groups && it != ThemeRegion.SETTINGS_ICONS } ?: return@flatMap emptyList()
                emitted += name
                val color = if (name in MODE_SHARED) sharedTone(region.color(theme, Variant.LIGHT))
                else region.color(theme, variantFor(name, variant))
                val internalName = kitInternalName(name)?.takeIf { path in MAIN_FILES && emitted.add(it) }
                listOfNotNull(name, internalName).map { colorLine(it, alpha, color) }
            }.toMutableList()
            forced.forEach { (name, v) -> if (emitted.add(name)) lines += colorLine(name, v.first, v.second) }
            if (path in MAIN_FILES) {
                extras.forEach {
                    if (emitted.add(it.name)) lines += colorLine(it.name, it.alpha, it.region.color(theme, it.variant ?: variant))
                }
                if (qsTiles) {
                    val qsOn = qsGlyphColor(theme)
                    QS_ON_ICONS.forEach {
                        if (emitted.add(it)) lines += colorLine(it, "", qsOn)
                    }
                    QS_GLASS_TEXT.forEach {
                        if (emitted.add(it)) lines += colorLine(it, "", 0xFFFFFFFFL)
                    }
                }
                // Fallback XML vector icons carry fixed white glyphs, so keep white readable on their plate.
                val base = darkForWhite(ThemeRegion.SETTINGS_ICONS.color(theme, variant), 3.0)
                iconColors.forEach { (name, shade) ->
                    if (emitted.add(name)) {
                        val lighter = shade == Shade.LIGHTER && theme.iconPlate == IconPlate.GRADIENT
                        lines += colorLine(name, "", if (lighter) blend(base, 0xFFFFFFFF, PLATE_LIGHTEN) else base)
                    }
                }
            }
            if (lines.isNotEmpty()) {
                val xml = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n" + lines.joinToString("\n") + "\n</resources>\n"
                entries += path to xml.toByteArray()
            }
        }
        entries += images
        if (entries.isEmpty()) return null
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            val written = HashSet<String>()
            for ((path, data) in entries.sortedBy { it.first.count { c -> c == '/' } }) {
                parentDirs(path).filter { written.add(it) }.forEach { zip.putDirectory(it) }
                zip.putEntry(path, data)
            }
        }
        return out.toByteArray()
    }

    private fun colorLine(name: String, alpha: String, argb: Long) =
        """    <color name="$name">#$alpha${"%06X".format(argb and 0xFFFFFF)}</color>"""

    internal fun luminance(argb: Long): Double {
        fun lin(c: Long): Double = ((c and 0xFF) / 255.0).let { if (it <= 0.03928) it / 12.92 else Math.pow((it + 0.055) / 1.055, 2.4) }
        return 0.2126 * lin(argb shr 16) + 0.7152 * lin(argb shr 8) + 0.0722 * lin(argb)
    }

    /** [argb] with its channels scaled down, keeping the hue, until white on it has [contrast]:1 contrast. */
    internal fun darkForWhite(argb: Long, contrast: Double): Long {
        var c = argb or 0xFF000000
        while (1.05 / (luminance(c) + 0.05) < contrast) {
            fun ch(shift: Int) = ((((c shr shift) and 0xFF) * 0.92).toLong()) shl shift
            c = 0xFF000000 or ch(16) or ch(8) or ch(0)
        }
        return c
    }

    private fun blend(a: Long, b: Long, t: Double): Long {
        fun ch(shift: Int) = ((((a shr shift) and 0xFF) * (1 - t) + ((b shr shift) and 0xFF) * t).toLong() and 0xFF) shl shift
        return 0xFF000000 or ch(16) or ch(8) or ch(0)
    }

    /** `night/framework-res-hnext/theme.xml` → `night/`, `night/framework-res-hnext/`. */
    private fun parentDirs(path: String): List<String> {
        val parts = path.split('/').dropLast(1)
        return parts.indices.map { i -> parts.take(i + 1).joinToString("/") + "/" }
    }

    /** The regions in the theme, for Theme Manager's short description. */
    private fun brief(groups: Set<ThemeRegion>, withIcons: Boolean): String =
        groups.sortedBy { it.ordinal }.joinToString(", ") { it.label } +
            if (withIcons) " · " + str(R.string.theme_tab_icons) else ""

    internal fun description(theme: ThemeSpec, groups: Set<ThemeRegion>, withIcons: Boolean, brief: String = "", title: String = DEFAULT_TITLE): String {
        val version = System.currentTimeMillis() / 1000
        val iconShow = if (withIcons) "" else "\n<icon-show>false</icon-show>"
        return """<?xml version="1.0" encoding="UTF-8"?><HnTheme>
<title>${xmlEscape(title)}</title>
<title-cn>${xmlEscape(title)}</title-cn>
<author>HonorToolbox</author>
<designer>${xmlEscape(theme.author.ifBlank { "HonorToolbox" })}</designer>
<screen>FHD</screen>
<version>$version</version>
<briefInfo>${xmlEscape(theme.name)} · ${xmlEscape(brief)}</briefInfo>$iconShow
</HnTheme>
"""
    }

    private fun xmlEscape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
}
