package com.savsir.honortoolbox.features.notiflight

import android.graphics.Paint
import android.graphics.RuntimeShader
import android.os.Build
import android.os.SystemClock
import android.view.Choreographer
import androidx.annotation.RequiresApi
import com.savsir.honortoolbox.features.island.LightSurface
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Draws an [EdgeEffect] along the edges of the screen. Works as the island's light
 * does, see there. Main thread of the helper process only.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class EdgeLightRenderer(private val onError: (Throwable) -> Unit) {

    private val choreographer = Choreographer.getInstance()
    private val onFrame = Choreographer.FrameCallback { frame() }
    private val shaders = HashMap<EdgeEffect, RuntimeShader>()
    private val paint = Paint()

    private var canvas: LightSurface? = null

    /** The layer stack for the next [show]. */
    var stack = 0

    /** Of the effect shown now. */
    private var shader: RuntimeShader? = null

    /** px from the edge that are drawn. */
    private var border = 0f
    private var start = 0L
    private var glow = 0f
    private var glowAtStart = 0f
    private var strength = 1f
    private var releaseAt = 0f
    private var releaseTime = 1f
    private var attackTime = ATTACK

    /**
     * [corners] are the screen's: top left, top right, bottom right, bottom left. The light
     * stays for [hold] seconds and then takes [release] seconds to go out.
     */
    fun show(
        width: Int, height: Int, density: Float, corners: List<ScreenCorner>,
        colors: List<Long>, strength: Float, hold: Float, release: Float, effect: EdgeEffect,
    ) = guarded {
        val old = canvas
        if (old == null || old.width != width || old.height != height || old.stack != stack) {
            old?.release()
            canvas = null
            canvas = LightSurface("edge light", width, height, stack)
            glow = 0f
        }
        val shader = shaders.getOrPut(effect) { RuntimeShader(effect.source) }
        paint.shader = shader
        this.shader = shader
        shader.setFloatUniform("uSize", width.toFloat(), height.toFloat())
        shader.setFloatUniform("uDp", density)
        shader.setFloatUniform("uRadii", FloatArray(4) { corners[it].radius / density })
        shader.setFloatUniform("uPowers", FloatArray(4) { corners[it].power })
        shader.setFloatUniform("uReach", REACH)
        shader.setFloatUniform("uColors", FloatArray(12) { i ->
            val c = colors[(i / 3) % colors.size]
            ((c shr (16 - 8 * (i % 3))) and 0xFF) / 255f
        })
        border = ceil(REACH * LIMIT * density + corners.maxOf { it.radius } * 0.3f)
        this.strength = strength
        glowAtStart = glow
        releaseAt = hold
        releaseTime = release
        attackTime = min(ATTACK, hold)
        start = SystemClock.uptimeMillis()
        nextFrame()
    }

    fun stop() = guarded { end() }

    private fun nextFrame() {
        choreographer.removeFrameCallback(onFrame)
        choreographer.postFrameCallback(onFrame)
    }

    private fun frame() = guarded {
        val surface = canvas ?: return@guarded
        val shader = shader ?: return@guarded
        val age = (SystemClock.uptimeMillis() - start) / 1000f
        if (age >= releaseAt + releaseTime) {
            end()
            return@guarded
        }
        glow = (glowAtStart + (1f - glowAtStart) * smooth(age / attackTime)) * (1f - smooth((age - releaseAt) / releaseTime))
        shader.setFloatUniform("uTime", age)
        shader.setFloatUniform("uLight", glow * strength)
        surface.draw { canvas ->
            val w = surface.width.toFloat()
            val h = surface.height.toFloat()
            // The middle stays empty, no need to run the shader there
            val side = min(border, max(0f, min(w, h) / 2f - 1f))
            canvas.clipOutRect(side, side, w - side, h - side)
            canvas.drawRect(0f, 0f, w, h, paint)
        }
        nextFrame()
    }

    private fun end() {
        choreographer.removeFrameCallback(onFrame)
        canvas?.release()
        canvas = null
        glow = 0f
    }

    /** Whatever goes wrong, no light may stay on the screen. */
    private inline fun guarded(block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            runCatching { end() }
            canvas = null
            onError(t)
        }
    }

    private companion object {
        /** Seconds. */
        const val ATTACK = 0.35f

        /** dp the light extends to, and by which factor of it the last bit fades out. */
        const val REACH = 26f
        const val LIMIT = 1.5f

        fun smooth(x: Float): Float = x.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
    }
}
