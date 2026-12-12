package com.savsir.honortoolbox.features.backup

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.app
import com.savsir.honortoolbox.core.Change
import com.savsir.honortoolbox.core.ChangeJournal
import com.savsir.honortoolbox.core.Packages
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.data.Debloat
import com.savsir.honortoolbox.data.Tweak
import com.savsir.honortoolbox.str
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.components.Badge
import com.savsir.honortoolbox.ui.components.ConfirmDialog
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.ToolSwitch
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.segmentColors
import com.savsir.honortoolbox.ui.components.segmentShape
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun stateLabel(state: Packages.State): String = when (state) {
    Packages.State.ENABLED -> str(R.string.pkg_state_enabled)
    Packages.State.DISABLED -> str(R.string.pkg_state_disabled)
    Packages.State.UNINSTALLED -> str(R.string.pkg_state_uninstalled)
    Packages.State.MISSING -> str(R.string.pkg_state_missing)
}

/** Human names for journal entries, from the key database, the debloat list and the package labels. */
suspend fun changeTitles(context: Context, changes: List<Change>): Map<String, String> {
    val tweaks = context.app.keyDatabase.load()
    val debloat = Debloat.load(context).associate { it.packageName to it.name }
    return changes.associate { c ->
        c.id to when (c) {
            is Change.Setting ->
                tweaks.firstOrNull { it is Tweak.Setting && it.ref == c.ref }?.title ?: c.ref.key
            is Change.Package ->
                debloat[c.pkg]
                    ?: tweaks.firstOrNull { it is Tweak.Package && it.packageName == c.pkg }?.title
                    ?: Packages.label(context, c.pkg)
                    ?: c.pkg
        }
    }
}

private fun detail(c: Change): String = when (c) {
    is Change.Setting -> "${c.ref}: ${c.original ?: str(R.string.setting_absent)} → ${c.target ?: str(R.string.setting_deleted)}"
    is Change.Package -> "${c.pkg}: ${stateLabel(c.original)} → ${stateLabel(c.target)}"
}

/**
 * Everything the app has changed on this phone: re-apply what a system update or reset undid, undo
 * one or all of it, and export or import a backup with the themes and the user's own keys.
 */
@Composable
fun BackupScreen(nav: Navigator) {
    val context = LocalContext.current
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    val changes by ChangeJournal.changes.collectAsStateWithLifecycle()
    val journalProblem by ChangeJournal.storageProblem.collectAsStateWithLifecycle()
    val lastAutoRun by AutoReapply.lastRun.collectAsStateWithLifecycle()
    var autoReapply by remember { mutableStateOf(AutoReapply.isEnabled(context)) }
    var titles by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var drifted by remember { mutableStateOf<Set<String>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Change?>(null) }
    var confirmUndoAll by remember { mutableStateOf(false) }
    var pendingImport by remember { mutableStateOf<BackupFile?>(null) }

    LaunchedEffect(changes) { titles = changeTitles(context, changes) }
    LaunchedEffect(status, changes, lastAutoRun) {
        drifted = if (status.isReady) ChangeJournal.driftedChanges().map { it.id }.toSet() else null
    }

    fun title(c: Change) = titles[c.id] ?: c.id

    fun runAll(label: String, targets: List<Change>, action: suspend (Change) -> Boolean) {
        busy = true
        scope.launch {
            val ok = targets.count { action(it) }
            messenger.show("$label: $ok / ${targets.size}")
            busy = false
        }
    }

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            runCatching { Backup.write(context, uri) }
                .onSuccess { messenger.show(str(R.string.backup_saved)) }
                .onFailure { messenger.show(str(R.string.backup_save_failed, it.message.orEmpty())) }
        }
    }
    // Turning the option on asks for notifications; it stays on without them, only silent
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun setAutoReapply(on: Boolean) {
        AutoReapply.setEnabled(context, on)
        autoReapply = on
        if (on && !AutoReapply.canNotify(context) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val importDoc = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            runCatching { Backup.read(context, uri) }
                .onSuccess { pendingImport = it }
                .onFailure { messenger.show(str(R.string.backup_read_failed, it.message.orEmpty())) }
        }
    }

    ToolScaffold(needsShizuku = true, title = stringResource(R.string.backup_title), subtitle = stringResource(R.string.backup_subtitle), onBack = nav::back) {
        journalProblem?.let { p -> item { JournalProblemCard(p) } }
        item {
            val reset = drifted?.size ?: 0
            SegmentCard(shape = segmentShape(0, 3)) {
                Text(
                    if (changes.isEmpty()) stringResource(R.string.backup_no_changes) else pluralStringResource(R.plurals.backup_change_count, changes.size, changes.size),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    when {
                        changes.isEmpty() -> stringResource(R.string.backup_empty_body)
                        drifted == null -> stringResource(R.string.backup_start_shizuku_to_check)
                        reset == 0 -> stringResource(R.string.backup_all_applied)
                        else -> pluralStringResource(R.plurals.backup_reset_count, reset, reset)
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        enabled = status.isReady && !busy && reset > 0,
                        onClick = { runAll(str(R.string.reapplied), changes.filter { it.id in drifted.orEmpty() }, ChangeJournal::reapply) },
                        modifier = Modifier.weight(1f),
                    ) { Text(if (reset > 0) stringResource(R.string.reapply_count, reset) else stringResource(R.string.reapply)) }
                    OutlinedButton(
                        enabled = status.isReady && !busy && changes.isNotEmpty(),
                        onClick = { confirmUndoAll = true },
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.backup_undo_all)) }
                }
            }
        }
        item {
            SegmentCard(shape = segmentShape(1, 3)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.auto_reapply_title), style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(R.string.auto_reapply_body),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    ToolSwitch(checked = autoReapply, onCheckedChange = ::setAutoReapply)
                }
                if (autoReapply) {
                    Text(
                        stringResource(R.string.auto_reapply_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
            }
        }
        item {
            SegmentCard(shape = segmentShape(2, 3)) {
                Text(stringResource(R.string.backup_file_title), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.backup_file_body),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FilledTonalButton(onClick = {
                        val date = SimpleDateFormat("yyyyMMdd", Locale.ROOT).format(Date())
                        export.launch(str(R.string.backup_file_name, date))
                    }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.common_export)) }
                    OutlinedButton(
                        onClick = { importDoc.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) },
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.common_import)) }
                }
            }
        }
        if (changes.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.backup_changes_header)) }
            itemsIndexed(changes, key = { _, c -> c.id }) { i, c ->
                SegmentedListItem(
                    onClick = { selected = c },
                    shapes = ListItemDefaults.segmentedShapes(i, changes.size),
                    colors = segmentColors(),
                    supportingContent = {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(detail(c), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                            val cs = MaterialTheme.colorScheme
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                when (drifted?.contains(c.id)) {
                                    true -> Badge(stringResource(R.string.backup_badge_reset), cs.errorContainer, cs.onErrorContainer)
                                    false -> Badge(stringResource(R.string.backup_badge_applied), cs.primaryContainer, cs.onPrimaryContainer)
                                    null -> Unit
                                }
                                Text(
                                    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(c.time)),
                                    style = MaterialTheme.typography.bodySmall, color = cs.outline,
                                )
                            }
                        }
                    },
                ) { Text(title(c)) }
            }
        }
        item {
            InfoText(
                stringResource(R.string.backup_footer)
            )
        }
    }

    selected?.let { c ->
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(title(c)) },
            text = { Text(detail(c)) },
            confirmButton = {
                Column {
                    TextButton(enabled = status.isReady, onClick = {
                        selected = null
                        scope.launch { messenger.show(str(if (ChangeJournal.reapply(c)) R.string.reapplied else R.string.apply_failed)) }
                    }) { Text(stringResource(R.string.reapply)) }
                    TextButton(enabled = status.isReady, onClick = {
                        selected = null
                        scope.launch { messenger.show(str(if (ChangeJournal.undo(c)) R.string.backup_restored else R.string.backup_undo_failed)) }
                    }) { Text(stringResource(R.string.backup_restore_original)) }
                    TextButton(onClick = {
                        selected = null
                        ChangeJournal.forget(c)
                        messenger.show(str(R.string.backup_forgotten))
                    }) { Text(stringResource(R.string.backup_forget)) }
                }
            },
            dismissButton = { TextButton(onClick = { selected = null }) { Text(stringResource(R.string.common_close)) } },
        )
    }

    if (confirmUndoAll) {
        ConfirmDialog(
            title = pluralStringResource(R.plurals.backup_undo_all_title, changes.size, changes.size),
            text = stringResource(R.string.backup_undo_all_body),
            confirm = stringResource(R.string.backup_undo_all),
            destructive = true,
            onConfirm = { runAll(str(R.string.backup_undone), changes, ChangeJournal::undo) },
            onDismiss = { confirmUndoAll = false },
        )
    }

    pendingImport?.let { file ->
        val created = if (file.created > 0) DateFormat.getDateTimeInstance().format(Date(file.created)) else stringResource(R.string.common_unknown)
        val sameDevice = file.device == context.app.device.summary
        AlertDialog(
            onDismissRequest = { pendingImport = null },
            title = { Text(stringResource(R.string.backup_import_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.backup_import_summary,
                        created,
                        file.device.ifBlank { stringResource(R.string.common_unknown) },
                        file.changes.size, file.themes.size, file.userTweaks.size,
                    ) + "\n\n" +
                        (if (sameDevice) "" else stringResource(R.string.backup_import_other_device) + "\n\n") +
                        stringResource(R.string.backup_import_body) +
                        (if (status.isReady) "" else "\n\n" + stringResource(R.string.backup_import_needs_shizuku))
                )
            },
            confirmButton = {
                TextButton(enabled = status.isReady && file.changes.isNotEmpty(), onClick = {
                    pendingImport = null
                    busy = true
                    scope.launch {
                        runCatching { Backup.restore(context, file, applyChanges = true) }
                            .onSuccess { r -> messenger.show(str(R.string.backup_restore_report, r.applied, r.failed, r.skipped, r.themes)) }
                            .onFailure { messenger.show(str(R.string.backup_restore_failed, it.message.orEmpty())) }
                        busy = false
                    }
                }) { Text(stringResource(R.string.common_apply)) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { pendingImport = null }) { Text(stringResource(R.string.common_cancel)) }
                    TextButton(onClick = {
                        pendingImport = null
                        scope.launch {
                            runCatching { Backup.restore(context, file, applyChanges = false) }
                                .onSuccess { r -> messenger.show(str(R.string.backup_saved_only, r.themes, r.userTweaks)) }
                                .onFailure { messenger.show(str(R.string.save_failed, it.message.orEmpty())) }
                        }
                    }) { Text(stringResource(R.string.backup_save_only)) }
                }
            },
        )
    }
}
