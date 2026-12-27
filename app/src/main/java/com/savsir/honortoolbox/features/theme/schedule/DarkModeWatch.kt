package com.savsir.honortoolbox.features.theme.schedule

import android.app.NotificationChannel
import android.app.NotificationManager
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
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.DetachedHelper
import com.savsir.honortoolbox.core.HelperStartService
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.str
import kotlinx.coroutines.launch
import java.io.File

/** Runs [DarkModeWatchMain] while [ThemeSchedule] follows dark mode, and tells it what was applied. */
internal object DarkModeWatch {

    private const val STATE_FILE = "dark_mode_watch.state"
    private const val LOG_FILE = "dark_mode_watch.log"

    private val lock = Any()
    private val helper = DetachedHelper(DarkModeWatchMain::class.java)

    private fun isWanted(context: Context) =
        ThemeSchedule.isEnabled(context) && ThemeSchedule.mode(context) == ThemeSchedule.Mode.DARK_MODE

    /** Starts or ends the helper for the current settings. */
    fun update(context: Context) {
        writeState(context)
        if (isWanted(context)) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, DarkModeWatchService::class.java)) }
                .onFailure { Log.w(ThemeSchedule.TAG, "could not start the dark mode helper", it) }
        } else {
            // The helper ends itself without its file
            context.stopService(Intent(context, DarkModeWatchService::class.java))
        }
    }

    /** Writes the dark mode state applied last, or deletes the file when the helper is not wanted. */
    fun writeState(context: Context) {
        val dir = context.getExternalFilesDir(null) ?: return
        val file = File(dir, STATE_FILE)
        synchronized(lock) {
            runCatching {
                if (isWanted(context)) {
                    file.writeText((ThemeSchedule.appliedPeriod(context) ?: "none") + "\n")
                } else {
                    file.delete()
                }
            }.onFailure { Log.w(ThemeSchedule.TAG, "could not write $STATE_FILE", it) }
        }
    }

    /** Called by the service; false when the helper didn't come up. */
    fun launchHelper(context: Context): Boolean {
        if (!isWanted(context)) return true
        writeState(context)
        val files = "/sdcard/Android/data/${context.packageName}/files"
        val args = arrayOf(
            "$files/$STATE_FILE", "$files/$LOG_FILE",
            "${context.packageName}/${ThemeSwitchService::class.java.name}",
            "${context.packageName}.shizuku",
            ShizukuManager.apkPath,
        )
        // The helper itself may just have started the app
        return helper.isRunning(*args) || helper.start(*args)
    }
}

/** Starts [DarkModeWatchMain]; the helper lives on without the app. */
class DarkModeWatchService : HelperStartService("theme_schedule_watch", 73, R.string.theme_schedule_title) {
    override fun launchHelper() = DarkModeWatch.launchHelper(this)
    override fun onWaiting() = Unit
}

/**
 * Applies the theme that is due. Started by [DarkModeWatchMain] from the shell; a foreground
 * service, because MagicOS freezes the app a few seconds after a start in the background, in the
 * middle of a switch.
 */
class ThemeSwitchService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, str(R.string.theme_schedule_title), NotificationManager.IMPORTANCE_MIN),
        )
        val notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification_reapply)
            .setContentTitle(str(R.string.theme_schedule_switching))
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()
        ServiceCompat.startForeground(
            this, NOTIFY_ID, notification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
        )
        val night = intent?.takeIf { it.hasExtra(EXTRA_NIGHT) }?.getBooleanExtra(EXTRA_NIGHT, false)
        ThemeSchedule.scope.launch {
            try {
                ThemeSchedule.sync(applicationContext, night)
            } catch (e: Exception) {
                Log.w(ThemeSchedule.TAG, "switch failed", e)
            } finally {
                stopSelf(startId)
            }
        }
        return START_NOT_STICKY
    }

    companion object {
        const val EXTRA_NIGHT = "night"
        private const val CHANNEL = "theme_schedule_watch"
        private const val NOTIFY_ID = 74
    }
}
