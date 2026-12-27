package com.savsir.honortoolbox.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.annotation.StringRes
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.savsir.honortoolbox.MainActivity
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.str

/**
 * A command-line class of this app that runs with the shell identity and without the app.
 *
 * MagicOS ends the app now and then to free memory, even with a foreground service, and doesn't
 * start it again; Shizuku then ends every process the app has started through it, but not one that
 * has left for a session of its own. The helper has to end itself once its settings file is gone,
 * as Shizuku may be away when the app wants to stop it. Blocking; call off the main thread.
 */
class DetachedHelper(private val main: Class<*>) {

    /**
     * Matches the helper itself only: the shell that starts it has the class name in its command
     * line too, but doesn't begin with app_process.
     */
    private val pattern = "'^[^ ]*app_process .*${main.name}'"

    /** Starts the helper in place of one already running; false when it didn't come up. */
    fun start(vararg args: String): Boolean {
        end()
        return run(
            "CLASSPATH=${Shell.quote(ShizukuManager.apkPath)} setsid /system/bin/app_process /system/bin " +
                "${main.name} ${args.joinToString(" ")} </dev/null >/dev/null 2>&1 & " +
                // Long enough to notice one that fails right after its start
                "sleep 2; pgrep -f $pattern >/dev/null",
        ) == 0
    }

    /** True when a helper with exactly these [args] is running; an app update changes the APK path. */
    fun isRunning(vararg args: String): Boolean =
        run("pgrep -f '^[^ ]*app_process .*${main.name} ${args.joinToString(" ")}$' >/dev/null") == 0

    fun end() {
        run("pkill -f $pattern")
    }

    companion object {
        /** Runs [command] through Shizuku without reading its output; null when that failed. */
        fun run(command: String): Int? = runCatching {
            val p = Shell.startProcess(command)
            try {
                p.waitFor()
            } finally {
                p.destroy()
            }
        }.onFailure { Log.w("HtbDetachedHelper", "command failed", it) }.getOrNull()
    }
}

/**
 * Foreground service that starts a [DetachedHelper] as soon as Shizuku is running, which after a
 * reboot may take a while, and ends then.
 */
abstract class HelperStartService(
    private val channel: String,
    private val notifyId: Int,
    @StringRes private val titleRes: Int,
) : Service() {

    /** Starts the helper; false to try again later. True as well when it is not wanted any more. */
    protected abstract fun launchHelper(): Boolean

    protected abstract fun onWaiting()

    @Volatile private var running = false
    private var starter: Thread? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ServiceCompat.startForeground(
            this, notifyId, notification(),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
        )
        if (!running) {
            running = true
            starter = Thread(::startHelper, channel).apply { isDaemon = true; start() }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        starter?.interrupt()
        super.onDestroy()
    }

    private fun startHelper() {
        while (running) {
            ShizukuManager.refresh()
            if (ShizukuManager.status.value.isReady && launchHelper()) {
                stopSelf()
                return
            }
            if (!running) return
            onWaiting()
            try {
                Thread.sleep(RETRY_MS)
            } catch (_: InterruptedException) {
            }
        }
    }

    private fun notification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(channel, str(titleRes), NotificationManager.IMPORTANCE_MIN),
        )
        val open = PendingIntent.getActivity(
            this, notifyId,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, channel)
            .setSmallIcon(R.drawable.ic_notification_reapply)
            .setContentTitle(str(titleRes))
            .setContentText(str(R.string.helper_waiting))
            .setContentIntent(open)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()
    }

    private companion object {
        const val RETRY_MS = 5_000L
    }
}
