package com.savsir.honortoolbox.core

import android.content.Context
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.str
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * One thing the app changed, with what it was before the first change ([original]) and what the
 * user wants it to be ([target]). A setting whose value is null does not exist (deleted).
 */
sealed interface Change {
    /** Unique per target: `setting:system/key` or `package:com.example`. */
    val id: String
    val time: Long

    data class Setting(val ref: SettingRef, val original: String?, val target: String?, override val time: Long) : Change {
        override val id: String get() = idOf(ref)
    }

    data class Package(val pkg: String, val original: Packages.State, val target: Packages.State, override val time: Long) : Change {
        override val id: String get() = idOf(pkg)
    }

    fun toJson(): JSONObject = when (this) {
        is Setting -> JSONObject()
            .put("type", "setting")
            .put("table", ref.table.id)
            .put("key", ref.key)
            .put("original", original ?: JSONObject.NULL)
            .put("target", target ?: JSONObject.NULL)
            .put("time", time)
        is Package -> JSONObject()
            .put("type", "package")
            .put("package", pkg)
            .put("original", original.name)
            .put("target", target.name)
            .put("time", time)
    }

    companion object {
        fun idOf(ref: SettingRef) = "setting:$ref"
        fun idOf(pkg: String) = "package:$pkg"

        fun fromJson(o: JSONObject): Change? = runCatching {
            fun str(name: String) = if (o.isNull(name)) null else o.getString(name)
            when (o.getString("type")) {
                "setting" -> Setting(
                    SettingRef(SettingsTable.of(o.getString("table")), o.getString("key")),
                    str("original"), str("target"), o.optLong("time"),
                )
                "package" -> Package(
                    o.getString("package"),
                    Packages.State.valueOf(o.getString("original")),
                    Packages.State.valueOf(o.getString("target")),
                    o.optLong("time"),
                )
                else -> null
            }
        }.getOrNull()
    }
}

/**
 * Every settings write and package change the app makes, kept in a file so it can be re-applied
 * after a system update or reset, undone all at once, or exported as a backup.
 *
 * [SystemSettings] and [Packages] report here, so every screen is covered without extra work. A
 * change back to the original value removes the entry: the journal only holds real differences.
 */
object ChangeJournal {

    private lateinit var file: File
    private lateinit var appContext: Context
    private val lock = Any()
    private val _changes = MutableStateFlow<List<Change>>(emptyList())

    /** Newest first. */
    val changes: StateFlow<List<Change>> = _changes.asStateFlow()

    private var readProblem: String? = null
    private var writeProblem: String? = null
    private val _storageProblem = MutableStateFlow<String?>(null)

    /** Why the journal file could not be read or saved, for the UI; null when all is well. */
    val storageProblem: StateFlow<String?> = _storageProblem.asStateFlow()

    fun init(context: Context) {
        appContext = context.applicationContext
        file = File(appContext.filesDir, "changes.json")
        _changes.value = read()
    }

    /** Hides a read problem the user has seen; a failing save stays until a save succeeds. */
    fun dismissStorageProblem() = synchronized(lock) {
        readProblem = null
        publishProblem()
    }

    private fun publishProblem() {
        _storageProblem.value = writeProblem ?: readProblem
    }

    private val ready get() = ::file.isInitialized

    fun isTracked(ref: SettingRef): Boolean = _changes.value.any { it.id == Change.idOf(ref) }

    /** Records that [ref] now holds [value] (null: deleted); [before] is used only for the first change. */
    fun recordSetting(ref: SettingRef, before: String?, value: String?) {
        if (!ready) return
        update { list -> mergeSetting(list, ref, before, value, System.currentTimeMillis()) }
    }

    /**
     * [list] after [ref] was set to [value]. The first change keeps [before] as the original; a
     * change back to the original drops the entry. The entry moves to the front (newest first).
     */
    internal fun mergeSetting(list: List<Change>, ref: SettingRef, before: String?, value: String?, now: Long): List<Change> {
        val old = list.firstOrNull { it.id == Change.idOf(ref) } as Change.Setting?
        val original = if (old != null) old.original else before
        val rest = list.filter { it.id != Change.idOf(ref) }
        return if (value == original) rest else listOf(Change.Setting(ref, original, value, now)) + rest
    }

    /** The state of [pkg] to remember as original if this is its first change; read before the command runs. */
    fun packageBefore(pkg: String): Packages.State? =
        if (!ready) null else Packages.state(appContext, pkg)

    fun recordPackage(pkg: String, before: Packages.State?, target: Packages.State) {
        if (!ready || before == null) return
        update { list -> mergePackage(list, pkg, before, target, System.currentTimeMillis()) }
    }

    /** Like [mergeSetting], for a package state. */
    internal fun mergePackage(list: List<Change>, pkg: String, before: Packages.State, target: Packages.State, now: Long): List<Change> {
        val old = list.firstOrNull { it.id == Change.idOf(pkg) } as Change.Package?
        val original = old?.original ?: before
        val rest = list.filter { it.id != Change.idOf(pkg) }
        return if (target == original) rest else listOf(Change.Package(pkg, original, target, now)) + rest
    }

    /** Drops [change] from the journal without touching the phone. */
    fun forget(change: Change) = update { list -> list.filter { it.id != change.id } }

    fun clear() = update { emptyList() }

    /* ---------- Phone state ---------- */

    /** What [change] looks like on the phone right now. */
    suspend fun current(change: Change): String? = when (change) {
        is Change.Setting -> SystemSettings.get(change.ref)
        is Change.Package -> Packages.state(appContext, change.pkg).name
    }

    /** True when the phone no longer holds the target, e.g. after a system update. */
    suspend fun drifted(change: Change): Boolean = when (change) {
        is Change.Setting -> SystemSettings.get(change.ref) != change.target
        is Change.Package -> {
            val state = Packages.state(appContext, change.pkg)
            state != Packages.State.MISSING && state != change.target
        }
    }

    suspend fun driftedChanges(): List<Change> = _changes.value.filter { drifted(it) }

    /** Puts the target back on the phone. */
    suspend fun reapply(change: Change): Boolean = when (change) {
        is Change.Setting -> applySetting(change.ref, change.target)
        is Change.Package -> applyPackage(change.pkg, change.target)
    }

    /** Returns the phone to the original; the entry leaves the journal on success. */
    suspend fun undo(change: Change): Boolean {
        val ok = when (change) {
            is Change.Setting -> applySetting(change.ref, change.original)
            is Change.Package -> applyPackage(change.pkg, change.original)
        }
        // The write above normally removes the entry; make sure it goes even if the value was already there
        if (ok) forget(change)
        return ok
    }

    private suspend fun applySetting(ref: SettingRef, value: String?): Boolean =
        if (value == null) SystemSettings.delete(ref).isSuccess
        else SystemSettings.putVerified(ref, value).verified

    /** Brings [pkg] to [target], restoring it first when it was removed for the user. */
    suspend fun applyPackage(pkg: String, target: Packages.State): Boolean {
        val now = Packages.state(appContext, pkg)
        if (now == Packages.State.MISSING) return false
        if (now == target) return true
        return when (target) {
            Packages.State.ENABLED -> {
                if (now == Packages.State.UNINSTALLED && !Packages.restore(pkg).isSuccess) return false
                Packages.state(appContext, pkg) == Packages.State.ENABLED || Packages.enable(pkg).isSuccess
            }
            Packages.State.DISABLED -> {
                if (now == Packages.State.UNINSTALLED && !Packages.restore(pkg).isSuccess) return false
                Packages.disable(pkg).isSuccess
            }
            Packages.State.UNINSTALLED -> Packages.uninstallForUser(pkg).isSuccess
            Packages.State.MISSING -> false
        }
    }

    /* ---------- Storage ---------- */

    private fun update(transform: (List<Change>) -> List<Change>) {
        if (!ready) return
        synchronized(lock) {
            val next = transform(_changes.value)
            _changes.value = next
            writeProblem = runCatching { SafeFile.write(file, toJson(next).toString()) }
                .exceptionOrNull()
                ?.let { str(R.string.journal_save_failed, it.message ?: it.javaClass.simpleName) }
            publishProblem()
        }
    }

    /**
     * Loads the journal. A file that cannot be parsed is moved aside rather than dropped, so the
     * next save does not overwrite the only copy of the original values.
     */
    private fun read(): List<Change> {
        val text = try {
            SafeFile.read(file) ?: return emptyList()
        } catch (e: Exception) {
            readProblem = str(R.string.journal_read_failed, e.message ?: e.javaClass.simpleName)
            publishProblem()
            return emptyList()
        }
        return try {
            fromJson(JSONArray(text))
        } catch (e: Exception) {
            val aside = File(file.parentFile, "changes.corrupt-${System.currentTimeMillis()}.json")
            val kept = runCatching { SafeFile.write(aside, text) }.isSuccess
            readProblem = if (kept) {
                str(R.string.journal_corrupt_kept, aside.name)
            } else {
                str(R.string.journal_corrupt)
            }
            publishProblem()
            emptyList()
        }
    }

    fun toJson(list: List<Change>): JSONArray = JSONArray().apply { list.forEach { put(it.toJson()) } }

    fun fromJson(array: JSONArray): List<Change> =
        (0 until array.length()).mapNotNull { array.optJSONObject(it)?.let(Change::fromJson) }
}
