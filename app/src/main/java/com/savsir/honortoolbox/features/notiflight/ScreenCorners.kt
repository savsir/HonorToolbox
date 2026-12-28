package com.savsir.honortoolbox.features.notiflight

import android.graphics.Matrix
import android.graphics.Path
import android.graphics.RectF
import android.os.Build
import android.view.Display
import android.view.RoundedCorner
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.PathParser
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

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

/** The corners as set by hand: px on the upright screen. */
internal data class CornerRadii(val top: Int, val bottom: Int) {

    /** These radii on [corners], which are in the order of [ScreenCorners.of]; the bend stays. */
    fun on(corners: List<ScreenCorner>, rotation: Int): List<ScreenCorner> = corners.mapIndexed { i, corner ->
        // Turned by one, the screen's top left is the phone's top right
        corner.copy(radius = (if ((i + rotation) % 4 < 2) top else bottom).toFloat())
    }

    companion object {
        /** The other way round: what [corners] have on the upright screen. */
        fun from(corners: List<ScreenCorner>, rotation: Int) = CornerRadii(
            top = corners[(4 - rotation) % 4].radius.roundToInt(),
            bottom = corners[(6 - rotation) % 4].radius.roundToInt(),
        )
    }
}

internal object ScreenCorners {

    /**
     * Top left, top right, bottom right and bottom left as the screen is turned now, for a screen of
     * [width] × [height] px. Android 14 and newer know the outline of the panel, but on Honor phones
     * the display itself only gives a plain rectangle and the rounded outline is left in the system's
     * resources. The plain radius is the last choice: some phones give it in dp, so that it changes
     * with the display size setting (153 and 128 px instead of 144 on a BKQ-N49), and it can't tell a
     * circle from other bends. [startShell] runs a command with the shell identity.
     */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun of(
        display: Display, width: Int, height: Int,
        startShell: (String) -> Process, onError: (Throwable) -> Unit,
    ): List<ScreenCorner> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val sources = listOf<() -> Path?>({ display.shape?.path }, { resourceOutline(display.rotation, startShell) })
            for (source in sources) {
                runCatching { source()?.let { corners(it, width, height) } }
                    .onFailure(onError).getOrNull()?.let { return it }
            }
        }
        return POSITIONS.map { ScreenCorner((display.getRoundedCorner(it)?.radius ?: 0).toFloat()) }
    }

    /** Null when the outline has no rounded corner at all; a single square one is taken as it is. */
    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun corners(path: Path, width: Int, height: Int): List<ScreenCorner>? {
        val points = points(path, width, height) ?: return null
        val corners = POSITIONS.indices.map { i ->
            val right = i == 1 || i == 2
            val bottom = i >= 2
            ScreenCorner.fit(
                FloatArray(points.size) { k ->
                    if (k % 2 == 0) (if (right) width - points[k] else points[k])
                    else (if (bottom) height - points[k] else points[k])
                },
            )
        }
        return if (corners.all { it == null }) null else corners.map { it ?: ScreenCorner(0f) }
    }

    /**
     * The outline as path data, empty when there is none. Asked from the overlay service, which only
     * the shell may do: Honor sets it in an overlay that this process's own resources don't have.
     */
    private fun outlineData(startShell: (String) -> Process): String = outlineData ?: run {
        val process = startShell("cmd overlay lookup android android:string/config_mainDisplayShape 2>/dev/null")
        process.inputStream.bufferedReader().use { it.readText() }.trim()
            .takeIf { it.startsWith("M", ignoreCase = true) }.orEmpty()
    }.also { outlineData = it }

    /** Doesn't change while the phone runs. */
    @Volatile private var outlineData: String? = null

    /** That outline is for the upright screen, so it is turned with it. */
    private fun resourceOutline(rotation: Int, startShell: (String) -> Process): Path? {
        val data = outlineData(startShell).ifEmpty { return null }
        val path = PathParser().parsePathString(data).toPath().asAndroidPath()
        // Where it ends up doesn't matter, it is moved to the screen by its bounds
        path.transform(Matrix().apply { setRotate(-90f * rotation) })
        return path
    }

    /** Points x, y, x, y… in px, stretched to the screen should the panel's own resolution be another. */
    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun points(path: Path, width: Int, height: Int): FloatArray? {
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
