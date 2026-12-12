package com.savsir.honortoolbox.features.backup

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.savsir.honortoolbox.MainActivity
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.app
import com.savsir.honortoolbox.core.ChangeJournal
import com.savsir.honortoolbox.core.ShizukuManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Puts journal changes back after a reboot or a system update (OTA) undid them.
 *
 * After every boot a check is marked pending. It runs as soon as Shizuku is ready: right at boot
 * when Shizuku runs as root, otherwise when the user starts Shizuku (its server hands this app the
 * binder) or opens the app. When the build fingerprint changed and Shizuku is not running, a
 * notification asks the user to start it.
 */
object AutoReapply {

    private const val PREF_ENABLED = "auto_reapply_enabled"
    private const val PREF_PENDING = "auto_reapply_pending"
    private const val PREF_OTA = "auto_reapply_ota"
    private const val PREF_FINGERPRINT = "last_build_fingerprint"

    private const val CHANNEL = "auto_reapply"
    private const val NOTIFY_START_SHIZUKU = 1
    private const val NOTIFY_RESULT = 2
    private const val BOOT_WAIT_MS = 8_000L

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mutex = Mutex()

    private val _lastRun = MutableStateFlow(0L)

    /** Time of the last automatic re-apply, so screens can recompute what is still reset. */
    val lastRun: StateFlow<Long> = _lastRun.asStateFlow()

    fun isEnabled(context: Context) = context.app.prefs.getBoolean(PREF_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.app.prefs.edit {
            putBoolean(PREF_ENABLED, enabled)
            if (!enabled) remove(PREF_PENDING).remove(PREF_OTA)
        }
        if (!enabled) NotificationManagerCompat.from(context).cancel(NOTIFY_START_SHIZUKU)
    }

    /**
     * Called from Application.onCreate: notes a system update and runs a pending check whenever
     * Shizuku becomes ready in this process.
     */
    fun init(context: Context) {
        val prefs = context.app.prefs
        val fingerprint = Build.FINGERPRINT
        val previous = prefs.getString(PREF_FINGERPRINT, null)
        prefs.edit {
            putString(PREF_FINGERPRINT, fingerprint)
            if (previous != null && previous != fingerprint && isEnabled(context)) {
                putBoolean(PREF_PENDING, true).putBoolean(PREF_OTA, true)
            }
        }
        scope.launch {
            ShizukuManager.status.collect { if (it.isReady) runIfPending(context) }
        }
    }

    /** BOOT_COMPLETED: mark a check pending and run it if Shizuku comes up in time. */
    suspend fun onBoot(context: Context) {
        if (!isEnabled(context) || ChangeJournal.changes.value.isEmpty()) return
        context.app.prefs.edit { putBoolean(PREF_PENDING, true) }
        if (ShizukuManager.awaitReady(BOOT_WAIT_MS)) {
            runIfPending(context)
        } else if (context.app.prefs.getBoolean(PREF_OTA, false)) {
            notify(
                context, NOTIFY_START_SHIZUKU,
                "Sistem güncellendi",
                "Güncellemenin geri aldığı ayarları yeniden uygulamak için Shizuku'yu başlatın.",
            )
        }
    }

    /** Re-applies every reset change if a check is pending and Shizuku is ready. */
    suspend fun runIfPending(context: Context) = mutex.withLock {
        val prefs = context.app.prefs
        if (!isEnabled(context) || !prefs.getBoolean(PREF_PENDING, false)) return@withLock
        if (!ShizukuManager.status.value.isReady) return@withLock

        val drifted = ChangeJournal.driftedChanges()
        val ok = drifted.count { ChangeJournal.reapply(it) }
        prefs.edit { remove(PREF_PENDING).remove(PREF_OTA) }
        _lastRun.value = System.currentTimeMillis()

        NotificationManagerCompat.from(context).cancel(NOTIFY_START_SHIZUKU)
        if (drifted.isNotEmpty()) {
            val failed = drifted.size - ok
            notify(
                context, NOTIFY_RESULT,
                "$ok değişiklik yeniden uygulandı",
                if (failed == 0) "Sistemin geri aldığı ayarlar eski hâline getirildi."
                else "$failed tanesi uygulanamadı; ayrıntılar için Yedekle ve geri yükle ekranına bakın.",
            )
        }
    }

    /** True when notifications can be shown (always below Android 13, where no permission is needed). */
    fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    private fun notify(context: Context, id: Int, title: String, text: String) {
        if (!canNotify(context)) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Otomatik yeniden uygulama", NotificationManager.IMPORTANCE_DEFAULT),
        )
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification_reapply)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { manager.notify(id, notification) }
    }
}

/** Starts the after-boot check of [AutoReapply]. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val result = goAsync()
        val app = context.applicationContext
        AutoReapply.scope.launch {
            try {
                AutoReapply.onBoot(app)
            } finally {
                result.finish()
            }
        }
    }
}
