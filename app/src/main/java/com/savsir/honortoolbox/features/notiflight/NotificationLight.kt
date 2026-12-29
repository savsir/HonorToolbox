package com.savsir.honortoolbox.features.notiflight

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.hardware.display.DisplayManager
import android.os.Build
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.app
import com.savsir.honortoolbox.core.DetachedHelper
import com.savsir.honortoolbox.core.HelperStartService
import com.savsir.honortoolbox.core.Shell
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.features.island.IslandLight
import com.savsir.honortoolbox.features.island.IslandPalette
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/**
 * A light around the front camera or along the screen's edges when chosen apps post a notification.
 * Shizuku runs [NotificationLightMain], which notices them and draws the light. On purpose without
 * notification access, which would let the app read every notification.
 */
object NotificationLight {

    enum class Place(@StringRes val labelRes: Int) {
        CAMERA(R.string.notif_light_place_camera),
        EDGES(R.string.notif_light_place_edges),
    }

    enum class ColorMode(@StringRes val labelRes: Int) {
        /** The one colour the app is known by. */
        APP(R.string.notif_light_color_app),
        THEME(R.string.island_color_theme),
        RAINBOW(R.string.island_color_rainbow),
        CUSTOM(R.string.island_color_custom),
    }

    /** What the helper is doing, for the settings screen. */
    enum class State { STOPPED, WAITING_FOR_SHIZUKU, WATCHING }

    private const val TAG = "HtbNotifLightApp"
    private const val PREF_ENABLED = "notif_light_enabled"
    private const val PREF_PLACE = "notif_light_place"
    private const val PREF_CAMERA_EFFECT = "notif_light_camera_effect"
    private const val PREF_EDGE_EFFECT = "notif_light_edge_effect"
    private const val PREF_CORNERS_MANUAL = "notif_light_corners_manual"
    private const val PREF_CORNER_TOP = "notif_light_corner_top"
    private const val PREF_CORNER_BOTTOM = "notif_light_corner_bottom"
    private const val PREF_MODE = "notif_light_color_mode"
    private const val PREF_COLOR = "notif_light_color"
    private const val PREF_STRENGTH = "notif_light_strength"
    private const val PREF_DURATION = "notif_light_duration_ms"
    private const val PREF_QUIET = "notif_light_quiet"
    private const val PREF_AOD = "notif_light_aod"
    private const val PREF_SCREEN_OFF = "notif_light_screen_off"
    private const val PREF_APPS = "notif_light_apps"

    private const val DEFAULT_COLOR = 0xFF4C8DFFL
    private const val CONFIG_FILE = "notification_light.conf"

    /** Percent. */
    val STRENGTH_RANGE = 40..160

    /** px. */
    val CORNER_RANGE = 0..300

    const val MIN_SECONDS = 1f
    private const val MAX_SECONDS = 5f

    /** The light is a runtime shader. */
    val supported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    private val _state = MutableStateFlow(State.STOPPED)
    val state: StateFlow<State> = _state.asStateFlow()

    internal fun setState(s: State) { _state.value = s }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pending: Job? = null
    private val helperLock = Any()

    @get:SuppressLint("NewApi")
    private val helper by lazy { DetachedHelper(NotificationLightMain::class.java) }

    fun isEnabled(context: Context): Boolean = supported && context.app.prefs.getBoolean(PREF_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.app.prefs.edit { putBoolean(PREF_ENABLED, enabled) }
        if (enabled) {
            startIfEnabled(context)
            return
        }
        val app = context.app
        app.stopService(Intent(app, NotificationLightService::class.java))
        setState(State.STOPPED)
        scope.launch {
            synchronized(helperLock) {
                // Turned on again since
                if (isEnabled(app)) return@launch
                // Without its settings the helper ends itself, should Shizuku not be running now
                File(app.getExternalFilesDir(null), CONFIG_FILE).delete()
                if (ShizukuManager.status.value.isReady) helper.end()
                setState(State.STOPPED)
            }
        }
    }

    /**
     * Starts the helper when the light is turned on, in place of one already running, which may be
     * from an older version of the app. Safe to call at any time (app start, boot).
     */
    fun startIfEnabled(context: Context) {
        if (!isEnabled(context)) return
        runCatching {
            ContextCompat.startForegroundService(context, Intent(context, NotificationLightService::class.java))
        }.onFailure { Log.w(TAG, "could not start the notification light", it) }
    }

    fun place(context: Context): Place {
        val stored = context.app.prefs.getString(PREF_PLACE, null)
        return Place.entries.firstOrNull { it.name == stored } ?: Place.CAMERA
    }

    fun setPlace(context: Context, place: Place) = change(context) { putString(PREF_PLACE, place.name) }

    internal fun cameraEffect(context: Context): CameraEffect =
        CameraEffect.of(context.app.prefs.getString(PREF_CAMERA_EFFECT, null))

    internal fun setCameraEffect(context: Context, effect: CameraEffect) =
        change(context) { putString(PREF_CAMERA_EFFECT, effect.name) }

    internal fun edgeEffect(context: Context): EdgeEffect =
        EdgeEffect.of(context.app.prefs.getString(PREF_EDGE_EFFECT, null))

    internal fun setEdgeEffect(context: Context, effect: EdgeEffect) =
        change(context) { putString(PREF_EDGE_EFFECT, effect.name) }

    /** The corners set by hand; null while the phone's own are taken. */
    internal fun corners(context: Context): CornerRadii? =
        if (context.app.prefs.getBoolean(PREF_CORNERS_MANUAL, false)) storedCorners(context) else null

    /** Those last set by hand, also while they aren't used. */
    private fun storedCorners(context: Context): CornerRadii? {
        val prefs = context.app.prefs
        if (!prefs.contains(PREF_CORNER_TOP) || !prefs.contains(PREF_CORNER_BOTTOM)) return null
        return CornerRadii(prefs.getInt(PREF_CORNER_TOP, 0), prefs.getInt(PREF_CORNER_BOTTOM, 0))
    }

    /** Null goes back to the phone's own and keeps those set by hand for later. */
    internal fun setCorners(context: Context, corners: CornerRadii?) = change(context) {
        putBoolean(PREF_CORNERS_MANUAL, corners != null)
        if (corners != null) {
            putInt(PREF_CORNER_TOP, corners.top)
            putInt(PREF_CORNER_BOTTOM, corners.bottom)
        }
    }

    /** What setting them by hand begins with: the last ones, or else the phone's own. */
    @SuppressLint("NewApi") // The settings are only shown where the light is supported
    internal suspend fun cornersToEdit(context: Context): CornerRadii = storedCorners(context) ?: withContext(Dispatchers.IO) {
        val display = context.app.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        @Suppress("DEPRECATION")
        val metrics = DisplayMetrics().also(display::getRealMetrics)
        val found = ScreenCorners.of(
            display, metrics.widthPixels, metrics.heightPixels,
            startShell = Shell::startProcess,
            onError = { Log.w(TAG, "could not read the screen's outline", it) },
        )
        CornerRadii.from(found, display.rotation)
            .let { CornerRadii(it.top.coerceIn(CORNER_RANGE), it.bottom.coerceIn(CORNER_RANGE)) }
    }

    fun colorMode(context: Context): ColorMode {
        val stored = context.app.prefs.getString(PREF_MODE, null)
        return ColorMode.entries.firstOrNull { it.name == stored } ?: ColorMode.APP
    }

    fun setColorMode(context: Context, mode: ColorMode) = change(context) { putString(PREF_MODE, mode.name) }

    fun color(context: Context): Long = context.app.prefs.getLong(PREF_COLOR, DEFAULT_COLOR)

    fun setColor(context: Context, argb: Long) = change(context) { putLong(PREF_COLOR, argb) }

    fun strength(context: Context): Int = context.app.prefs.getInt(PREF_STRENGTH, 100).coerceIn(STRENGTH_RANGE)

    fun setStrength(context: Context, percent: Int) = change(context) { putInt(PREF_STRENGTH, percent) }

    /** In steps of half a second; some animations need longer than others. */
    fun secondsRange(context: Context): ClosedFloatingPointRange<Float> =
        (if (place(context) == Place.EDGES) edgeEffect(context).minSeconds else MIN_SECONDS)..MAX_SECONDS

    /** At least what the chosen animation needs; the stored value stays for the others. */
    fun seconds(context: Context): Float =
        (context.app.prefs.getInt(PREF_DURATION, 4000) / 1000f).coerceIn(secondsRange(context))

    fun setSeconds(context: Context, seconds: Float) =
        change(context) { putInt(PREF_DURATION, (seconds * 1000).roundToInt()) }

    /** Whether the light stays off during do not disturb. */
    fun quiet(context: Context): Boolean = context.app.prefs.getBoolean(PREF_QUIET, true)

    fun setQuiet(context: Context, quiet: Boolean) = change(context) { putBoolean(PREF_QUIET, quiet) }

    /** Whether the light is shown on the always-on display, too. */
    fun aod(context: Context): Boolean = context.app.prefs.getBoolean(PREF_AOD, false)

    fun setAod(context: Context, on: Boolean) = change(context) { putBoolean(PREF_AOD, on) }

    /** Whether the light is shown while the screen is fully off, too. */
    fun screenOff(context: Context): Boolean = context.app.prefs.getBoolean(PREF_SCREEN_OFF, false)

    fun setScreenOff(context: Context, on: Boolean) = change(context) { putBoolean(PREF_SCREEN_OFF, on) }

    /** The chosen channel ids by package; see [LightApps] for an empty set. */
    fun apps(context: Context): Map<String, Set<String>> =
        LightApps.parse(context.app.prefs.getString(PREF_APPS, null).orEmpty())

    fun setApps(context: Context, apps: Map<String, Set<String>>) =
        change(context) { putString(PREF_APPS, LightApps.format(apps)) }

    /** Shows the light once, with the current settings; [waitMs] keeps a moving control from doing so all the time. */
    fun preview(context: Context, waitMs: Long = 0) {
        if (isEnabled(context)) tell(context, NotificationLightCommands.PREVIEW, waitMs)
    }

    /** Also called when the system's colours may have changed. */
    internal fun settingsChanged(context: Context) {
        if (isEnabled(context)) tell(context, NotificationLightCommands.RELOAD, waitMs = 300)
    }

    private fun change(context: Context, write: SharedPreferences.Editor.() -> Unit) {
        context.app.prefs.edit { write() }
        settingsChanged(context)
    }

    /** Called by the service; false when the helper didn't come up. */
    @SuppressLint("NewApi") // isEnabled is only true where the light is supported
    internal fun launchHelper(context: Context): Boolean = synchronized(helperLock) {
        if (!isEnabled(context)) return true
        val config = writeConfig(context)
        val started = helper.start(config, config.replaceAfterLast('.', "log"))
        if (started) setState(State.WATCHING) else Log.w(TAG, "the helper did not start")
        started
    }

    /** Writes the settings and points the helper to them; the colour picker changes them many times a second. */
    private fun tell(context: Context, command: String, waitMs: Long = 0) {
        val app = context.app
        pending?.cancel()
        pending = scope.launch {
            delay(waitMs)
            // Turned off in the meantime: a new settings file would keep the helper alive
            if (!isEnabled(app)) return@launch
            writeConfig(app)
            if (state.value != State.WATCHING) return@launch
            DetachedHelper.run("log -t ${NotificationLightCommands.TAG} $command")
        }
    }

    /** Returns the file as the shell sees it. */
    private fun writeConfig(context: Context): String {
        val mode = colorMode(context)
        val config = NotificationLightConfig(
            camera = place(context) == Place.CAMERA,
            cameraEffect = cameraEffect(context),
            edgeEffect = edgeEffect(context),
            corners = corners(context),
            strength = strength(context),
            seconds = seconds(context),
            quiet = quiet(context),
            aod = aod(context),
            screenOff = screenOff(context),
            fromApp = mode == ColorMode.APP,
            colors = when (mode) {
                ColorMode.APP, ColorMode.THEME -> IslandLight.themeColors(context)
                ColorMode.RAINBOW -> IslandPalette.RAINBOW
                ColorMode.CUSTOM -> IslandPalette.around(color(context))
            },
            apps = apps(context),
        )
        runCatching { File(context.getExternalFilesDir(null), CONFIG_FILE).writeText(config.format()) }
            .onFailure { Log.w(TAG, "could not write $CONFIG_FILE", it) }
        return "/sdcard/Android/data/${context.packageName}/files/$CONFIG_FILE"
    }
}

/** Starts [NotificationLightMain]; the helper lives on without the app. */
class NotificationLightService : HelperStartService("notification_light", 42, R.string.notif_light_title) {
    override fun launchHelper() = NotificationLight.launchHelper(this)
    override fun onWaiting() = NotificationLight.setState(NotificationLight.State.WAITING_FOR_SHIZUKU)
}
