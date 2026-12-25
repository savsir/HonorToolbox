package com.savsir.honortoolbox.features.media

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.app
import com.savsir.honortoolbox.core.DetachedHelper
import com.savsir.honortoolbox.core.HelperStartService
import com.savsir.honortoolbox.core.ShizukuManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Skips music tracks with a long press of a volume key while the screen is off: volume up for the
 * next track, volume down for the previous one.
 *
 * Without root no app sees volume keys while the screen is off, but the shell user may open the
 * raw input devices. So Shizuku runs [VolumeKeyMain], which takes the volume key devices for itself
 * while the screen is off and music plays: holding a key for the long-press time skips at once,
 * and the volume doesn't move while it is held; a short press is handed back as a volume step.
 */
object VolumeSkip {

    private const val TAG = "HtbVolumeSkip"

    /** Settings file the helper reads; the helper ends itself once it is gone. */
    private const val CONFIG_FILE = "volume_skip.conf"
    private const val LOG_FILE = "volume_skip.log"

    /** `getevent -lpi` device header: `add device 4: /dev/input/event6`. */
    private val DEVICE_LINE = Regex("""add device \d+: (/dev/input/event\d+)""")

    /** `getevent -lpi` bus line; 0003 is USB and 0005 Bluetooth. */
    private val BUS_LINE = Regex("""^\s*bus:\s+(\p{XDigit}{4})""")
    private val EXTERNAL_BUSES = setOf("0003", "0005")

    private const val PREF_ENABLED = "volume_skip_enabled"
    private const val PREF_LONG_PRESS = "volume_skip_long_press_ms"
    const val DEFAULT_LONG_PRESS_MS = 600
    val LONG_PRESS_RANGE = 300..1500

    /** What the listener is doing, for the settings screen. */
    enum class State { STOPPED, WAITING_FOR_SHIZUKU, LISTENING }

    private val _state = MutableStateFlow(State.STOPPED)
    val state: StateFlow<State> = _state.asStateFlow()

    internal fun setState(s: State) { _state.value = s }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val helperLock = Any()
    private val helper = DetachedHelper(VolumeKeyMain::class.java)

    fun isEnabled(context: Context) = context.app.prefs.getBoolean(PREF_ENABLED, false)

    fun longPressMs(context: Context) =
        context.app.prefs.getInt(PREF_LONG_PRESS, DEFAULT_LONG_PRESS_MS).coerceIn(LONG_PRESS_RANGE)

    /** The running helper reads the new time by itself. */
    fun setLongPressMs(context: Context, ms: Int) {
        context.app.prefs.edit { putInt(PREF_LONG_PRESS, ms.coerceIn(LONG_PRESS_RANGE)) }
        if (isEnabled(context)) writeConfig(context)
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        context.app.prefs.edit { putBoolean(PREF_ENABLED, enabled) }
        if (enabled) {
            startIfEnabled(context)
            return
        }
        val app = context.app
        app.stopService(Intent(app, VolumeSkipService::class.java))
        setState(State.STOPPED)
        scope.launch {
            synchronized(helperLock) {
                // Turned on again since
                if (isEnabled(app)) return@launch
                // Without its settings the helper ends itself, should Shizuku not be running now
                configFile(app)?.delete()
                if (ShizukuManager.status.value.isReady) helper.end()
                setState(State.STOPPED)
            }
        }
    }

    /**
     * Starts the listener when it is turned on, in place of one already running, which may be from
     * an older version of the app. Safe to call at any time (app start, boot).
     */
    fun startIfEnabled(context: Context) {
        if (!isEnabled(context)) return
        runCatching { ContextCompat.startForegroundService(context, Intent(context, VolumeSkipService::class.java)) }
            .onFailure { Log.w(TAG, "could not start the listener", it) }
    }

    /** Called by the service; false when the helper didn't come up. */
    internal fun launchHelper(context: Context): Boolean = synchronized(helperLock) {
        if (!isEnabled(context)) return true
        val devices = volumeKeyDevices(context)
        if (devices.isEmpty()) {
            trace(context, "no input device reports volume keys")
            return false
        }
        writeConfig(context)
        val files = files(context)
        val started = helper.start("$files/$CONFIG_FILE", "$files/$LOG_FILE", *devices.toTypedArray())
        if (started) setState(State.LISTENING) else trace(context, "the helper did not start")
        started
    }

    /** The app's external files folder as the shell sees it. */
    private fun files(context: Context) = "/sdcard/Android/data/${context.packageName}/files"

    private fun configFile(context: Context) = context.getExternalFilesDir(null)?.let { File(it, CONFIG_FILE) }

    private fun writeConfig(context: Context) {
        runCatching { configFile(context)?.writeText("${longPressMs(context)}\n") }
            .onFailure { trace(context, "could not write $CONFIG_FILE: $it") }
    }

    /**
     * MagicOS hides third-party app logs from logcat, so problems are also appended to
     * `volume_skip.log` in the app's external files folder (readable over adb), kept short. The
     * helper writes to the same file.
     */
    private fun trace(context: Context, message: String) {
        Log.i(TAG, message)
        runCatching {
            val file = File(context.getExternalFilesDir(null) ?: return, LOG_FILE)
            if (file.length() > 64 * 1024) file.delete()
            file.appendText("${SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT).format(Date())} $message\n")
        }
    }

    /**
     * The built-in volume key devices, from `getevent -lpi`: those that report KEY_VOLUMEUP or
     * KEY_VOLUMEDOWN, leaving out touch screens (ABS axes, a constant stream of events), devices
     * that also carry the power key, and USB or Bluetooth devices such as a watch or headset,
     * since the helper takes the whole device while the screen is off.
     */
    private fun volumeKeyDevices(context: Context): List<String> {
        val dir = context.getExternalFilesDir(null) ?: return emptyList()
        val file = File(dir, "devices.txt")
        DetachedHelper.run("getevent -lpi > ${files(context)}/${file.name} 2>/dev/null")
        val keys = linkedSetOf<String>()
        val excluded = hashSetOf<String>()
        var current: String? = null
        for (line in runCatching { file.readLines() }.getOrDefault(emptyList())) {
            val device = DEVICE_LINE.find(line)?.groupValues?.get(1)
            val bus = BUS_LINE.find(line)?.groupValues?.get(1)
            when {
                device != null -> current = device
                bus != null -> if (bus in EXTERNAL_BUSES) current?.let(excluded::add)
                line.trimStart().startsWith("ABS") || "KEY_POWER" in line -> current?.let(excluded::add)
            }
            if ("KEY_VOLUMEUP" in line || "KEY_VOLUMEDOWN" in line) current?.let(keys::add)
        }
        return keys.filter { it !in excluded }
    }
}

/** Starts [VolumeKeyMain]; the helper lives on without the app. */
class VolumeSkipService : HelperStartService("volume_skip", 40, R.string.volume_skip_title) {
    override fun launchHelper() = VolumeSkip.launchHelper(this)
    override fun onWaiting() = VolumeSkip.setState(VolumeSkip.State.WAITING_FOR_SHIZUKU)
}
