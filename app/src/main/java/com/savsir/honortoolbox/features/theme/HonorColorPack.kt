@file:SuppressLint("RestrictedApi")

package com.savsir.honortoolbox.features.theme

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.annotation.StringRes
import com.google.android.material.color.utilities.Hct
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.features.icons.IconPack
import com.savsir.honortoolbox.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipOutputStream

/**
 * Builds a MagicOS colour theme (.hnt) from a [ThemeSpec], for Honor's own apps, which ignore
 * Monet and runtime overlays and take their colours from the theme Theme Manager applied.
 *
 * The colour names come from `assets/hnt_colors.json`, made by `tools/extract_hnt_colors.py` from
 * a theme known to recolour the system blue (Sand). Layout of the result:
 * - `description.xml` (`<HnTheme>`) and `preview/` with `cover.jpg` and `icon_small.jpg`; the
 *   `preview/` directory entry itself is required.
 * - One nested zip per package (plus `framework-res`, `framework-res-hnext`, `stock`) holding
 *   `theme.xml`, `night/theme.xml` and, for MagicUI kit colours inside that app,
 *   `framework-res-hnext/theme.xml` and its `night/` twin: `<resources><color name=…>`, by
 *   resource name. Files under `night/` get the dark variant.
 * - Settings icons: the list icons as images, plate in the theme colour with a white glyph,
 *   painted from the masks in `assets/hnt_icons/` (made by `tools/extract_hnt_icons.py` from
 *   Dark_Olive) and written under every drawable name and folder `hnt_icons.json` lists. Icons
 *   it does not name still follow: their plate colours are set by name in [SETTINGS_ICON_COLORS].
 * - Blue the template theme missed: colours in [EXTRA_COLORS], tab animations in [BLANK_TAB_ANIMS].
 * - `wallpaper/` with the user's current wallpaper as [WALLPAPER_FILES]. Applied as a whole theme,
 *   MagicOS reads the home wallpaper from the theme (the dark-mode one on every switch to dark),
 *   so without it the wallpaper falls back to the stock one and can't be kept.
 * - `lockscreen/clock/keyguard_clock_style.json` bundled from `assets/keyguard_clock_style.json`.
 * - `icons` and `com.hihonor.android.launcher` when an icon bundle is supplied, or an empty
 *   `icons/` directory entry plus `<icon-show>false</icon-show>` when none is set so Theme
 *   Manager accepts the package without touching the user's current icons.
 */
object HonorColorPack {

    const val TITLE = "HonorToolbox Colors"
    const val FILE_NAME = "HonorToolbox_Colors.hnt"
    internal const val CLOCK_STYLE_ASSET = "keyguard_clock_style.json"
    internal const val CLOCK_STYLE_ZIP_PATH = "lockscreen/clock/keyguard_clock_style.json"

    /** Where MagicOS looks for the home wallpaper of the applied theme: light mode, then dark mode. */
    private val WALLPAPER_FILES = listOf("wallpaper/home_wallpaper_0.jpg", "wallpaper/home_dark_wallpaper_0.jpg")

    /** Parts of the system UI that can be coloured separately, each from one role of the theme. */
    enum class Group(@StringRes private val labelRes: Int, @StringRes private val descriptionRes: Int, val role: ThemeRole) {
        QUICK_SETTINGS(R.string.group_quick_settings, R.string.group_quick_settings_desc, ThemeRole.CONTROL_CENTER),
        CONTROLS(R.string.group_controls, R.string.group_controls_desc, ThemeRole.ACCENT),
        TAB_BAR(R.string.group_tab_bar, R.string.group_tab_bar_desc, ThemeRole.ACCENT),
        FLOATING(R.string.role_floating, R.string.group_floating_desc, ThemeRole.FLOATING),
        SETTINGS_ICONS(R.string.role_settings_icon, R.string.group_settings_icons_desc, ThemeRole.SETTINGS_ICON),
        OTHER(R.string.group_other, R.string.group_other_desc, ThemeRole.ACCENT),
        SURFACES(R.string.group_surfaces, R.string.group_surfaces_desc, ThemeRole.CARD);

        val label: String get() = str(labelRes)
        val description: String get() = str(descriptionRes)

        /**
         * The colour this group gets in [variant]. MagicOS Control Center mixes day and night
         * resources on dark frosted glass even in light mode, so both modes share the luminous
         * Material You dark accent with matching [qsContentColor] icons. Switches, checkboxes
         * and FABs carry fixed white thumbs/glyphs. Settings icons follow each mode's [SETTINGS_ICON]
         * colour with matching [qsContentColor] glyphs.
         */
        fun color(theme: ThemeSpec, variant: Variant): Long = when (this) {
            QUICK_SETTINGS -> theme.color(role, Variant.DARK)
            CONTROLS, FLOATING -> darkForWhite(theme.color(role, variant), 3.2)
            else -> theme.color(role, variant)
        }
    }

    val ACCENT_GROUPS: Set<Group> = Group.entries.filter { it != Group.SURFACES }.toSet()
    val ALL_GROUPS: Set<Group> = Group.entries.toSet()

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
    private const val SETTINGS = "com.android.settings"
    private const val HNEXT = "framework-res-hnext"

    /** The app's own colour files, as opposed to the MagicUI kit ones under `framework-res-hnext/`. */
    private val MAIN_FILES = setOf("theme.xml", "night/theme.xml")
    private val HNEXT_FILES = setOf("$HNEXT/theme.xml", "night/$HNEXT/theme.xml")
    private val SURFACE_SKIP_MODULES = QS_MODULES + setOf("framework-res", "stock", HNEXT, IconPack.LAUNCHER)

    /**
     * MagicUI card, page background and bar resource names (verified from MagicOS 11 themes,
     * `SettingsOversea.apk`, and `framework-res-hnext.apk`). Excluded from [QS_MODULES] so
     * lock-screen notifications and control-center glass remain untouched.
     */
    private val SURFACE_HNEXT_COLORS: Map<String, ThemeRole> = linkedMapOf(
        "magic_card_bg" to ThemeRole.CARD,
        "magic_card_bg_2" to ThemeRole.CARD,
        "magic_listcard_bg" to ThemeRole.CARD,
        "hwchips_background_color" to ThemeRole.CARD,
        "magic_color_bg" to ThemeRole.PAGE,
        "magic_color_bg_cardview" to ThemeRole.PAGE,
        "magic_appbar_bg" to ThemeRole.BAR,
        "magic_navigationbar_bg" to ThemeRole.BAR,
        "navigationbar_magic_light" to ThemeRole.BAR,
        "magic_subtab_bg" to ThemeRole.BAR,
        "magic_toolbar_bg" to ThemeRole.BAR,
    )

    private val SURFACE_DARK_HNEXT_COLORS: Map<String, ThemeRole> = linkedMapOf(
        "magic_card_bg_dark" to ThemeRole.CARD,
        "magic_card_bg_2_dark" to ThemeRole.CARD,
        "magic_listcard_bg_dark" to ThemeRole.CARD,
        "magic_color_bg_dark" to ThemeRole.PAGE,
        "magic_color_bg_cardview_dark" to ThemeRole.PAGE,
        "magic_appbar_bg_dark" to ThemeRole.BAR,
        "magic_navigationbar_bg_dark" to ThemeRole.BAR,
        "magic_subtab_bg_dark" to ThemeRole.BAR,
        "magic_toolbar_bg_dark" to ThemeRole.BAR,
    )

    /** Settings root & subpage container backgrounds (`settings_without_drawer.xml`, `base_layout.xml`). */
    private val SETTINGS_PAGE_COLORS = listOf(
        "searchview_background_color",
        "status_bar_background_global_color",
        "status_bar_background_china_color",
    )

    /** Icon inside an "on" quick settings tile circle, tinted via [qsContentColor]. */
    private val QS_ON_ICONS = listOf(
        "qs_tile_tint_on",
        "qs_tile_tint_on_color1",
        "qs_tile_tint_on_black",
    )

    /** Text sitting on dark frosted glass cards (Wi-Fi/BT large tiles, media player): always white. */
    private val QS_GLASS_TEXT = listOf(
        "qs_tint_on_textcolor",
        "qs_large_tile_text_color",
    )

    /**
     * Foreground colour (icon and text) on an active Quick Settings tile painted [tileBg].
     * Dark/saturated tiles get crisp white; light/pastel tiles (such as Material You dark-mode
     * primary) get a deep same-hue Material You onPrimary tone (HCT tone 12).
     */
    fun qsContentColor(tileBg: Long): Long {
        val c = tileBg or 0xFF000000L
        if (luminance(c) <= 0.20) return 0xFFFFFFFFL
        val hct = Hct.fromInt(c.toInt())
        return Hct.from(hct.hue, hct.chroma.coerceAtMost(48.0), 12.0).toInt().toLong() and 0xFFFFFFFFL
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

    /** A colour the template lacks, with its alpha in the light and the night file. */
    private class ExtraColor(val name: String, val group: Group, val alpha: String = "")

    /**
     * Colours the template theme left blue, so they are not in `hnt_colors.json`, read from the
     * apps: the Themes app's selected tab icons (`ic_tabbar_*_on`).
     *
     * Not themable: the Clock's big "+" (`float_add`) is an `HnTransRelativeLayout` whose glass
     * colour the app writes in code (`BlurParam.setColors`, #2771FF light, #3D7FFF night), so no
     * colour name reaches it.
     */
    private val EXTRA_COLORS: Map<String, List<ExtraColor>> = mapOf(
        "com.hihonor.android.thememanager" to listOf(ExtraColor("bottom_nav_icon_color", Group.TAB_BAR)),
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

    private val TAB_WORDS = listOf("bottomnavigation", "bottombar", "tab_", "subtab")
    private val FAB_WORDS = listOf("fab", "floatingbutton")
    private val CONTROL_WORDS = listOf(
        "switch", "progress", "seekbar", "slider", "checkbox", "radio", "loading",
        "accent_magic", "magic_accent", "activated", "magic_control", "magic_primary", "master_color",
    )

    /** The group a colour belongs to, or null for one never changed. */
    fun classify(module: String, name: String): Group? {
        val n = name.lowercase()
        return when {
            SETTINGS_ICON_COLORS[module]?.containsKey(name) == true -> Group.SETTINGS_ICONS
            module in QS_MODULES && SYSTEM_UI_KEEP.any { it in n } -> null
            module in QS_MODULES || n.startsWith("qs_") || "tile" in n -> Group.QUICK_SETTINGS
            TAB_WORDS.any { it in n } -> Group.TAB_BAR
            FAB_WORDS.any { it in n } -> Group.FLOATING
            CONTROL_WORDS.any { it in n } -> Group.CONTROLS
            else -> Group.OTHER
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
     * A mask from `assets/hnt_icons/` as a PNG: grey 0 is the plate painted [base], grey 255 is
     * the glyph painted [glyph]; alpha kept.
     */
    private fun paintIcon(context: Context, key: String, base: Long, glyph: Long): ByteArray {
        val options = BitmapFactory.Options().apply { inPremultiplied = false }
        val mask = context.assets.open("hnt_icons/$key.png").use { BitmapFactory.decodeStream(it, null, options) }
            ?: error("hnt_icons/$key.png")
        val w = mask.width
        val h = mask.height
        val px = IntArray(w * h)
        mask.getPixels(px, 0, w, 0, 0, w, h)
        mask.recycle()
        val br = (base shr 16 and 0xFF).toInt()
        val bg = (base shr 8 and 0xFF).toInt()
        val bb = (base and 0xFF).toInt()
        val gr = (glyph shr 16 and 0xFF).toInt()
        val gg = (glyph shr 8 and 0xFF).toInt()
        val gb = (glyph and 0xFF).toInt()
        for (i in px.indices) {
            val p = px[i]
            val t = p and 0xFF
            fun ch(b: Int, g: Int): Int {
                val delta = (g - b) * t
                val rounded = (delta + if (delta >= 0) 127 else -127) / 255
                return (b + rounded).coerceIn(0, 255)
            }
            px[i] = (p and -0x1000000) or (ch(br, gr) shl 16) or (ch(bg, gg) shl 8) or ch(bb, gb)
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(px, 0, w, 0, 0, w, h)
        return ByteArrayOutputStream().also { out.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
            .also { out.recycle() }
    }

    /** The Settings icon images of each module: path in the module's zip → PNG, per day/night mode. */
    private fun settingsIcons(context: Context, theme: ThemeSpec): Map<String, List<Pair<String, ByteArray>>> {
        val icons = iconTemplate(context)
        val lightPlate = Group.SETTINGS_ICONS.color(theme, Variant.LIGHT)
        val lightGlyph = qsContentColor(lightPlate)
        val darkPlate = Group.SETTINGS_ICONS.color(theme, Variant.DARK)
        val darkGlyph = qsContentColor(darkPlate)
        val dayDirs = icons.dirs.filter { !it.contains("-night") }
        val nightDirs = (icons.dirs.filter { it.contains("-night") } + dayDirs.map { "night/$it" }).distinct()
        val paintedLight = HashMap<String, ByteArray>()
        val paintedDark = HashMap<String, ByteArray>()
        return icons.modules.mapValues { (_, masks) ->
            masks.flatMap { (key, names) ->
                val lightPng = paintedLight.getOrPut(key) { paintIcon(context, key, lightPlate, lightGlyph) }
                val darkPng = paintedDark.getOrPut(key) { paintIcon(context, key, darkPlate, darkGlyph) }
                // A .webp name gets PNG data too: the theme engine decodes whatever is there
                dayDirs.flatMap { dir -> names.map { "$dir/$it" to lightPng } } +
                    nightDirs.flatMap { dir -> names.map { "$dir/$it" to darkPng } }
            }
        }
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
     */
    suspend fun build(
        context: Context,
        theme: ThemeSpec,
        groups: Set<Group>,
        wallpaper: ByteArray?,
        iconBundle: IconPack.IconsBundle? = null,
    ): File = withContext(Dispatchers.Default) {
        require(groups.isNotEmpty()) { str(R.string.pack_need_group) }
        val modules = template(context).modules
        val icons = listOfNotNull(
            settingsIcons(context, theme).takeIf { Group.SETTINGS_ICONS in groups },
            blankTabAnims().takeIf { Group.TAB_BAR in groups },
        ).flatMap { it.entries }.groupBy({ it.key }, { it.value }).mapValues { (_, lists) -> lists.flatten() }
        val file = File(context.getExternalFilesDir(null), FILE_NAME)
        ZipOutputStream(file.outputStream().buffered()).use { zip ->
            zip.putEntry("description.xml", description(theme, groups, withIcons = iconBundle != null, brief = brief(groups, iconBundle != null)).toByteArray())
            zip.putDirectory("preview/")
            zip.putEntry("preview/cover.jpg", preview(theme, groups, 1280, 2405).toJpgAndRecycle())
            zip.putEntry("preview/icon_small.jpg", preview(theme, groups, 951, 633).toJpgAndRecycle())
            if (wallpaper != null) {
                zip.putDirectory("wallpaper/")
                WALLPAPER_FILES.forEach { zip.putEntry(it, wallpaper) }
            }
            zip.putDirectory("lockscreen/")
            zip.putDirectory("lockscreen/clock/")
            zip.putEntry(
                CLOCK_STYLE_ZIP_PATH,
                context.assets.open(CLOCK_STYLE_ASSET).use { it.readBytes() },
            )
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
        groups: Set<Group>,
    ): ByteArray? {
        val entries = mutableListOf<Pair<String, ByteArray>>()
        val iconColors = SETTINGS_ICON_COLORS[module]?.takeIf { Group.SETTINGS_ICONS in groups }.orEmpty()
        val extras = EXTRA_COLORS[module].orEmpty().filter { it.group in groups }
        val withSurfaces = Group.SURFACES in groups
        val emitMainSurfaces = withSurfaces && (module == HNEXT || module !in SURFACE_SKIP_MODULES)
        val extraMain = iconColors.isNotEmpty() || extras.isNotEmpty() || emitMainSurfaces
        val extraHnext = withSurfaces && module !in SURFACE_SKIP_MODULES
        val paths = files.keys +
            (if (extraMain) MAIN_FILES else emptySet()) +
            (if (extraHnext) HNEXT_FILES else emptySet())
        for (path in paths) {
            val variant = if (path.startsWith("night/")) Variant.DARK else Variant.LIGHT
            val emitted = HashSet<String>()
            val lines = files[path].orEmpty().mapNotNull { (name, alpha) ->
                val group = classify(module, name)?.takeIf { it in groups && it != Group.SETTINGS_ICONS } ?: return@mapNotNull null
                emitted += name
                colorLine(name, alpha, group.color(theme, variant))
            }.toMutableList()
            fun appendSurfaceColors() {
                SURFACE_HNEXT_COLORS.forEach { (name, role) ->
                    if (emitted.add(name)) lines += colorLine(name, "FF", theme.color(role, variant))
                }
                if (variant == Variant.DARK) {
                    SURFACE_DARK_HNEXT_COLORS.forEach { (name, role) ->
                        if (emitted.add(name)) lines += colorLine(name, "FF", theme.color(role, variant))
                    }
                }
            }
            if (path in MAIN_FILES) {
                extras.forEach {
                    if (emitted.add(it.name)) lines += colorLine(it.name, it.alpha, it.group.color(theme, variant))
                }
                if (module == SYSTEM_UI && Group.QUICK_SETTINGS in groups) {
                    val qsOn = qsContentColor(Group.QUICK_SETTINGS.color(theme, variant))
                    QS_ON_ICONS.forEach {
                        if (emitted.add(it)) lines += colorLine(it, "", qsOn)
                    }
                    QS_GLASS_TEXT.forEach {
                        if (emitted.add(it)) lines += colorLine(it, "", 0xFFFFFFFFL)
                    }
                }
                // Fallback XML vector icons carry fixed white glyphs, so keep white readable on their plate.
                val base = darkForWhite(Group.SETTINGS_ICONS.color(theme, variant), 3.0)
                iconColors.forEach { (name, shade) ->
                    if (emitted.add(name)) {
                        lines += colorLine(name, "", if (shade == Shade.LIGHTER) blend(base, 0xFFFFFFFF, 0.3) else base)
                    }
                }
                if (withSurfaces && module == SETTINGS) {
                    SETTINGS_PAGE_COLORS.forEach { name ->
                        if (emitted.add(name)) lines += colorLine(name, "FF", theme.color(ThemeRole.PAGE, variant))
                    }
                }
                if (emitMainSurfaces) appendSurfaceColors()
            }
            if (extraHnext && path in HNEXT_FILES) {
                appendSurfaceColors()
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

    private fun luminance(argb: Long): Double {
        fun lin(c: Long): Double = ((c and 0xFF) / 255.0).let { if (it <= 0.03928) it / 12.92 else Math.pow((it + 0.055) / 1.055, 2.4) }
        return 0.2126 * lin(argb shr 16) + 0.7152 * lin(argb shr 8) + 0.0722 * lin(argb)
    }

    /** [argb] with its channels scaled down, keeping the hue, until white on it has [contrast]:1 contrast. */
    private fun darkForWhite(argb: Long, contrast: Double): Long {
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

    /** The groups in the theme, for Theme Manager's short description. */
    private fun brief(groups: Set<Group>, withIcons: Boolean): String =
        groups.sortedBy { it.ordinal }.joinToString(", ") { it.label } +
            if (withIcons) " · " + str(R.string.theme_tab_icons) else ""

    internal fun description(theme: ThemeSpec, groups: Set<Group>, withIcons: Boolean, brief: String = ""): String {
        val version = System.currentTimeMillis() / 1000
        val iconShow = if (withIcons) "" else "\n<icon-show>false</icon-show>"
        return """<?xml version="1.0" encoding="UTF-8"?><HnTheme>
<title>$TITLE</title>
<title-cn>$TITLE</title-cn>
<author>HonorToolbox</author>
<designer>${xmlEscape(theme.author.ifBlank { "HonorToolbox" })}</designer>
<screen>FHD</screen>
<version>$version</version>
<briefInfo>${xmlEscape(theme.name)} · ${xmlEscape(brief)}</briefInfo>$iconShow
</HnTheme>
"""
    }

    private fun xmlEscape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    /** The light variant on the left half, the dark one on the right: a bar per group and a switch. */
    private fun preview(theme: ThemeSpec, groups: Set<Group>, w: Int, h: Int): Bitmap {
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val shown = Group.entries.filter { it in groups && it != Group.SURFACES }
            .ifEmpty { listOf(Group.CONTROLS) }
        for ((i, variant) in Variant.entries.withIndex()) {
            val left = w / 2f * i
            val right = left + w / 2f
            paint.color = theme.color(ThemeRole.PAGE, variant).toInt()
            c.drawRect(left, 0f, right, h.toFloat(), paint)
            val pad = w * 0.06f
            val rowH = (h - 2 * pad) / (shown.size.coerceAtLeast(1) * 1.6f)
            shown.forEachIndexed { j, group ->
                val top = pad + j * rowH * 1.6f
                paint.color = theme.color(ThemeRole.CARD, variant).toInt()
                c.drawRoundRect(RectF(left + pad, top, right - pad, top + rowH), rowH / 3, rowH / 3, paint)
                paint.color = group.color(theme, variant).toInt()
                val r = rowH * 0.28f
                val cy = top + rowH / 2
                // A switch in the "on" position, in the group's colour
                c.drawRoundRect(RectF(right - pad * 2 - r * 3.4f, cy - r, right - pad * 2, cy + r), r, r, paint)
                paint.color = 0xFFFFFFFF.toInt()
                c.drawCircle(right - pad * 2 - r, cy, r * 0.75f, paint)
                paint.color = group.color(theme, variant).toInt()
                c.drawRoundRect(RectF(left + pad * 2, cy - r * 0.35f, left + (right - left) * 0.45f, cy + r * 0.35f), r * 0.35f, r * 0.35f, paint)
            }
        }
        return out
    }
}
