package com.savsir.honortoolbox.features.theme

import androidx.annotation.StringRes
import com.savsir.honortoolbox.R

/**
 * The lock screen clock families the Honor theme carries, as `lockscreen/clock/keyguard_clock_style.json`.
 * All are layouts of SystemUI's own clock widgets (hour, separator, minute, date), the same
 * building blocks as its built-in `res/raw/keyguard_clock_style_*.json`. A family with
 * [hasOptions] also takes a [ClockLayout] and a [ClockAlign] ([LockClock]).
 *
 * SystemUI treats a style with `styleType` 2, or named `keyguard_clock_style_8`, as Honor's "long
 * clock": its lock screen path draws only a top-level big time widget, so any other layout under
 * those values stays blank there (AOD still shows it). Only [LARGE] uses them.
 *
 * [font] is an asset font the theme carries next to the layout, for clocks whose digits are not
 * a system font ([METRO]).
 */
enum class ClockStyle(val id: String, @StringRes val label: Int, val font: String? = null, val hasOptions: Boolean = false) {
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
     * [ClockLayout.VERTICAL] puts the hour above the minute (190 sp). [ClockLayout.HORIZONTAL] puts
     * them side by side like Pixel's small clock: Honor has no clock layout of its own for the lock
     * screen with notifications (it only scales the chosen one down), so that is a layout to pick
     * rather than a state. Each of its stacked layers is one composite holding the hour and, after
     * it, the minute; at 120 sp both fit the row, so SystemUI's width-sum shrinking leaves them alone.
     */
    METRO("metro", R.string.clock_style_metro, "metro_clock.ttf", hasOptions = true);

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
 */
enum class ClockAlign(val id: String, @StringRes val label: Int, val gravity: String, val marginDp: Int) {
    START("start", R.string.clock_align_start, "START", 16),
    CENTER("center", R.string.clock_align_center, "CENTER", 0),
    END("end", R.string.clock_align_end, "END", 16);

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id } ?: CENTER
    }
}

/** The lock screen clock a theme carries: a [style] and, when it [ClockStyle.hasOptions], its [layout] and [align]. */
data class LockClock(
    val style: ClockStyle,
    val layout: ClockLayout = ClockLayout.VERTICAL,
    val align: ClockAlign = ClockAlign.CENTER,
) {
    /** The layout template in `assets/`; [HonorColorPack.fillClockJson] fills its placeholders. */
    val asset: String
        get() = when (style) {
            ClockStyle.LARGE -> "keyguard_clock_style.json"
            ClockStyle.COMPACT -> "keyguard_clock_style_compact.json"
            ClockStyle.METRO -> if (layout == ClockLayout.HORIZONTAL) "keyguard_clock_style_metro_wide.json" else "keyguard_clock_style_metro.json"
        }

    val font: String? get() = style.font

    /** [align], or centred for a style without options. */
    val effectiveAlign: ClockAlign get() = if (style.hasOptions) align else ClockAlign.CENTER

    companion object {
        val DEFAULT = LockClock(ClockStyle.LARGE)
    }
}
