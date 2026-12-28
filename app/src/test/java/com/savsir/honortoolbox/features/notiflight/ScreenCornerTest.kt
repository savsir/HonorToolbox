package com.savsir.honortoolbox.features.notiflight

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

class ScreenCornerTest {

    /** Up the left edge, around the corner and along the top edge. */
    private fun outline(radius: Float, power: Float): FloatArray {
        val bend = (0..60).flatMap { i ->
            val t = i / 60.0 * PI / 2
            listOf(
                radius * (1 - cos(t).coerceAtLeast(0.0).pow(2.0 / power)).toFloat(),
                radius * (1 - sin(t).pow(2.0 / power)).toFloat(),
            )
        }
        return (listOf(0f, 2664f) + bend + listOf(1112f, 0f)).toFloatArray()
    }

    @Test
    fun `round corner`() {
        val corner = ScreenCorner.fit(outline(144f, 2f))!!
        assertEquals(2f, corner.power, 0.001f)
        assertEquals(144f, corner.radius, 0.5f)
    }

    @Test
    fun `corner that runs smoothly into the edges`() {
        val corner = ScreenCorner.fit(outline(120f, 2.6f))!!
        assertEquals(2.6f, corner.power, 0.11f)
        assertEquals(120f, corner.radius, 5f)
    }

    @Test
    fun `square corner`() {
        assertNull(ScreenCorner.fit(floatArrayOf(0f, 2000f, 0f, 0f, 1000f, 0f)))
    }

    @Test
    fun `corners set by hand turn with the screen`() {
        val radii = CornerRadii(top = 144, bottom = 149)
        val found = List(4) { ScreenCorner(100f, 2.6f) }
        assertEquals(listOf(144f, 144f, 149f, 149f), radii.on(found, 0).map { it.radius })
        // The phone's top is on the left
        assertEquals(listOf(144f, 149f, 149f, 144f), radii.on(found, 1).map { it.radius })
        assertEquals(2.6f, radii.on(found, 1).first().power, 0f)
        for (rotation in 0..3) assertEquals(radii, CornerRadii.from(radii.on(found, rotation), rotation))
    }

    @Test
    fun `distance from the edge`() {
        val corner = ScreenCorner(100f)
        assertEquals(30f, corner.inside(30f, 500f), 0.01f)
        assertEquals(100f, corner.inside(100f, 100f), 0.01f)
        assertEquals(150f, corner.inside(150f, 180f), 0.01f)
        assertEquals(100f - 141.42f, corner.inside(0f, 0f), 0.01f)
    }
}
