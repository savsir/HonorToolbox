package com.savsir.honortoolbox.features.icons

import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.Process
import com.savsir.honortoolbox.features.theme.ActiveColor
import com.savsir.honortoolbox.features.theme.putDirectory
import com.savsir.honortoolbox.features.theme.putEntry
import com.savsir.honortoolbox.features.theme.putStoredEntry
import com.savsir.honortoolbox.features.theme.toJpgAndRecycle
import com.savsir.honortoolbox.features.theme.toPng
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipOutputStream

/**
 * Builds a MagicOS icon theme (.hnt) from the apps on this phone and hands it to Honor's Theme
 * Manager, which then offers it like any downloaded icon theme.
 *
 * Layout, as Theme Manager accepts it (checked on MagicOS 11 / Theme Manager 20.1):
 * - `description.xml`: `<HnTheme>` with `extraContentFlag` 5, which marks an icons-only theme.
 * - `preview/` (the directory entry itself is required: without it the theme is rejected with
 *   "zip file dir error"), `preview/icon_small.jpg`, `preview/preview_icons_0.jpg`.
 * - `icons`: a nested zip with one 192 px PNG per launcher activity, named `<package>.png` and
 *   `<activity class>.png`, and one `<package>.png` for every other installed package with an
 *   icon, system ones included (the framework themes an app's icon wherever it is drawn, e.g. in
 *   Settings > Apps, not only on the home screen), plus `transparent_config.xml`. Without that file the launcher gives
 *   folders a flat, dark translucent background instead of the frosted-glass one; with
 *   `transparent` and `highlight` on, folders stay glass as in stock themes. That also puts a
 *   glass plate behind every icon, shaped by `icon_path.svg` / `icon_shortcut_mask.svg`, and one
 *   behind folders and the folder's "Add" button, shaped by `folder_path.svg`; all three carry
 *   the style's own outline, or the stock rounded square shows as a second plate.
 * - `com.hihonor.android.launcher`: the launcher's `folder_add_icon`, the folder's "Add" button,
 *   as a bare white "+". The stock image has a translucent rounded square baked in, which shows
 *   as a second plate on top of the glass one in any other shape. Icon-only themes may carry
 *   such modules (MagicOS 11 Liquid Glass icons does).
 */
object IconPack {

    const val TITLE = "HonorToolbox Icons"
    const val FILE_NAME = "HonorToolbox_Icons.hnt"

    /** Keeps launcher folders frosted glass while the icon theme is applied. */
    private const val TRANSPARENT_CONFIG = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<HnTheme>
  <transparent>true</transparent>
  <highlight>true</highlight>
</HnTheme>
"""

    /** One launcher entry and its original icon source. */
    data class App(val packageName: String, val className: String, val label: String, val info: LauncherActivityInfo)

    /** Every launcher activity of this user, own app included, sorted by label. */
    fun apps(context: Context): List<App> {
        val la = context.getSystemService(LauncherApps::class.java)
        return la.getActivityList(null, Process.myUserHandle())
            .map { App(it.componentName.packageName, it.componentName.className, it.label.toString(), it) }
            .sortedBy { it.label.lowercase() }
    }

    /** Rendered icon zip + launcher module, reusable by standalone icon packs and colour themes. */
    class IconsBundle(
        val iconsZip: ByteArray,
        val launcherZip: ByteArray,
        val previewIcons: List<Bitmap>,
        val bg: Int,
        val fg: Int,
    ) {
        fun recyclePreviews() = previewIcons.forEach { it.recycle() }
    }

    /**
     * Renders every app in [style] (using [shared] when following the main colour) and returns the
     * nested `icons` and launcher zips. [onProgress] gets (done, total).
     */
    suspend fun buildIconsBundle(
        context: Context,
        style: IconStyle,
        shared: ActiveColor? = null,
        collectPreview: Boolean = false,
        onProgress: (Int, Int) -> Unit,
    ): IconsBundle = withContext(Dispatchers.Default) {
        val (bg, fg) = style.colors(context, shared)
        val list = apps(context)
        val launcherPackages = list.mapTo(HashSet()) { it.packageName }
        // Packages with no launcher entry still show their icon in Settings, the share sheet,
        // notifications and so on; the theme replaces those too.
        val others = context.packageManager.getInstalledApplications(0)
            .filter { it.packageName !in launcherPackages && it.icon != 0 }
            .sortedBy { it.packageName }
        val total = list.size + others.size
        val icons = ByteArrayOutputStream()
        val previewIcons = mutableListOf<Bitmap>()
        ZipOutputStream(icons).use { zip ->
            zip.putEntry("transparent_config.xml", TRANSPARENT_CONFIG.toByteArray())
            // The glass plate the launcher draws behind each icon takes this outline; without it
            // the stock rounded square shows past the corners of any other shape.
            val outline = style.shape.svg(IconRenderer.SIZE, IconRenderer.MARGIN).toByteArray()
            zip.putEntry("icon_path.svg", outline)
            zip.putEntry("icon_shortcut_mask.svg", outline)
            zip.putEntry("folder_path.svg", outline)
            val written = HashSet<String>()
            list.forEachIndexed { i, app ->
                onProgress(i, total)
                val drawable = IconRenderer.loadIcon(context, app.info) ?: return@forEachIndexed
                val bmp = runCatching {
                    IconRenderer.render(drawable, style, bg, fg, packageName = app.packageName, context = context)
                }.getOrNull() ?: return@forEachIndexed
                val png = bmp.toPng()
                // The package name covers its main entry; the class name each launcher entry.
                for (name in listOf("${app.packageName}.png", "${app.className}.png")) {
                    if (written.add(name)) zip.putEntry(name, png)
                }
                if (collectPreview && previewIcons.size < 24) previewIcons += bmp else bmp.recycle()
            }
            others.forEachIndexed { i, app ->
                onProgress(list.size + i, total)
                val name = "${app.packageName}.png"
                if (name in written) return@forEachIndexed
                val drawable = IconRenderer.loadIcon(context, app) ?: return@forEachIndexed
                val bmp = runCatching {
                    IconRenderer.render(drawable, style, bg, fg, packageName = app.packageName, context = context)
                }.getOrNull() ?: return@forEachIndexed
                zip.putEntry(name, bmp.toPng())
                written += name
                bmp.recycle()
            }
            onProgress(total, total)
        }
        IconsBundle(
            iconsZip = icons.toByteArray(),
            launcherZip = launcherModule(),
            previewIcons = previewIcons,
            bg = bg,
            fg = fg,
        )
    }

    /**
     * Renders every app in [style] and writes the theme to this app's external files folder,
     * where the shell can read it. [onProgress] gets (done, total).
     */
    suspend fun build(
        context: Context,
        style: IconStyle,
        shared: ActiveColor? = null,
        onProgress: (Int, Int) -> Unit,
    ): File = withContext(Dispatchers.Default) {
        val bundle = buildIconsBundle(context, style, shared, collectPreview = true, onProgress)
        val file = File(context.getExternalFilesDir(null), FILE_NAME)
        try {
            ZipOutputStream(file.outputStream().buffered()).use { zip ->
                zip.putEntry("description.xml", description(style).toByteArray())
                zip.putDirectory("preview/")
                zip.putEntry(
                    "preview/icon_small.jpg",
                    preview(bundle.previewIcons, bundle.bg, bundle.fg, 951, 633, 6).toJpgAndRecycle(),
                )
                zip.putEntry(
                    "preview/preview_icons_0.jpg",
                    preview(bundle.previewIcons, bundle.bg, bundle.fg, 1280, 2405, 4).toJpgAndRecycle(),
                )
                zip.putStoredEntry("icons", bundle.iconsZip)
                zip.putStoredEntry(LAUNCHER, bundle.launcherZip)
            }
        } finally {
            bundle.recyclePreviews()
        }
        file
    }

    internal const val LAUNCHER = "com.hihonor.android.launcher"

    /**
     * The launcher's resources: `folder_add_icon` without its plate. The stock file is a 256 px
     * xxxhdpi PNG with a white "+" 93 px long and 10 px thick; the xxhdpi copy is drawn at the
     * same size on screen. Both day and night folders, as theme lookup keeps them apart.
     */
    private fun launcherModule(): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            val images = listOf("drawable-xxxhdpi" to 256, "drawable-xxhdpi" to 192).map { (dir, px) -> dir to addIcon(px) }
            for (root in listOf("", "night/")) {
                if (root.isNotEmpty()) zip.putDirectory(root)
                zip.putDirectory("${root}res/")
                for ((dir, png) in images) {
                    zip.putDirectory("${root}res/$dir/")
                    zip.putEntry("${root}res/$dir/folder_add_icon.png", png)
                }
            }
        }
        return out.toByteArray()
    }

    /** A white "+" on transparent, [px] square, proportioned like the stock `folder_add_icon`. */
    private fun addIcon(px: Int): ByteArray {
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val k = px / 256f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            strokeWidth = 10f * k
            strokeCap = Paint.Cap.ROUND
        }
        val c = px / 2f
        val half = 46.5f * k - paint.strokeWidth / 2
        Canvas(bmp).apply {
            drawLine(c - half, c, c + half, c, paint)
            drawLine(c, c - half, c, c + half, paint)
        }
        return bmp.toPng().also { bmp.recycle() }
    }

    private fun description(style: IconStyle): String {
        val version = System.currentTimeMillis() / 1000
        return """<?xml version="1.0" encoding="UTF-8"?><HnTheme>
<title>$TITLE</title>
<title-cn>$TITLE</title-cn>
<author>HonorToolbox</author>
<designer>HonorToolbox</designer>
<version>$version</version>
<briefInfo>${style.shape.label} · ${style.paletteSummary}</briefInfo>
<extra>{"extraContentFlag":"5"}</extra>
</HnTheme>
"""
    }

    /** A grid of [icons] on a soft gradient of the two colours. */
    private fun preview(icons: List<Bitmap>, bg: Int, fg: Int, w: Int, h: Int, columns: Int): Bitmap {
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val top = blend(bg, 0xFFFFFFFF.toInt(), 0.35f)
        val bottom = blend(bg, fg, 0.35f)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, h.toFloat(), top, bottom, Shader.TileMode.CLAMP)
        })
        if (icons.isEmpty()) return out
        val cell = w / columns.toFloat()
        val iconSize = cell * 0.7f
        val rows = minOf((icons.size + columns - 1) / columns, (h / cell).toInt())
        val startY = (h - rows * cell) / 2f
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        icons.take(rows * columns).forEachIndexed { i, icon ->
            val x = (i % columns) * cell + (cell - iconSize) / 2f
            val y = startY + (i / columns) * cell + (cell - iconSize) / 2f
            c.drawBitmap(icon, null, android.graphics.RectF(x, y, x + iconSize, y + iconSize), paint)
        }
        return out
    }

    private fun blend(a: Int, b: Int, t: Float): Int {
        fun ch(shift: Int) = (((a shr shift) and 0xFF) * (1 - t) + ((b shr shift) and 0xFF) * t).toInt()
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }
}
