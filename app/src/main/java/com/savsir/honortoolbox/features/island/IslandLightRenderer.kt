package com.savsir.honortoolbox.features.island

import android.annotation.SuppressLint
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.HardwareRenderer
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.os.Build
import android.os.SystemClock
import android.view.Choreographer
import android.view.Surface
import android.view.SurfaceControl
import androidx.annotation.RequiresApi
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.min

/**
 * Draws the light, one for each card when several islands are open, straight onto a screen surface
 * of its own. It is no window and marked as trusted, so touches go to what is below it. The shell identity may create one (`ACCESS_SURFACE_FLINGER`),
 * an app may not. The surface exists only while there is light. Main thread of the helper process
 * only.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class IslandLightRenderer(private val onError: (Throwable) -> Unit) {

    private val choreographer = Choreographer.getInstance()
    private val onFrame = Choreographer.FrameCallback { frame() }

    private var canvas: LightSurface? = null

    private var dp = 1f

    /** The first [count] are in use; the first of all is the island in front. */
    private val lights = mutableListOf<Light>()
    private var count = 0

    /** The island's own movement while it opens or closes, and since when. */
    private var motion: IslandMotion? = null
    private var motionStart = 0L
    private var strength = 1f

    private var start = 0L
    private var last = 0L
    private var glow = 0f
    private var glowAtStart = 0f

    /** Seconds after [start] when the light begins to go out, and how long that takes. */
    private var releaseAt = HOLD
    private var releaseTime = RELEASE

    /** How much of the light is left while it goes out, and from which value it does so. */
    private var out = 1f
    private var outFrom = 1f

    /**
     * Sends waves out from [to], one light for each entry of [colors]; the light grows from [from] to
     * it first. Bounds are in screen pixels, [room] is the lowest edge the island may reach during this burst. A light that is
     * still on goes to [to] from where it is, unless [jump] is set because the island jumps too.
     */
    fun burst(
        from: RectF, to: RectF, room: Float, jump: Boolean,
        screenWidth: Int, screenHeight: Int, density: Float,
        colors: List<List<Long>>, strength: Float,
    ) = guarded {
        val running = canvas != null
        dp = density
        val height = min(screenHeight, ceil(room + MAX_REACH * 1.5f * dp).toInt())
        val old = canvas
        if (old == null || old.width != screenWidth || old.height < height) {
            old?.release()
            canvas = null
            canvas = LightSurface(screenWidth, height)
        }
        if (!running) {
            glow = 0f
            count = 0
        }
        while (lights.size < colors.size) lights += Light()
        for (i in colors.indices) {
            val light = lights[i]
            val on = i < count
            colors[i].write(light.colorsTo)
            if (!on) {
                light.colorsTo.copyInto(light.colorsNow)
                // The other cards come out of the island in front, see frame()
                light.share = if (i == 0) 1f else 0f
            }
            if (jump || !running) light.current.set(from) else if (!on) light.current.set(lights[0].current)
            light.target.set(to)
        }
        count = colors.size
        motion = null
        this.strength = strength
        glowAtStart = glow
        releaseAt = HOLD
        releaseTime = RELEASE
        out = 1f
        outFrom = 1f
        start = SystemClock.uptimeMillis()
        last = start
        nextFrame()
    }

    /** The island opens into the cards [to] or closes while lit; it began to do so at [since] (uptime). */
    fun move(motion: IslandMotion, to: List<RectF>, since: Long) {
        if (canvas == null) return
        this.motion = motion
        motionStart = since
        for (i in 0 until count) lights[i].origin.set(lights[i].current)
        correctTargets(to)
    }

    /** The exact places a running [move] ends at, when they are only known after the start. */
    fun correctTargets(to: List<RectF>) {
        for (i in 0 until count) lights[i].target.set(to.getOrElse(i) { to.last() })
    }

    /** One entry for each light. */
    fun setColors(colors: List<List<Long>>) {
        for (i in 0 until min(count, colors.size)) colors[i].write(lights[i].colorsTo)
    }

    fun fadeOut(seconds: Float = QUICK_RELEASE) {
        if (canvas == null) return
        val age = (SystemClock.uptimeMillis() - start) / 1000f
        if (age + seconds >= releaseAt + releaseTime) return
        // On from where it is, it may already be going out
        outFrom = out
        releaseAt = age
        releaseTime = seconds
    }

    private fun nextFrame() {
        choreographer.removeFrameCallback(onFrame)
        choreographer.postFrameCallback(onFrame)
    }

    private fun frame() = guarded {
        val surface = canvas ?: return@guarded
        val now = SystemClock.uptimeMillis()
        val dt = min((now - last) / 1000f, 0.05f)
        last = now
        val age = (now - start) / 1000f
        if (age >= releaseAt + releaseTime) {
            end()
            return@guarded
        }

        val moving = motion
        if (moving != null) {
            val at = (now - motionStart) / 1000f + LEAD
            val w = moving.widthAt(at)
            val h = moving.heightAt(at)
            // Honor shows the other cards only on their way out of the island, too
            val share = smooth(if (moving == IslandMotion.OPEN) h else 1f - h)
            for (i in 0 until count) {
                lights[i].move(w, h)
                if (i > 0) lights[i].share = share
            }
            if (at >= moving.duration) motion = null
        } else {
            val step = 1f - exp(-dt / FOLLOW)
            for (i in 0 until count) lights[i].follow(step)
        }
        val tint = 1f - exp(-dt / 0.18f)
        for (i in 0 until count) lights[i].tint(tint)

        out = outFrom * (1f - smooth((age - releaseAt) / releaseTime))
        glow = (glowAtStart + (1f - glowAtStart) * smooth(age / ATTACK)) * out

        for (i in 0 until count) lights[i].prepare(age)
        surface.draw { canvas ->
            for (i in 0 until count) {
                if (lights[i].share <= 0f) continue
                canvas.save()
                // A light must not lie on the card next to it
                for (j in 0 until count) {
                    if (j != i && lights[j].share > 0f) canvas.clipOutPath(lights[j].outline)
                }
                canvas.drawRect(0f, 0f, surface.width.toFloat(), surface.height.toFloat(), lights[i].paint)
                canvas.restore()
            }
        }
        nextFrame()
    }

    private fun end() {
        choreographer.removeFrameCallback(onFrame)
        canvas?.release()
        canvas = null
        count = 0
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

    private fun List<Long>.write(to: FloatArray) {
        for (i in 0 until 4) {
            val c = this[i % size]
            to[i * 3] = ((c shr 16) and 0xFF) / 255f
            to[i * 3 + 1] = ((c shr 8) and 0xFF) / 255f
            to[i * 3 + 2] = (c and 0xFF) / 255f
        }
    }

    /** The light around the island, or around one of the cards it opened into. */
    private inner class Light {
        private val shader = RuntimeShader(IslandShader.SOURCE)
        val paint = Paint().also { it.shader = shader }

        val current = RectF()
        val target = RectF()

        /** Where the island's movement started. */
        val origin = RectF()

        /** The edge of the island, inside of which other lights are not drawn. */
        val outline = Path()

        /** 0..1, how much of this light there is beside the first one. */
        var share = 1f

        val colorsNow = FloatArray(12)
        val colorsTo = FloatArray(12)

        fun move(w: Float, h: Float) {
            current.left = origin.left + (target.left - origin.left) * w
            current.right = origin.right + (target.right - origin.right) * w
            current.top = origin.top + (target.top - origin.top) * h
            current.bottom = origin.bottom + (target.bottom - origin.bottom) * h
        }

        fun follow(step: Float) {
            current.left += (target.left - current.left) * step
            current.top += (target.top - current.top) * step
            current.right += (target.right - current.right) * step
            current.bottom += (target.bottom - current.bottom) * step
        }

        fun tint(step: Float) {
            for (i in colorsNow.indices) colorsNow[i] += (colorsTo[i] - colorsNow[i]) * step
        }

        fun prepare(age: Float) {
            val halfW = current.width() / 2f / dp
            val halfH = current.height() / 2f / dp
            val radius = min(min(halfW, halfH), CARD_RADIUS)
            outline.rewind()
            outline.addRoundRect(current, radius * dp, radius * dp, Path.Direction.CW)
            shader.setFloatUniform("uCenter", current.centerX(), current.centerY())
            shader.setFloatUniform("uHalf", halfW, halfH)
            shader.setFloatUniform("uRadius", radius)
            shader.setFloatUniform("uDp", dp)
            shader.setFloatUniform("uTime", age)
            shader.setFloatUniform("uGlow", glow)
            shader.setFloatUniform("uRingA", easeOut(age / RING_TIME))
            shader.setFloatUniform("uRingB", easeOut((age - 0.28f) / (RING_TIME * 1.1f)))
            val size = smooth((halfH * 2f - SMALL_HEIGHT) / (CARD_HEIGHT - SMALL_HEIGHT))
            shader.setFloatUniform("uReach", SMALL_REACH + (MAX_REACH - SMALL_REACH) * size)
            shader.setFloatUniform("uStrength", strength * out * share)
            shader.setFloatUniform("uColors", colorsNow)
        }
    }

    /** A transparent layer above the status bar with a renderer for it. */
    private class LightSurface(val width: Int, val height: Int) {
        private val control = SurfaceControl.Builder()
            .setName("HonorToolbox island light")
            .setBufferSize(width, height)
            .setFormat(PixelFormat.TRANSLUCENT)
            .build()
        private val surface = Surface(control)
        // Not apply: width and height would be the node's own there, which are still 0
        private val node = RenderNode("island-light").also { it.setPosition(0, 0, width, height) }
        private val renderer = HardwareRenderer()

        init {
            try {
                renderer.setOpaque(false)
                renderer.setSurface(surface)
                renderer.setContentRoot(node)
                val show = SurfaceControl.Transaction()
                setLayerStack.invoke(show, control, 0)
                setTrustedOverlay.invoke(show, control, true)
                show.setLayer(control, Int.MAX_VALUE - 10).setVisibility(control, true).apply()
            } catch (t: Throwable) {
                release()
                throw t
            }
        }

        fun draw(content: (Canvas) -> Unit) {
            val canvas = node.beginRecording()
            canvas.drawColor(0, BlendMode.CLEAR)
            content(canvas)
            node.endRecording()
            renderer.createRenderRequest().syncAndDraw()
        }

        fun release() {
            renderer.destroy()
            surface.release()
            SurfaceControl.Transaction().reparent(control, null).apply()
            control.release()
        }

        private companion object {
            /** Not in the SDK; puts the layer on the built-in display. */
            @get:SuppressLint("BlockedPrivateApi", "DiscouragedPrivateApi")
            val setLayerStack: java.lang.reflect.Method by lazy {
                SurfaceControl.Transaction::class.java.getMethod(
                    "setLayerStack", SurfaceControl::class.java, Int::class.javaPrimitiveType,
                )
            }

            /**
             * Not in the SDK. Without it Android takes the layer for a foreign app covering the
             * screen, however transparent it is, and drops every touch below it.
             */
            @get:SuppressLint("BlockedPrivateApi", "DiscouragedPrivateApi")
            val setTrustedOverlay: java.lang.reflect.Method by lazy {
                SurfaceControl.Transaction::class.java.getMethod(
                    "setTrustedOverlay", SurfaceControl::class.java, Boolean::class.javaPrimitiveType,
                )
            }
        }
    }

    private companion object {
        /** Seconds. */
        const val ATTACK = 0.25f
        const val HOLD = 1.6f
        const val RELEASE = 1.2f
        const val QUICK_RELEASE = 0.3f
        const val RING_TIME = 1.1f

        /** Time constant with which the light grows to an island that just appeared. */
        const val FOLLOW = 0.09f

        /** What is drawn now is on the screen about a frame later (measured). */
        const val LEAD = 0.013f

        /** dp. */
        const val SMALL_REACH = 52f
        const val MAX_REACH = 72f
        const val CARD_RADIUS = 56f

        /** Heights between which the reach grows from small to full. */
        const val SMALL_HEIGHT = 40f
        const val CARD_HEIGHT = 120f

        fun smooth(x: Float): Float = x.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
        fun easeOut(x: Float): Float = (1f - x.coerceIn(0f, 1f)).let { 1f - it * it * it }
    }
}
