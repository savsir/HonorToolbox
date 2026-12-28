package com.savsir.honortoolbox.features.island

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas

/** The light's colours from the icon of the app [pkg]; null when it has no colour. */
internal fun iconColors(context: Context, pkg: String): List<Long>? {
    val icon = context.packageManager.getApplicationIcon(pkg)
    val little = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
    icon.setBounds(0, 0, 64, 64)
    icon.draw(Canvas(little))
    val pixels = IntArray(64 * 64)
    little.getPixels(pixels, 0, 64, 0, 0, 64, 64)
    return IslandPalette.strongest(pixels)
}
