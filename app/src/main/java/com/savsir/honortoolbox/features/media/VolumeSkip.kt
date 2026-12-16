package com.savsir.honortoolbox.features.media

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.savsir.honortoolbox.MainActivity
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.app
import com.savsir.honortoolbox.core.Shell
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.str
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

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

    private const val PREF_ENABLED = "volume_skip_enabled"
    private const val PREF_LONG_PRESS = "volume_skip_long_press_ms"
    const val DEFAULT_LONG_PRESS_MS = 600
    val LONG_PRESS_RANGE = 300..1500

    /** What the listener is doing, for the settings screen. */
    enum class State { STOPPED, WAITING_FOR_SHIZUKU, LISTENING }

    private val _state = MutableStateFlow(State.STOPPED)
    val state: StateFlow<State> = _state.asStateFlow()

    internal fun setState(s: State) { _state.value = s }

    fun isEnabled(context: Context) = context.app.prefs.getBoolean(PREF_ENABLED, false)

    fun longPressMs(context: Context) =
        context.app.prefs.getInt(PREF_LONG_PRESS, DEFAULT_LONG_PRESS_MS).coerceIn(LONG_PRESS_RANGE)

    fun setLongPressMs(context: Context, ms: Int) {
        context.app.prefs.edit { putInt(PREF_LONG_PRESS, ms.coerceIn(LONG_PRESS_RANGE)) }
        // The running service passes the new time on to its helper
        startIfEnabled(context)
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        context.app.prefs.edit { putBoolean(PREF_ENABLED, enabled) }
        if (enabled) start(context) else context.stopService(Intent(context, VolumeSkipService::class.java))
    }

    /** Starts the listener when it is turned on; safe to call at any time (app start, boot). */
    fun startIfEnabled(context: Context) {
        if (isEnabled(context)) start(context)
    }

    private fun start(context: Context) {
        runCatching { ContextCompat.startForegroundService(context, Intent(context, VolumeSkipService::class.java)) }
            .onFailure { Log.w(VolumeSkipService.TAG, "could not start the listener", it) }
    }
}

/**
 * Foreground service that keeps [VolumeKeyMain] running through Shizuku and starts it again when
 * it or Shizuku goes away. The helper does the key work itself; this service only owns its life.
 */
class VolumeSkipService : Service() {

    companion object {
        internal const val TAG = "HtbVolumeSkip"
        private const val CHANNEL = "volume_skip"
        private const val NOTIFY_ID = 40
        private const val RETRY_MS = 5_000L

        /** `getevent -lpi` device header: `add device 4: /dev/input/event6`. */
        private val DEVICE_LINE = Regex("""add device \d+: (/dev/input/event\d+)""")

        /** `getevent -lpi` bus line; 0003 is USB and 0005 Bluetooth. */
        private val BUS_LINE = Regex("""^\s*bus:\s+(\p{XDigit}{4})""")
        private val EXTERNAL_BUSES = setOf("0003", "0005")

        /** Settings file the helper reads; the helper ends itself once it is gone. */
        internal const val CONFIG_FILE = "volume_skip.conf"
        internal const val LOG_FILE = "volume_skip.log"
    }

    @Volatile private var running = false
    @Volatile private var helper: Process? = null
    private var supervisor: Thread? = null

    /**
     * MagicOS hides third-party app logs from logcat, so each decision is also appended to
     * `volume_skip.log` in the app's external files folder (readable over adb), kept short. The
     * helper writes to the same file.
     */
    private fun trace(message: String) {
        Log.i(TAG, message)
        runCatching {
            val file = java.io.File(getExternalFilesDir(null) ?: return, LOG_FILE)
            if (file.length() > 64 * 1024) file.delete()
            file.appendText("${java.text.SimpleDateFormat("HH:mm:ss.SSS", java.util.Locale.ROOT).format(java.util.Date())} $message\n")
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ServiceCompat.startForeground(
            this, NOTIFY_ID, notification(),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
        )
        // Also called after the long-press time changed: the helper picks the file up by itself
        writeConfig()
        if (!running) {
            running = true
            supervisor = Thread(::superviseLoop, "volume-skip").apply { isDaemon = true; start() }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        // The helper sees its settings file disappear and lets the keys go; destroying the
        // process stops it at once too
        runCatching { configFile()?.delete() }
        helper?.destroy()
        supervisor?.interrupt()
        VolumeSkip.setState(VolumeSkip.State.STOPPED)
        super.onDestroy()
    }

    private fun configFile() = getExternalFilesDir(null)?.let { java.io.File(it, CONFIG_FILE) }

    private fun writeConfig() {
        runCatching { configFile()?.writeText("${VolumeSkip.longPressMs(this)}\n") }
            .onFailure { trace("could not write $CONFIG_FILE: $it") }
    }

    /**
     * Keeps one helper running while the service lives. Its output can't be read through Shizuku
     * (small output is held back), so it only reports through the log file; the exit is what
     * this loop waits for.
     */
    private fun superviseLoop() {
        while (running) {
            ShizukuManager.refresh()
            if (!ShizukuManager.status.value.isReady) {
                VolumeSkip.setState(VolumeSkip.State.WAITING_FOR_SHIZUKU)
                sleep(RETRY_MS)
                continue
            }
            try {
                val devices = volumeKeyDevices()
                if (devices.isEmpty()) {
                    trace("no input device reports volume keys")
                } else {
                    writeConfig()
                    val files = "/sdcard/Android/data/$packageName/files"
                    // A helper left over from an earlier run would hold the devices: end it first.
                    // Its own command, as the class name in the start command below would make
                    // pkill match (and end) that shell too; the bracket keeps it from matching itself.
                    val main = VolumeKeyMain::class.java.name
                    Shell.runBlocking("pkill -f '${main.replace(".VolumeKeyMain", "[.]VolumeKeyMain")}'")
                    // exec, so destroying the process ends app_process itself, not only its shell
                    val command = "CLASSPATH=${Shell.quote(ShizukuManager.apkPath)} exec /system/bin/app_process /system/bin " +
                        "$main $files/$CONFIG_FILE $files/$LOG_FILE ${devices.joinToString(" ")}"
                    val p = Shell.startProcess(command)
                    helper = p
                    VolumeSkip.setState(VolumeSkip.State.LISTENING)
                    trace("helper started for $devices")
                    runCatching { p.outputStream.close() }
                    val code = p.waitFor()
                    helper = null
                    if (running) trace("helper ended with exit code $code")
                }
            } catch (t: Throwable) {
                if (running) trace("helper failed: $t")
            }
            if (running) {
                VolumeSkip.setState(VolumeSkip.State.WAITING_FOR_SHIZUKU)
                sleep(RETRY_MS)
            }
        }
    }

    /**
     * The built-in volume key devices, from `getevent -lpi`: those that report KEY_VOLUMEUP or
     * KEY_VOLUMEDOWN, leaving out touch screens (ABS axes, a constant stream of events), devices
     * that also carry the power key, and USB or Bluetooth devices such as a watch or headset,
     * since the helper takes the whole device while the screen is off.
     */
    private fun volumeKeyDevices(): List<String> {
        val dir = getExternalFilesDir(null) ?: return emptyList()
        val file = java.io.File(dir, "devices.txt")
        val p = Shell.startProcess("getevent -lpi > /sdcard/Android/data/$packageName/files/${file.name} 2>/dev/null")
        try {
            runCatching { p.outputStream.close() }
            p.waitFor()
        } finally {
            p.destroy()
        }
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

    private fun sleep(ms: Long) {
        try {
            Thread.sleep(ms)
        } catch (_: InterruptedException) {
        }
    }

    private fun notification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, str(R.string.volume_skip_channel), NotificationManager.IMPORTANCE_MIN),
        )
        val open = PendingIntent.getActivity(
            this, NOTIFY_ID,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification_reapply)
            .setContentTitle(str(R.string.volume_skip_title))
            .setContentText(str(R.string.volume_skip_notification))
            .setContentIntent(open)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()
    }
}
