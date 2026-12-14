package com.savsir.honortoolbox.features.theme

import androidx.annotation.StringRes
import com.savsir.honortoolbox.R

/**
 * The lock screen clock the Honor theme carries, as `lockscreen/clock/keyguard_clock_style.json`.
 * Both are layouts of SystemUI's own clock widgets (hour, separator, minute, date), the same
 * building blocks as its built-in `res/raw/keyguard_clock_style_*.json`.
 */
enum class ClockStyle(val id: String, val asset: String, @StringRes val label: Int) {
    /** Honor's tall clock: the date above big narrow digits (HonorDigits_Long). */
    LARGE("large", "keyguard_clock_style.json", R.string.clock_style_large),

    /** One small line, time then date, at the top of the lock screen. */
    COMPACT("compact", "keyguard_clock_style_compact.json", R.string.clock_style_compact);

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id } ?: LARGE
    }
}
