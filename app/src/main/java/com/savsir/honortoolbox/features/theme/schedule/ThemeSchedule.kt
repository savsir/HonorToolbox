package com.savsir.honortoolbox.features.theme.schedule

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.app
import com.savsir.honortoolbox.core.Notifications
import com.savsir.honortoolbox.core.Shell
import com.savsir.honortoolbox.core.ShellResult
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.features.theme.ThemeManagerFiles
import com.savsir.honortoolbox.features.wallpaper.ShizukuWallpaperBinder
import com.savsir.honortoolbox.features.wallpaper.Target
import com.savsir.honortoolbox.str
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Calendar

/**
 * Switches between a day and a night Honor theme (.hnt) on its own: at two times of day, or when
 * the system's dark mode turns on or off. The theme is applied through [ThemeSwitchMain], so
 * Theme Manager is not opened.
 *
 * A switch happens once per period: when the user picks another theme by hand in between, it is
 * kept until the next switch. Each period has a key (the period's start time, or the dark mode
 * state), and a theme is applied only when that key differs from the last one applied.
 *
 * Triggers: an alarm at the next switch time (times mode); in dark mode mode the shell helper of
 * [DarkModeWatch], which also works while MagicOS holds the app back, besides a content-change job
 * on the dark mode settings and the app's own configuration changes; boot, and Shizuku becoming
 * ready (for a switch that came due while it was not running).
 */
object ThemeSchedule {

    internal const val TAG = "HtbThemeSchedule"

    enum class Mode(val id: String) { TIMES("times"), DARK_MODE("dark_mode") }

    /** One theme in Theme Manager's folder. [file] is its name there. */
    data class ThemeFile(val file: String) {
        val label: String get() = file.removeSuffix(".hnt").removePrefix("HonorToolbox_")
            .replace(Regex("_[0-9a-f]{8}$"), "").replace('_', ' ')
    }

    /** Outcome of the last switch, for the settings screen. */
    data class LastRun(val timeMillis: Long, val file: String, val error: String?)

    private const val PREF_ENABLED = "theme_schedule_enabled"
    private const val PREF_MODE = "theme_schedule_mode"
    private const val PREF_DAY = "theme_schedule_day"
    private const val PREF_NIGHT = "theme_schedule_night"
    private const val PREF_DAY_START = "theme_schedule_day_start"
    private const val PREF_NIGHT_START = "theme_schedule_night_start"
    private const val PREF_PERIOD = "theme_schedule_period"
    private const val PREF_LAST_TIME = "theme_schedule_last_time"
    private const val PREF_LAST_FILE = "theme_schedule_last_file"
    private const val PREF_LAST_ERROR = "theme_schedule_last_error"

    const val DEFAULT_DAY_START = 7 * 60
    const val DEFAULT_NIGHT_START = 19 * 60

    private const val ALARM_REQUEST = 70
    private const val JOB_ID = 71
    private const val CHANNEL = "theme_schedule"
    private const val NOTIFY_FAILED = 72
    private const val RETRY_MS = 10 * 60_000L
    private const val SHIZUKU_WAIT_MS = 8_000L
    /** After a switch, how often and how long apart the live wallpapers are checked. */
    private const val LIVE_CHECKS = 3
    private const val LIVE_CHECK_DELAY_MS = 1_500L

    /** Settings MagicOS writes when dark mode turns on or off. */
    private val DARK_MODE_KEYS = listOf("ui_night_mode", "dark_theme_last_activated_time")

    /** Where system_server reads Theme Manager's folder; it can't see /sdcard or /storage. */
    private val SYSTEM_THEMES_DIR = ThemeManagerFiles.THEMES_DIR.replace("/sdcard/", "/data/media/0/")

    /** What Theme Manager writes to CURRENT_THEME_PATH for a theme in its folder. */
    private val STORAGE_THEMES_DIR = ThemeManagerFiles.THEMES_DIR.replace("/sdcard/", "/storage/emulated/0/")

    /**
     * The merged copy of a theme [ThemeSwitchMain] installs from. It goes in Theme Manager's folder
     * because system_server can't see this app's external files ("not found"); the leading dot
     * keeps it out of [listThemes].
     */
    private const val SCRATCH_FILE = ".theme_switch.hnt"

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mutex = Mutex()

    private val _lastRun = MutableStateFlow<LastRun?>(null)
    val lastRun: StateFlow<LastRun?> = _lastRun.asStateFlow()

    private fun prefs(context: Context) = context.app.prefs

    fun isEnabled(context: Context) = prefs(context).getBoolean(PREF_ENABLED, false)
    fun mode(context: Context) = Mode.entries.firstOrNull { it.id == prefs(context).getString(PREF_MODE, null) } ?: Mode.TIMES
    fun dayTheme(context: Context) = prefs(context).getString(PREF_DAY, null)
    fun nightTheme(context: Context) = prefs(context).getString(PREF_NIGHT, null)
    fun dayStart(context: Context) = prefs(context).getInt(PREF_DAY_START, DEFAULT_DAY_START)
    fun nightStart(context: Context) = prefs(context).getInt(PREF_NIGHT_START, DEFAULT_NIGHT_START)

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit {
            putBoolean(PREF_ENABLED, enabled)
            // Turning it on applies the theme of the current period right away
            remove(PREF_PERIOD)
        }
        reschedule(context)
        DarkModeWatch.update(context)
        if (enabled) {
            scope.launch {
                allowExactAlarms(context)
                sync(context)
            }
        }
    }

    fun setMode(context: Context, mode: Mode) = update(context) { putString(PREF_MODE, mode.id) }
    fun setDayTheme(context: Context, file: String) = update(context) { putString(PREF_DAY, file) }
    fun setNightTheme(context: Context, file: String) = update(context) { putString(PREF_NIGHT, file) }
    fun setDayStart(context: Context, minutes: Int) = update(context) { putInt(PREF_DAY_START, minutes) }
    fun setNightStart(context: Context, minutes: Int) = update(context) { putInt(PREF_NIGHT_START, minutes) }

    /** A changed setting can change which theme belongs to now, so it is applied again. */
    private fun update(context: Context, change: android.content.SharedPreferences.Editor.() -> Unit) {
        prefs(context).edit {
            change()
            remove(PREF_PERIOD)
        }
        reschedule(context)
        DarkModeWatch.update(context)
        if (isEnabled(context)) scope.launch { sync(context) }
    }

    /** Called from Application.onCreate. */
    fun init(context: Context) {
        loadLastRun(context)
        // The dark mode job may be what started this process; setting it again would cancel it
        if (!isDarkModeJobSet(context)) reschedule(context)
        DarkModeWatch.update(context)
        scope.launch {
            // A switch that came due while Shizuku was not running
            ShizukuManager.status.collect { if (it.isReady) sync(context) }
        }
    }

    /** The app's configuration changed; in dark mode mode that may be the switch. */
    fun onConfigurationChanged(context: Context) {
        if (isEnabled(context) && mode(context) == Mode.DARK_MODE) scope.launch { sync(context) }
    }

    fun onBoot(context: Context) {
        if (!isDarkModeJobSet(context)) reschedule(context)
    }

    /** The themes in Theme Manager's folder, read with the shell (the app can't see that folder). */
    suspend fun listThemes(): List<ThemeFile> {
        val r = Shell.run("ls -1 ${Shell.quote(ThemeManagerFiles.THEMES_DIR)}")
        if (!r.isSuccess) return emptyList()
        return r.stdout.lineSequence().map { it.trim() }
            .filter { it.endsWith(".hnt", ignoreCase = true) && !it.startsWith(".") }
            .map(::ThemeFile)
            .sortedBy { it.label.lowercase() }
            .toList()
    }

    // ---- Periods ----

    private fun isDarkModeOn(): Boolean =
        (Resources.getSystem().configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    private fun minutesOf(cal: Calendar) = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)

    /** True when [minutes] (of the day) falls in the night period. */
    fun isNightAt(minutes: Int, dayStart: Int, nightStart: Int): Boolean = when {
        dayStart == nightStart -> false
        nightStart > dayStart -> minutes >= nightStart || minutes < dayStart
        else -> minutes in nightStart until dayStart
    }

    /** Is it night now, by the current mode. */
    fun isNightNow(context: Context): Boolean = when (mode(context)) {
        Mode.DARK_MODE -> isDarkModeOn()
        Mode.TIMES -> isNightAt(minutesOf(Calendar.getInstance()), dayStart(context), nightStart(context))
    }

    /** Start of the switch time at [minutes] most recently passed, at or before [now]. */
    private fun lastOccurrence(now: Calendar, minutes: Int): Long {
        val c = (now.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, minutes / 60)
            set(Calendar.MINUTE, minutes % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (c.after(now)) c.add(Calendar.DAY_OF_YEAR, -1)
        return c.timeInMillis
    }

    /** The next switch time after now, in times mode. */
    fun nextSwitchMillis(context: Context): Long {
        val now = Calendar.getInstance()
        return listOf(dayStart(context), nightStart(context)).minOf { lastOccurrence(now, it) + 24 * 3_600_000L }
    }

    private fun periodKey(context: Context, night: Boolean): String = when (mode(context)) {
        Mode.DARK_MODE -> if (night) DarkModeWatchMain.DARK else DarkModeWatchMain.LIGHT
        Mode.TIMES -> {
            val now = Calendar.getInstance()
            val start = if (night) nightStart(context) else dayStart(context)
            "${if (night) "night" else "day"}@${lastOccurrence(now, start)}"
        }
    }

    /** Key of the period whose theme was applied last; null when none was since a setting changed. */
    internal fun appliedPeriod(context: Context): String? = prefs(context).getString(PREF_PERIOD, null)

    // ---- Applying ----

    /**
     * Applies the theme of the current period if it was not applied yet in this period.
     * [darkMode] is the system's dark mode state when the caller knows it: a process that was
     * frozen until now may still have the old one.
     */
    suspend fun sync(context: Context, darkMode: Boolean? = null): ShellResult? = mutex.withLock {
        if (!isEnabled(context)) return@withLock null
        val night = darkMode?.takeIf { mode(context) == Mode.DARK_MODE } ?: isNightNow(context)
        val file = (if (night) nightTheme(context) else dayTheme(context)) ?: return@withLock null
        val key = periodKey(context, night)
        if (appliedPeriod(context) == key) {
            DarkModeWatch.writeState(context)
            return@withLock null
        }

        if (!ShizukuManager.awaitReady(SHIZUKU_WAIT_MS)) {
            // Tried again when Shizuku is ready, or by the retry alarm
            scheduleRetry(context)
            return@withLock ShellResult.failure(str(R.string.shizuku_not_ready))
        }
        val result = apply(context, file)
        prefs(context).edit {
            if (result.isSuccess) putString(PREF_PERIOD, key)
            putLong(PREF_LAST_TIME, System.currentTimeMillis())
            putString(PREF_LAST_FILE, file)
            putString(PREF_LAST_ERROR, if (result.isSuccess) null else result.output)
        }
        DarkModeWatch.writeState(context)
        loadLastRun(context)
        if (result.isSuccess) {
            NotificationManagerCompat.from(context).cancel(NOTIFY_FAILED)
        } else {
            Log.w(TAG, "switch to $file failed: ${result.output}")
            Notifications.post(
                context, CHANNEL, str(R.string.theme_schedule_channel), NOTIFY_FAILED,
                str(R.string.theme_schedule_failed_title), result.output.take(200),
            )
            scheduleRetry(context)
        }
        result
    }

    /** Applies the theme [file] from Theme Manager's folder, then records it as Theme Manager would. */
    private suspend fun apply(context: Context, file: String): ShellResult {
        // Read before the install: the live wallpaper(s) to keep afterwards
        val liveBefore = runCatching { ShizukuWallpaperBinder.current(context) }.getOrNull()
        val command = "CLASSPATH=${Shell.quote(ShizukuManager.apkPath)} /system/bin/app_process /system/bin " +
            "--nice-name=htb_theme ${ThemeSwitchMain::class.java.name} " +
            listOf(file, SCRATCH_FILE).flatMap { listOf("$SYSTEM_THEMES_DIR/$it", "${ThemeManagerFiles.THEMES_DIR}/$it") }
                .joinToString(" ") { Shell.quote(it) }
        val r = Shell.run(command)
        val lines = r.stdout.lineSequence().map { it.trim() }.toList()
        lines.filter { it.startsWith("WARN") }.forEach { Log.w(TAG, "$file: $it") }
        val error = lines.firstOrNull { it.startsWith("ERR") }?.removePrefix("ERR")?.trim()
        if (lines.none { it == "OK" }) {
            return ShellResult.failure(error ?: str(R.string.theme_schedule_no_answer, r.exitCode, r.output.take(300)))
        }
        // Theme Manager shows the applied theme by these; without them it would still name the old one
        val title = lines.firstOrNull { it.startsWith("TITLE ") }?.removePrefix("TITLE ")
        val settings = buildList {
            add("settings put secure CURRENT_THEME_PATH ${Shell.quote("$STORAGE_THEMES_DIR/$file")}")
            if (title != null) add("settings put secure current_theme_title ${Shell.quote(title)}")
        }
        Shell.runAll(settings)
        refreshLockClock()
        if (liveBefore != null) keepLiveWallpapers(context, liveBefore)
        return ShellResult(0, title ?: file, "")
    }

    /**
     * Puts back the live wallpaper(s) that were set before a switch. Installing a theme (and the
     * configuration change after it) can replace them with the theme's still image, on one screen
     * or both, a moment after the install returns; so the screens are checked a few times and the
     * live wallpaper is bound again on the screen that lost it. A screen that still shows it is
     * not touched, so its animation is not restarted.
     */
    private suspend fun keepLiveWallpapers(context: Context, before: ShizukuWallpaperBinder.Current) {
        if (before.home == null && before.lock == null) return
        repeat(LIVE_CHECKS) {
            delay(LIVE_CHECK_DELAY_MS)
            val now = runCatching { ShizukuWallpaperBinder.current(context) }.getOrNull() ?: return
            val homeLost = before.home != null && now.home != before.home
            val lockLost = before.lockKnown && before.lock != null && now.lockKnown && now.lock != before.lock
            if (!homeLost && !lockLost) return@repeat
            val binds = when {
                // One bind for both screens keeps a single engine, as the wallpaper screen does
                homeLost && lockLost && before.home == before.lock -> listOfNotNull(before.home?.let { it to Target.BOTH })
                else -> listOfNotNull(
                    before.home?.takeIf { homeLost }?.let { it to Target.HOME },
                    before.lock?.takeIf { lockLost }?.let { it to Target.LOCK },
                )
            }
            binds.forEach { (component, target) ->
                val r = withContext(Dispatchers.IO) { ShizukuWallpaperBinder.apply(context, component, target) }
                if (r != ShizukuWallpaperBinder.Result.Success) Log.w(TAG, "could not keep $component on $target: $r")
            }
            return
        }
    }

    /**
     * SystemUI keeps the lock screen clock it has built and does not reread the theme's clock style
     * after an install; Theme Manager gets that only as a side effect of setting the lock wallpaper.
     * SystemUI rebuilds the clock from the current style whenever the lock screen calendar setting
     * changes, so that setting is changed for a moment and then put back as it was.
     */
    private suspend fun refreshLockClock() {
        Shell.run(
            "k=subscription_calendar_display_id; o=$(settings get system \$k); " +
                "settings put system \$k 99; sleep 1; " +
                "if [ \"\$o\" = null ]; then settings delete system \$k; else settings put system \$k \"\$o\"; fi",
        )
    }

    private fun loadLastRun(context: Context) {
        val p = prefs(context)
        val time = p.getLong(PREF_LAST_TIME, 0L)
        _lastRun.value = if (time == 0L) null else LastRun(time, p.getString(PREF_LAST_FILE, "") ?: "", p.getString(PREF_LAST_ERROR, null))
    }

    // ---- Triggers ----

    private fun alarmIntent(context: Context) = PendingIntent.getBroadcast(
        context, ALARM_REQUEST,
        Intent(context, ThemeScheduleReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Sets the alarm or the dark mode job for the current settings, or clears both. */
    fun reschedule(context: Context) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val jobs = context.getSystemService(JobScheduler::class.java)
        alarms.cancel(alarmIntent(context))
        jobs.cancel(JOB_ID)
        if (!isEnabled(context)) return
        when (mode(context)) {
            Mode.TIMES -> setAlarm(context, nextSwitchMillis(context))
            Mode.DARK_MODE -> scheduleDarkModeJob(context)
        }
    }

    /** True when the dark mode job is wanted and already waiting or running. */
    private fun isDarkModeJobSet(context: Context) =
        isEnabled(context) && mode(context) == Mode.DARK_MODE &&
            context.getSystemService(JobScheduler::class.java).getPendingJob(JOB_ID) != null

    private fun scheduleRetry(context: Context) {
        if (!isEnabled(context)) return
        val retryAt = System.currentTimeMillis() + RETRY_MS
        val at = if (mode(context) == Mode.TIMES) minOf(retryAt, nextSwitchMillis(context)) else retryAt
        setAlarm(context, at)
    }

    private fun canScheduleExact(alarms: AlarmManager) =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()

    private fun setAlarm(context: Context, at: Long) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val pi = alarmIntent(context)
        if (canScheduleExact(alarms)) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    /** Exact alarms need a special permission on Android 14+; the shell can grant it. */
    private suspend fun allowExactAlarms(context: Context) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        if (canScheduleExact(alarms) || !ShizukuManager.status.value.isReady) return
        Shell.run("appops set ${context.packageName} SCHEDULE_EXACT_ALARM allow")
        reschedule(context)
    }

    /** One-shot job that runs when a dark mode setting changes; it schedules itself again. */
    internal fun scheduleDarkModeJob(context: Context) {
        val builder = JobInfo.Builder(JOB_ID, ComponentName(context, ThemeScheduleJob::class.java))
        DARK_MODE_KEYS.forEach { key ->
            builder.addTriggerContentUri(JobInfo.TriggerContentUri(Settings.Secure.getUriFor(key), 0))
        }
        builder.setTriggerContentUpdateDelay(1_000).setTriggerContentMaxDelay(5_000)
        runCatching { context.getSystemService(JobScheduler::class.java).schedule(builder.build()) }
            .onFailure { Log.w(TAG, "could not schedule the dark mode job", it) }
    }

    internal fun onAlarm(context: Context, done: () -> Unit) {
        scope.launch {
            try {
                val r = sync(context)
                // After a failure sync has set a retry alarm, which comes before the next switch
                if (r == null || r.isSuccess) reschedule(context)
            } finally {
                done()
            }
        }
    }
}

/** The alarm at a switch time (or a retry). */
class ThemeScheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        ThemeSchedule.onAlarm(context.applicationContext) { result.finish() }
    }
}

/** Runs when a dark mode setting changed. */
class ThemeScheduleJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        val app = applicationContext
        ThemeSchedule.scope.launch {
            try {
                ThemeSchedule.sync(app)
            } finally {
                if (ThemeSchedule.isEnabled(app) && ThemeSchedule.mode(app) == ThemeSchedule.Mode.DARK_MODE) {
                    ThemeSchedule.scheduleDarkModeJob(app)
                }
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true
}
