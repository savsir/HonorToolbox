package com.savsir.honortoolbox.features.theme.schedule

import android.annotation.SuppressLint
import android.content.res.Configuration
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Command-line entry point run with the shell identity through Shizuku:
 *
 *     CLASSPATH=<this apk> app_process /system/bin com.savsir.honortoolbox.features.theme.schedule.DarkModeWatchMain \
 *         <state file> <log file> <switch service> <provider authority> <apk path>
 *
 * Follows the system's dark mode for [ThemeSchedule]. MagicOS doesn't run the app's jobs while the
 * app is swiped away ("job is prohibit by iaware") and freezes it in the background, so the app
 * alone misses changes; the shell may start it at any time.
 *
 * It compares states rather than waiting for a change event: the state file holds the dark mode
 * state whose theme was applied last ("dark" or "light", anything else for none). While that differs
 * from the system's, the app's switch service is started, again and again at growing intervals, so
 * a switch that failed or was cut short is made up for.
 *
 * It ends itself once the state file is gone. The apk path is only there to tell a helper of an
 * older app version apart. Kept by name in proguard-rules.pro.
 */
object DarkModeWatchMain {

    const val DARK = "dark"
    const val LIGHT = "light"

    private const val POLL_MS = 2_000L

    /** Time for a switch before the app is started again; doubled each time up to the maximum. */
    private const val FIRST_RETRY_MS = 30_000L
    private const val MAX_RETRY_MS = 10 * 60_000L

    /** Checks in a row without the state file before this process ends. */
    private const val GONE_CHECKS = 3

    private const val COMMAND_TIMEOUT_S = 15L

    private lateinit var log: File

    @JvmStatic
    fun main(args: Array<String>) {
        try {
            log = File(args[1])
            trace("helper started")
            watch(File(args[0]), service = args[2], authority = args[3])
            trace("state file gone, helper ends")
        } catch (t: Throwable) {
            if (::log.isInitialized) trace("helper failed: $t @ ${t.stackTrace.take(4).joinToString(" < ")}")
        }
    }

    private fun watch(state: File, service: String, authority: String) {
        var missing = 0
        var wokenFor: String? = null
        var wokenAt = 0L
        var retryMs = FIRST_RETRY_MS
        while (true) {
            // The file can be out of sight for a moment through the shared storage layer
            missing = if (state.exists()) 0 else missing + 1
            if (missing >= GONE_CHECKS) return
            val applied = runCatching { state.readText().trim() }.getOrDefault("")
            // Empty: the app is writing it right now
            if (applied.isNotEmpty()) {
                val current = if (isDark()) DARK else LIGHT
                val now = System.nanoTime() / 1_000_000
                if (applied == current) {
                    wokenFor = null
                } else if (current != wokenFor || now - wokenAt >= retryMs) {
                    retryMs = if (current != wokenFor) FIRST_RETRY_MS else (retryMs * 2).coerceAtMost(MAX_RETRY_MS)
                    wokenFor = current
                    wokenAt = now
                    trace("system is $current, applied is $applied: starting the switch")
                    wake(service, authority, current == DARK)
                }
            }
            Thread.sleep(POLL_MS)
        }
    }

    /** The configuration the system uses now; the night mode settings don't tell it for automatic modes. */
    @SuppressLint("PrivateApi", "DiscouragedPrivateApi")
    private fun isDark(): Boolean {
        val service = Class.forName("android.app.ActivityManager").getMethod("getService").invoke(null)
        val config = Class.forName("android.app.IActivityManager").getMethod("getConfiguration").invoke(service) as Configuration
        return config.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    }

    private fun wake(service: String, authority: String, dark: Boolean) {
        val started = run("am", "start-foreground-service", "-n", service, "--ez", ThemeSwitchService.EXTRA_NIGHT, "$dark")
        // Starts the app's process at least, which checks for a due switch itself
        if (!started) run("content", "call", "--uri", "content://$authority", "--method", "ping")
    }

    private fun run(vararg command: String): Boolean = runCatching {
        val output = File.createTempFile("htb_watch", null, File("/data/local/tmp"))
        try {
            val p = ProcessBuilder(*command).redirectErrorStream(true).redirectOutput(output).start()
            val ended = p.waitFor(COMMAND_TIMEOUT_S, TimeUnit.SECONDS)
            if (!ended) p.destroyForcibly()
            val text = output.readText().trim()
            // am reports some errors with exit code 0
            val ok = ended && p.exitValue() == 0 && "Error" !in text && "Exception" !in text
            if (!ok) trace("${command[0]} ${if (ended) "failed" else "did not end"}: ${text.take(300)}")
            ok
        } finally {
            output.delete()
        }
    }.onFailure { trace("${command[0]} failed: $it") }.getOrDefault(false)

    private fun trace(message: String) {
        runCatching {
            if (log.length() > 64 * 1024) log.delete()
            log.appendText("${SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.ROOT).format(Date())} $message\n")
        }
    }
}
