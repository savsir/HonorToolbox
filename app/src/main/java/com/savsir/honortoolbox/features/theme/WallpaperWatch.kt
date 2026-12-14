package com.savsir.honortoolbox.features.theme

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.edit
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.app
import com.savsir.honortoolbox.core.Notifications
import com.savsir.honortoolbox.str
import kotlin.math.abs

/**
 * Suggests refreshing the theme when the home wallpaper changes, once the user has applied a
 * colour with this app (Monet, or an Honor theme). Watches the wallpaper's main colour rather
 * than its id: an Honor theme carries the wallpaper it was made with, so applying one changes the
 * id but not the colours, and should not ask for a refresh of itself.
 *
 * Checked when the system reports new wallpaper colours while the app runs, and every
 * [CHECK_EVERY_MS] by [WallpaperWatchJob] otherwise. Needs Android 8.1 (wallpaper colours).
 */
object WallpaperWatch {

    private const val PREF_ENABLED = "wallpaper_watch_enabled"
    private const val PREF_COLOR = "wallpaper_watch_color"
    private const val PREF_THEMED = "wallpaper_watch_themed"
    private const val PREF_REFRESH = "wallpaper_watch_refresh"

    private const val CHANNEL = "theme_suggestions"
    private const val NOTIFY_ID = 10
    private const val JOB_ID = 4101
    private const val CHECK_EVERY_MS = 15 * 60 * 1000L

    /** Sum of the RGB channel differences below which two main colours count as the same. */
    private const val SAME_COLOR = 48

    /** Intent extra: open "Tema ve renkler" on this tab and take the colour from the wallpaper. */
    const val EXTRA_TAB = "wallpaper_watch_tab"

    val isSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1

    fun isEnabled(context: Context) = context.app.prefs.getBoolean(PREF_ENABLED, true)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.app.prefs.edit { putBoolean(PREF_ENABLED, enabled) }
        if (enabled) schedule(context) else context.getSystemService(JobScheduler::class.java).cancel(JOB_ID)
    }

    /** Called from Application.onCreate: listens while the process lives and keeps the job scheduled. */
    fun init(context: Context) {
        if (!isSupported) return
        WallpaperManager.getInstance(context).addOnColorsChangedListener(
            { _, which -> if (which and WallpaperManager.FLAG_SYSTEM != 0) check(context) },
            Handler(Looper.getMainLooper()),
        )
        if (isEnabled(context)) schedule(context)
    }

    private fun schedule(context: Context) {
        if (!isSupported) return
        val scheduler = context.getSystemService(JobScheduler::class.java)
        if (scheduler.getPendingJob(JOB_ID) != null) return
        scheduler.schedule(
            JobInfo.Builder(JOB_ID, ComponentName(context, WallpaperWatchJob::class.java))
                .setPeriodic(CHECK_EVERY_MS)
                .setPersisted(true)
                .build(),
        )
    }

    /**
     * The user applied a colour from [tab] ([ThemeTab.id]): from now on wallpaper changes are
     * suggested, measured from the current wallpaper.
     */
    fun markThemed(context: Context, tab: ThemeTab) {
        context.app.prefs.edit {
            putString(PREF_THEMED, tab.id)
            mainColor(context)?.let { putInt(PREF_COLOR, it) }
        }
    }

    /** Compares the wallpaper's main colour with the last one seen and suggests a refresh when it moved. */
    fun check(context: Context) {
        val color = mainColor(context) ?: return
        val prefs = context.app.prefs
        val last = if (prefs.contains(PREF_COLOR)) prefs.getInt(PREF_COLOR, 0) else null
        if (last != null && distance(last, color) < SAME_COLOR) return
        prefs.edit { putInt(PREF_COLOR, color) }
        val tab = prefs.getString(PREF_THEMED, null) ?: return
        if (last == null || !isEnabled(context)) return
        Notifications.post(
            context, CHANNEL, str(R.string.wallpaper_watch_channel), NOTIFY_ID,
            str(R.string.wallpaper_watch_title),
            str(R.string.wallpaper_watch_body),
        ) { putExtra(EXTRA_TAB, tab) }
    }

    /** The notification was tapped: the theme screen takes the colour from the new wallpaper once. */
    fun requestRefresh(context: Context) = context.app.prefs.edit { putBoolean(PREF_REFRESH, true) }

    /** True once after [requestRefresh]. */
    fun consumeRefresh(context: Context): Boolean {
        val prefs = context.app.prefs
        if (!prefs.getBoolean(PREF_REFRESH, false)) return false
        prefs.edit { remove(PREF_REFRESH) }
        return true
    }

    private fun mainColor(context: Context): Int? {
        if (!isSupported) return null
        val colors: WallpaperColors = runCatching {
            WallpaperManager.getInstance(context).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
        }.getOrNull() ?: return null
        return colors.primaryColor.toArgb()
    }

    private fun distance(a: Int, b: Int): Int =
        abs((a shr 16 and 0xFF) - (b shr 16 and 0xFF)) +
            abs((a shr 8 and 0xFF) - (b shr 8 and 0xFF)) +
            abs((a and 0xFF) - (b and 0xFF))
}

/** The periodic check of [WallpaperWatch] while the app isn't running. */
class WallpaperWatchJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        runCatching { WallpaperWatch.check(applicationContext) }
        return false
    }

    override fun onStopJob(params: JobParameters): Boolean = true
}
