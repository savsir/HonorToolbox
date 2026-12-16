package com.savsir.honortoolbox.features.theme

import androidx.annotation.StringRes
import com.savsir.honortoolbox.R

/**
 * The status bar icons the Honor theme carries. [PIXEL] packs `assets/hnt_statusbar_pixel.zip`
 * as the theme's `com.android.systemui.status` module (SystemUI's status icons by drawable name,
 * under `res/drawable-xxhdpi/`); [ORIGINAL] leaves that module out, so the phone's own icons stay.
 */
enum class StatusBarIcons(val id: String, val asset: String?, @StringRes val label: Int) {
    ORIGINAL("original", null, R.string.status_icons_original),
    PIXEL("pixel", "hnt_statusbar_pixel.zip", R.string.status_icons_pixel);

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id } ?: ORIGINAL
    }
}
