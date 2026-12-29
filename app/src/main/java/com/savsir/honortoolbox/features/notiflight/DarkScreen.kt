package com.savsir.honortoolbox.features.notiflight

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.view.Display
import android.view.SurfaceControl
import androidx.annotation.RequiresApi
import java.lang.reflect.Method
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** What the light is drawn on. */
internal enum class ScreenMode {
    ON,

    /** The always-on display. */
    AOD,

    /** Fully off; the phone stays asleep while the light has the panel for itself. */
    OFF;

    /** Whether the display is still what the light was started on. */
    fun fits(state: Int): Boolean = of(state) == this

    companion object {
        fun of(state: Int): ScreenMode? = when (state) {
            Display.STATE_ON -> ON
            Display.STATE_DOZE, Display.STATE_DOZE_SUSPEND -> AOD
            Display.STATE_OFF -> OFF
            else -> null
        }
    }
}

/**
 * Makes the panel show the light while the phone sleeps, with the shell identity's permissions.
 *
 * The always-on display rests in a state that keeps the last picture and takes no new one; a draw
 * wake lock ends that rest for as long as it is held.
 *
 * With the screen off the panel is switched on past Android's display service, which still takes it
 * for off. That service has an off display show no layers at all, so the light goes to a layer stack
 * of its own, and nothing else can be seen. When the system wants the panel meanwhile, it simply
 * takes it, and the light has to go.
 *
 * [begin] and [finish] are for the main thread only.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@SuppressLint("WrongConstant", "InvalidWakeLockTag")
internal class DarkScreen(
    private val context: Context,
    private val displayState: () -> Int,
    private val onError: (Throwable) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private val power = context.getSystemService(PowerManager::class.java)
    private val cpuLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "HonorToolbox:light")
        .also { it.setReferenceCounted(false) }
    private val drawLock by lazy {
        power.newWakeLock(DRAW_WAKE_LOCK, "HonorToolbox:light-draw").also { it.setReferenceCounted(false) }
    }
    private val panel by lazy { Panel() }

    private var mode = ScreenMode.ON

    /** Keeps the phone from falling asleep again before the light is out; ends by itself. */
    fun stayAwake(ms: Long) {
        runCatching { cpuLock.acquire(ms) }.onFailure(onError)
    }

    /** Returns the layer stack to draw on, or null when the panel can't be had. */
    fun begin(mode: ScreenMode, ms: Long): Int? {
        if (this.mode != mode) finish()
        if (mode == ScreenMode.ON) return DEFAULT_STACK
        stayAwake(ms + 1000)
        return try {
            this.mode = mode
            if (mode == ScreenMode.AOD) {
                drawLock.acquire(ms)
                DEFAULT_STACK
            } else {
                main.removeCallbacksAndMessages(null)
                panel.show(LIGHT_STACK)
                panel.power(POWER_ON)
                panel.brightness(OFF_BRIGHTNESS)
                LIGHT_STACK
            }
        } catch (t: Throwable) {
            onError(t)
            finish()
            null
        }
    }

    /** Gives the panel back as the system left it. */
    fun finish() {
        val was = mode
        mode = ScreenMode.ON
        when (was) {
            ScreenMode.ON -> Unit
            ScreenMode.AOD -> runCatching { if (drawLock.isHeld) drawLock.release() }.onFailure(onError)
            ScreenMode.OFF -> if (displayState() == Display.STATE_OFF) {
                switchOff()
                // The system may have turned the screen on in that very moment
                for (delay in RECHECKS_MS) main.postDelayed(::handOver, delay)
            } else {
                // The system has the panel and its brightness already
                runCatching { panel.show(DEFAULT_STACK) }.onFailure(onError)
            }
        }
    }

    /** Each step on its own: a panel left on is worse than a wrong brightness. */
    private fun switchOff() {
        runCatching { panel.brightness(0f) }.onFailure(onError)
        runCatching { panel.power(POWER_OFF) }.onFailure(onError)
        runCatching { panel.show(NO_STACK) }.onFailure(onError)
    }

    /** Undoes a [switchOff] that came after the system had turned the screen on. */
    private fun handOver() {
        val wanted = when (displayState()) {
            Display.STATE_ON -> POWER_ON
            Display.STATE_DOZE -> POWER_DOZE
            Display.STATE_DOZE_SUSPEND -> POWER_DOZE_SUSPEND
            else -> return
        }
        main.removeCallbacksAndMessages(null)
        runCatching {
            panel.show(DEFAULT_STACK)
            panel.power(wanted)
        }.onFailure(onError)
    }

    /**
     * Whether something is right in front of the screen, as in a pocket or face down. False as well
     * when the sensor says nothing. Blocks for a moment; not for the main thread, which gets the answer.
     */
    fun isCovered(): Boolean = runCatching {
        val sensors = context.getSystemService(SensorManager::class.java)
        val sensor = sensors.getDefaultSensor(Sensor.TYPE_PROXIMITY) ?: return false
        val answered = CountDownLatch(1)
        var near = false
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                near = event.values[0] < minOf(sensor.maximumRange, NEAR_CM)
                answered.countDown()
            }

            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
        }
        sensors.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_FASTEST, main)
        try {
            answered.await(SENSOR_MS, TimeUnit.MILLISECONDS) && near
        } finally {
            sensors.unregisterListener(listener)
        }
    }.onFailure(onError).getOrDefault(false)

    /** The built-in display as SurfaceFlinger knows it. None of this is in the SDK. */
    @SuppressLint("BlockedPrivateApi", "DiscouragedPrivateApi", "PrivateApi", "SoonBlockedPrivateApi")
    private class Panel {
        private val token: IBinder
        private val setPower: Method =
            SurfaceControl::class.java.getMethod("setDisplayPowerMode", IBinder::class.java, Int::class.javaPrimitiveType)
        private val setBrightness: Method =
            SurfaceControl::class.java.getMethod("setDisplayBrightness", IBinder::class.java, Float::class.javaPrimitiveType)
        private val setStack: Method = SurfaceControl.Transaction::class.java.getMethod(
            "setDisplayLayerStack", IBinder::class.java, Int::class.javaPrimitiveType,
        )

        init {
            val displays = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                displayControl()
            } else {
                SurfaceControl::class.java
            }
            val ids = displays.getMethod("getPhysicalDisplayIds").invoke(null) as LongArray
            token = displays.getMethod("getPhysicalDisplayToken", Long::class.javaPrimitiveType)
                .invoke(null, ids.first()) as IBinder
        }

        /** Since Android 14 it belongs to the system server, whose classes have to be loaded first. */
        private fun displayControl(): Class<*> {
            val path = System.getenv("SYSTEMSERVERCLASSPATH") ?: "/system/framework/services.jar"
            val loader = Class.forName("com.android.internal.os.ClassLoaderFactory").getDeclaredMethod(
                "createClassLoader", String::class.java, String::class.java, String::class.java,
                ClassLoader::class.java, Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType, String::class.java,
            ).invoke(null, path, null, null, ClassLoader.getSystemClassLoader(), 0, true, null) as ClassLoader
            val found = loader.loadClass("com.android.server.display.DisplayControl")
            Runtime::class.java.getDeclaredMethod("loadLibrary0", Class::class.java, String::class.java)
                .apply { isAccessible = true }
                .invoke(Runtime.getRuntime(), found, "android_servers")
            return found
        }

        fun power(mode: Int) {
            setPower.invoke(null, token, mode)
        }

        fun brightness(value: Float) {
            setBrightness.invoke(null, token, value)
        }

        fun show(stack: Int) {
            val change = SurfaceControl.Transaction()
            setStack.invoke(change, token, stack)
            change.apply()
        }
    }

    private companion object {
        /** PowerManager.DRAW_WAKE_LOCK */
        const val DRAW_WAKE_LOCK = 0x80

        const val DEFAULT_STACK = 0

        /** Any number no display uses. */
        const val LIGHT_STACK = 777

        /** What Android's display service gives a display that is off. */
        const val NO_STACK = -1

        /** SurfaceControl.POWER_MODE_… */
        const val POWER_OFF = 0
        const val POWER_DOZE = 1
        const val POWER_ON = 2
        const val POWER_DOZE_SUSPEND = 3

        /** 0..1; the light is all there is to see, often in a dark room. */
        const val OFF_BRIGHTNESS = 0.1f

        val RECHECKS_MS = longArrayOf(150, 500, 1500)

        const val NEAR_CM = 5f
        const val SENSOR_MS = 400L
    }
}
