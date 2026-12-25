package com.savsir.honortoolbox.features.island

/**
 * How Honor's island changes its size, taken frame by frame from screen recordings of MagicOS 11
 * (three times each, equal to within a frame). It is no plain easing: opening, the island first
 * gets narrower and longer and only then wide, and closing it swings past its small width.
 *
 * Both curves give the way done from the old to the new size, one value every [STEP] seconds;
 * values below 0 and above 1 are part of the movement.
 */
internal enum class IslandMotion(private val width: FloatArray, private val height: FloatArray) {
    OPEN(
        width = floatArrayOf(
            0.000f, -0.026f, -0.056f, -0.089f, -0.118f, -0.146f, -0.157f, -0.101f,
            0.031f, 0.190f, 0.359f, 0.530f, 0.665f, 0.790f, 0.896f, 0.963f,
            1.010f, 1.039f, 1.052f, 1.059f, 1.056f, 1.050f, 1.042f, 1.033f,
            1.025f, 1.018f, 1.012f, 1.007f, 1.003f, 1.001f, 0.999f, 1.000f,
        ),
        height = floatArrayOf(
            0.000f, 0.000f, 0.000f, 0.008f, 0.065f, 0.185f, 0.321f, 0.455f,
            0.603f, 0.724f, 0.823f, 0.906f, 0.962f, 1.004f, 1.034f, 1.047f,
            1.051f, 1.050f, 1.044f, 1.038f, 1.030f, 1.023f, 1.017f, 1.011f,
            1.007f, 1.004f, 1.002f, 1.000f, 1.000f, 1.000f, 1.000f, 1.000f,
        ),
    ),
    CLOSE(
        width = floatArrayOf(
            0.000f, 0.245f, 0.509f, 0.716f, 0.891f, 1.044f, 1.161f, 1.226f,
            1.254f, 1.248f, 1.222f, 1.189f, 1.153f, 1.113f, 1.081f, 1.054f,
            1.032f, 1.016f, 1.004f, 0.999f, 0.993f, 0.989f, 0.988f, 0.988f,
            0.989f, 0.990f, 0.992f, 0.994f, 0.995f, 1.000f,
        ),
        height = floatArrayOf(
            0.000f, 0.024f, 0.093f, 0.196f, 0.324f, 0.474f, 0.596f, 0.696f,
            0.779f, 0.844f, 0.903f, 0.941f, 0.969f, 0.989f, 1.000f, 1.000f,
            1.000f, 1.000f, 1.000f, 1.000f, 1.000f, 1.000f, 1.000f, 1.000f,
            1.000f, 1.000f, 1.000f, 1.000f, 1.000f, 1.000f,
        ),
    );

    /** Seconds. */
    val duration: Float get() = (width.size - 1) * STEP

    fun widthAt(seconds: Float): Float = width.at(seconds)
    fun heightAt(seconds: Float): Float = height.at(seconds)

    private fun FloatArray.at(seconds: Float): Float {
        val x = seconds.coerceAtLeast(0f) / STEP
        val i = x.toInt()
        if (i >= size - 1) return last()
        return this[i] + (this[i + 1] - this[i]) * (x - i)
    }

    private companion object {
        const val STEP = 0.025f
    }
}
