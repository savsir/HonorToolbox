package com.savsir.honortoolbox.features.notiflight

import com.savsir.honortoolbox.core.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A notification category of an app, as the user sees it in the system settings. */
data class AppChannel(val id: String, val name: String, val importance: Int) {
    /** Turned off in the system settings. */
    val blocked: Boolean get() = importance <= 0
    val sounding: Boolean get() = importance >= LightApps.SOUNDING
}

/** The categories of all apps. An app may only ask for its own, the shell's dump has them all. */
internal object NotificationChannels {

    private val APP = Regex("""^\s*AppSettings: (\S+) \(\d+\)""")
    private const val CHANNEL = "NotificationChannel{mId="
    private val FIELDS = Regex(
        """NotificationChannel\{mId='(.*?)', mName=(.*?), mDescription=.*?, mImportance=(-?\d+),.*?\bmDeleted=(true|false)""",
        RegexOption.DOT_MATCHES_ALL,
    )

    /** By package. Read as a stream: the dump is too large for one Binder call. */
    suspend fun load(): Map<String, List<AppChannel>> = withContext(Dispatchers.IO) {
        val process = Shell.startProcess("dumpsys notification --noredact 2>/dev/null")
        try {
            process.inputStream.bufferedReader().useLines(::parse)
        } finally {
            process.destroy()
        }
    }

    fun parse(dump: Sequence<String>): Map<String, List<AppChannel>> {
        val apps = linkedMapOf<String, LinkedHashMap<String, AppChannel>>()
        var pkg: String? = null
        // A description may have line breaks, which spread the category over several lines
        var open: StringBuilder? = null
        for (line in dump) {
            val app = APP.find(line)
            when {
                app != null -> {
                    pkg = app.groupValues[1]
                    open = null
                }
                line.trimStart().startsWith(CHANNEL) -> open = StringBuilder(line)
                else -> open?.append('\n')?.append(line)
            }
            val text = open ?: continue
            if ("mDeleted=" !in line) continue
            open = null
            val (id, name, importance, deleted) = FIELDS.find(text)?.destructured ?: continue
            // The same app in another profile has the same categories, mostly
            if (pkg != null && deleted == "false") {
                apps.getOrPut(pkg) { linkedMapOf() }.putIfAbsent(id, AppChannel(id, name.ifBlank { id }, importance.toInt()))
            }
        }
        return apps.mapValues { it.value.values.toList() }
    }
}
