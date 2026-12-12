package com.savsir.honortoolbox.core

import android.util.Log
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.util.concurrent.TimeUnit

/** Output of one shell command run through Shizuku. */
data class ShellResult(val exitCode: Int, val stdout: String, val stderr: String) {
    val isSuccess: Boolean get() = exitCode == 0
    /** stdout and stderr together, for the command log. */
    val output: String get() = listOf(stdout, stderr).filter { it.isNotBlank() }.joinToString("\n").trim()

    companion object {
        fun failure(message: String) = ShellResult(-1, "", message)
    }
}

/** One executed command, kept for the command log sheet. */
data class LoggedCommand(val command: String, val result: ShellResult, val timeMillis: Long)

/**
 * Runs shell commands with the identity Shizuku runs as (shell, or root when Shizuku was started
 * with root). All public calls are main-safe.
 */
object Shell {

    private const val TAG = "HonorToolboxShell"
    private const val TIMEOUT_SECONDS = 30L
    private const val POLL_MS = 25L
    private const val LOG_SIZE = 200

    private val log = ArrayDeque<LoggedCommand>()

    /** The most recent commands, newest first. */
    fun history(): List<LoggedCommand> = synchronized(log) { log.toList().asReversed() }

    fun clearHistory() = synchronized(log) { log.clear() }

    suspend fun run(command: String): ShellResult = withContext(Dispatchers.IO) { runBlocking(command) }

    /** Runs each command in order and stops at the first failure. */
    suspend fun runAll(commands: List<String>): List<Pair<String, ShellResult>> = withContext(Dispatchers.IO) {
        val results = mutableListOf<Pair<String, ShellResult>>()
        for (cmd in commands) {
            val r = runBlocking(cmd)
            results += cmd to r
            if (!r.isSuccess) break
        }
        results
    }

    /** Blocking variant for callers already off the main thread. */
    fun runBlocking(command: String): ShellResult {
        ShizukuManager.refresh()
        val result = if (!ShizukuManager.status.value.isReady) {
            ShellResult.failure(str(R.string.shizuku_not_ready))
        } else {
            runCatching { exec(command) }.getOrElse {
                Log.w(TAG, "command failed: $command", it)
                ShellResult.failure(it.cause?.message ?: it.message ?: it.javaClass.simpleName)
            }
        }
        record(command, result)
        return result
    }

    /** Adds a privileged call made without a shell process (e.g. a binder call) to the command log. */
    fun record(command: String, result: ShellResult) {
        synchronized(log) {
            log.addLast(LoggedCommand(command, result, System.currentTimeMillis()))
            while (log.size > LOG_SIZE) log.removeFirst()
        }
    }

    /** Shizuku.newProcess went private in API 13 but still works; it runs as shell (or root). */
    private fun exec(command: String): ShellResult {
        val method = Shizuku::class.java.getDeclaredMethod(
            "newProcess",
            Array<String>::class.java,
            Array<String>::class.java,
            String::class.java,
        ).apply { isAccessible = true }
        val process = method.invoke(null, arrayOf("sh", "-c", command), null, null) as Process
        return try {
            process.outputStream.close()
            // Read both streams on their own threads so a full pipe cannot block the process
            var stdout = ""
            var stderr = ""
            val outThread = Thread { stdout = process.inputStream.bufferedReader().use { it.readText() } }
            val errThread = Thread { stderr = process.errorStream.bufferedReader().use { it.readText() } }
            outThread.start()
            errThread.start()
            val code = waitForExit(process) ?: -1
            outThread.join(2_000)
            errThread.join(2_000)
            ShellResult(code, stdout.trim(), if (code == -1 && stderr.isBlank()) str(R.string.shell_timeout) else stderr.trim())
        } finally {
            process.destroy()
        }
    }

    /**
     * Process.waitFor(timeout) can't be used: it polls exitValue() and expects
     * IllegalThreadStateException, but over Binder that arrives as a plain IllegalArgumentException.
     */
    private fun waitForExit(process: Process): Int? {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(TIMEOUT_SECONDS)
        while (true) {
            try {
                return process.exitValue()
            } catch (_: IllegalArgumentException) {
                // still running
            }
            if (System.nanoTime() >= deadline) return null
            Thread.sleep(POLL_MS)
        }
    }

    /** Quotes [value] for `sh -c`. */
    fun quote(value: String): String = "'" + value.replace("'", "'\\''") + "'"
}
