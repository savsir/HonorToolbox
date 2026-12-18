package com.savsir.honortoolbox.features.theme

import androidx.annotation.StringRes
import com.savsir.honortoolbox.R

/**
 * The lock screen clock the Honor theme carries, as `lockscreen/clock/keyguard_clock_style.json`.
 * Both are layouts of SystemUI's own clock widgets (hour, separator, minute, date), the same
 * building blocks as its built-in `res/raw/keyguard_clock_style_*.json`.
 *
 * SystemUI treats a style with `styleType` 2, or named `keyguard_clock_style_8`, as Honor's "long
 * clock": its lock screen path draws only a top-level big time widget, so any other layout under
 * those values stays blank there (AOD still shows it). Only [LARGE] uses them.
 *
 * [font] is an asset font the theme carries next to the layout, for clocks whose digits are not
 * a system font ([METRO], [METRO_WIDE]).
 */
enum class ClockStyle(val id: String, val asset: String, @StringRes val label: Int, val font: String? = null) {
    /** Honor's tall clock: the date above big narrow digits (HonorDigits_Long). */
    LARGE("large", "keyguard_clock_style.json", R.string.clock_style_large),

    /** One small line, time then date, at the top of the lock screen. */
    COMPACT("compact", "keyguard_clock_style_compact.json", R.string.clock_style_compact),

    /**
     * Pixel's Metro look: hour above minute, digits of straight strokes and quarter rings, each
     * split into two half-wide lanes and segments in three tones ([HonorColorPack.metroTones]).
     * Honor draws a colour font in one colour, so each row is three
     * stacked copies of the same widget, each showing one tone's pieces through a stylistic set
     * (`ss01`–`ss03` of `metro_clock.ttf`, made by `tools/build_metro_font.py`) and painted by its
     * own `gradientColor`. Every copy sits in its own top-level composite: SystemUI shrinks the
     * text widgets of one composite until their widths add up to the row. SystemUI paints the
     * first copy of each row as white glass whatever its colour, so that one is blank (`ss04`).
     * Its colour picker also caps the clock's alpha at 0.75 or less (`business_config.json`), so
     * each tone is stacked three times to come out nearly opaque (about 88% measured).
     */
    METRO("metro", "keyguard_clock_style_metro.json", R.string.clock_style_metro, "metro_clock.ttf"),

    /**
     * [METRO] in one row, hour and minute side by side like Pixel's small clock. Honor has no
     * clock layout of its own for the lock screen with notifications: it only scales the chosen
     * one down, so this is a style to pick rather than a state. Each stacked layer is one
     * composite holding the hour and, after it, the minute; at 120 sp both fit the row, so
     * SystemUI's width-sum shrinking leaves them alone.
     */
    METRO_WIDE("metro_wide", "keyguard_clock_style_metro_wide.json", R.string.clock_style_metro_wide, "metro_clock.ttf");

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id } ?: LARGE
    }
}
