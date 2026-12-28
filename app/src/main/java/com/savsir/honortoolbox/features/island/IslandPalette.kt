package com.savsir.honortoolbox.features.island

import com.savsir.honortoolbox.features.theme.HsvColor
import kotlin.math.abs
import kotlin.math.min

/** The four colours (0xFFRRGGBB) that circle the island. */
internal object IslandPalette {

    private const val BINS = 18

    /** For pictures without any colour, e.g. a black and white cover. */
    private val PALE = listOf(0xFFFFFFFFL, 0xFFC9D6FFL, 0xFFFFFFFFL, 0xFFE6DBFFL)

    val RAINBOW = listOf(0xFF4C8DFFL, 0xFFB45CFFL, 0xFFFF5C8AL, 0xFFFFB13DL)

    /** [argb] with neighbouring hues, so that a single colour still flows. */
    fun around(argb: Long): List<Long> {
        val base = HsvColor.fromArgb(0xFF000000L or (argb and 0xFFFFFFL))
        fun shifted(by: Float, saturation: Float = 1f) = HsvColor(
            hue = (base.hue + by + 360f) % 360f,
            saturation = (base.saturation * saturation).coerceIn(0f, 1f),
            value = 1f,
            alpha = 255,
        ).toArgb()
        return listOf(shifted(0f), shifted(28f), shifted(0f, saturation = 0.65f), shifted(-28f))
    }

    /** Whether [argb] has a hue to speak of. */
    fun isColored(argb: Long): Boolean =
        HsvColor.fromArgb(0xFF000000L or (argb and 0xFFFFFFL)).let { it.saturation >= 0.22f && it.value >= 0.2f }

    /** As [around], for one of Honor's colours: those are made for a thin line and too dull as light. */
    fun fromBrand(argb: Long): List<Long> {
        val c = HsvColor.fromArgb(0xFF000000L or (argb and 0xFFFFFFL))
        return around(c.copy(saturation = c.saturation.coerceIn(0.7f, 0.9f), value = 1f).toArgb())
    }

    /** Only [argb] itself in a few tones, so that it stays recognisable. */
    fun shades(argb: Long): List<Long> {
        val c = HsvColor.fromArgb(0xFF000000L or (argb and 0xFFFFFFL))
        val strong = c.copy(saturation = c.saturation.coerceIn(0.7f, 0.95f), value = 1f)
        val light = strong.copy(saturation = strong.saturation * 0.75f).toArgb()
        return listOf(strong.toArgb(), light, strong.toArgb(), light)
    }

    /** As [strongest], with a pale light for pictures without any colour. */
    fun fromPixels(pixels: IntArray): List<Long> = strongest(pixels) ?: PALE

    /** The strongest hues among [pixels]. Dark and grey ones (the island itself, text) don't count. */
    fun strongest(pixels: IntArray): List<Long>? {
        val weight = FloatArray(BINS)
        val hue = FloatArray(BINS)
        val saturation = FloatArray(BINS)
        for (pixel in pixels) {
            val c = HsvColor.fromArgb(pixel.toLong() and 0xFFFFFFFFL)
            if (c.value < 0.2f || c.saturation < 0.22f) continue
            val bin = (c.hue / 360f * BINS).toInt().coerceIn(0, BINS - 1)
            val w = c.saturation * c.value
            weight[bin] += w
            hue[bin] += c.hue * w
            saturation[bin] += c.saturation * w
        }
        val order = weight.indices.sortedByDescending { weight[it] }
        val most = weight[order.first()]
        // Less than about one coloured pixel in a hundred is noise
        if (most < pixels.size * 0.005f) return null

        val chosen = mutableListOf<Int>()
        for (bin in order) {
            if (chosen.size == 3 || weight[bin] < most * 0.15f) break
            if (chosen.all { distance(it, bin) >= 2 }) chosen += bin
        }
        val colors = chosen.map { bin ->
            HsvColor(
                hue = hue[bin] / weight[bin],
                saturation = (saturation[bin] / weight[bin]).coerceIn(0.55f, 0.9f),
                value = 1f,
                alpha = 255,
            ).toArgb()
        }
        return when (colors.size) {
            1 -> around(colors[0])
            2 -> listOf(colors[0], colors[1], colors[0], colors[1])
            else -> listOf(colors[0], colors[1], colors[0], colors[2])
        }
    }

    private fun distance(a: Int, b: Int): Int = abs(a - b).let { min(it, BINS - it) }
}
