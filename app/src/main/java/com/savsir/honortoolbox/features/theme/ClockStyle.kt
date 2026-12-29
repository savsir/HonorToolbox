package com.savsir.honortoolbox.features.theme

import androidx.annotation.StringRes
import com.savsir.honortoolbox.R

/**
 * The lock screen clock families the Honor theme carries, as `lockscreen/clock/keyguard_clock_style.json`.
 * All are layouts of SystemUI's own clock widgets (hour, separator, minute, date), the same
 * building blocks as its built-in `res/raw/keyguard_clock_style_*.json`. A family with
 * [hasOptions] also takes a [ClockLayout], a [ClockAlign] and a [ClockSize] ([LockClock]).
 *
 * SystemUI treats a style with `styleType` 2, or named `keyguard_clock_style_8`, as Honor's "long
 * clock": its lock screen path draws only a top-level big time widget, forces `HonorDigits_Long.ttf`
 * instead of loading custom `product_fonts` files, and uses dynamic widget heights that break fixed
 * `-@ROW@` stacking. Any other layout under those values stays blank there (AOD still shows it).
 * Only [LARGE] uses them.
 *
 * [font] is an asset font the theme carries next to the layout, for clocks whose digits are not
 * a system font ([METRO] and the [isPixel] styles). [layers] is how many colour layers such a font
 * has (`ss01`, `ss02`, …), each painted by its own [HonorColorPack.clockTones].
 */
enum class ClockStyle(
    val id: String,
    @StringRes val label: Int,
    val font: String? = null,
    val hasOptions: Boolean = false,
    val layers: Int = 0,
) {
    /** Honor's tall clock: the date above big narrow digits (HonorDigits_Long). */
    LARGE("large", R.string.clock_style_large),

    /** One small line, time then date, at the top of the lock screen. */
    COMPACT("compact", R.string.clock_style_compact),

    /**
     * Pixel's Metro look: digits of straight strokes and quarter rings, each split into two
     * half-wide lanes and segments in three tones ([HonorColorPack.metroTones]). Honor draws a
     * colour font in one colour, so each row is three stacked copies of the same widget, each
     * showing one tone's pieces through a stylistic set (`ss01`–`ss03` of `metro_clock.ttf`, made
     * by `tools/build_metro_font.py`) and painted by its own `gradientColor`. Every copy sits in
     * its own top-level composite: SystemUI shrinks the text widgets of one composite until their
     * widths add up to the row. SystemUI paints the first copy of each row as white glass whatever
     * its colour, so that one is blank (`ss04`). Its colour picker also caps the clock's alpha at
     * 0.75 or less (`business_config.json`), so each tone is stacked three times to come out
     * nearly opaque (about 88% measured).
     *
     * [ClockLayout.VERTICAL] puts the hour above the minute (190 sp) in a `"4,2"` grid container so
     * SystemUI scales it uniformly to 0.75x when notifications reach it. [ClockLayout.HORIZONTAL]
     * stays on 4 columns and puts them side by side like Pixel's small clock: Honor has no clock
     * layout of its own for the lock screen with notifications (it only scales the chosen one down),
     * so that is a layout to pick rather than a state. Each of its stacked layers is one composite
     * holding the hour and, after it, the minute; at 120 sp both fit the row, so SystemUI's
     * width-sum shrinking leaves them alone.
     */
    METRO("metro", R.string.clock_style_metro, "metro_clock.ttf", hasOptions = true, layers = 3),

    /**
     * The looks of Pixel's other digital clocks, in this project's own digits (`clock_*.ttf`, made
     * by `tools/build_pixel_clock_fonts.py`). They are stacked and sized like [METRO], and share one
     * layout template per number of [layers]. In the two-layer ones the font joins the two digits
     * of the hour or minute into one glyph, so each digit has its own colour and hides what lies
     * under it.
     */
    OVERLAP("overlap", R.string.clock_style_overlap, "clock_overlap.ttf", hasOptions = true, layers = 2),
    BUBBLE("bubble", R.string.clock_style_bubble, "clock_bubble.ttf", hasOptions = true, layers = 2),
    BRUSH("brush", R.string.clock_style_brush, "clock_brush.ttf", hasOptions = true, layers = 1),
    SERIF("serif", R.string.clock_style_serif, "clock_serif.ttf", hasOptions = true, layers = 1),
    STENCIL("stencil", R.string.clock_style_stencil, "clock_stencil.ttf", hasOptions = true, layers = 1);

    /** One of the styles after [METRO], which share the `keyguard_clock_style_pixel_*` templates. */
    val isPixel: Boolean get() = layers in 1..2

    companion object {
        /** Also reads the old `metro_wide` id, now [METRO] laid out [ClockLayout.HORIZONTAL]. */
        fun of(id: String?) = if (id == LEGACY_METRO_WIDE) METRO else entries.firstOrNull { it.id == id } ?: LARGE

        const val LEGACY_METRO_WIDE = "metro_wide"
    }
}

/** How a [ClockStyle.hasOptions] clock places the hour and the minute. */
enum class ClockLayout(val id: String, @StringRes val label: Int) {
    VERTICAL("vertical", R.string.clock_layout_vertical),
    HORIZONTAL("horizontal", R.string.clock_layout_horizontal);

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id } ?: VERTICAL
    }
}

/**
 * Where a [ClockStyle.hasOptions] clock sits across the lock screen. [gravity] is the
 * `layoutGravity` its composites get; [marginDp] keeps a side-aligned clock off the edge.
 * [grid42X] is the `x` coordinate for a `"4,2"` grid container: `0` places it at left padding
 * (24 dp), `-1` sets `RelativeLayout.CENTER_HORIZONTAL` (avoiding SystemUI's
 * `ClockViewLayout.initView()` calling `getPositionX()` before `setAlignment()`, with widget `"4"`
 * omitted on vertical Metro so `mFrameLayout` stays `mContainerWidth`), and `2` places it at the
 * right edge using SystemUI's `mOverflow` compensation.
 */
enum class ClockAlign(val id: String, @StringRes val label: Int, val gravity: String, val marginDp: Int, val grid42X: Int) {
    START("start", R.string.clock_align_start, "START", 16, grid42X = 0),
    CENTER("center", R.string.clock_align_center, "CENTER", 0, grid42X = -1),
    END("end", R.string.clock_align_end, "END", 16, grid42X = 2);

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id } ?: CENTER
    }
}

/** How big a [ClockStyle.hasOptions] clock draws its digits: [scale] times the [ClockSize.MEDIUM] size. */
enum class ClockSize(val id: String, @StringRes val label: Int, val scale: Float) {
    SMALL("small", R.string.clock_size_small, 0.8f),
    MEDIUM("medium", R.string.clock_size_medium, 1f),
    LARGE("large", R.string.clock_size_large, 1.2f);

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id } ?: MEDIUM
    }
}

/**
 * The numbers a [ClockStyle.hasOptions] layout is filled with: digits of [fontSp], each stacked layer [rowDp] tall,
 * the clock and its date taking [gridRows] rows of SystemUI's lock screen grid, and
 * [batteryTopDp] offsetting the AOD battery/notification row from the grid container bottom.
 */
data class ClockMetrics(val fontSp: Float, val rowDp: Int, val gridRows: Int, val batteryTopDp: Int = -8)

/** The lock screen clock a theme carries: a [style] and, when it [ClockStyle.hasOptions], its [layout], [align] and [size]. */
data class LockClock(
    val style: ClockStyle,
    val layout: ClockLayout = ClockLayout.VERTICAL,
    val align: ClockAlign = ClockAlign.CENTER,
    val size: ClockSize = ClockSize.MEDIUM,
) {
    /** The layout template in `assets/`; [HonorColorPack.fillClockJson] fills its placeholders. */
    val asset: String
        get() {
            val wide = if (layout == ClockLayout.HORIZONTAL) "_wide" else ""
            return when (style) {
                ClockStyle.LARGE -> "keyguard_clock_style.json"
                ClockStyle.COMPACT -> "keyguard_clock_style_compact.json"
                ClockStyle.METRO -> "keyguard_clock_style_metro$wide.json"
                else -> "keyguard_clock_style_pixel_${if (style.layers == 2) "duo" else "mono"}$wide.json"
            }
        }

    /** Laid out in SystemUI's `"4,2"` grid, which it scales to 0.75x when notifications reach the clock. */
    val isGrid42: Boolean get() = style.hasOptions && layout == ClockLayout.VERTICAL

    val font: String? get() = style.font

    /** [align], or centred for a style without options. */
    val effectiveAlign: ClockAlign get() = if (style.hasOptions) align else ClockAlign.CENTER

    /** [size], or [ClockSize.MEDIUM] for a style without options. */
    val effectiveSize: ClockSize get() = if (style.hasOptions) size else ClockSize.MEDIUM

    /**
     * The digit size and rows (tuned on Metro; the other fonts share its digit height) for [layout] at [effectiveSize]. At [ClockSize.MEDIUM]: 190 sp
     * digits in 140 dp rows stacked hour over minute, or 120 sp in one 88 dp row (2 grid rows).
     * Vertical Metro always uses `"4,2"` (4 grid rows) so SystemUI scales it uniformly to 0.75x
     * when notifications reach it; horizontal Metro stays on 4 columns and derives its row count
     * from [GRID_ROW_DP] and [DATE_DP]. Past the row's width SystemUI shrinks a horizontal clock's
     * digits itself, so its largest size may come out a little smaller than asked.
     */
    val metrics: ClockMetrics
        get() {
            val horizontal = layout == ClockLayout.HORIZONTAL
            val (font, row) = if (horizontal) 120f to 88f else 190f to 140f
            val scale = effectiveSize.scale
            val rowDp = Math.round(row * scale)
            val rows = if (horizontal) 1 else 2
            // Vertical Metro always uses "4,2" so SystemUI scales it uniformly to 0.75x for notifications.
            // A few dp over a row's edge is fine for horizontal: the gap under the date absorbs it.
            val grid = if (!horizontal) 4 else kotlin.math.ceil((rows * rowDp + DATE_DP) / GRID_ROW_DP - 0.1f).toInt()
            val batteryTop = if (horizontal) DEFAULT_BATTERY_TOP_DP else Math.round((rows * rowDp + DATE_DP - GRID_42_HEIGHT_DP) * AOD_SCALE_42 + BATTERY_GAP_DP)
            return ClockMetrics(Math.round(font * scale).toFloat(), rowDp, grid, batteryTop)
        }

    companion object {
        val DEFAULT = LockClock(ClockStyle.LARGE)

        private const val GRID_ROW_DP = 63f
        private const val DATE_DP = 33f
        private const val GRID_42_HEIGHT_DP = 283f
        private const val AOD_SCALE_42 = 0.75f
        private const val BATTERY_GAP_DP = 8f
        private const val DEFAULT_BATTERY_TOP_DP = -8
    }
}
