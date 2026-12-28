package com.savsir.honortoolbox.features.icons

import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.os.Process
import android.util.DisplayMetrics
import com.savsir.honortoolbox.features.theme.ActiveColor
import com.savsir.honortoolbox.features.theme.putDirectory
import com.savsir.honortoolbox.features.theme.putEntry
import com.savsir.honortoolbox.features.theme.toPng
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.zip.ZipOutputStream

/**
 * Draws the icon part of a MagicOS theme (.hnt) from the apps on this phone; `HonorColorPack`
 * puts it into the colour theme it hands to Honor's Theme Manager.
 *
 * The parts, as Theme Manager accepts them (checked on MagicOS 11 / Theme Manager 20.1):
 * - `icons`: a nested zip with one 192 px PNG per launcher activity, named `<package>.png` and
 *   `<activity class>.png`, and one `<package>.png` for every other installed package with an
 *   icon, system ones included (the framework themes an app's icon wherever it is drawn, e.g. in
 *   Settings > Apps, not only on the home screen), plus `transparent_config.xml`. Without that file the launcher gives
 *   folders a flat, dark translucent background instead of the frosted-glass one; with
 *   `transparent` and `highlight` on, folders stay glass as in stock themes. That also puts a
 *   glass plate behind every icon, shaped by `icon_path.svg` / `icon_shortcut_mask.svg`, and one
 *   behind folders and the folder's "Add" button, shaped by `folder_path.svg`; all three carry
 *   the style's own outline, or the stock rounded square shows as a second plate.
 *   Apps installed after the theme was made have no PNG in it. The framework
 *   (`HwResourcesImpl.addIconBackgroundInner`) scales their own icon to the bounds of
 *   `icon_mask.png`, cuts it to that mask and draws it over `icon_background*.png`; without a mask
 *   the icon stays square.
 * - `com.hihonor.android.launcher`: the launcher's `folder_add_icon`, the folder's "Add" button,
 *   as a bare white "+". The stock image has a translucent rounded square baked in, which shows
 *   as a second plate on top of the glass one in any other shape. Icon-only themes may carry
 *   such modules (MagicOS 11 Liquid Glass icons does).
 */
object IconPack {

    /** Keeps launcher folders frosted glass while the icon theme is applied. */
    private const val TRANSPARENT_CONFIG = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<HnTheme>
  <transparent>true</transparent>
  <highlight>true</highlight>
</HnTheme>
"""

    /** One launcher entry and its original icon source. */
    data class App(val packageName: String, val className: String, val label: String, val info: LauncherActivityInfo)

    /**
     * Every launcher activity of this user and its other profiles (work profile), own app included,
     * sorted by label. Theme icons are looked up by name alone, so an app installed in several
     * profiles is listed once, this user's copy first.
     */
    fun apps(context: Context): List<App> {
        val la = context.getSystemService(LauncherApps::class.java)
        val me = Process.myUserHandle()
        val otherProfiles = runCatching { la.profiles }.getOrDefault(emptyList()).filter { it != me }
        return (la.getActivityList(null, me) +
            otherProfiles.flatMap { runCatching { la.getActivityList(null, it) }.getOrDefault(emptyList()) })
            .distinctBy { it.componentName }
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
            // For apps the theme has no icon for: cut to the same shape, over a plate in the theme's
            // colour that fills in behind icons with transparent parts.
            zip.putEntry("icon_mask.png", IconRenderer.plate(style.shape, Color.BLACK))
            zip.putEntry("icon_background_01.png", IconRenderer.plate(style.shape, bg))
            // Empty, but needed: the framework skips the backgrounds when the theme has no border.
            zip.putEntry("icon_border.png", IconRenderer.plate(style.shape, Color.TRANSPARENT))
            val written = HashSet<String>()
            list.forEachIndexed { i, app ->
                onProgress(i, total)
                val bmp = renderWithFallback(
                    context = context,
                    primary = IconRenderer.loadIcon(context, app.info),
                    fallbackLoader = { runCatching { app.info.getIcon(DisplayMetrics.DENSITY_XXXHIGH) }.getOrNull() },
                    style = style,
                    bg = bg,
                    fg = fg,
                    packageName = app.packageName,
                    className = app.className,
                ) ?: return@forEachIndexed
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
                val bmp = renderWithFallback(
                    context = context,
                    primary = IconRenderer.loadIcon(context, app),
                    fallbackLoader = { runCatching { context.packageManager.getApplicationIcon(app) }.getOrNull() },
                    style = style,
                    bg = bg,
                    fg = fg,
                    packageName = app.packageName,
                    className = app.className,
                ) ?: return@forEachIndexed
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

    private fun renderWithFallback(
        context: Context,
        primary: Drawable?,
        fallbackLoader: () -> Drawable?,
        style: IconStyle,
        bg: Int,
        fg: Int,
        packageName: String,
        className: String? = null,
    ): Bitmap? {
        primary?.let { d ->
            runCatching {
                IconRenderer.render(d, style, bg, fg, packageName = packageName, className = className, context = context)
            }.getOrNull()?.let { return it }
        }
        return fallbackLoader()?.let { d ->
            runCatching {
                IconRenderer.render(d, style, bg, fg, packageName = packageName, className = className, context = context)
            }.getOrNull()
        }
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
}
