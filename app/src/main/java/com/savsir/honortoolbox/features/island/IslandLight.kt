package com.savsir.honortoolbox.features.island

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.app
import com.savsir.honortoolbox.core.DetachedHelper
import com.savsir.honortoolbox.core.HelperStartService
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.features.theme.HsvColor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

/**
 * The coloured light around Honor's live island. Shizuku runs [IslandLightMain], which follows the
 * island through SystemUI's log and draws the light. On purpose without an accessibility service
 * or a screenshot: the app could then read the whole screen, which this doesn't need and which
 * banking apps take for malware.
 */
object IslandLight {

    enum class ColorMode(@StringRes val labelRes: Int) {
        /** From the island itself: cover, Honor's colour or app icon; without any of them as [THEME]. */
        COVER(R.string.island_color_cover),
        THEME(R.string.island_color_theme),
        RAINBOW(R.string.island_color_rainbow),
        CUSTOM(R.string.island_color_custom),
    }

    /** What the helper is doing, for the settings screen. */
    enum class State { STOPPED, WAITING_FOR_SHIZUKU, WATCHING }

    private const val TAG = "HtbIslandLight"
    private const val PREF_ENABLED = "island_light_enabled"
    private const val PREF_MODE = "island_light_color_mode"
    private const val PREF_COLOR = "island_light_color"
    private const val PREF_STRENGTH = "island_light_strength"

    private const val DEFAULT_COLOR = 0xFF4C8DFFL
    private const val CONFIG_FILE = "island_light.conf"

    /** Percent. */
    val STRENGTH_RANGE = 40..160

    /** The light is a runtime shader. */
    val supported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    private val _state = MutableStateFlow(State.STOPPED)
    val state: StateFlow<State> = _state.asStateFlow()

    internal fun setState(s: State) { _state.value = s }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var reload: Job? = null
    private val helperLock = Any()

    @get:SuppressLint("NewApi")
    private val helper by lazy { DetachedHelper(IslandLightMain::class.java) }

    fun isEnabled(context: Context): Boolean = supported && context.app.prefs.getBoolean(PREF_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.app.prefs.edit { putBoolean(PREF_ENABLED, enabled) }
        if (enabled) {
            startIfEnabled(context)
            return
        }
        val app = context.app
        app.stopService(Intent(app, IslandLightService::class.java))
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
        runCatching { ContextCompat.startForegroundService(context, Intent(context, IslandLightService::class.java)) }
            .onFailure { Log.w(TAG, "could not start the island light", it) }
    }

    fun colorMode(context: Context): ColorMode {
        val stored = context.app.prefs.getString(PREF_MODE, null)
        return ColorMode.entries.firstOrNull { it.name == stored } ?: ColorMode.COVER
    }

    fun setColorMode(context: Context, mode: ColorMode) {
        context.app.prefs.edit { putString(PREF_MODE, mode.name) }
        settingsChanged(context)
    }

    fun color(context: Context): Long = context.app.prefs.getLong(PREF_COLOR, DEFAULT_COLOR)

    fun setColor(context: Context, argb: Long) {
        context.app.prefs.edit { putLong(PREF_COLOR, argb) }
        settingsChanged(context)
    }

    fun strength(context: Context): Int = context.app.prefs.getInt(PREF_STRENGTH, 100).coerceIn(STRENGTH_RANGE)

    fun setStrength(context: Context, percent: Int) {
        context.app.prefs.edit { putInt(PREF_STRENGTH, percent) }
        settingsChanged(context)
    }

    /** Shows the light once, with the current settings. */
    fun preview(context: Context) = tell(context, IslandCommands.PREVIEW)

    /** Also called when the system's colours may have changed. */
    internal fun settingsChanged(context: Context) {
        if (isEnabled(context)) tell(context, IslandCommands.RELOAD, waitMs = 300)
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
        reload?.cancel()
        reload = scope.launch {
            delay(waitMs)
            // Turned off in the meantime: a new settings file would keep the helper alive
            if (!isEnabled(app)) return@launch
            writeConfig(app)
            if (state.value != State.WATCHING) return@launch
            DetachedHelper.run("log -t ${IslandCommands.TAG} $command")
        }
    }

    /** Returns the file as the shell sees it. */
    internal fun writeConfig(context: Context): String {
        val config = IslandLightConfig(
            strength = strength(context),
            fromCover = colorMode(context) == ColorMode.COVER,
            colors = when (colorMode(context)) {
                ColorMode.COVER, ColorMode.THEME -> themeColors(context)
                ColorMode.RAINBOW -> IslandPalette.RAINBOW
                ColorMode.CUSTOM -> IslandPalette.around(color(context))
            },
        )
        runCatching { File(context.getExternalFilesDir(null), CONFIG_FILE).writeText(config.format()) }
            .onFailure { Log.w(TAG, "could not write $CONFIG_FILE", it) }
        return "/sdcard/Android/data/${context.packageName}/files/$CONFIG_FILE"
    }

    internal fun themeColors(context: Context): List<Long> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return IslandPalette.around(DEFAULT_COLOR)
        return listOf(
            android.R.color.system_accent1_300,
            android.R.color.system_accent3_300,
            android.R.color.system_accent1_200,
            android.R.color.system_accent2_300,
        ).map { id ->
            // The wallpaper's tones are muted; as light they would look grey
            val c = HsvColor.fromArgb(context.getColor(id).toLong() and 0xFFFFFFFFL)
            c.copy(saturation = (c.saturation * 1.5f).coerceAtMost(0.9f), value = 1f).toArgb()
        }
    }
}

/** Starts [IslandLightMain]; the helper lives on without the app. */
class IslandLightService : HelperStartService("island_light", 41, R.string.island_title) {
    override fun launchHelper() = IslandLight.launchHelper(this)
    override fun onWaiting() = IslandLight.setState(IslandLight.State.WAITING_FOR_SHIZUKU)
}
