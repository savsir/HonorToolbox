package com.savsir.honortoolbox.core

/** The three tables of the Android settings provider. */
enum class SettingsTable(val id: String) {
    SYSTEM("system"),
    SECURE("secure"),
    GLOBAL("global");

    companion object {
        fun of(id: String): SettingsTable =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: SYSTEM
    }
}

/** A key in one table, e.g. `system/SmartModeStatus`. */
data class SettingRef(val table: SettingsTable, val key: String) {
    override fun toString(): String = "${table.id}/$key"
}

/**
 * Reads and writes the settings provider through the `settings` shell command, which can write
 * every table (secure and global included) and non-public keys that MagicOS adds.
 */
object SystemSettings {

    /** Current value, or null when the key does not exist. */
    suspend fun get(ref: SettingRef): String? {
        val r = Shell.run("settings get ${ref.table.id} ${Shell.quote(ref.key)}")
        if (!r.isSuccess) return null
        return r.stdout.takeIf { it.isNotEmpty() && it != "null" }
    }

    suspend fun put(ref: SettingRef, value: String): ShellResult =
        Shell.run("settings put ${ref.table.id} ${Shell.quote(ref.key)} ${Shell.quote(value)}")

    suspend fun delete(ref: SettingRef): ShellResult =
        Shell.run("settings delete ${ref.table.id} ${Shell.quote(ref.key)}")

    /**
     * Writes [value] and reads the key back. Some ROMs accept the write and silently restore the old
     * value, so a successful exit code alone does not mean the setting took.
     */
    suspend fun putVerified(ref: SettingRef, value: String): VerifiedWrite {
        val before = get(ref)
        val write = put(ref, value)
        val after = get(ref)
        return VerifiedWrite(ref, before, value, after, write)
    }

    /** Every key and value of [table]. */
    suspend fun list(table: SettingsTable): Map<String, String> {
        val r = Shell.run("settings list ${table.id}")
        if (!r.isSuccess) return emptyMap()
        return parseList(r.stdout)
    }

    /** All three tables at once, keyed by [SettingRef]. */
    suspend fun snapshot(): Map<SettingRef, String> = buildMap {
        for (table in SettingsTable.entries) {
            list(table).forEach { (k, v) -> put(SettingRef(table, k), v) }
        }
    }

    /** Parses `settings list` output (`key=value` per line; values may contain '='). */
    fun parseList(text: String): Map<String, String> = text.lineSequence()
        .mapNotNull { line ->
            val i = line.indexOf('=')
            if (i <= 0) null else line.substring(0, i).trim() to line.substring(i + 1).trim()
        }
        .toMap()

    /** Finds the tables in which [key] exists. */
    suspend fun locate(key: String): List<SettingsTable> =
        SettingsTable.entries.filter { get(SettingRef(it, key)) != null }
}

data class VerifiedWrite(
    val ref: SettingRef,
    val before: String?,
    val requested: String,
    val after: String?,
    val write: ShellResult,
) {
    val verified: Boolean get() = write.isSuccess && after == requested
}
