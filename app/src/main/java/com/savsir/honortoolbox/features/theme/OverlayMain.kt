package com.savsir.honortoolbox.features.theme

/**
 * Command-line entry point run with the shell (or root) identity through Shizuku:
 *
 *     CLASSPATH=<this apk> app_process /system/bin com.savsir.honortoolbox.features.theme.OverlayMain \
 *         fabricate <target> <name> <pkg:color/res> <argb as signed int> <config or -> \
 *         remove <owner:name> ...
 *
 * Several operations can follow each other, so a whole theme needs one process. Each one prints
 * `OK <key>` or `ERR <key>: <reason>` on its own line (flushed at once); the key is the overlay
 * name or id, and [DONE] closes the output. The overlay work itself is [OverlayCore]; this
 * process is only needed because the app's own process cannot reach the overlay service
 * (SELinux) and `cmd overlay fabricate` is root only.
 *
 * It never calls System.exit: exiting an app_process with live binder state can abort (SIGABRT,
 * exit code 134). The caller reads the lines, not the exit code.
 *
 * Kept by name in proguard-rules.pro.
 */
object OverlayMain {

    const val FABRICATE = "fabricate"
    const val REMOVE = "remove"
    const val NO_CONFIG = "-"
    const val DONE = "DONE"

    @JvmStatic
    fun main(args: Array<String>) {
        try {
            runAll(args)
        } catch (t: Throwable) {
            emit("ERR *: ${t.javaClass.name}: ${t.message} @ ${t.stackTrace.take(4).joinToString(" < ")}")
        }
        emit(DONE)
    }

    private fun runAll(args: Array<String>) {
        var i = 0
        while (i < args.size) {
            val op = args[i]
            val arity = when (op) {
                FABRICATE -> 5
                REMOVE -> 1
                else -> {
                    emit("ERR *: unknown operation $op")
                    return
                }
            }
            if (i + arity >= args.size) {
                emit("ERR *: missing argument for $op")
                return
            }
            val a = args.copyOfRange(i + 1, i + 1 + arity)
            i += 1 + arity
            val key = if (op == FABRICATE) a[1] else a[0]
            val error = runCatching {
                if (op == FABRICATE) {
                    OverlayCore.fabricateColor(
                        target = a[0],
                        name = a[1],
                        resource = a[2],
                        argb = a[3].toInt(),
                        config = a[4].takeIf { it != NO_CONFIG },
                    )
                } else {
                    OverlayCore.remove(a[0])
                }
            }.exceptionOrNull()
            emit(if (error == null) "OK $key" else "ERR $key: ${OverlayCore.describe(error).replace('\n', ' ')}")
        }
    }

    private fun emit(line: String) {
        System.out.println(line)
        System.out.flush()
    }
}
