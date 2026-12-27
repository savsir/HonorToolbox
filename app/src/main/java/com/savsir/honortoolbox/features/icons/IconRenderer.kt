package com.savsir.honortoolbox.features.icons

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.DisplayMetrics
import android.util.TypedValue
import androidx.core.content.res.ResourcesCompat
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.features.theme.toPng
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Draws Pixel-style themed icons: one glyph in the foreground colour on the chosen shape in
 * the background colour. The glyph is the app's own monochrome layer when it has one (Android 13+),
 * otherwise one extracted and tonally preserved from the original icon via [IconGlyphProcessor].
 */
object IconRenderer {

    /** Edge of the PNGs MagicOS icon packs carry (xxhdpi launcher size). */
    const val SIZE = 192

    /** Transparent border around the shape, as in MagicOS's own icon packs (shape spans 5..186). */
    const val MARGIN = 5.5f

    /** [shape] alone, filled with [color], as a PNG laid out exactly like the rendered icons. */
    fun plate(shape: IconShape, color: Int): ByteArray {
        val bmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        Canvas(bmp).drawPath(shape.path(SIZE.toFloat(), MARGIN), paint)
        return bmp.toPng().also { bmp.recycle() }
    }

    /**
     * The app's icon straight from its own resources. The launcher icon the system hands out can
     * already be a theme's replacement PNG, which would theme our own previous output.
     */
    fun loadIcon(context: Context, info: LauncherActivityInfo): Drawable? {
        val ai = info.activityInfo
        return loadOwnIcon(context, ai.applicationInfo, ai.iconResource)
            ?: runCatching { info.getIcon(DisplayMetrics.DENSITY_XXXHIGH) }.getOrNull()
    }

    /** The icon of an app with no launcher entry (system services and the like), from its resources. */
    fun loadIcon(context: Context, app: ApplicationInfo): Drawable? =
        loadOwnIcon(context, app, 0) ?: runCatching { context.packageManager.getApplicationIcon(app) }.getOrNull()

    private fun loadOwnIcon(context: Context, app: ApplicationInfo, iconResource: Int): Drawable? {
        val res = runCatching { context.packageManager.getResourcesForApplication(app) }.getOrNull()
        if (res != null) {
            val appTheme = runCatching {
                if (app.theme != 0) res.newTheme().apply { applyStyle(app.theme, true) } else null
            }.getOrNull()
            val primaryId = iconResource.takeIf { it != 0 } ?: app.icon
            val primary = loadDrawable(res, primaryId, appTheme)
            if (primary != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                primary is AdaptiveIconDrawable && primary.monochrome != null
            ) {
                return primary
            }
            val fallbackId = app.icon
            if (fallbackId != 0 && fallbackId != primaryId) {
                val fallback = loadDrawable(res, fallbackId, appTheme)
                if (fallback != null) {
                    val fallbackHasMono = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        fallback is AdaptiveIconDrawable && fallback.monochrome != null
                    if (primary == null || fallbackHasMono ||
                        (fallback is AdaptiveIconDrawable && primary !is AdaptiveIconDrawable)
                    ) {
                        return fallback
                    }
                }
            }
            if (primary != null) return primary
        }
        return null
    }

    private fun inflateXml(res: Resources, xmlId: Int, appTheme: Resources.Theme?): Drawable? {
        if (appTheme != null) {
            runCatching {
                val parser = res.getXml(xmlId)
                try {
                    Drawable.createFromXml(res, parser, appTheme)
                } finally {
                    parser.close()
                }
            }.getOrNull()?.let { return it }
        }
        return runCatching {
            val parser = res.getXml(xmlId)
            try {
                Drawable.createFromXml(res, parser, null)
            } finally {
                parser.close()
            }
        }.getOrNull()
    }

    private fun loadDrawable(res: Resources, id: Int, appTheme: Resources.Theme? = null): Drawable? {
        if (id == 0) return null
        // 1. Inflate XML drawables (e.g. mipmap-anydpi-v26 / v33 <adaptive-icon>) directly from
        // the APK's XML parser, bypassing MagicOS's HwResourcesImpl icon-theme interception so
        // AdaptiveIconDrawable, its unmasked foreground, and its Android 13 <monochrome> layer stay intact.
        val tv = TypedValue()
        val isXml = runCatching {
            res.getValue(id, tv, true)
            tv.type == TypedValue.TYPE_STRING &&
                tv.string?.toString()?.endsWith(".xml", ignoreCase = true) == true
        }.getOrDefault(false)
        if (isXml) {
            val xmlId = tv.resourceId.takeIf { it != 0 } ?: id
            inflateXml(res, xmlId, appTheme)?.let { return it }
        }

        // 2. For legacy raster icons (PNG/WebP), decode the highest-density raw stream directly
        // via AssetManager instead of going through HwResourcesImpl's theme-masked bitmap cache.
        val densityTv = TypedValue()
        runCatching {
            res.getValueForDensity(id, DisplayMetrics.DENSITY_XXXHIGH, densityTv, true)
            val rawId = densityTv.resourceId.takeIf { it != 0 } ?: id
            val assetPath = densityTv.string?.toString()
            if (densityTv.type == TypedValue.TYPE_STRING &&
                assetPath?.endsWith(".xml", ignoreCase = true) == true
            ) {
                inflateXml(res, rawId, appTheme)
            } else {
                val bmp = if (assetPath != null) {
                    runCatching {
                        res.assets.openNonAssetFd(densityTv.assetCookie, assetPath).use { afd ->
                            afd.createInputStream().use { BitmapFactory.decodeStream(it) }
                        }
                    }.getOrNull()
                } else {
                    null
                } ?: res.openRawResource(rawId).use { BitmapFactory.decodeStream(it) }
                bmp?.let { BitmapDrawable(res, it) }
            }
        }.getOrNull()?.let { return it }

        // 3. Standard fallbacks.
        runCatching { ResourcesCompat.getDrawableForDensity(res, id, DisplayMetrics.DENSITY_XXXHIGH, appTheme) }
            .getOrNull()?.let { return it }
        return runCatching { ResourcesCompat.getDrawable(res, id, appTheme) }.getOrNull()
    }

    /**
     * One finished icon of [size] pixels for [icon] in [style] with colours [bg] and [fg].
     * Optional [packageName] and [context] enable Pixel stock overrides for system apps,
     * per-package optical sizing (e.g. Firefox), and direct monochrome extraction.
     */
    fun render(
        icon: Drawable,
        style: IconStyle,
        bg: Int,
        fg: Int,
        size: Int = SIZE,
        packageName: String? = null,
        className: String? = null,
        context: Context? = null,
    ): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val margin = MARGIN * size / SIZE
        val shape = style.shape.path(size.toFloat(), margin)
        canvas.drawPath(shape, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bg })

        canvas.save()
        canvas.clipPath(shape)
        val stockRes = if (context != null) stockPixelOverride(packageName, className) else null
        val pkgScale = packageScale(packageName)
        if (stockRes != null && context != null && drawStockPixelIcon(canvas, context, stockRes, style, fg, size, margin)) {
            // Rendered using stock Pixel vector glyph.
        } else if (!drawAppMonochrome(canvas, icon, style, fg, size, margin, pkgScale)) {
            drawExtractedGlyph(
                canvas = canvas,
                icon = icon,
                style = style,
                fg = fg,
                size = size,
                margin = margin,
                pkgScale = pkgScale,
            )
        }
        canvas.restore()
        return out
    }

    private fun stockPixelOverride(packageName: String?, className: String?): Int? = when (packageName) {
        "com.android.settings", "com.hihonor.settings" -> R.drawable.ic_pixel_settings
        "com.hihonor.camera", "com.huawei.camera", "com.android.camera", "com.android.camera2" -> R.drawable.ic_pixel_camera
        "com.hihonor.contacts", "com.huawei.contacts", "com.android.contacts" ->
            if (className != null && (className.contains("Dial", ignoreCase = true) || className.contains("Phone", ignoreCase = true))) {
                null
            } else {
                R.drawable.ic_pixel_contacts
            }
        "com.hihonor.gamecenter", "com.hihonor.gamebox", "com.huawei.gamebox" -> R.drawable.ic_pixel_gamecenter
        "com.rarlab.rar" -> R.drawable.ic_pixel_rar
        "com.hihonor.magictranslate", "com.hihonor.translate", "com.huawei.translate", "com.google.android.apps.translate" ->
            R.drawable.ic_pixel_translate
        "com.hihonor.android.totemweather", "com.huawei.android.totemweather", "com.hihonor.weather", "com.huawei.weather" ->
            R.drawable.ic_pixel_weather
        "com.hihonor.filemanager", "com.hihonor.hidisk", "com.huawei.filemanager", "com.huawei.hidisk" ->
            R.drawable.ic_pixel_files
        "com.hihonor.calendar", "com.huawei.calendar", "com.android.calendar" -> R.drawable.ic_pixel_calendar
        "trendyol.com", "com.trendyol" -> R.drawable.ic_pixel_trendyol
        else -> null
    }

    private fun packageScale(packageName: String?): Float = when (packageName) {
        "org.mozilla.firefox", "org.mozilla.firefox_beta", "org.mozilla.fenix", "org.mozilla.focus" -> 0.80f
        else -> 1f
    }

    private fun drawStockPixelIcon(
        canvas: Canvas,
        context: Context,
        resId: Int,
        style: IconStyle,
        fg: Int,
        size: Int,
        margin: Float,
    ): Boolean {
        val d = runCatching { ResourcesCompat.getDrawable(context.resources, resId, context.theme) }.getOrNull()
            ?: return false
        val inner = (size - 2f * margin).coerceAtLeast(1f)
        val (safeW, safeH) = style.shape.safeSpan
        val span = (inner * 0.62f * min(safeW, safeH)).roundToInt().coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(span, span, Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, span, span)
        d.draw(Canvas(bmp))

        val px = IntArray(span * span)
        bmp.getPixels(px, 0, span, 0, 0, span, span)
        val fgRgb = fg and 0x00FFFFFF
        for (i in px.indices) {
            px[i] = (px[i] and (0xFF shl 24)) or fgRgb
        }
        bmp.setPixels(px, 0, span, 0, 0, span, span)

        val left = (size - span) / 2f
        val top = (size - span) / 2f
        canvas.drawBitmap(
            bmp,
            null,
            RectF(left, top, left + span, top + span),
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG),
        )
        bmp.recycle()
        return true
    }

    /**
     * Draws the app's own Android 13+ monochrome layer inside the shape's [margin] and `safeSpan` bounds.
     * Returns false when unavailable or defective (empty, solid block, or mislabelled colour layer).
     */
    private fun drawAppMonochrome(
        canvas: Canvas,
        icon: Drawable,
        style: IconStyle,
        fg: Int,
        size: Int,
        margin: Float,
        pkgScale: Float,
    ): Boolean {
        if (!style.useAppMonochrome || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            icon !is AdaptiveIconDrawable
        ) {
            return false
        }
        val mono = icon.monochrome ?: return false
        val innerSize = 256
        val layer = drawLayer(prepareForSoftwareDraw(mono), innerSize)
        val px = IntArray(innerSize * innerSize)
        layer.getPixels(px, 0, innerSize, 0, 0, innerSize, innerSize)
        layer.recycle()

        val alpha = IconGlyphProcessor.validateAndNormalizeMonochrome(px, innerSize) ?: return false

        val fgRgb = fg and 0x00FFFFFF
        val tintedPx = IntArray(alpha.size) { i ->
            (alpha[i].coerceIn(0, 255) shl 24) or fgRgb
        }
        val tinted = Bitmap.createBitmap(innerSize, innerSize, Bitmap.Config.ARGB_8888)
        tinted.setPixels(tintedPx, 0, innerSize, 0, 0, innerSize, innerSize)
        val (safeW, safeH) = style.shape.safeSpan
        val drawSpan = (size - 2f * margin) * min(safeW, safeH) * pkgScale
        val offset = (size - drawSpan) / 2f
        canvas.drawBitmap(
            tinted,
            null,
            RectF(offset, offset, offset + drawSpan, offset + drawSpan),
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG),
        )
        tinted.recycle()
        return true
    }

    private fun drawExtractedGlyph(
        canvas: Canvas,
        icon: Drawable,
        style: IconStyle,
        fg: Int,
        size: Int,
        margin: Float,
        pkgScale: Float,
    ) {
        val innerSize = 256
        val alpha: IntArray = if (icon is AdaptiveIconDrawable) {
            val fgDrawable = icon.foreground
            val fgPx = if (fgDrawable != null) {
                val fgLayer = drawLayer(prepareForSoftwareDraw(fgDrawable), innerSize)
                val px = IntArray(innerSize * innerSize)
                fgLayer.getPixels(px, 0, innerSize, 0, 0, innerSize, innerSize)
                fgLayer.recycle()
                px
            } else {
                null
            }

            val cleanFg = fgPx?.let { IconGlyphProcessor.tryExtractCleanForeground(it, innerSize) }
                ?.takeIf { IconGlyphProcessor.isMaskHealthy(it) }
            val floatingBadge = if (cleanFg == null && fgPx != null && IconGlyphProcessor.isFloatingForeground(fgPx, innerSize)) {
                IconGlyphProcessor.generateLegacyMono(fgPx, innerSize)
                    .takeIf { IconGlyphProcessor.isMaskHealthy(it) }
            } else {
                null
            }
            if (cleanFg != null) {
                cleanFg
            } else if (floatingBadge != null) {
                floatingBadge
            } else {
                // Exact 1.5x (108dp / 72dp) adaptive layer sizing matching drawLayer().
                val extra = innerSize / 4
                val bitmapSize = innerSize + 2 * extra
                val flat = Bitmap.createBitmap(bitmapSize, bitmapSize, Bitmap.Config.ARGB_8888)
                val flatCanvas = Canvas(flat)
                icon.background?.let {
                    val safeBg = prepareForSoftwareDraw(it)
                    safeBg.setBounds(0, 0, bitmapSize, bitmapSize)
                    safeBg.draw(flatCanvas)
                }
                fgDrawable?.let {
                    val safeFg = prepareForSoftwareDraw(it)
                    safeFg.setBounds(0, 0, bitmapSize, bitmapSize)
                    safeFg.draw(flatCanvas)
                }
                val flatPx = IntArray(bitmapSize * bitmapSize)
                flat.getPixels(flatPx, 0, bitmapSize, 0, 0, bitmapSize, bitmapSize)
                flat.recycle()

                val monoAlpha = IconGlyphProcessor.generateAdaptiveMono(flatPx, bitmapSize, innerSize)
                if (IconGlyphProcessor.isMaskHealthy(monoAlpha) || fgPx == null) {
                    monoAlpha
                } else {
                    val fgAlpha = IntArray(fgPx.size) { (fgPx[it] ushr 24) and 0xFF }
                    if (IconGlyphProcessor.isMaskHealthy(fgAlpha)) fgAlpha else monoAlpha
                }
            }
        } else {
            val safeIcon = prepareForSoftwareDraw(icon)
            val bmp = Bitmap.createBitmap(innerSize, innerSize, Bitmap.Config.ARGB_8888)
            safeIcon.setBounds(0, 0, innerSize, innerSize)
            safeIcon.draw(Canvas(bmp))
            val px = IntArray(innerSize * innerSize)
            bmp.getPixels(px, 0, innerSize, 0, 0, innerSize, innerSize)
            bmp.recycle()
            IconGlyphProcessor.generateLegacyMono(px, innerSize)
        }

        val bounds = IconGlyphProcessor.findOpticalBounds(alpha, innerSize) ?: return
        val bw = bounds.width
        val bh = bounds.height
        val fgRgb = fg and 0x00FFFFFF
        val tintedPx = IntArray(bw * bh)
        for (y in 0 until bh) {
            val srcRow = (bounds.minY + y) * innerSize + bounds.minX
            val dstRow = y * bw
            for (x in 0 until bw) {
                tintedPx[dstRow + x] = (alpha[srcRow + x].coerceIn(0, 255) shl 24) or fgRgb
            }
        }
        val tinted = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        tinted.setPixels(tintedPx, 0, bw, 0, 0, bw, bh)

        val inner = (size - 2f * margin).coerceAtLeast(1f)
        val (safeW, safeH) = style.shape.safeSpan
        val shapeSafe = inner * min(safeW, safeH)
        val glyphFrac = maxOf(bw, bh) / innerSize.toFloat()
        val normalizedFrac = when {
            glyphFrac > 0.68f -> 0.66f
            glyphFrac < 0.42f -> min(glyphFrac * 1.55f, 0.56f)
            else -> glyphFrac
        }
        val targetMax = (shapeSafe * normalizedFrac * style.glyphScale * pkgScale)
            .coerceIn(shapeSafe * 0.28f, shapeSafe * 0.86f)
        val scale = targetMax / maxOf(bw, bh).toFloat()
        val drawW = bw * scale
        val drawH = bh * scale
        val left = (size - drawW) / 2f
        val top = (size - drawH) / 2f

        canvas.drawBitmap(
            tinted,
            null,
            RectF(left, top, left + drawW, top + drawH),
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG),
        )
        tinted.recycle()
    }

    /** Clones shared drawable state and converts HARDWARE bitmaps to ARGB_8888 for software Canvas draws. */
    private fun prepareForSoftwareDraw(d: Drawable, res: Resources? = null): Drawable {
        val state = d.constantState
        val copy = (if (state != null) {
            if (res != null) state.newDrawable(res) else state.newDrawable()
        } else {
            d
        }).mutate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            copy is BitmapDrawable &&
            copy.bitmap?.config == Bitmap.Config.HARDWARE
        ) {
            val sw = copy.bitmap.copy(Bitmap.Config.ARGB_8888, false)
            if (sw != null) return BitmapDrawable(res, sw)
        }
        return copy
    }

    /** Draws an adaptive-icon layer: 108dp with the visible 72dp in the middle of [size]. */
    private fun drawLayer(d: Drawable, size: Int): Bitmap {
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        drawLayerInto(d, Canvas(b), size)
        return b
    }

    private fun drawLayerInto(d: Drawable, canvas: Canvas, size: Int) {
        val extra = size / 4
        d.setBounds(-extra, -extra, size + extra, size + extra)
        d.draw(canvas)
    }
}
