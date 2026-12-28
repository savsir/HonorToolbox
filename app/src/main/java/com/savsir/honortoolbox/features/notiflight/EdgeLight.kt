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
 * Draws a light along the edges of the screen, with two brighter ones running around in it. Works as
 * the island's light does, see there. Main thread of the helper process only.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class EdgeLightRenderer(private val onError: (Throwable) -> Unit) {

    private val choreographer = Choreographer.getInstance()
    private val onFrame = Choreographer.FrameCallback { frame() }
    private val shader by lazy { RuntimeShader(EDGE_SHADER) }
    private val paint by lazy { Paint().also { it.shader = shader } }

    private var canvas: LightSurface? = null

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
     * [corners] are the screen's radii in px: top left, top right, bottom right, bottom left. The light
     * stays for [hold] seconds and then takes [release] seconds to go out.
     */
    fun show(
        width: Int, height: Int, density: Float, corners: FloatArray,
        colors: List<Long>, strength: Float, hold: Float, release: Float,
    ) = guarded {
        val old = canvas
        if (old == null || old.width != width || old.height != height) {
            old?.release()
            canvas = null
            canvas = LightSurface("edge light", width, height)
            glow = 0f
        }
        shader.setFloatUniform("uSize", width.toFloat(), height.toFloat())
        shader.setFloatUniform("uDp", density)
        shader.setFloatUniform("uRadii", FloatArray(4) { corners[it] / density })
        shader.setFloatUniform("uReach", REACH)
        shader.setFloatUniform("uColors", FloatArray(12) { i ->
            val c = colors[(i / 3) % colors.size]
            ((c shr (16 - 8 * (i % 3))) and 0xFF) / 255f
        })
        border = ceil(REACH * LIMIT * density + corners.max() * 0.3f)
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

        /** AGSL, lengths in dp. */
        const val EDGE_SHADER = """
uniform float2 uSize;      // px
uniform float  uDp;        // px per dp
uniform float4 uRadii;     // dp: top left, top right, bottom right, bottom left
uniform float  uReach;     // dp
uniform float  uTime;      // s
uniform float  uLight;     // 0 = dark
uniform float3 uColors[4];

const float TAU = 6.2831853;

// Four colours on a closed circle; [t] may be any number.
float3 paint(float t) {
    float3 sum = float3(0.0);
    float total = 0.0;
    for (int i = 0; i < 4; i++) {
        float off = abs(fract(t - float(i) * 0.25 + 0.5) - 0.5) * 4.0;
        float w = max(0.0, 1.0 - off * 0.75);
        w *= w;
        sum += uColors[i] * w;
        total += w;
    }
    return sum / max(total, 0.001);
}

// A running light with a tail; [t] is how far it is ahead, 0..1 of the way around.
float runner(float t) {
    return smoothstep(0.0, 0.03, t) * exp(-5.0 * t);
}

half4 main(float2 xy) {
    float2 middle = uSize / uDp * 0.5;
    float2 p = xy / uDp - middle;
    float r = p.x < 0.0 ? (p.y < 0.0 ? uRadii.x : uRadii.w) : (p.y < 0.0 ? uRadii.y : uRadii.z);
    float2 q = abs(p) - middle + r;
    float inside = r - length(max(q, 0.0)) - min(max(q.x, q.y), 0.0);
    float limit = uReach * 1.5;
    if (inside > limit) return half4(0.0);

    float o = max(inside, 0.0);
    float2 n = p / middle;
    float a = atan(n.y, n.x);
    float way = uTime * 0.36 - a / TAU;
    float run = runner(fract(way)) + runner(fract(way + 0.5));
    float sway = 0.6 * sin(3.0 * a + uTime * 2.1) + 0.4 * sin(5.0 * a - uTime * 1.6 + 1.3);

    float span = uReach * (0.24 + 0.05 * sway + 0.16 * run);
    float aura = exp(-o / span) * 0.8 + exp(-o / 1.8) * 0.7;
    float light = aura * (0.45 + 1.3 * run) * uLight;

    float3 color = paint(a / TAU + uTime * 0.14 - o / uReach * 0.15);
    color = mix(color, float3(1.0), clamp(0.5 * run * exp(-o / 2.0), 0.0, 0.6));

    float alpha = (1.0 - exp(-1.35 * light)) * smoothstep(limit, uReach * 0.7, o);
    // A little grain keeps the wide, faint part free of steps.
    float grain = fract(sin(dot(xy, float2(12.9898, 78.233))) * 43758.547) - 0.5;
    alpha = clamp(alpha + grain / 170.0 * step(0.004, alpha), 0.0, 1.0);
    return half4(half3(color * alpha), half(alpha));
}
"""
    }
}
