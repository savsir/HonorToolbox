package com.savsir.honortoolbox.features.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.format.DateFormat
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.str
import java.util.Date
import java.util.Locale

/**
 * The gallery Theme Manager shows on a theme's page, drawn with plain Canvas: the names and
 * sizes are the ones real themes (Dark_Olive, Sand) ship under `preview/`.
 * - [cover]: a Settings page in the theme's light colours (`cover.jpg`, also `icon_small.jpg`).
 * - [lockScreen]: the wallpaper with the chosen [ClockStyle] (`preview_unlock_0.jpg`).
 * - [homeScreen]: the wallpaper with the bundled icons (`preview_icons_0.jpg`).
 * - [controlCenter]: tiles and sliders in their region colours (`preview_widget_0.jpg`).
 */
internal object HonorPackPreviews {

    const val W = 1080
    const val H = 2160
    const val COVER_H = 1920

    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val MUTED = 0x99000000.toInt()

    /** Every preview as (zip path, JPEG). Bitmaps are recycled as they are encoded. */
    fun all(
        context: Context,
        theme: ThemeSpec,
        wallpaper: ByteArray?,
        clock: ClockStyle,
        icons: List<Bitmap>,
    ): List<Pair<String, ByteArray>> {
        val wall = wallpaper?.let { decodeWallpaper(it) }
        try {
            val cover = cover(theme, W, COVER_H)
            val small = Bitmap.createScaledBitmap(cover, 510, 906, true).let { scaled ->
                // Theme Manager's list thumbnail is landscape: the top of the page
                Bitmap.createBitmap(scaled, 0, 0, 510, 345).also { if (it !== scaled) scaled.recycle() }
            }
            return listOf(
                "preview/cover.jpg" to cover.toJpgAndRecycle(),
                "preview/icon_small.jpg" to small.toJpgAndRecycle(),
                "preview/preview_unlock_0.jpg" to lockScreen(context, theme, wall, clock).toJpgAndRecycle(),
                "preview/preview_icons_0.jpg" to homeScreen(theme, wall, icons).toJpgAndRecycle(),
                "preview/preview_widget_0.jpg" to controlCenter(theme, wall).toJpgAndRecycle(),
            )
        } finally {
            wall?.recycle()
        }
    }

    /** [jpeg] scaled and centre-cropped to [W]×[H], or null when it can't be read. */
    private fun decodeWallpaper(jpeg: ByteArray): Bitmap? {
        val src = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size) ?: return null
        val scale = maxOf(W / src.width.toFloat(), H / src.height.toFloat())
        val cw = (W / scale).toInt().coerceAtMost(src.width)
        val ch = (H / scale).toInt().coerceAtMost(src.height)
        val out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(
            src,
            Rect((src.width - cw) / 2, (src.height - ch) / 2, (src.width + cw) / 2, (src.height + ch) / 2),
            Rect(0, 0, W, H),
            Paint(Paint.FILTER_BITMAP_FLAG),
        )
        src.recycle()
        return out
    }

    /** A [W]×[H] canvas with the wallpaper, or the theme's dark page colour without one. */
    private fun backdrop(theme: ThemeSpec, wall: Bitmap?): Pair<Bitmap, Canvas> {
        val out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        if (wall != null) c.drawBitmap(wall, 0f, 0f, null)
        else c.drawColor(theme.color(ThemeRole.PAGE, Variant.DARK).toInt())
        return out to c
    }

    private fun text(size: Float, color: Int = WHITE, bold: Boolean = false, condensed: Boolean = false) =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(if (condensed) "sans-serif-condensed" else "sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
            setShadowLayer(size / 12f, 0f, size / 30f, 0x40000000)
        }

    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    fun lockScreen(context: Context, theme: ThemeSpec, wall: Bitmap?, clock: ClockStyle): Bitmap {
        val (out, c) = backdrop(theme, wall)
        val now = Date()
        val locale = Locale.getDefault()
        val time = DateFormat.format(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm", now).toString()
        val date = DateFormat.format(DateFormat.getBestDateTimePattern(locale, "EEEdMMM"), now).toString()
        val cx = W / 2f
        when (clock) {
            ClockStyle.LARGE -> {
                c.drawText(date, cx, 400f, text(48f, bold = true))
                c.drawText(time, cx, 860f, text(440f, bold = true, condensed = true))
            }
            ClockStyle.COMPACT -> {
                val t = text(78f, bold = true).apply { textAlign = Paint.Align.LEFT }
                val d = text(78f).apply { textAlign = Paint.Align.LEFT }
                val gap = 48f
                val total = t.measureText(time) + gap + d.measureText(date)
                val x = cx - total / 2
                c.drawText(time, x, 330f, t)
                c.drawText(date, x + t.measureText(time) + gap, 330f, d)
            }
        }
        // The home indicator
        c.drawRoundRect(RectF(cx - 140f, H - 46f, cx + 140f, H - 34f), 6f, 6f, fill(WHITE))
        return out
    }

    fun homeScreen(theme: ThemeSpec, wall: Bitmap?, icons: List<Bitmap>): Bitmap {
        val (out, c) = backdrop(theme, wall)
        val cols = 4
        val size = 176f
        val cellW = W / cols.toFloat()
        val placeholder = fill(ThemeRegion.SETTINGS_ICONS.color(theme, Variant.LIGHT).toInt())
        val label = fill(0xCCFFFFFF.toInt())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun icon(i: Int, cx: Float, top: Float) {
            val r = RectF(cx - size / 2, top, cx + size / 2, top + size)
            val bmp = icons.getOrNull(i)
            if (bmp != null && !bmp.isRecycled) c.drawBitmap(bmp, null, r, paint)
            else c.drawRoundRect(r, size * 0.28f, size * 0.28f, placeholder)
        }
        // Five rows on the page, each icon with a short label bar under it
        for (i in 0 until cols * 5) {
            val cx = cellW * (i % cols) + cellW / 2
            val top = 300f + (i / cols) * 300f
            icon(i, cx, top)
            c.drawRoundRect(RectF(cx - 60f, top + size + 28f, cx + 60f, top + size + 46f), 9f, 9f, label)
        }
        // The dock
        c.drawRoundRect(RectF(36f, H - 330f, W - 36f, H - 90f), 80f, 80f, fill(0x33FFFFFF))
        for (i in 0 until cols) icon(cols * 5 + i, cellW * i + cellW / 2, H - 298f)
        return out
    }

    fun controlCenter(theme: ThemeSpec, wall: Bitmap?): Bitmap {
        val (out, c) = backdrop(theme, wall)
        c.drawColor(MUTED)
        val tile = ThemeRegion.QS_TILES.color(theme, Variant.LIGHT).toInt()
        val onTile = HonorColorPack.qsGlyphColor(theme).toInt()
        val slider = ThemeRegion.QS_SLIDERS.color(theme, Variant.LIGHT).toInt()
        val onSlider = HonorColorPack.sliderGlyphColor(theme).toInt()
        val off = fill(0x40FFFFFF)
        val pad = 60f
        val gap = 36f
        val half = (W - 2 * pad - gap) / 2

        // Two wide tiles (Wi-Fi, Bluetooth), both on
        for (i in 0..1) {
            val l = pad + i * (half + gap)
            c.drawRoundRect(RectF(l, 260f, l + half, 460f), 60f, 60f, fill(tile))
            c.drawCircle(l + 100f, 360f, 34f, fill(onTile))
            c.drawRoundRect(RectF(l + 170f, 336f, l + half - 60f, 360f), 12f, 12f, fill(onTile))
            c.drawRoundRect(RectF(l + 170f, 376f, l + half - 140f, 392f), 8f, 8f, fill(onTile and 0x99FFFFFF.toInt()))
        }
        // Round tiles, every other one on
        val cols = 4
        val d = 170f
        val step = (W - 2 * pad - d) / (cols - 1)
        for (i in 0 until cols * 2) {
            val cx = pad + d / 2 + step * (i % cols)
            val cy = 600f + (i / cols) * 240f
            val on = i % 3 != 2
            c.drawCircle(cx, cy, d / 2, if (on) fill(tile) else off)
            c.drawCircle(cx, cy, 28f, fill(if (on) onTile else WHITE))
        }
        // Brightness and volume sliders
        for (i in 0..1) {
            val l = pad + i * (half + gap)
            val r = RectF(l, 1040f, l + half, 1500f)
            c.drawRoundRect(r, 70f, 70f, off)
            val level = if (i == 0) 0.62f else 0.45f
            c.drawRoundRect(RectF(l, r.bottom - r.height() * level, l + half, r.bottom), 70f, 70f, fill(slider))
            c.drawCircle(l + half / 2, r.bottom - 90f, 32f, fill(onSlider))
        }
        return out
    }

    /** A Settings page in the light colours: title, search bar and cards of rows with icons and switches. */
    fun cover(theme: ThemeSpec, w: Int, h: Int): Bitmap {
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val v = Variant.LIGHT
        val page = theme.color(ThemeRole.PAGE, v).toInt()
        val card = theme.color(ThemeRole.CARD, v).toInt()
        val plate = ThemeRegion.SETTINGS_ICONS.color(theme, v)
        val glyph = HonorColorPack.qsContentColor(plate).toInt()
        val switch = ThemeRegion.SWITCHES.color(theme, v).toInt()
        val ink = if (luma(page) > 0.5f) 0xFF1A1A1A.toInt() else WHITE
        val faint = (ink and 0x00FFFFFF) or 0x26000000
        c.drawColor(page)
        val pad = w * 0.05f
        c.drawText(str(R.string.preview_settings), pad, h * 0.11f, text(w * 0.085f, ink, bold = true).apply {
            textAlign = Paint.Align.LEFT
            clearShadowLayer()
        })
        c.drawRoundRect(RectF(pad, h * 0.14f, w - pad, h * 0.14f + w * 0.11f), w * 0.055f, w * 0.055f, fill(faint))

        val rowH = w * 0.15f
        var top = h * 0.14f + w * 0.11f + pad
        val cards = listOf(3, 4, 3)
        var row = 0
        for (count in cards) {
            val cardRect = RectF(pad, top, w - pad, top + rowH * count)
            c.drawRoundRect(cardRect, w * 0.04f, w * 0.04f, fill(card))
            for (i in 0 until count) {
                val cy = top + rowH * i + rowH / 2
                val s = rowH * 0.44f
                val il = pad * 2
                c.drawRoundRect(RectF(il, cy - s / 2, il + s, cy + s / 2), s * 0.3f, s * 0.3f, fill(plate.toInt()))
                c.drawCircle(il + s / 2, cy, s * 0.2f, fill(glyph))
                val tl = il + s + pad
                c.drawRoundRect(RectF(tl, cy - rowH * 0.07f, tl + w * (0.28f + (row % 3) * 0.06f), cy + rowH * 0.07f), rowH * 0.07f, rowH * 0.07f, fill(faint))
                if (row % 2 == 0) {
                    val sw = rowH * 0.62f
                    val sh = rowH * 0.34f
                    val sr = RectF(w - pad * 2 - sw, cy - sh / 2, w - pad * 2, cy + sh / 2)
                    c.drawRoundRect(sr, sh / 2, sh / 2, fill(switch))
                    c.drawCircle(sr.right - sh / 2, cy, sh * 0.38f, fill(WHITE))
                }
                row++
            }
            top += rowH * count + pad
        }
        return out
    }

    private fun luma(argb: Int): Float =
        (0.299f * (argb shr 16 and 0xFF) + 0.587f * (argb shr 8 and 0xFF) + 0.114f * (argb and 0xFF)) / 255f
}
