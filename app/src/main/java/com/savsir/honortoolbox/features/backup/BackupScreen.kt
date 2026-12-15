package com.savsir.honortoolbox.features.backup

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material.icons.rounded.SyncProblem
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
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
import com.savsir.honortoolbox.ui.components.ExpressiveSheet
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.ShapedIcon
import com.savsir.honortoolbox.ui.components.ShowMessages
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.ToolSwitch
import com.savsir.honortoolbox.ui.components.segmentColors
import com.savsir.honortoolbox.ui.components.segmentShape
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
    val vm: BackupViewModel = viewModel()
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    val changes by ChangeJournal.changes.collectAsStateWithLifecycle()
    val journalProblem by ChangeJournal.storageProblem.collectAsStateWithLifecycle()
    var autoReapply by remember { mutableStateOf(AutoReapply.isEnabled(context)) }
    var selected by remember { mutableStateOf<Change?>(null) }
    var confirmUndoAll by remember { mutableStateOf(false) }
    val drifted = vm.drifted
    val busy = vm.busy
    ShowMessages(vm.messages)

    fun title(c: Change) = vm.title(c)

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) vm.exportTo(uri)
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
        if (uri != null) vm.importFrom(uri)
    }

    ToolScaffold(needsShizuku = true, title = stringResource(R.string.backup_title), subtitle = stringResource(R.string.backup_subtitle), onBack = nav::back) {
        journalProblem?.let { p -> item { JournalProblemCard(p) } }
        item {
            val reset = drifted?.size ?: 0
            val cs = MaterialTheme.colorScheme
            val hasDrift = reset > 0
            val allGood = changes.isNotEmpty() && drifted != null && reset == 0
            val statusIcon = when {
                hasDrift -> Icons.Rounded.SyncProblem
                allGood -> Icons.Rounded.CheckCircle
                else -> Icons.Rounded.SettingsBackupRestore
            }
            val iconPolygon = if (hasDrift) MaterialShapes.SoftBurst else MaterialShapes.Cookie9Sided
            val iconBg = when {
                hasDrift -> cs.tertiaryContainer
                allGood -> cs.primaryContainer
                else -> cs.secondaryContainer
            }
            val iconFg = when {
                hasDrift -> cs.onTertiaryContainer
                allGood -> cs.onPrimaryContainer
                else -> cs.onSecondaryContainer
            }
            SegmentCard(shape = segmentShape(0, 3)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ShapedIcon(
                        icon = statusIcon,
                        polygon = iconPolygon,
                        container = iconBg,
                        content = iconFg,
                        size = 44.dp,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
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
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        enabled = status.isReady && !busy && reset > 0,
                        onClick = vm::reapplyReset,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.weight(1f),
                    ) { Text(if (reset > 0) stringResource(R.string.reapply_count, reset) else stringResource(R.string.reapply)) }
                    OutlinedButton(
                        enabled = status.isReady && !busy && changes.isNotEmpty(),
                        onClick = { confirmUndoAll = true },
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.backup_undo_all)) }
                }
            }
        }
        item {
            SegmentedListItem(
                onClick = { setAutoReapply(!autoReapply) },
                shapes = ListItemDefaults.segmentedShapes(1, 3),
                colors = segmentColors(),
                leadingContent = { ShapedIcon(Icons.Rounded.Autorenew, polygon = MaterialShapes.Cookie6Sided) },
                trailingContent = { ToolSwitch(checked = autoReapply, onCheckedChange = ::setAutoReapply) },
                supportingContent = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.auto_reapply_body))
                        if (autoReapply) {
                            Text(
                                stringResource(R.string.auto_reapply_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.outline,
                            )
                        }
                    }
                },
            ) {
                Text(stringResource(R.string.auto_reapply_title))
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
                    FilledTonalButton(
                        onClick = {
                            val date = SimpleDateFormat("yyyyMMdd", Locale.ROOT).format(Date())
                            export.launch(str(R.string.backup_file_name, date))
                        },
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.common_export)) }
                    OutlinedButton(
                        onClick = { importDoc.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) },
                        shapes = ButtonDefaults.shapes(),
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
        val cs = MaterialTheme.colorScheme
        val sheetColors = ListItemDefaults.segmentedColors(containerColor = cs.surfaceContainerHigh)
        ExpressiveSheet(
            onDismiss = { selected = null },
            title = title(c),
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = cs.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    detail(c),
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    modifier = Modifier.padding(14.dp),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SegmentedListItem(
                    enabled = status.isReady && !busy,
                    onClick = {
                        selected = null
                        vm.reapply(c)
                    },
                    shapes = ListItemDefaults.segmentedShapes(0, 3),
                    colors = sheetColors,
                    leadingContent = { Icon(Icons.Rounded.Replay, contentDescription = null) },
                ) { Text(stringResource(R.string.reapply)) }
                SegmentedListItem(
                    enabled = status.isReady && !busy,
                    onClick = {
                        selected = null
                        vm.undo(c)
                    },
                    shapes = ListItemDefaults.segmentedShapes(1, 3),
                    colors = sheetColors,
                    leadingContent = { Icon(Icons.Rounded.Restore, contentDescription = null) },
                ) { Text(stringResource(R.string.backup_restore_original)) }
                SegmentedListItem(
                    onClick = {
                        selected = null
                        vm.forget(c)
                    },
                    shapes = ListItemDefaults.segmentedShapes(2, 3),
                    colors = sheetColors,
                    leadingContent = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
                ) { Text(stringResource(R.string.backup_forget)) }
            }
        }
    }

    if (confirmUndoAll) {
        ConfirmDialog(
            title = pluralStringResource(R.plurals.backup_undo_all_title, changes.size, changes.size),
            text = stringResource(R.string.backup_undo_all_body),
            confirm = stringResource(R.string.backup_undo_all),
            destructive = true,
            onConfirm = vm::undoAll,
            onDismiss = { confirmUndoAll = false },
        )
    }

    vm.pendingImport?.let { file ->
        val created = if (file.created > 0) DateFormat.getDateTimeInstance().format(Date(file.created)) else stringResource(R.string.common_unknown)
        val sameDevice = file.device == context.app.device.summary
        AlertDialog(
            onDismissRequest = vm::dismissImport,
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
                TextButton(enabled = status.isReady && !busy && file.changes.isNotEmpty(), onClick = {
                    vm.restoreImport(applyChanges = true)
                }) { Text(stringResource(R.string.common_apply)) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = vm::dismissImport) { Text(stringResource(R.string.common_cancel)) }
                    TextButton(enabled = !busy, onClick = {
                        vm.restoreImport(applyChanges = false)
                    }) { Text(stringResource(R.string.backup_save_only)) }
                }
            },
        )
    }
}
