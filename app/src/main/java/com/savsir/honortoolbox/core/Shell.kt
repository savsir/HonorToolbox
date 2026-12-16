package com.savsir.honortoolbox.core

import android.content.ComponentName
import android.content.ServiceConnection
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.savsir.honortoolbox.BuildConfig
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
 *
 * Commands go to [ShellService], a Shizuku user service kept bound for the life of the app.
 * When it cannot be bound (Shizuku older than API 10, or the bind times out) they fall back to the
 * private Shizuku.newProcess call.
 */
object Shell {

    private const val TAG = "HonorToolboxShell"
    private const val TIMEOUT_SECONDS = 30L
    private const val POLL_MS = 25L

    private const val BIND_TIMEOUT_MS = 5_000L
    /** After a failed bind, use the fallback for this long before trying again. */
    private const val BIND_RETRY_MS = 60_000L


    private val serviceLock = Object()
    @Volatile private var service: IShellService? = null
    private var binding = false
    private var bindFailedAt = 0L

    private val serviceArgs by lazy {
        Shizuku.UserServiceArgs(ComponentName(BuildConfig.APPLICATION_ID, ShellService::class.java.name))
            .daemon(false)
            .processNameSuffix("shell")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder?) {
            synchronized(serviceLock) {
                service = binder?.takeIf { it.pingBinder() }?.let(IShellService.Stub::asInterface)
                binding = false
                serviceLock.notifyAll()
            }
        }

        override fun onServiceDisconnected(name: ComponentName) {
            synchronized(serviceLock) {
                service = null
                binding = false
                serviceLock.notifyAll()
            }
        }
    }

    /** True when commands currently go through the user service rather than the fallback. */
    val usesUserService: Boolean get() = service?.asBinder()?.pingBinder() == true

    /**
     * The bound user service, binding it first if needed. Null means "use the fallback": the
     * service is unavailable, or this is the main thread, which must not wait for the connection
     * (Shizuku delivers it there).
     */
    private fun boundService(): IShellService? {
        service?.let { if (it.asBinder().pingBinder()) return it else service = null }
        if (runCatching { Shizuku.getVersion() }.getOrDefault(0) < 10) return null
        val onMain = Looper.myLooper() == Looper.getMainLooper()
        synchronized(serviceLock) {
            if (!binding) {
                if (SystemClock.elapsedRealtime() - bindFailedAt < BIND_RETRY_MS && bindFailedAt != 0L) return null
                binding = true
                val started = runCatching { Shizuku.bindUserService(serviceArgs, connection) }
                    .onFailure { Log.w(TAG, "bindUserService failed", it) }
                    .isSuccess
                if (!started) {
                    binding = false
                    bindFailedAt = SystemClock.elapsedRealtime()
                    return null
                }
            }
            if (onMain) return service
            val deadline = SystemClock.elapsedRealtime() + BIND_TIMEOUT_MS
            while (service == null && binding) {
                val left = deadline - SystemClock.elapsedRealtime()
                if (left <= 0) break
                serviceLock.wait(left)
            }
            if (service == null) {
                Log.w(TAG, "user service did not connect; using newProcess")
                binding = false
                bindFailedAt = SystemClock.elapsedRealtime()
            }
            return service
        }
    }

    /** The most recent commands, newest first; kept across restarts by [CommandLog]. */
    fun history(): List<LoggedCommand> = CommandLog.history()

    fun clearHistory() = CommandLog.clear()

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
        CommandLog.add(LoggedCommand(command, result, System.currentTimeMillis()))
    }

    private fun exec(command: String): ShellResult {
        val remote = boundService()
        if (remote != null) {
            val r = runCatching { remote.exec(command, TimeUnit.SECONDS.toMillis(TIMEOUT_SECONDS)) }
                .onFailure { Log.w(TAG, "user service call failed", it); service = null }
                .getOrNull()
            if (r != null && r.size == 3) {
                val code = r[0].toIntOrNull() ?: -1
                return ShellResult(code, r[1], if (code == -1 && r[2].isBlank()) str(R.string.shell_timeout) else r[2])
            }
        }
        return execNewProcess(command)
    }

    /**
     * Starts [command] as a long-running Shizuku process (shell or root) whose output the caller
     * reads as it comes, e.g. `getevent`. The caller destroys it. Not logged.
     */
    fun startProcess(command: String): Process =
        Shizuku::class.java.getDeclaredMethod(
            "newProcess",
            Array<String>::class.java,
            Array<String>::class.java,
            String::class.java,
        ).apply { isAccessible = true }
            .invoke(null, arrayOf("sh", "-c", command), null, null) as Process

    /** Fallback: Shizuku.newProcess went private in API 13 but still works; it runs as shell (or root). */
    private fun execNewProcess(command: String): ShellResult {
        val process = startProcess(command)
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
