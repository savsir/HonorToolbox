package com.savsir.honortoolbox.features.notiflight

import android.app.NotificationManager
import android.content.Context
import android.graphics.RectF
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.Display
import androidx.annotation.RequiresApi
import com.savsir.honortoolbox.core.createShellContext
import com.savsir.honortoolbox.features.island.IslandLightRenderer
import com.savsir.honortoolbox.features.island.IslandLog
import com.savsir.honortoolbox.features.island.IslandPalette
import com.savsir.honortoolbox.features.island.iconColors
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.math.max
import kotlin.math.min

/**
 * Command-line entry point run with the shell identity through Shizuku:
 *
 *     CLASSPATH=<this apk> app_process /system/bin \
 *         com.savsir.honortoolbox.features.notiflight.NotificationLightMain <settings file> <log file>
 *
 * Shows a light when one of the chosen apps posts a notification in one of the chosen categories.
 * Android's event log tells which app posted one, and only for the chosen apps the notification
 * service's dump then tells the category. Neither holds a notification's title or text, and the app
 * needs no notification access.
 *
 * Runs on its own, as the island light's helper does: the app stops it with a signal, and it ends
 * itself when its settings file is gone or its log reader ends. Kept by name in proguard-rules.pro.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
object NotificationLightMain {

    /** Where Honor's island is, which covers the camera. */
    private val PLACE_FILTER = arrayOf("IconAvoid:I", "BaseCapsuleStatusBH:I")

    private lateinit var configFile: File
    private lateinit var logFile: File
    private lateinit var context: Context
    private lateinit var cameraLight: IslandLightRenderer
    private lateinit var edgeLight: EdgeLightRenderer
    private lateinit var dark: DarkScreen
    private val main by lazy { Handler(Looper.getMainLooper()) }

    // Only used by the log reader's thread from here on
    private var config = NotificationLightConfig()
    private val icons = HashMap<String, List<Long>?>()

    /** The colour each app gave its last notification, if it has a hue. */
    private val appColors = HashMap<String, Long>()

    /** When each app's light was last turned on (uptime). */
    private val litAt = HashMap<String, Long>()

    private var edges: IslandLog.Edges? = null
    private var islandTop: Int? = null
    private var islandHeight: Int? = null

    // Only used by the main thread
    private var litWidth = 0
    private var litUntil = 0L
    private var litMode = ScreenMode.ON
    private val screenWatcher = Runnable { watchScreen() }

    @JvmStatic
    fun main(args: Array<String>) {
        try {
            configFile = File(args[0])
            logFile = File(args[1])
            Looper.prepareMainLooper()
            context = createShellContext()
            cameraLight = IslandLightRenderer(onError = { trace("drawing failed: $it") })
            edgeLight = EdgeLightRenderer(onError = { trace("drawing failed: $it") })
            dark = DarkScreen(context, { display().state }, onError = { trace("sleeping screen: $it, ${it.cause}") })
            config = readConfig()
            endOldLogReaders()
            thread(name = "notification-log", isDaemon = true) {
                try {
                    follow()
                    trace("log reader ended, helper ends")
                } catch (t: Throwable) {
                    trace("helper failed: $t @ ${t.stackTrace.take(4).joinToString(" < ")}")
                }
                quit()
            }
            trace("helper started")
            Looper.loop()
        } catch (t: Throwable) {
            if (::logFile.isInitialized) trace("helper failed: $t @ ${t.stackTrace.take(4).joinToString(" < ")}")
        }
    }

    /** An ended helper leaves its log reader behind; the bracket keeps pkill from matching itself. */
    private fun endOldLogReaders() {
        runCatching { ProcessBuilder("pkill", "-f", "${NotificationLightCommands.TAG}[:]I").start().waitFor() }
    }

    private fun follow() {
        logcat("-d", "-s", *PLACE_FILTER) { readPlace(it) }
        val events = EventLines()
        // logcat starts with the last line from before, which may be an old event
        val from = SystemClock.uptimeMillis() + 400
        logcat(
            "-b", "main,system,events", "-T", "1", "-s",
            *PLACE_FILTER, "${PostedNotification.EVENT}:I", "${NotificationLightCommands.TAG}:I",
        ) { line ->
            if (!readPlace(line) && SystemClock.uptimeMillis() >= from) events.add(line)?.let(::onEvent)
        }
    }

    private inline fun logcat(vararg options: String, onLine: (String) -> Unit) {
        val process = ProcessBuilder("logcat", "-v", "raw", *options).redirectErrorStream(true).start()
        process.inputStream.bufferedReader().useLines { lines -> for (line in lines) onLine(line) }
    }

    private fun readPlace(line: String): Boolean {
        IslandLog.edges(line)?.let { edges = it; return true }
        IslandLog.top(line)?.let { islandTop = it; return true }
        IslandLog.height(line)?.let { islandHeight = it; return true }
        return false
    }

    /** The file can be out of sight for a moment through the shared storage layer. */
    private fun settingsGone(): Boolean {
        repeat(6) {
            if (configFile.exists()) return false
            Thread.sleep(500)
        }
        return true
    }

    /** Not without giving the panel back, should the light be on while the phone sleeps. */
    private fun quit() {
        main.post {
            stopLight()
            Process.killProcess(Process.myPid())
        }
        Thread.sleep(3000)
        Process.killProcess(Process.myPid())
    }

    private fun onEvent(line: String) {
        if (settingsGone()) {
            // Turned off while Shizuku was away, or the app was removed
            trace("no settings file, helper ends")
            quit()
        }
        when {
            line.startsWith(NotificationLightCommands.RELOAD) -> config = readConfig()
            line.startsWith(NotificationLightCommands.PREVIEW) -> {
                config = readConfig()
                light(config.apps.keys.firstOrNull())
            }
            else -> PostedNotification.parse(line)?.let(::onPosted)
        }
    }

    private fun onPosted(posted: PostedNotification) {
        val channels = config.apps[posted.packageName] ?: return
        if (!posted.isNews) return
        // A message comes with its group's summary, and several at once are one event
        val now = SystemClock.uptimeMillis()
        if (now - (litAt[posted.packageName] ?: -REPEAT_MS) < REPEAT_MS) return
        val asleep = display().state != Display.STATE_ON
        if (asleep) {
            if (!config.aod && !config.screenOff) return
            dark.stayAwake(DECIDE_MS)
        }
        if (config.quiet && doNotDisturb()) return
        val record = findRecord(posted.keyPrefix) ?: return
        if (!LightApps.wants(channels, record)) return
        litAt[posted.packageName] = now
        if (IslandPalette.isColored(posted.color)) appColors[posted.packageName] = posted.color
        light(posted.packageName)
    }

    /** The event is logged a moment before or after the service has the notification in its list. */
    private fun findRecord(keyPrefix: String): NotificationRecord? {
        repeat(4) { attempt ->
            if (attempt > 0) Thread.sleep(60)
            runCatching {
                val dump = ProcessBuilder("dumpsys", "notification", "--proto").start()
                NotificationRecord.find(dump.inputStream.use { it.readBytes() }, keyPrefix)
            }.onFailure { trace("notification dump: $it") }.getOrNull()?.let { return it }
        }
        // Also when its category is turned off, as it is thrown away then
        trace("a posted notification was not in the dump")
        return null
    }

    private fun doNotDisturb(): Boolean = runCatching {
        context.getSystemService(NotificationManager::class.java).currentInterruptionFilter >
            NotificationManager.INTERRUPTION_FILTER_ALL
    }.onFailure { trace("do not disturb: $it") }.getOrDefault(false)

    private fun light(pkg: String?) {
        val mode = screenMode() ?: return
        val display = display()
        val metrics = metrics(display)
        val colors = pkg?.let(::colorsOf) ?: config.colors
        val strength = config.strength / 100f
        val camera = if (config.camera) cameraPlace(display, metrics, mode) else null
        // The edges also stand in for the camera, whose animations may be shorter
        val seconds = if (camera != null) config.seconds else max(config.seconds, config.edgeEffect.minSeconds)
        // A short light goes out faster, too
        val release = min(RELEASE, seconds * 0.5f)
        val hold = seconds - release
        val found = ScreenCorners.of(
            display, metrics.widthPixels, metrics.heightPixels,
            startShell = { ProcessBuilder("sh", "-c", it).start() },
            onError = { trace("screen outline: $it") },
        )
        val corners = config.corners?.on(found, display.rotation) ?: found
        val effects = config
        val duration = (seconds * 1000).toLong() + FADE_MS
        main.post {
            // Woken or gone to sleep since
            if (!mode.fits(display().state)) return@post
            val stack = dark.begin(mode, duration) ?: return@post
            cameraLight.stack = stack
            edgeLight.stack = stack
            if (camera != null) {
                edgeLight.stop()
                cameraLight.burst(
                    from = camera, to = camera, room = camera.bottom, jump = true,
                    metrics.widthPixels, metrics.heightPixels, metrics.density, listOf(colors), strength,
                    hold = hold, release = release, source = effects.cameraEffect.source,
                )
            } else {
                cameraLight.fadeOut()
                edgeLight.show(
                    metrics.widthPixels, metrics.heightPixels, metrics.density, corners, colors, strength,
                    hold, release, effects.edgeEffect,
                )
            }
            litWidth = metrics.widthPixels
            litUntil = SystemClock.uptimeMillis() + duration
            litMode = mode
            main.removeCallbacks(screenWatcher)
            watchAgain()
        }
    }

    /**
     * What to draw on, or null for no light. A sleeping screen is given a moment first: the phone may be
     * about to show the always-on display, for this very notification too, or to turn it off.
     */
    private fun screenMode(): ScreenMode? {
        var state = display().state
        if (state == Display.STATE_ON) return ScreenMode.ON
        val limit = SystemClock.uptimeMillis() + SETTLE_LIMIT_MS
        var since = SystemClock.uptimeMillis()
        while (SystemClock.uptimeMillis() - since < SETTLE_MS) {
            if (SystemClock.uptimeMillis() > limit) return null
            Thread.sleep(50)
            val now = display().state
            // Both states of the always-on display are one here
            if (ScreenMode.of(now) != ScreenMode.of(state)) since = SystemClock.uptimeMillis()
            state = now
        }
        val mode = ScreenMode.of(state)
        val wanted = when (mode) {
            ScreenMode.ON -> true
            ScreenMode.AOD -> config.aod
            ScreenMode.OFF -> config.screenOff
            null -> false
        }
        return mode.takeIf { wanted && (it == ScreenMode.ON || !dark.isCovered()) }
    }

    private fun stopLight() {
        cameraLight.fadeOut(0.01f)
        edgeLight.stop()
        dark.finish()
    }

    /** The light is in the wrong place once the screen was turned, and out of date once it was off. */
    private fun watchScreen() {
        val display = display()
        if (!litMode.fits(display.state) || metrics(display).widthPixels != litWidth) {
            stopLight()
        } else if (SystemClock.uptimeMillis() < litUntil) {
            watchAgain()
        } else {
            dark.finish()
        }
    }

    /** Sooner while the screen is off, as the system must not wait for its panel. */
    private fun watchAgain() {
        main.postDelayed(screenWatcher, if (litMode == ScreenMode.OFF) WATCH_OFF_MS else WATCH_MS)
    }

    /**
     * Null for the colours of the settings, also when the app has none of its own. Some apps give their
     * notifications none or nearly black; the icon's strongest colour comes first in its list.
     */
    private fun colorsOf(pkg: String): List<Long>? =
        if (config.fromApp) (appColors[pkg] ?: iconOf(pkg)?.first())?.let(IslandPalette::shades) else null

    /** Kept, as an app update rarely changes the icon. */
    private fun iconOf(pkg: String): List<Long>? = icons.getOrPut(pkg) {
        runCatching { iconColors(context, pkg) }.onFailure { trace("icon colours: $it") }.getOrNull()
    }

    /**
     * The camera hole in upright position, or Honor's island while it covers the hole. Null when the
     * screen is turned or has no hole; the light then takes the edges.
     */
    private fun cameraPlace(display: Display, metrics: DisplayMetrics, mode: ScreenMode): RectF? {
        if (metrics.widthPixels > metrics.heightPixels) return null
        if (mode == ScreenMode.ON) island(metrics.density)?.let { return it }
        val cutout = display.cutout?.boundingRectTop?.takeIf { !it.isEmpty } ?: return null
        return CameraHole.inside(cutout.left, cutout.top, cutout.right, cutout.bottom)
            .let { (l, t, r, b) -> RectF(l, t, r, b) }
    }

    /** The full island only; its circle is beside the camera. */
    private fun island(density: Float): RectF? {
        val e = edges?.takeIf { it.visible && !it.keyguard } ?: return null
        if (e.right - e.left < CIRCLE_MAX_WIDTH * density) return null
        val top = islandTop?.toFloat() ?: (DEFAULT_TOP * density)
        val height = islandHeight?.toFloat() ?: (DEFAULT_HEIGHT * density)
        return RectF(e.left.toFloat(), top, e.right.toFloat(), top + height)
    }

    private fun display(): Display =
        context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)

    @Suppress("DEPRECATION")
    private fun metrics(display: Display) = DisplayMetrics().also(display::getRealMetrics)

    private fun readConfig(): NotificationLightConfig =
        runCatching { NotificationLightConfig.parse(configFile.readText()) }
            .onFailure { trace("settings: $it") }
            .getOrDefault(config)

    private fun trace(message: String) {
        runCatching {
            if (logFile.length() > 64 * 1024) logFile.delete()
            logFile.appendText("${SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT).format(Date())} $message\n")
        }
    }

    /** An app lights up at most this often. */
    private const val REPEAT_MS = 3000L
    private const val WATCH_MS = 200L
    private const val WATCH_OFF_MS = 50L

    /** The longest it may take from the notification to the light while the phone sleeps. */
    private const val DECIDE_MS = 6000L

    /** How long a sleeping screen has to stay as it is, and when to give up on that. */
    private const val SETTLE_MS = 700L
    private const val SETTLE_LIMIT_MS = 3000L
    private const val FADE_MS = 300L

    /** Seconds the light takes to go out at most. */
    private const val RELEASE = 1f

    /** dp, as for the island light. */
    private const val CIRCLE_MAX_WIDTH = 60f
    private const val DEFAULT_TOP = 7.4f
    private const val DEFAULT_HEIGHT = 38.3f
}
