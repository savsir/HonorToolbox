package com.savsir.honortoolbox.features.backup

import android.content.Context
import android.net.Uri
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.app
import com.savsir.honortoolbox.core.Change
import com.savsir.honortoolbox.core.ChangeJournal
import com.savsir.honortoolbox.core.Packages
import com.savsir.honortoolbox.data.Debloat
import com.savsir.honortoolbox.data.KeyDatabase
import com.savsir.honortoolbox.data.Tweak
import com.savsir.honortoolbox.features.theme.ThemeSpec
import com.savsir.honortoolbox.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** The contents of a backup file. */
data class BackupFile(
    val created: Long,
    val device: String,
    val changes: List<Change>,
    val themes: List<ThemeSpec>,
    val userTweaks: List<Tweak>,
)

/** The changes of a backup to apply, oldest first, and how many were left out. */
data class RestorePlan(val toApply: List<Change>, val skipped: Int)

data class RestoreReport(val applied: Int, val failed: Int, val skipped: Int, val themes: Int, val userTweaks: Int)

/**
 * Backup files (JSON): the change journal, the saved themes and the user's own keys. Restoring
 * applies every change through [ChangeJournal], so the originals on this phone are recorded anew.
 */
object Backup {

    private const val FORMAT = "honortoolbox-backup"
    private const val VERSION = 1
    private const val MAX_SIZE = 2 * 1024 * 1024

    suspend fun write(context: Context, uri: Uri) = withContext(Dispatchers.IO) {
        val app = context.app
        val json = JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
            .put("created", System.currentTimeMillis())
            .put("device", app.device.summary)
            .put("changes", ChangeJournal.toJson(ChangeJournal.changes.value))
            .put("themes", JSONArray().apply { app.themes.list().forEach { put(JSONObject(it.toJson())) } })
            .put("userTweaks", JSONObject(KeyDatabase.serialize(app.keyDatabase.userTweaks())))
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(json.toString(2).toByteArray()) }
            ?: error(str(R.string.file_open_failed))
    }

    suspend fun read(context: Context, uri: Uri): BackupFile = withContext(Dispatchers.IO) {
        val text = context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
            ?: error(str(R.string.file_read_failed))
        require(text.length < MAX_SIZE) { str(R.string.file_too_large) }
        parse(text)
    }

    fun parse(text: String): BackupFile {
        val o = JSONObject(text)
        require(o.optString("format") == FORMAT) { str(R.string.backup_not_ours) }
        require(o.optInt("version") <= VERSION) { str(R.string.backup_too_new) }
        val themes = o.optJSONArray("themes") ?: JSONArray()
        return BackupFile(
            created = o.optLong("created"),
            device = o.optString("device"),
            changes = ChangeJournal.fromJson(o.optJSONArray("changes") ?: JSONArray()),
            themes = (0 until themes.length()).mapNotNull { i ->
                themes.optJSONObject(i)?.let { runCatching { ThemeSpec.fromJson(it.toString()) }.getOrNull() }
            },
            userTweaks = o.optJSONObject("userTweaks")?.let { runCatching { KeyDatabase.parse(it.toString()) }.getOrNull() }.orEmpty(),
        )
    }

    /**
     * Which of [changes] to apply: packages in [protected] or [missing] on this phone are skipped,
     * whatever the file says. Oldest first, so a later change to the same target wins.
     */
    fun plan(changes: List<Change>, protected: Set<String>, missing: (String) -> Boolean): RestorePlan {
        val (skip, apply) = changes.sortedBy { it.time }.partition {
            it is Change.Package && (it.pkg in protected || missing(it.pkg))
        }
        return RestorePlan(apply, skip.size)
    }

    /**
     * Saves the themes and keys of [file] and, with [applyChanges], brings the phone to every target
     * in it. Packages the app protects are never touched, whatever the file says, and packages this
     * phone does not have are skipped.
     */
    suspend fun restore(context: Context, file: BackupFile, applyChanges: Boolean): RestoreReport {
        val app = context.app
        file.themes.forEach { app.themes.save(it) }
        val known = app.keyDatabase.userTweaks().map { it.id }.toSet()
        val newTweaks = file.userTweaks.filter { it.id !in known }
        app.keyDatabase.addUserTweaks(newTweaks)

        var applied = 0
        var failed = 0
        var skipped = 0
        if (applyChanges) {
            val plan = plan(file.changes, Debloat.protectedPackages(context)) { pkg ->
                Packages.state(context, pkg) == Packages.State.MISSING
            }
            skipped = plan.skipped
            for (change in plan.toApply) {
                if (ChangeJournal.reapply(change)) applied++ else failed++
            }
        }
        return RestoreReport(applied, failed, skipped, file.themes.size, newTweaks.size)
    }
}
