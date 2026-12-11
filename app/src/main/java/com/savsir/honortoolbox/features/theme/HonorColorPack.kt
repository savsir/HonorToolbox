package com.savsir.honortoolbox.features.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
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
 */
object HonorColorPack {

    const val TITLE = "HonorToolbox Renkler"
    const val FILE_NAME = "HonorToolbox_Colors.hnt"

    /** Where MagicOS looks for the home wallpaper of the applied theme: light mode, then dark mode. */
    private val WALLPAPER_FILES = listOf("wallpaper/home_wallpaper_0.jpg", "wallpaper/home_dark_wallpaper_0.jpg")

    /** Parts of the system UI that can be coloured separately, each from one role of the theme. */
    enum class Group(val label: String, val description: String, val role: ThemeRole) {
        QUICK_SETTINGS("Hızlı ayarlar", "Kontrol merkezinde açık olan kutucuklar ve ikonları", ThemeRole.CONTROL_CENTER),
        CONTROLS("Anahtarlar ve ilerleme çubukları", "Ayarlar ve uygulamalardaki switch, progress, seçim kutuları", ThemeRole.ACCENT),
        TAB_BAR("Alt sekme çubuğu", "Uygulamaların alt çubuğundaki seçili sekme ikonu ve yazısı", ThemeRole.ACCENT),
        OTHER("Diğer mavi vurgular", "Düğmeler, bağlantılar ve kalan mavi ayrıntılar", ThemeRole.ACCENT),
        SETTINGS_ICONS("Ayarlar ikonları", "Ayarlar listesindeki ikonlar: tema renginde zemin, beyaz simge", ThemeRole.SETTINGS_ICON);

        /**
         * The colour this group gets in [variant]. The control center sits on the blurred
         * wallpaper in either mode, with white icons and labels on its "on" tiles, so quick
         * settings take a dark accent in both: the light-mode colour, darkened until white reads
         * on it.
         */
        fun color(theme: ThemeSpec, variant: Variant): Long = when (this) {
            QUICK_SETTINGS -> darkForWhite(theme.color(role, Variant.LIGHT), 4.5)
            // Same plate in both modes, as stock: a white glyph sits on it
            SETTINGS_ICONS -> darkForWhite(theme.color(role, Variant.LIGHT), 3.0)
            else -> theme.color(role, variant)
        }
    }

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

    /** The app's own colour files, as opposed to the MagicUI kit ones under `framework-res-hnext/`. */
    private val MAIN_FILES = setOf("theme.xml", "night/theme.xml")

    /** Icon and label on an "on" quick settings tile, white as in the template theme. */
    private val QS_ON_CONTENT = listOf("qs_tile_tint_on", "qs_tile_tint_on_color1", "qs_tile_tint_on_black", "qs_tint_on_textcolor")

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
     * A mask from `assets/hnt_icons/` as a PNG: grey 0 is the plate, painted [base], grey 255 the
     * glyph, white; alpha kept.
     */
    private fun paintIcon(context: Context, key: String, base: Long): ByteArray {
        val options = BitmapFactory.Options().apply { inPremultiplied = false }
        val mask = context.assets.open("hnt_icons/$key.png").use { BitmapFactory.decodeStream(it, null, options) }
            ?: error("hnt_icons/$key.png")
        val w = mask.width
        val h = mask.height
        val px = IntArray(w * h)
        mask.getPixels(px, 0, w, 0, 0, w, h)
        mask.recycle()
        val r = (base shr 16 and 0xFF).toInt()
        val g = (base shr 8 and 0xFF).toInt()
        val b = (base and 0xFF).toInt()
        for (i in px.indices) {
            val p = px[i]
            val t = p and 0xFF
            fun ch(c: Int) = c + ((255 - c) * t + 127) / 255
            px[i] = (p and -0x1000000) or (ch(r) shl 16) or (ch(g) shl 8) or ch(b)
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(px, 0, w, 0, 0, w, h)
        return ByteArrayOutputStream().also { out.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
            .also { out.recycle() }
    }

    /** The Settings icon images of each module: path in the module's zip → PNG. */
    private fun settingsIcons(context: Context, theme: ThemeSpec): Map<String, List<Pair<String, ByteArray>>> {
        val icons = iconTemplate(context)
        val base = Group.SETTINGS_ICONS.color(theme, Variant.LIGHT)
        val painted = HashMap<String, ByteArray>()
        return icons.modules.mapValues { (_, masks) ->
            masks.flatMap { (key, names) ->
                val png = painted.getOrPut(key) { paintIcon(context, key, base) }
                // A .webp name gets PNG data too: the theme engine decodes whatever is there
                icons.dirs.flatMap { dir -> names.map { "$dir/$it" to png } }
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
     */
    suspend fun build(context: Context, theme: ThemeSpec, groups: Set<Group>, wallpaper: ByteArray?): File = withContext(Dispatchers.Default) {
        require(groups.isNotEmpty()) { "En az bir bölüm seçin" }
        val modules = template(context).modules
        val icons = listOfNotNull(
            settingsIcons(context, theme).takeIf { Group.SETTINGS_ICONS in groups },
            blankTabAnims().takeIf { Group.TAB_BAR in groups },
        ).flatMap { it.entries }.groupBy({ it.key }, { it.value }).mapValues { (_, lists) -> lists.flatten() }
        val file = File(context.getExternalFilesDir(null), FILE_NAME)
        ZipOutputStream(file.outputStream().buffered()).use { zip ->
            zip.putEntry("description.xml", description(theme, groups).toByteArray())
            zip.putDirectory("preview/")
            zip.putEntry("preview/cover.jpg", preview(theme, groups, 1280, 2405).toJpgAndRecycle())
            zip.putEntry("preview/icon_small.jpg", preview(theme, groups, 951, 633).toJpgAndRecycle())
            if (wallpaper != null) {
                zip.putDirectory("wallpaper/")
                WALLPAPER_FILES.forEach { zip.putEntry(it, wallpaper) }
            }
            // Theme Manager skips a full theme without an `icons` entry ("zip file dir error");
            // an empty one gets it listed.
            zip.putStoredEntry("icons", emptyZip())
            for (module in (modules.keys + SETTINGS_ICON_COLORS.keys + EXTRA_COLORS.keys + icons.keys).toSortedSet()) {
                val inner = module(module, modules[module].orEmpty(), icons[module].orEmpty(), theme, groups) ?: continue
                zip.putEntry(module, inner)
            }
        }
        file
    }

    private fun emptyZip(): ByteArray = ByteArrayOutputStream().also { ZipOutputStream(it).close() }.toByteArray()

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
        val paths = files.keys + if (iconColors.isEmpty() && extras.isEmpty()) emptySet() else MAIN_FILES
        for (path in paths) {
            val variant = if (path.startsWith("night/")) Variant.DARK else Variant.LIGHT
            val lines = files[path].orEmpty().mapNotNull { (name, alpha) ->
                val group = classify(module, name)?.takeIf { it in groups && it != Group.SETTINGS_ICONS } ?: return@mapNotNull null
                colorLine(name, alpha, group.color(theme, variant))
            }.toMutableList()
            if (path in MAIN_FILES) {
                extras.forEach { lines += colorLine(it.name, it.alpha, it.group.color(theme, variant)) }
                if (module == SYSTEM_UI && Group.QUICK_SETTINGS in groups) {
                    QS_ON_CONTENT.forEach { lines += colorLine(it, "", 0xFFFFFFFF) }
                }
                val base = Group.SETTINGS_ICONS.color(theme, variant)
                iconColors.forEach { (name, shade) ->
                    lines += colorLine(name, "", if (shade == Shade.LIGHTER) blend(base, 0xFFFFFFFF, 0.3) else base)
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

    private fun description(theme: ThemeSpec, groups: Set<Group>): String {
        val version = System.currentTimeMillis() / 1000
        val brief = groups.sortedBy { it.ordinal }.joinToString(", ") { it.label }
        return """<?xml version="1.0" encoding="UTF-8"?><HnTheme>
<title>$TITLE</title>
<title-cn>$TITLE</title-cn>
<author>HonorToolbox</author>
<designer>${xmlEscape(theme.author.ifBlank { "HonorToolbox" })}</designer>
<screen>FHD</screen>
<version>$version</version>
<briefInfo>${xmlEscape(theme.name)} · ${xmlEscape(brief)}</briefInfo>
</HnTheme>
"""
    }

    private fun xmlEscape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    /** The light variant on the left half, the dark one on the right: a bar per group and a switch. */
    private fun preview(theme: ThemeSpec, groups: Set<Group>, w: Int, h: Int): Bitmap {
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val shown = Group.entries.filter { it in groups }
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
