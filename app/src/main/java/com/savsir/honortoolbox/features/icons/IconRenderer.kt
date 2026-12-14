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
    fun loadIcon(context: Context, app: ApplicationInfo): Drawable? = loadOwnIcon(context, app, 0)

    private fun loadOwnIcon(context: Context, app: ApplicationInfo, iconResource: Int): Drawable? {
        val res = runCatching { context.packageManager.getResourcesForApplication(app) }.getOrNull()
        if (res != null) {
            val primaryId = iconResource.takeIf { it != 0 } ?: app.icon
            val primary = loadDrawable(res, primaryId)
            if (primary != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                primary is AdaptiveIconDrawable && primary.monochrome != null
            ) {
                return primary
            }
            val fallbackId = app.icon
            if (fallbackId != 0 && fallbackId != primaryId) {
                val fallback = loadDrawable(res, fallbackId)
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

    private fun loadDrawable(res: Resources, id: Int): Drawable? {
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
            runCatching {
                val parser = res.getXml(xmlId)
                try {
                    Drawable.createFromXml(res, parser, null)
                } finally {
                    parser.close()
                }
            }.getOrNull()?.let { return it }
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
                val parser = res.getXml(rawId)
                try {
                    Drawable.createFromXml(res, parser, null)
                } finally {
                    parser.close()
                }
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
        runCatching { ResourcesCompat.getDrawableForDensity(res, id, DisplayMetrics.DENSITY_XXXHIGH, null) }
            .getOrNull()?.let { return it }
        return runCatching { ResourcesCompat.getDrawable(res, id, null) }.getOrNull()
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
        context: Context? = null,
    ): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val margin = MARGIN * size / SIZE
        val shape = style.shape.path(size.toFloat(), margin)
        canvas.drawPath(shape, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bg })

        canvas.save()
        canvas.clipPath(shape)
        val stockRes = if (context != null) stockPixelOverride(packageName) else null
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

    private fun stockPixelOverride(packageName: String?): Int? = when (packageName) {
        "com.android.settings", "com.hihonor.settings" -> R.drawable.ic_pixel_settings
        "com.hihonor.camera", "com.huawei.camera", "com.android.camera", "com.android.camera2" -> R.drawable.ic_pixel_camera
        "com.hihonor.filemanager", "com.hihonor.hidisk", "com.huawei.filemanager", "com.huawei.hidisk" -> R.drawable.ic_pixel_files
        "com.hihonor.calendar", "com.huawei.calendar", "com.android.calendar" -> R.drawable.ic_pixel_calendar
        "com.hihonor.deskclock", "com.huawei.deskclock", "com.android.deskclock", "com.hihonor.clock", "com.huawei.clock" -> R.drawable.ic_pixel_clock
        // The Honor calculator icon is a gradient the glyph extraction cannot separate cleanly.
        "com.hihonor.calculator", "com.huawei.calculator", "com.android.calculator2" -> R.drawable.ic_pixel_calculator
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
     * Draws the app's own Android 13+ monochrome layer inside the shape's [margin] bounds.
     * Returns false when unavailable or defective (empty or near-solid opaque block).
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
        val innerSize = (size - 2f * margin).roundToInt().coerceAtLeast(1)
        val layer = drawLayer(mono, innerSize)
        val px = IntArray(innerSize * innerSize)
        layer.getPixels(px, 0, innerSize, 0, 0, innerSize, innerSize)
        layer.recycle()

        var opaque = 0
        for (c in px) {
            if ((c ushr 24) >= 128) opaque++
        }
        val coverage = opaque.toFloat() / px.size
        if (coverage < 0.005f || coverage > 0.90f) {
            return false
        }

        val fgRgb = fg and 0x00FFFFFF
        for (i in px.indices) {
            px[i] = (px[i] and (0xFF shl 24)) or fgRgb
        }
        val tinted = Bitmap.createBitmap(innerSize, innerSize, Bitmap.Config.ARGB_8888)
        tinted.setPixels(px, 0, innerSize, 0, 0, innerSize, innerSize)
        val drawSpan = (size - 2f * margin) * pkgScale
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
        val innerSize = min(2 * size, 256).coerceAtLeast(size)
        val alpha: IntArray = if (icon is AdaptiveIconDrawable) {
            val fgDrawable = icon.foreground
            val fgPx = if (fgDrawable != null) {
                val fgLayer = drawLayer(fgDrawable, innerSize)
                val px = IntArray(innerSize * innerSize)
                fgLayer.getPixels(px, 0, innerSize, 0, 0, innerSize, innerSize)
                fgLayer.recycle()
                px
            } else {
                null
            }

            val cleanFg = fgPx?.let { IconGlyphProcessor.tryExtractCleanForeground(it, innerSize) }
            if (cleanFg != null) {
                cleanFg
            } else {
                val extraFactor = AdaptiveIconDrawable.getExtraInsetFraction()
                val bitmapSize = (innerSize * (1f + 2f * extraFactor)).roundToInt().coerceAtLeast(innerSize)
                val flat = Bitmap.createBitmap(bitmapSize, bitmapSize, Bitmap.Config.ARGB_8888)
                val flatCanvas = Canvas(flat)
                icon.background?.let {
                    it.setBounds(0, 0, bitmapSize, bitmapSize)
                    it.draw(flatCanvas)
                }
                fgDrawable?.let {
                    it.setBounds(0, 0, bitmapSize, bitmapSize)
                    it.draw(flatCanvas)
                }
                val flatPx = IntArray(bitmapSize * bitmapSize)
                flat.getPixels(flatPx, 0, bitmapSize, 0, 0, bitmapSize, bitmapSize)
                flat.recycle()

                val monoAlpha = IconGlyphProcessor.generateAdaptiveMono(flatPx, bitmapSize, innerSize)
                var opaqueCount = 0
                for (a in monoAlpha) {
                    if (a >= 64) opaqueCount++
                }
                if (opaqueCount >= 16 || fgPx == null) {
                    monoAlpha
                } else {
                    // Fallback to foreground layer alpha if contrast extraction yielded an empty mask.
                    IntArray(fgPx.size) { fgPx[it] ushr 24 }
                }
            }
        } else {
            val bmp = Bitmap.createBitmap(innerSize, innerSize, Bitmap.Config.ARGB_8888)
            icon.setBounds(0, 0, innerSize, innerSize)
            icon.draw(Canvas(bmp))
            val px = IntArray(innerSize * innerSize)
            bmp.getPixels(px, 0, innerSize, 0, 0, innerSize, innerSize)
            bmp.recycle()
            IconGlyphProcessor.generateLegacyMono(px, innerSize)
        }

        var hasVisible = false
        for (a in alpha) {
            if (a > 0) {
                hasVisible = true
                break
            }
        }
        if (!hasVisible) return

        val fgRgb = fg and 0x00FFFFFF
        val tintedPx = IntArray(alpha.size) { i ->
            (alpha[i].coerceIn(0, 255) shl 24) or fgRgb
        }
        val tinted = Bitmap.createBitmap(innerSize, innerSize, Bitmap.Config.ARGB_8888)
        tinted.setPixels(tintedPx, 0, innerSize, 0, 0, innerSize, innerSize)

        val drawSpan = (size - 2f * margin) * style.glyphScale * pkgScale
        val offset = (size - drawSpan) / 2f
        canvas.drawBitmap(
            tinted,
            null,
            RectF(offset, offset, offset + drawSpan, offset + drawSpan),
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG),
        )
        tinted.recycle()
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
