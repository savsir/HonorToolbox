package com.savsir.honortoolbox.features.notiflight

import android.graphics.RectF
import android.os.Build
import android.view.Display
import android.view.RoundedCorner
import androidx.annotation.RequiresApi
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow

/**
 * One corner of the screen: how far from the corner the rounding begins (px), and how it bends. A
 * [power] of 2 is a circle; the higher it is, the longer the edges stay straight, as on phones whose
 * corners run smoothly into the edges.
 */
internal data class ScreenCorner(val radius: Float, val power: Float = 2f) {

    /** How far a point is inside of the screen; [x] and [y] are its distances from the two edges. */
    fun inside(x: Float, y: Float): Float {
        if (radius <= 0f || (x >= radius && y >= radius)) return minOf(x, y)
        val u = max(radius - x, 0f) / radius
        val v = max(radius - y, 0f) / radius
        return radius * (1f - (u.pow(power) + v.pow(power)).pow(1f / power))
    }

    companion object {
        /**
         * The corner an [outline] has, given as points x, y, x, y… measured from that corner. Null when
         * the outline isn't rounded there.
         */
        fun fit(outline: FloatArray): ScreenCorner? {
            val middle = diagonal(outline) ?: return null
            if (middle < 1f) return null
            // Every candidate goes through the middle of the corner, so only the bend is left to find
            return (20..60).map { step ->
                val power = step / 10f
                ScreenCorner(middle / (1f - 0.5f.pow(1f / power)), power)
            }.minBy { corner ->
                var worst = 0f
                for (i in 0 until outline.size / 2) {
                    val x = outline[2 * i]
                    val y = outline[2 * i + 1]
                    // The other corners have nothing to say
                    if (max(x, y) < middle * NEAR) worst = max(worst, abs(corner.inside(x, y)))
                }
                worst
            }
        }

        /** Where the outline is as far from one edge as from the other. */
        private fun diagonal(outline: FloatArray): Float? {
            var nearest: Float? = null
            for (i in 0 until outline.size / 2 - 1) {
                val from = outline[2 * i] - outline[2 * i + 1]
                val to = outline[2 * i + 2] - outline[2 * i + 3]
                if (from == to || from * to > 0f) continue
                val x = outline[2 * i] + (outline[2 * i + 2] - outline[2 * i]) * (from / (from - to))
                if (nearest == null || x < nearest) nearest = x
            }
            return nearest
        }

        /** The rounding begins at about 3.4 times the middle's distance for a circle, later for others. */
        private const val NEAR = 8f
    }
}

internal object ScreenCorners {

    /**
     * Top left, top right, bottom right and bottom left as the screen is turned now, for a screen of
     * [width] × [height] px. Android 14 and newer know the outline of the panel. The plain radius is
     * only the second choice: some phones give it in dp, so that it changes with the display size
     * setting (153 and 128 px instead of 144 on a BKQ-N49), and it can't tell a circle from other bends.
     */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun of(display: Display, width: Int, height: Int, onError: (Throwable) -> Unit): List<ScreenCorner> {
        val outline = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching { outline(display, width, height) }.onFailure(onError).getOrNull()
        } else {
            null
        }
        return POSITIONS.mapIndexed { i, position ->
            val right = i == 1 || i == 2
            val bottom = i >= 2
            outline?.let { points ->
                ScreenCorner.fit(
                    FloatArray(points.size) { k ->
                        if (k % 2 == 0) (if (right) width - points[k] else points[k])
                        else (if (bottom) height - points[k] else points[k])
                    },
                )
            } ?: ScreenCorner((display.getRoundedCorner(position)?.radius ?: 0).toFloat())
        }
    }

    /** Points x, y, x, y… in px, stretched to the screen should the panel's own resolution be another. */
    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun outline(display: Display, width: Int, height: Int): FloatArray? {
        val path = display.shape?.path ?: return null
        val bounds = RectF().also { path.computeBounds(it, true) }
        if (bounds.isEmpty) return null
        // Three values for each point: its share of the way, x and y
        val points = path.approximate(0.25f)
        return FloatArray(points.size / 3 * 2) { k ->
            val value = points[k / 2 * 3 + 1 + k % 2]
            if (k % 2 == 0) (value - bounds.left) * width / bounds.width()
            else (value - bounds.top) * height / bounds.height()
        }
    }

    private val POSITIONS = listOf(
        RoundedCorner.POSITION_TOP_LEFT, RoundedCorner.POSITION_TOP_RIGHT,
        RoundedCorner.POSITION_BOTTOM_RIGHT, RoundedCorner.POSITION_BOTTOM_LEFT,
    )
}
