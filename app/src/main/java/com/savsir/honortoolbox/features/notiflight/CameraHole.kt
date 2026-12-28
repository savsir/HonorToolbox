package com.savsir.honortoolbox.features.notiflight

import kotlin.math.min

internal object CameraHole {

    /**
     * The camera hole inside of the cutout Android knows, as left, top, right and bottom. That one is
     * a box from the screen's edge down to the end of the status bar. The shares are estimated on a
     * BKQ-N49, from where Honor puts its small round island beside the camera; the gap in the
     * settings makes up for other phones.
     */
    fun inside(left: Int, top: Int, right: Int, bottom: Int): List<Float> {
        val width = (right - left).toFloat()
        val height = (bottom - top).toFloat()
        val margin = height * MARGIN
        val holeWidth = (width - 2 * margin).coerceAtLeast(width * 0.6f)
        // Never higher than wide: a single round camera
        val holeHeight = min(height * HEIGHT, holeWidth)
        val x = (left + right) / 2f
        val y = top + height * CENTER
        return listOf(x - holeWidth / 2f, y - holeHeight / 2f, x + holeWidth / 2f, y + holeHeight / 2f)
    }

    private const val MARGIN = 0.135f
    private const val HEIGHT = 0.57f
    private const val CENTER = 0.58f
}
