package com.savsir.honortoolbox.features.backup

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.savsir.honortoolbox.HonorToolboxApp
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.Change
import com.savsir.honortoolbox.core.ChangeJournal
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.str
import com.savsir.honortoolbox.ui.components.UiMessages
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** State and work of the backup screen; re-apply, undo and restore keep running on rotation. */
class BackupViewModel : ViewModel() {

    private val app = HonorToolboxApp.instance
    val messages = UiMessages()

    /** Human names of the journal entries. */
    var titles by mutableStateOf<Map<String, String>>(emptyMap())
        private set
    /** Ids of the changes the system has reset; null while Shizuku is not ready to check. */
    var drifted by mutableStateOf<Set<String>?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    /** A backup file read from disk, waiting for the user to choose what to restore. */
    var pendingImport by mutableStateOf<BackupFile?>(null)
        private set

    /** Bumped after every action, so the reset check runs again. */
    private val recheck = MutableStateFlow(0)

    init {
        viewModelScope.launch {
            ChangeJournal.changes.collectLatest { titles = changeTitles(app, it) }
        }
        viewModelScope.launch {
            combine(ShizukuManager.status, ChangeJournal.changes, AutoReapply.lastRun, recheck) { status, _, _, _ -> status }
                .collectLatest { status ->
                    drifted = if (status.isReady) ChangeJournal.driftedChanges().map { it.id }.toSet() else null
                }
        }
    }

    fun title(c: Change) = titles[c.id] ?: c.id

    private fun work(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            try {
                block()
            } finally {
                busy = false
                recheck.value++
            }
        }
    }

    private fun runAll(label: String, targets: List<Change>, action: suspend (Change) -> Boolean) = work {
        val ok = targets.count { action(it) }
        messages.send("$label: $ok / ${targets.size}")
    }

    fun reapplyReset() {
        val ids = drifted.orEmpty()
        runAll(str(R.string.reapplied), ChangeJournal.changes.value.filter { it.id in ids }, ChangeJournal::reapply)
    }

    fun undoAll() = runAll(str(R.string.backup_undone), ChangeJournal.changes.value, ChangeJournal::undo)

    fun reapply(c: Change) = work {
        messages.send(str(if (ChangeJournal.reapply(c)) R.string.reapplied else R.string.apply_failed))
    }

    fun undo(c: Change) = work {
        messages.send(str(if (ChangeJournal.undo(c)) R.string.backup_restored else R.string.backup_undo_failed))
    }

    fun forget(c: Change) {
        ChangeJournal.forget(c)
        messages.send(str(R.string.backup_forgotten))
    }

    fun exportTo(uri: Uri) {
        viewModelScope.launch {
            runCatching { Backup.write(app, uri) }
                .onSuccess { messages.send(str(R.string.backup_saved)) }
                .onFailure { messages.send(str(R.string.backup_save_failed, it.message.orEmpty())) }
        }
    }

    fun importFrom(uri: Uri) {
        viewModelScope.launch {
            runCatching { Backup.read(app, uri) }
                .onSuccess { pendingImport = it }
                .onFailure { messages.send(str(R.string.backup_read_failed, it.message.orEmpty())) }
        }
    }

    fun dismissImport() {
        pendingImport = null
    }

    /** Restores the pending file: themes and own keys always, the phone changes when [applyChanges]. */
    fun restoreImport(applyChanges: Boolean) {
        val file = pendingImport ?: return
        pendingImport = null
        work {
            runCatching { Backup.restore(app, file, applyChanges) }
                .onSuccess { r ->
                    messages.send(
                        if (applyChanges) str(R.string.backup_restore_report, r.applied, r.failed, r.skipped, r.themes)
                        else str(R.string.backup_saved_only, r.themes, r.userTweaks)
                    )
                }
                .onFailure {
                    messages.send(str(if (applyChanges) R.string.backup_restore_failed else R.string.save_failed, it.message.orEmpty()))
                }
        }
    }
}
