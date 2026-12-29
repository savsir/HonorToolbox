package com.savsir.honortoolbox.features.island

import android.annotation.SuppressLint
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.HardwareRenderer
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.os.Build
import android.view.Surface
import android.view.SurfaceControl
import androidx.annotation.RequiresApi

/** A transparent layer above the status bar with a renderer for it. [stack] 0 is what the built-in display shows. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class LightSurface(name: String, val width: Int, val height: Int, val stack: Int = 0) {
    private val control = SurfaceControl.Builder()
        .setName("HonorToolbox $name")
        .setBufferSize(width, height)
        .setFormat(PixelFormat.TRANSLUCENT)
        .build()
    private val surface = Surface(control)
    // Not apply: width and height would be the node's own there, which are still 0
    private val node = RenderNode(name).also { it.setPosition(0, 0, width, height) }
    private val renderer = HardwareRenderer()

    init {
        try {
            renderer.setOpaque(false)
            renderer.setSurface(surface)
            renderer.setContentRoot(node)
            val show = SurfaceControl.Transaction()
            setLayerStack.invoke(show, control, stack)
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
        /** Not in the SDK; puts the layer on the display that shows this stack. */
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
