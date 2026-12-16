package com.savsir.honortoolbox.features.media

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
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
 * Without root no app sees volume keys while the screen is off, but the shell user may read the
 * raw input devices. So Shizuku runs `getevent` on the volume key devices and this app watches
 * its output; holding a key for the long-press time skips at once. The press itself still changes the
 * volume (only root could swallow it), so the music volume from before the press is put back.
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

    fun setLongPressMs(context: Context, ms: Int) =
        context.app.prefs.edit { putInt(PREF_LONG_PRESS, ms.coerceIn(LONG_PRESS_RANGE)) }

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

/** Foreground service that keeps the input readers of [VolumeSkip] running. */
class VolumeSkipService : Service() {

    companion object {
        internal const val TAG = "HtbVolumeSkip"
        private const val CHANNEL = "volume_skip"
        private const val NOTIFY_ID = 40
        private const val RETRY_MS = 5_000L

        /** `getevent -lp` device header: `add device 4: /dev/input/event6`. */
        private val DEVICE_LINE = Regex("""add device \d+: (/dev/input/event\d+)""")

        /** `getevent -lt` line: `[   40712.380145] EV_KEY  KEY_VOLUMEDOWN  DOWN`. */
        private val KEY_LINE = Regex("""\[\s*(\d+)\.(\d+)]\s+EV_KEY\s+(KEY_VOLUMEUP|KEY_VOLUMEDOWN)\s+(DOWN|UP)""")

        /** Pause after a `getevent` run that printed nothing, so a broken device can't spin. */
        private const val IDLE_RETRY_MS = 2_000L

        /** Delay before the volume is put back, so the system's own key repeats are done. */
        private const val RESTORE_DELAY_MS = 150L
    }

    private val main = Handler(Looper.getMainLooper())
    @Volatile private var running = false
    /** The `getevent` processes waiting on the volume key devices. */
    private val processes = java.util.concurrent.CopyOnWriteArrayList<Process>()
    private var reader: Thread? = null

    private lateinit var audio: AudioManager
    private lateinit var power: PowerManager

    /**
     * The key held down now, its kernel timestamp (ms), the music volume before it, and whether
     * this press already skipped a track.
     */
    private var heldKey: String? = null
    private var downAt = 0L
    private var volumeBefore = 0
    private var skipped = false

    /** Fires once the held key has been down for the long-press time. */
    private val longPress = Runnable { onLongPress() }

    /**
     * The music volume while no key is held. `getevent` may report a press after the system has
     * already changed the volume, so the level is sampled when the screen goes off and after each
     * release instead of at the press.
     */
    private var stableVolume = 0

    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (heldKey == null) stableVolume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        }
    }

    /**
     * MagicOS hides third-party app logs from logcat, so each decision is also appended to
     * `volume_skip.log` in the app's external files folder (readable over adb), kept short.
     */
    private fun trace(message: String) {
        Log.i(TAG, message)
        runCatching {
            val file = java.io.File(getExternalFilesDir(null) ?: return, "volume_skip.log")
            if (file.length() > 64 * 1024) file.delete()
            file.appendText("${java.text.SimpleDateFormat("HH:mm:ss.SSS", java.util.Locale.ROOT).format(java.util.Date())} $message\n")
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        audio = getSystemService(AudioManager::class.java)
        power = getSystemService(PowerManager::class.java)
        stableVolume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        ContextCompat.registerReceiver(this, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ServiceCompat.startForeground(
            this, NOTIFY_ID, notification(),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
        )
        if (!running) {
            running = true
            reader = Thread(::listenLoop, "volume-skip").apply { isDaemon = true; start() }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        processes.forEach { it.destroy() }
        reader?.interrupt()
        main.removeCallbacksAndMessages(null)
        runCatching { unregisterReceiver(screenOff) }
        VolumeSkip.setState(VolumeSkip.State.STOPPED)
        super.onDestroy()
    }

    /**
     * Watches the volume key devices while the service lives, starting again if Shizuku goes away.
     *
     * A long-running reader can't be used: Shizuku hands a process's output to the app only in
     * ~8 KB chunks or when the process ends, so a key press (a few dozen bytes) never arrives, and
     * toolbox `getevent` doesn't flush its stdout either. So each device gets a short `getevent
     * -c 2` run that prints one key change (and its sync) and exits, which delivers it at once;
     * then the next run starts. The kernel timestamps give the press length.
     */
    private fun listenLoop() {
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
                    val threads = devices.map { dev ->
                        Thread({ watchDevice(dev) }, "volume-skip-$dev").apply { isDaemon = true; start() }
                    }
                    VolumeSkip.setState(VolumeSkip.State.LISTENING)
                    trace("listening on $devices")
                    // A watcher ends when Shizuku goes away: restart them all
                    while (running && threads.all { it.isAlive }) sleep(1_000)
                }
            } catch (t: Throwable) {
                if (running) trace("volume key watcher stopped: $t")
            } finally {
                processes.forEach { it.destroy() }
                processes.clear()
            }
            if (running) {
                VolumeSkip.setState(VolumeSkip.State.WAITING_FOR_SHIZUKU)
                sleep(RETRY_MS)
            }
        }
    }

    /**
     * The `/dev/input` devices that report KEY_VOLUMEUP or KEY_VOLUMEDOWN, from `getevent -lp`.
     * Touch screens (devices with ABS axes) list volume keys too but send a constant stream of
     * events, so they are left out.
     */
    private fun volumeKeyDevices(): List<String> {
        val p = Shell.startProcess("getevent -lp")
        return try {
            runCatching { p.outputStream.close() }
            val keys = linkedSetOf<String>()
            val axes = hashSetOf<String>()
            var current: String? = null
            p.inputStream.bufferedReader().useLines { lines ->
                for (line in lines) {
                    val device = DEVICE_LINE.find(line)?.groupValues?.get(1)
                    when {
                        device != null -> current = device
                        "KEY_VOLUMEUP" in line || "KEY_VOLUMEDOWN" in line -> current?.let(keys::add)
                        line.trimStart().startsWith("ABS") -> current?.let(axes::add)
                    }
                }
            }
            keys.filter { it !in axes }
        } finally {
            p.destroy()
        }
    }

    /**
     * Runs `getevent -c 2` on [dev] again and again, passing each volume key change on. The output
     * goes to a file in the app's external files folder (the shell may write there) rather than
     * through the process's stdout: Shizuku's stdout pipe holds small output back and does not
     * always report the end once the process exits, so a read of it can wait forever.
     */
    private fun watchDevice(dev: String) {
        val dir = getExternalFilesDir(null) ?: return trace("no external files folder")
        val file = java.io.File(dir, "event_${dev.substringAfterLast('/')}.txt")
        val shellPath = "/sdcard/Android/data/$packageName/files/${file.name}"
        while (running) {
            if (!ShizukuManager.status.value.isReady) return trace("Shizuku not ready, $dev watcher stops")
            val out = try {
                val p = Shell.startProcess("getevent -lt -c 2 $dev > $shellPath 2>&1")
                processes += p
                try {
                    p.waitFor()
                } finally {
                    processes -= p
                    p.destroy()
                }
                if (!running) return
                runCatching { file.readText() }.getOrElse { "" }
            } catch (t: Throwable) {
                if (running) trace("getevent on $dev failed: $t")
                return
            }
            var found = false
            for (m in KEY_LINE.findAll(out)) {
                found = true
                val (sec, frac, key, action) = m.destructured
                val ms = sec.toLong() * 1000 + frac.padEnd(6, '0').take(3).toLong()
                main.post { onKey(key, action == "DOWN", ms) }
            }
            if (!found) {
                if (out.isNotBlank() && "EV_SYN" !in out) trace("$dev: ${out.take(200)}")
                if (out.isBlank()) sleep(IDLE_RETRY_MS)
            }
        }
    }

    private fun sleep(ms: Long) {
        try {
            Thread.sleep(ms)
        } catch (_: InterruptedException) {
        }
    }

    /**
     * A key change at kernel time [at] (ms). The track changes as soon as the key has been held
     * for the long-press time, without waiting for the release; the volume the held key changed
     * is put back once it is let go (the system keeps repeating the key until then).
     */
    private fun onKey(key: String, down: Boolean, at: Long) {
        if (down) {
            if (heldKey == key) return
            main.removeCallbacks(longPress)
            heldKey = key
            downAt = at
            skipped = false
            volumeBefore = stableVolume
            trace("$key down: screenOn=${power.isInteractive} musicActive=${audio.isMusicActive} volume=$volumeBefore")
            main.postDelayed(longPress, VolumeSkip.longPressMs(this).toLong())
            return
        }
        if (heldKey != key) return
        main.removeCallbacks(longPress)
        heldKey = null
        trace("$key up after ${at - downAt} ms: skipped=$skipped")
        if (skipped) {
            main.postDelayed({
                restoreVolume()
                stableVolume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
            }, RESTORE_DELAY_MS)
        } else {
            stableVolume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        }
    }

    /** The key is still held after the long-press time: skip now if the screen is off and music plays. */
    private fun onLongPress() {
        val key = heldKey ?: return
        val screenOn = power.isInteractive
        val music = audio.isMusicActive
        trace("$key held: screenOn=$screenOn musicActive=$music")
        if (screenOn || !music) return
        skipped = true
        skip(key)
        // Undo the volume change right away too, in case the release is missed
        restoreVolume()
    }

    /**
     * Next track for volume up, previous for volume down. A media key sent by an app in the
     * background doesn't reach the player on MagicOS; the shell's `cmd media_session dispatch` does.
     */
    private fun skip(key: String) {
        val command = if (key == "KEY_VOLUMEUP") "next" else "previous"
        Thread {
            val r = Shell.runBlocking("cmd media_session dispatch $command")
            trace("dispatch $command: exit=${r.exitCode} ${r.stderr}")
        }.start()
    }

    private fun restoreVolume() {
        runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, volumeBefore, 0) }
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
