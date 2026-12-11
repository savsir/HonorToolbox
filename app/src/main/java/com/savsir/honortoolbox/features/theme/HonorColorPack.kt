package com.savsir.honortoolbox.features.theme

import android.content.Context
import android.graphics.Bitmap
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
 */
object HonorColorPack {

    const val TITLE = "HonorToolbox Renkler"
    const val FILE_NAME = "HonorToolbox_Colors.hnt"

    /** Parts of the system UI that can be coloured separately, each from one role of the theme. */
    enum class Group(val label: String, val description: String, val role: ThemeRole) {
        QUICK_SETTINGS("Hızlı ayarlar", "Kontrol merkezinde açık olan kutucuklar ve ikonları", ThemeRole.CONTROL_CENTER),
        CONTROLS("Anahtarlar ve ilerleme çubukları", "Ayarlar ve uygulamalardaki switch, progress, seçim kutuları", ThemeRole.ACCENT),
        TAB_BAR("Alt sekme çubuğu", "Uygulamaların alt çubuğundaki seçili sekme ikonu ve yazısı", ThemeRole.ACCENT),
        OTHER("Diğer mavi vurgular", "Düğmeler, bağlantılar ve kalan mavi ayrıntılar", ThemeRole.ACCENT),
    }

    /** Modules whose colours all belong to the quick settings / control center. */
    private val QS_MODULES = setOf("com.android.systemui", "com.hihonor.controlcenter", "com.hihonor.desktop.systemui")
    private val TAB_WORDS = listOf("bottomnavigation", "bottombar", "tab_", "subtab")
    private val CONTROL_WORDS = listOf(
        "switch", "progress", "seekbar", "slider", "checkbox", "radio", "loading",
        "accent_magic", "magic_accent", "activated", "magic_control", "magic_primary", "master_color",
    )

    fun classify(module: String, name: String): Group {
        val n = name.lowercase()
        return when {
            module in QS_MODULES || n.startsWith("qs_") || "tile" in n -> Group.QUICK_SETTINGS
            TAB_WORDS.any { it in n } -> Group.TAB_BAR
            CONTROL_WORDS.any { it in n } -> Group.CONTROLS
            else -> Group.OTHER
        }
    }

    /** The template: per module, per theme file, the colour names and their alpha. */
    private class Template(val modules: Map<String, Map<String, List<Pair<String, String>>>>)

    @Volatile private var template: Template? = null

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

    /** Writes the theme to this app's external files folder, where the shell can read it. */
    suspend fun build(context: Context, theme: ThemeSpec, groups: Set<Group>): File = withContext(Dispatchers.Default) {
        require(groups.isNotEmpty()) { "En az bir bölüm seçin" }
        val modules = template(context).modules
        val file = File(context.getExternalFilesDir(null), FILE_NAME)
        ZipOutputStream(file.outputStream().buffered()).use { zip ->
            zip.putEntry("description.xml", description(theme, groups).toByteArray())
            zip.putDirectory("preview/")
            zip.putEntry("preview/cover.jpg", preview(theme, groups, 1280, 2405).toJpgAndRecycle())
            zip.putEntry("preview/icon_small.jpg", preview(theme, groups, 951, 633).toJpgAndRecycle())
            for ((module, files) in modules.toSortedMap()) {
                val inner = module(module, files, theme, groups) ?: continue
                zip.putEntry(module, inner)
            }
        }
        file
    }

    /** One package's nested zip, or null when none of its colours is in [groups]. */
    private fun module(
        module: String,
        files: Map<String, List<Pair<String, String>>>,
        theme: ThemeSpec,
        groups: Set<Group>,
    ): ByteArray? {
        val xmls = files.mapNotNull { (path, entries) ->
            val variant = if (path.startsWith("night/")) Variant.DARK else Variant.LIGHT
            val lines = entries.mapNotNull { (name, alpha) ->
                val group = classify(module, name)
                if (group !in groups) return@mapNotNull null
                val rgb = "%06X".format(theme.color(group.role, variant) and 0xFFFFFF)
                """    <color name="$name">#$alpha$rgb</color>"""
            }
            if (lines.isEmpty()) null
            else path to ("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n" + lines.joinToString("\n") + "\n</resources>\n")
        }
        if (xmls.isEmpty()) return null
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            val written = HashSet<String>()
            for ((path, xml) in xmls.sortedBy { it.first.count { c -> c == '/' } }) {
                parentDirs(path).filter { written.add(it) }.forEach { zip.putDirectory(it) }
                zip.putEntry(path, xml.toByteArray())
            }
        }
        return out.toByteArray()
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
                paint.color = theme.color(group.role, variant).toInt()
                val r = rowH * 0.28f
                val cy = top + rowH / 2
                // A switch in the "on" position, in the group's colour
                c.drawRoundRect(RectF(right - pad * 2 - r * 3.4f, cy - r, right - pad * 2, cy + r), r, r, paint)
                paint.color = 0xFFFFFFFF.toInt()
                c.drawCircle(right - pad * 2 - r, cy, r * 0.75f, paint)
                paint.color = theme.color(group.role, variant).toInt()
                c.drawRoundRect(RectF(left + pad * 2, cy - r * 0.35f, left + (right - left) * 0.45f, cy + r * 0.35f), r * 0.35f, r * 0.35f, paint)
            }
        }
        return out
    }
}
