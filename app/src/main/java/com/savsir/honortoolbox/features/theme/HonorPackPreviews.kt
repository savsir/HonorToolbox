package com.savsir.honortoolbox.features.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.text.format.DateFormat
import java.io.File
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * The gallery Theme Manager shows on a theme's page, drawn with plain Canvas: the names and
 * sizes are the ones real themes (Dark_Olive, Sand) ship under `preview/`.
 * - [lockScreen]: the wallpaper with the chosen [LockClock] (`preview_unlock_0.jpg`); its top
 *   [COVER_H] rows are also the list cover (`cover.jpg`, `icon_small.jpg`), so the theme looks
 *   the same in the list as on its page.
 * - [homeScreen]: the wallpaper with the bundled icons (`preview_icons_0.jpg`).
 * - [controlCenter]: tiles and sliders in their region colours (`preview_widget_0.jpg`).
 */
internal object HonorPackPreviews {

    const val W = 1080
    const val H = 2160
    const val COVER_H = 1920

    /** Pixels a dp in these [W]-wide frames: a 360 dp wide phone. */
    private const val DP = W / 360f

    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val MUTED = 0x99000000.toInt()

    /** Every preview as (zip path, JPEG). Bitmaps are recycled as they are encoded. */
    fun all(
        context: Context,
        theme: ThemeSpec,
        wallpaper: ByteArray?,
        clock: LockClock,
        icons: List<Bitmap>,
    ): List<Pair<String, ByteArray>> {
        val wall = wallpaper?.let { decodeWallpaper(it) }
        try {
            val lock = lockScreen(context, theme, wall, clock)
            val cover = Bitmap.createBitmap(lock, 0, 0, W, COVER_H)
            val small = Bitmap.createScaledBitmap(cover, 510, 906, true).let { scaled ->
                // Theme Manager's list thumbnail is landscape: the top of the page
                Bitmap.createBitmap(scaled, 0, 0, 510, 345).also { if (it !== scaled) scaled.recycle() }
            }
            return listOf(
                "preview/cover.jpg" to cover.toJpgAndRecycle(),
                "preview/icon_small.jpg" to small.toJpgAndRecycle(),
                "preview/preview_unlock_0.jpg" to lock.toJpgAndRecycle(),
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
        val out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(src, frameOf(src), Rect(0, 0, W, H), Paint(Paint.FILTER_BITMAP_FLAG))
        src.recycle()
        return out
    }

    /** The centre part of [src] with the [W]:[H] shape of the frame. */
    private fun frameOf(src: Bitmap): Rect {
        val scale = maxOf(W / src.width.toFloat(), H / src.height.toFloat())
        val cw = (W / scale).toInt().coerceAtMost(src.width)
        val ch = (H / scale).toInt().coerceAtMost(src.height)
        return Rect((src.width - cw) / 2, (src.height - ch) / 2, (src.width + cw) / 2, (src.height + ch) / 2)
    }

    /** A [W]×[H] canvas with the wallpaper, or the theme's dark page colour without one. */
    private fun backdrop(theme: ThemeSpec, wall: Bitmap?): Pair<Bitmap, Canvas> {
        val out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        if (wall != null) c.drawBitmap(wall, 0f, 0f, null)
        else c.drawColor(theme.color(ThemeRole.PAGE, Variant.DARK).toInt())
        return out to c
    }

    private fun text(size: Float, face: Typeface, color: Int = WHITE) =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            textAlign = Paint.Align.CENTER
            typeface = face
            setShadowLayer(size / 12f, 0f, size / 30f, 0x40000000)
        }

    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    fun lockScreen(context: Context, theme: ThemeSpec, wall: Bitmap?, clock: LockClock): Bitmap {
        val out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        drawLockScreen(c, context, theme, wall, clock)
        // The home indicator
        val cx = W / 2f
        c.drawRoundRect(RectF(cx - 140f, H - 46f, cx + 140f, H - 34f), 6f, 6f, fill(WHITE))
        return out
    }

    /**
     * The lock screen on a [W]×[H] canvas: [wall] centre-cropped to the frame (the theme's dark
     * page colour without one) and [clock] over it as SystemUI draws the theme's clock — white,
     * in Honor's own clock fonts when the phone has them. Also used for the live previews.
     */
    fun drawLockScreen(c: Canvas, context: Context, theme: ThemeSpec, wall: Bitmap?, clock: LockClock?) {
        val hasWall = wall != null && !wall.isRecycled
        val page = theme.color(ThemeRole.PAGE, Variant.DARK).toInt()
        if (hasWall) c.drawBitmap(wall!!, frameOf(wall), Rect(0, 0, W, H), Paint(Paint.FILTER_BITMAP_FLAG))
        else c.drawColor(page)
        if (clock == null) return
        if (clock.style.layers > 0) return drawLayeredClock(c, context, theme, clock)
        // The clock styles ask for blur (isSupportBlur): SystemUI draws the time as frosted glass
        val glass = Glass(if (hasWall) frosted(wall!!) else null, page)
        val now = Date()
        val locale = Locale.getDefault()
        val time = DateFormat.format(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm", now).toString()
        val date = DateFormat.format(DateFormat.getBestDateTimePattern(locale, "EEEdMMM"), now).toString()
        val cx = W / 2f
        when (clock.style) {
            ClockStyle.LARGE -> {
                // The date line, then the time filling most of the width in tall narrow digits
                c.drawText(date, cx, 400f, text(48f, ClockFonts.sans(500)))
                val t = text(440f, ClockFonts.longDigits)
                t.textSize = (440f * (W * 0.86f) / t.measureText(time)).coerceAtMost(620f)
                t.setShadowLayer(t.textSize / 12f, 0f, t.textSize / 30f, 0x40000000)
                val bounds = Rect().also { t.getTextBounds(time, 0, time.length, it) }
                drawGlassText(c, time, cx, 450f - bounds.top, t, glass)
            }
            ClockStyle.COMPACT -> {
                val t = text(78f, ClockFonts.sans(700)).apply { textAlign = Paint.Align.LEFT }
                val d = text(78f, ClockFonts.sans(700)).apply { textAlign = Paint.Align.LEFT }
                val gap = 48f
                val total = t.measureText(time) + gap + d.measureText(date)
                val x = cx - total / 2
                drawGlassText(c, time, x, 330f, t, glass)
                c.drawText(date, x + t.measureText(time) + gap, 330f, d)
            }
            else -> Unit // drawn by drawLayeredClock
        }
    }

    /**
     * A clock with its own font ([ClockStyle.layers]) as its JSON lays it out (190 sp digits in
     * 140 dp rows, about 3 px a dp here): the hour above the minute, each drawn once per layer, one
     * stylistic set and [HonorColorPack.clockTones] colour at a time, then the date. No glass: these
     * styles turn blur off. [ClockLayout.HORIZONTAL] draws hour and minute in one 88 dp row of
     * 120 sp digits. Both are scaled by the clock's [LockClock.metrics]; its [ClockAlign] puts the
     * digits and the date against the left or right edge, [ClockAlign.marginDp] in.
     */
    private fun drawLayeredClock(c: Canvas, context: Context, theme: ThemeSpec, clock: LockClock) {
        val wide = clock.layout == ClockLayout.HORIZONTAL
        val align = clock.align
        val layers = clock.style.layers
        val metrics = clock.metrics
        val now = Date()
        val hour = DateFormat.format(if (DateFormat.is24HourFormat(context)) "HH" else "hh", now).toString()
        val minute = DateFormat.format("mm", now).toString()
        val date = DateFormat.format(DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEdMMM"), now).toString()
        val tones = HonorColorPack.clockTones(theme, clock.style)
        val edge = align.marginDp * DP
        val (x, paintAlign) = when (align) {
            ClockAlign.START -> edge to Paint.Align.LEFT
            ClockAlign.CENTER -> W / 2f to Paint.Align.CENTER
            ClockAlign.END -> W - edge to Paint.Align.RIGHT
        }
        val row = metrics.rowDp * DP
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = metrics.fontSp * DP
            typeface = ClockFonts.asset(context, clock.style.font!!)
        }
        // A two-layer style's minute has its own tones, after the hour's
        val minuteTones = if (tones.size > layers) layers else 0
        var baseline = 300f + row
        for (parts in if (wide) listOf(listOf(hour to 0, minute to minuteTones)) else listOf(listOf(hour to 0), listOf(minute to minuteTones))) {
            val width = parts.sumOf { (digits, _) -> p.measureText(digits).toDouble() }.toFloat()
            var left = when (align) {
                ClockAlign.START -> x
                ClockAlign.CENTER -> x - width / 2
                ClockAlign.END -> x - width
            }
            for ((digits, firstTone) in parts) {
                repeat(layers) { i ->
                    p.color = tones[firstTone + i].toInt()
                    p.fontFeatureSettings = "'ss0${i + 1}'"
                    c.drawText(digits, left, baseline, p)
                }
                left += p.measureText(digits)
            }
            baseline += row
        }
        c.drawText(date, x, baseline - row + 24f + 54f, text(54f, ClockFonts.sans(500)).apply { textAlign = paintAlign })
    }

    /** What the glass shows through: the blurred wallpaper [W]×[H] frame, or [plain] without one. */
    private class Glass(val blurred: Bitmap?, val plain: Int)

    /**
     * [text] as frosted glass: the blurred wallpaper through the glyphs, lightened, with a sheen
     * from above and a bright rim, over the soft shadow [paint] carries.
     */
    private fun drawGlassText(c: Canvas, text: String, x: Float, y: Float, paint: Paint, glass: Glass) {
        val size = paint.textSize
        // The shadow lifting the glass off the wallpaper; the glass covers its middle
        c.drawText(text, x, y, Paint(paint).apply { color = 0x33000000 })

        val area = RectF(0f, y - size * 1.1f, W.toFloat(), y + size * 0.35f)
        val layer = c.saveLayer(area, null)
        c.drawText(text, x, y, Paint(paint).apply { clearShadowLayer(); color = 0xFF000000.toInt() })
        val srcIn = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        val atop = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
        val blurred = glass.blurred
        if (blurred != null && !blurred.isRecycled) {
            c.drawBitmap(blurred, null, Rect(0, 0, W, H), Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = srcIn })
        } else {
            c.drawRect(area, Paint().apply { color = glass.plain; xfermode = srcIn })
        }
        // Frosting, and light falling on the top of the glyphs
        c.drawRect(area, Paint().apply { color = 0x52FFFFFF; xfermode = atop })
        c.drawRect(
            area,
            Paint().apply {
                shader = LinearGradient(0f, y - size * 0.8f, 0f, y, 0x47FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
                xfermode = atop
            },
        )
        c.restoreToCount(layer)

        // The rim catching the light
        c.drawText(
            text, x, y,
            Paint(paint).apply {
                clearShadowLayer()
                style = Paint.Style.STROKE
                strokeWidth = (size / 110f).coerceAtLeast(1.5f)
                color = 0x99FFFFFF.toInt()
            },
        )
    }

    private var frostedSource: Bitmap? = null
    private var frostedCache: Bitmap? = null

    /**
     * A soft blurred copy of [wall]'s frame, small (it is drawn scaled up), kept for the last
     * wallpaper so live previews don't blur it on every frame.
     */
    @Synchronized
    private fun frosted(wall: Bitmap): Bitmap {
        frostedCache?.let { if (frostedSource === wall && !it.isRecycled) return it }
        // Halve step by step (each step averages, so nothing sparkles), then grow a little back:
        // the bilinear scaling of a tiny copy is a smooth blur
        var step = Bitmap.createBitmap(W / 2, H / 2, Bitmap.Config.ARGB_8888).also {
            Canvas(it).drawBitmap(wall, frameOf(wall), Rect(0, 0, it.width, it.height), Paint(Paint.FILTER_BITMAP_FLAG))
        }
        while (step.width > W / 32) {
            val next = Bitmap.createScaledBitmap(step, step.width / 2, step.height / 2, true)
            step.recycle()
            step = next
        }
        val out = Bitmap.createScaledBitmap(step, W / 8, H / 8, true)
        step.recycle()
        frostedSource = wall
        frostedCache = out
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
}

/**
 * The fonts of the clock layouts in `assets/keyguard_clock_style*.json`, read from the phone's
 * own `/system/fonts`; plain sans-serif where they are missing (non-Honor phones). The
 * digits of [ClockStyle.font] come from the app's assets.
 */
private object ClockFonts {
    private fun load(name: String): Typeface? =
        runCatching { File("/system/fonts/$name").takeIf { it.canRead() }?.let(Typeface::createFromFile) }.getOrNull()

    /** HonorDigits_Long: the tall narrow digits of the large clock. */
    val longDigits: Typeface by lazy {
        load("HonorDigits_Long.ttf") ?: Typeface.create("sans-serif-condensed", Typeface.BOLD)
    }

    private val assetFaces = ConcurrentHashMap<String, Typeface>()

    /** One of the app's own digit fonts in `assets/` ([ClockStyle.font]). */
    fun asset(context: Context, name: String): Typeface =
        assetFaces.getOrPut(name) { Typeface.createFromAsset(context.applicationContext.assets, name) }

    private val sansBase: Typeface by lazy { load("HONORSansVFNormal.ttf") ?: Typeface.SANS_SERIF }

    /** HONOR Sans at [weight] (100–900). */
    fun sans(weight: Int): Typeface =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) Typeface.create(sansBase, weight, false)
        else Typeface.create(sansBase, if (weight >= 600) Typeface.BOLD else Typeface.NORMAL)
}
