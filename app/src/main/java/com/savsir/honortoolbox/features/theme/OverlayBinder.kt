package com.savsir.honortoolbox.features.theme

import com.savsir.honortoolbox.core.Shell
import com.savsir.honortoolbox.core.ShellResult
import com.savsir.honortoolbox.core.ShizukuManager

/**
 * App-side client of [OverlayMain]: starts it with `app_process` through Shizuku's shell, so the
 * overlay work in [OverlayCore] runs with the shell (or root) identity. The app's own process can
 * neither see the overlay service (SELinux) nor use `cmd overlay fabricate` (root only), and
 * Shizuku's user-service mechanism does not start on every ROM, so the helper is launched directly.
 */
object OverlayBinder {

    const val OWNER = OverlayCore.OWNER

    /** One overlay operation; [key] is what [OverlayMain] prints back for it. */
    sealed class Op(val key: String) {
        class Fabricate(val target: String, val name: String, val resource: String, val argb: Int, val config: String?) :
            Op(name)

        class Remove(val id: String) : Op(id)
    }

    /**
     * Runs all [ops] in one helper process. Returns one result per op key; an op without its own
     * line in the output (e.g. the process did not start) gets the whole output as its error.
     */
    suspend fun run(ops: List<Op>): Map<String, ShellResult> {
        if (ops.isEmpty()) return emptyMap()
        val args = ops.flatMap { op ->
            when (op) {
                is Op.Fabricate -> listOf(
                    OverlayMain.FABRICATE, op.target, op.name, op.resource, op.argb.toString(),
                    op.config ?: OverlayMain.NO_CONFIG,
                )
                is Op.Remove -> listOf(OverlayMain.REMOVE, op.id)
            }
        }
        val command = "CLASSPATH=${Shell.quote(ShizukuManager.apkPath)} /system/bin/app_process /system/bin " +
            "--nice-name=htb_overlay ${OverlayMain::class.java.name} " +
            args.joinToString(" ") { Shell.quote(it) }
        val r = Shell.run(command)

        // The lines are what counts: a crash while the process exits must not hide finished work.
        val lines = r.stdout.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        fun errorFor(key: String) = lines.firstOrNull { it.startsWith("ERR $key:") }?.removePrefix("ERR $key:")?.trim()
        val globalError = errorFor("*")
        val unreported = ops.any { op -> lines.none { it == "OK ${op.key}" } && errorFor(op.key) == null }
        val crash = if (unreported && globalError == null) crashReport(r) else ""
        return ops.associate { op ->
            val ok = lines.any { it == "OK ${op.key}" }
            val err = errorFor(op.key)
            op.key to when {
                ok -> ShellResult(0, "$OWNER:${op.key.substringAfter(':')}", "")
                err != null -> ShellResult.failure(err)
                globalError != null -> ShellResult.failure(globalError)
                else -> ShellResult.failure(crash)
            }
        }
    }

    /** Why the helper died without reporting: its own output plus the matching logcat lines. */
    private suspend fun crashReport(r: ShellResult): String {
        val log = Shell.run(
            "logcat -d -t 600 -v brief 2>/dev/null | " +
                "grep -iE 'htb_overlay|OverlayMain|OverlayCore|AndroidRuntime|app_process|could not find class|" +
                "Abort message|FATAL|ClassNotFound|NoClassDefFound' | tail -n 25"
        ).stdout
        return buildString {
            if (log.contains("ClassNotFoundException") && log.contains(OverlayMain::class.java.name)) {
                // Android Studio's "Apply Changes" swaps code into the running app only; app_process
                // still reads the installed APK, which then lacks the helper.
                append("Kurulu APK bu uygulama sürümünden eski (Android Studio \"Apply Changes\" ile güncellenmiş olabilir). ")
                append("Uygulamayı tam olarak yeniden kurun.\n")
            }
            append("Yardımcı program çalışmadı (kod ${r.exitCode}): ")
            append(r.output.ifBlank { "çıktı yok" }.take(400))
            if (log.isNotBlank()) append("\n--- logcat ---\n").append(log.take(2500))
        }
    }
}
