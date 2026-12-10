package com.savsir.honortoolbox.features.icons

import android.content.Context
import android.content.Intent
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.Process
import com.savsir.honortoolbox.core.Shell
import com.savsir.honortoolbox.core.ShellResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipEntry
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
 *   `<activity class>.png`, plus `transparent_config.xml`. Without that file the launcher gives
 *   folders a flat, dark translucent background instead of the frosted-glass one; with
 *   `transparent` and `highlight` on, folders stay glass as in stock themes. That also puts a
 *   glass plate behind every icon, shaped by `icon_path.svg` / `icon_shortcut_mask.svg`, so both
 *   carry the style's own outline.
 */
object IconPack {

    const val TITLE = "HonorToolbox Icons"
    const val FILE_NAME = "HonorToolbox_Icons.hnt"
    const val THEME_MANAGER = "com.hihonor.android.thememanager"
    const val THEMES_DIR = "/sdcard/Android/data/$THEME_MANAGER/files/Download/Honor/Themes"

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

    /**
     * Renders every app in [style] and writes the theme to this app's external files folder,
     * where the shell can read it. [onProgress] gets (done, total).
     */
    suspend fun build(context: Context, style: IconStyle, onProgress: (Int, Int) -> Unit): File = withContext(Dispatchers.Default) {
        val (bg, fg) = style.colors(context)
        val list = apps(context)
        val icons = ByteArrayOutputStream()
        val previewIcons = mutableListOf<Bitmap>()
        ZipOutputStream(icons).use { zip ->
            zip.put("transparent_config.xml", TRANSPARENT_CONFIG.toByteArray())
            // The glass plate the launcher draws behind each icon takes this outline; without it
            // the stock rounded square shows past the corners of any other shape.
            val outline = style.shape.svg(IconRenderer.SIZE, IconRenderer.MARGIN).toByteArray()
            zip.put("icon_path.svg", outline)
            zip.put("icon_shortcut_mask.svg", outline)
            val written = HashSet<String>()
            list.forEachIndexed { i, app ->
                onProgress(i, list.size)
                val drawable = IconRenderer.loadIcon(context, app.info) ?: return@forEachIndexed
                val bmp = runCatching {
                    IconRenderer.render(drawable, style, bg, fg, packageName = app.packageName, context = context)
                }.getOrNull() ?: return@forEachIndexed
                val png = bmp.png()
                // The package name covers its main entry; the class name each launcher entry.
                for (name in listOf("${app.packageName}.png", "${app.className}.png")) {
                    if (written.add(name)) zip.put(name, png)
                }
                if (previewIcons.size < 24) previewIcons += bmp else bmp.recycle()
            }
            onProgress(list.size, list.size)
        }

        val file = File(context.getExternalFilesDir(null), FILE_NAME)
        ZipOutputStream(file.outputStream().buffered()).use { zip ->
            zip.put("description.xml", description(style).toByteArray())
            zip.putNextEntry(ZipEntry("preview/"))
            zip.closeEntry()
            zip.put("preview/icon_small.jpg", preview(previewIcons, bg, fg, 951, 633, 6).jpg())
            zip.put("preview/preview_icons_0.jpg", preview(previewIcons, bg, fg, 1280, 2405, 4).jpg())
            zip.putStored("icons", icons.toByteArray())
        }
        previewIcons.forEach { it.recycle() }
        file
    }

    /**
     * Copies [file] into Theme Manager's folder of local themes. Theme Manager is stopped first and
     * its unpacked copy of an earlier version removed, or it would keep showing the old icons.
     */
    suspend fun install(file: File): ShellResult {
        val dest = "$THEMES_DIR/$FILE_NAME"
        return Shell.run(
            "am force-stop $THEME_MANAGER; " +
                "mkdir -p ${Shell.quote(THEMES_DIR)} && " +
                "rm -rf ${Shell.quote("$THEMES_DIR/.cache/$FILE_NAME")} && " +
                "cp ${Shell.quote(file.absolutePath)} ${Shell.quote(dest)} && " +
                "chmod 666 ${Shell.quote(dest)}"
        )
    }

    /** Opens Theme Manager, where the user applies the theme. */
    fun openThemeManager(context: Context): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(THEME_MANAGER) ?: return false
        return runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true }.getOrDefault(false)
    }

    fun isThemeManagerInstalled(context: Context): Boolean =
        runCatching { context.packageManager.getPackageInfo(THEME_MANAGER, 0); true }.getOrDefault(false)

    private fun description(style: IconStyle): String {
        val version = System.currentTimeMillis() / 1000
        return """<?xml version="1.0" encoding="UTF-8"?><HnTheme>
<title>$TITLE</title>
<title-cn>$TITLE</title-cn>
<author>HonorToolbox</author>
<designer>HonorToolbox</designer>
<version>$version</version>
<briefInfo>${style.shape.label} · ${style.palette.label}</briefInfo>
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

    private fun Bitmap.png(): ByteArray = ByteArrayOutputStream().also { compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()

    private fun Bitmap.jpg(): ByteArray = ByteArrayOutputStream().also { compress(Bitmap.CompressFormat.JPEG, 88, it) }.toByteArray()
        .also { recycle() }

    private fun ZipOutputStream.put(name: String, data: ByteArray) {
        putNextEntry(ZipEntry(name))
        write(data)
        closeEntry()
    }

    /** Theme packs store the nested `icons` zip uncompressed. */
    private fun ZipOutputStream.putStored(name: String, data: ByteArray) {
        val crc = CRC32().apply { update(data) }
        putNextEntry(ZipEntry(name).apply {
            method = ZipEntry.STORED
            size = data.size.toLong()
            compressedSize = data.size.toLong()
            this.crc = crc.value
        })
        write(data)
        closeEntry()
    }
}
