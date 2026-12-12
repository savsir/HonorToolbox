package com.savsir.honortoolbox.core

import androidx.annotation.Keep
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/**
 * The Shizuku user service: Shizuku starts it in a process of its own with its identity (shell,
 * or root), and the app keeps it bound, so commands no longer go through the private
 * Shizuku.newProcess call or pipe their output over Binder.
 *
 * It runs outside the app process: no Application, no resources, no app strings.
 */
@Keep
class ShellService : IShellService.Stub() {

    override fun destroy() {
        exitProcess(0)
    }

    override fun exec(command: String, timeoutMs: Long): Array<String> {
        val process = ProcessBuilder("sh", "-c", command).start()
        return try {
            process.outputStream.close()
            // Drain both streams on their own threads so a full pipe cannot block the command
            var stdout = ""
            var stderr = ""
            val out = thread { stdout = process.inputStream.bufferedReader().use { it.readText() } }
            val err = thread { stderr = process.errorStream.bufferedReader().use { it.readText() } }
            val finished = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
            if (!finished) process.destroyForcibly()
            out.join(2_000)
            err.join(2_000)
            arrayOf(if (finished) process.exitValue().toString() else "-1", stdout.trim(), stderr.trim())
        } finally {
            process.destroy()
        }
    }
}
