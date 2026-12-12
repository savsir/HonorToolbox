package com.savsir.honortoolbox.core

import android.content.Context
import android.util.Log
import com.savsir.honortoolbox.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The commands the app ran, kept across restarts (the newest [MAX_ENTRIES]) so a problem can still
 * be reported after the app was closed, and turned into a report with the phone's details.
 */
object CommandLog {

    private const val TAG = "HonorToolboxLog"
    const val MAX_ENTRIES = 200
    /** Output kept per command; the file stays small even with long `settings list` dumps. */
    private const val MAX_OUTPUT = 4_000
    private const val SAVE_DELAY_MS = 1_000L

    private val entries = ArrayDeque<LoggedCommand>()
    private var file: File? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pendingSave: Job? = null

    /** Loads the saved log; called from Application.onCreate. */
    fun init(context: Context) {
        val f = File(context.filesDir, "command-log.json")
        file = f
        val loaded = runCatching { SafeFile.read(f)?.let(::parse).orEmpty() }
            .onFailure { Log.w(TAG, "command log unreadable, starting empty", it) }
            .getOrDefault(emptyList())
        synchronized(entries) {
            // Commands run before init (none in practice) stay after the saved ones
            val early = entries.toList()
            entries.clear()
            entries.addAll(loaded.takeLast(MAX_ENTRIES))
            early.forEach(::addLocked)
        }
    }

    /** Newest first. */
    fun history(): List<LoggedCommand> = synchronized(entries) { entries.toList().asReversed() }

    fun add(entry: LoggedCommand) {
        synchronized(entries) { addLocked(entry) }
        scheduleSave()
    }

    private fun addLocked(entry: LoggedCommand) {
        val r = entry.result
        val trimmed = if (r.stdout.length + r.stderr.length <= MAX_OUTPUT) entry
        else entry.copy(result = r.copy(stdout = r.stdout.take(MAX_OUTPUT), stderr = r.stderr.take(MAX_OUTPUT / 2)))
        entries.addLast(trimmed)
        while (entries.size > MAX_ENTRIES) entries.removeFirst()
    }

    fun clear() {
        synchronized(entries) { entries.clear() }
        scheduleSave()
    }

    /** Saves a second after the last change, so a batch of commands writes the file once. */
    private fun scheduleSave() {
        val f = file ?: return
        synchronized(this) {
            pendingSave?.cancel()
            pendingSave = scope.launch {
                delay(SAVE_DELAY_MS)
                val text = toJson(synchronized(entries) { entries.toList() })
                runCatching { SafeFile.write(f, text) }.onFailure { Log.w(TAG, "command log not saved", it) }
            }
        }
    }

    /* ---------- File format ---------- */

    fun toJson(list: List<LoggedCommand>): String = JSONArray().apply {
        list.forEach { e ->
            put(
                JSONObject()
                    .put("command", e.command)
                    .put("exit", e.result.exitCode)
                    .put("stdout", e.result.stdout)
                    .put("stderr", e.result.stderr)
                    .put("time", e.timeMillis)
            )
        }
    }.toString()

    /** Oldest first, as stored; broken entries are skipped. */
    fun parse(text: String): List<LoggedCommand> {
        val arr = JSONArray(text)
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val command = o.optString("command").ifEmpty { return@mapNotNull null }
            LoggedCommand(
                command,
                ShellResult(o.optInt("exit", -1), o.optString("stdout"), o.optString("stderr")),
                o.optLong("time"),
            )
        }
    }

    /* ---------- Report ---------- */

    /**
     * A plain-text report for a bug report: [header] lines (phone, versions), then [list] oldest
     * first with the time, exit code, command and output.
     */
    fun report(header: List<String>, list: List<LoggedCommand>): String = buildString {
        append("Honor Toolbox ").append(BuildConfig.VERSION_NAME).append('\n')
        header.forEach { append(it).append('\n') }
        append("Commands: ").append(list.size).append("\n\n")
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT)
        list.sortedBy { it.timeMillis }.forEach { e ->
            append('[').append(fmt.format(Date(e.timeMillis))).append("] exit ").append(e.result.exitCode).append('\n')
            append("$ ").append(e.command).append('\n')
            if (e.result.output.isNotBlank()) append(e.result.output).append('\n')
            append('\n')
        }
    }
}
