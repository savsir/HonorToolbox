package com.savsir.honortoolbox.features.debloat

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ImportExport
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.savsir.honortoolbox.core.Packages
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.data.DebloatItem
import com.savsir.honortoolbox.data.Risk
import com.savsir.honortoolbox.str
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.Screen
import com.savsir.honortoolbox.ui.components.Badge
import com.savsir.honortoolbox.ui.components.ConfirmDialog
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.LoadingBlock
import com.savsir.honortoolbox.ui.components.RiskBadge
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.ShowMessages
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.ToolSwitch
import com.savsir.honortoolbox.ui.components.WarningCard
import com.savsir.honortoolbox.ui.components.segmentColors

/** "Kapatılırsa:" and the list of what breaks, followed by a blank line; empty when nothing is known. */
private fun breaksText(entry: com.savsir.honortoolbox.data.DebloatEntry) =
    if (entry.breaks.isEmpty()) "" else str(R.string.debloat_breaks) + "\n" + entry.breaks.joinToString("\n") { "• $it" } + "\n\n"

/**
 * Debloat for Honor packages, grouped as safe, medium and risky. Critical packages (system UI,
 * framework, launcher, keyboard...) are listed but locked. A filter narrows the list to China-only
 * apps; it starts on when the phone runs a China ROM.
 */
@Composable
fun DebloatScreen(nav: Navigator) {
    val vm: DebloatViewModel = viewModel()
    val device = LocalContext.current.app.device
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<DebloatItem?>(null) }
    var pendingRisky by remember { mutableStateOf<Pair<DebloatItem, PkgAction>?>(null) }
    var batch by remember { mutableStateOf(false) }
    ShowMessages(vm.messages)

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) vm.exportTo(uri)
    }
    val importDoc = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importFrom(uri)
    }

    fun request(item: DebloatItem, action: PkgAction) {
        if (item.protected) return
        val destructive = action == PkgAction.DISABLE || action == PkgAction.UNINSTALL
        val warn = item.entry.risk != Risk.SAFE || item.entry.breaks.isNotEmpty()
        if (destructive && warn) pendingRisky = item to action else vm.perform(item, action)
    }

    val ready = status.isReady && !vm.busy
    ToolScaffold(
        needsShizuku = true,
        title = stringResource(R.string.debloat_title),
        subtitle = stringResource(R.string.debloat_subtitle),
        onBack = nav::back,
        actions = {
            Box {
                var menuOpen by remember { mutableStateOf(false) }
                IconButton(onClick = { menuOpen = true }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.ImportExport, contentDescription = stringResource(R.string.debloat_list_menu))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.debloat_export_list)) },
                        leadingIcon = { Icon(Icons.Rounded.Upload, contentDescription = null) },
                        onClick = { menuOpen = false; export.launch("honortoolbox-debloat-${device.model}.json") },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.debloat_import_list)) },
                        enabled = ready,
                        leadingIcon = { Icon(Icons.Rounded.Download, contentDescription = null) },
                        onClick = { menuOpen = false; importDoc.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                    )
                }
            }
        },
    ) {
        item {
            WarningCard(
                stringResource(R.string.debloat_warning_title),
                stringResource(R.string.debloat_warning_body),
            )
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedTextField(
                    value = vm.query, onValueChange = { vm.query = it }, singleLine = true, shape = CircleShape,
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    placeholder = { Text(stringResource(R.string.debloat_search)) }, modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Risk.entries.forEach { r ->
                        FilterChip(selected = r in vm.risks, onClick = { vm.risks = if (r in vm.risks) vm.risks - r else vm.risks + r }, label = { Text(r.label) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = vm.chinaOnly, onClick = { vm.chinaOnly = !vm.chinaOnly }, label = { Text(stringResource(R.string.debloat_china_only)) })
                    FilterChip(selected = vm.includeUnknown, onClick = { vm.showUnknown(!vm.includeUnknown) }, label = { Text(stringResource(R.string.debloat_include_unknown)) })
                }
            }
        }
        val all = vm.items
        if (all == null) {
            item { LoadingBlock() }
            return@ToolScaffold
        }
        if (vm.chinaOnly) {
            item {
                SegmentCard {
                    Text(
                        if (device.isChinaRom) stringResource(R.string.debloat_china_rom)
                        else stringResource(R.string.debloat_china_filter),
                    )
                    Text(
                        stringResource(R.string.debloat_china_network_hint),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(onClick = { nav.go(Screen.NETWORK) }) { Text(stringResource(R.string.debloat_network_settings)) }
                }
            }
        }
        val query = vm.query
        val shown = all.filter { it.entry.risk in vm.risks }
            .filter { !vm.chinaOnly || it.entry.china }
            .filter { query.isBlank() || it.entry.name.contains(query, true) || it.entry.packageName.contains(query, true) }
        val safeEnabled = all.filter(::batchSafe)
        if (safeEnabled.isNotEmpty()) {
            item {
                Button(onClick = { batch = true }, enabled = ready, modifier = Modifier.fillMaxWidth()) {
                    Text(pluralStringResource(R.plurals.debloat_disable_safe, safeEnabled.size, safeEnabled.size))
                }
            }
        }
        item { SectionHeader(pluralStringResource(R.plurals.debloat_count, shown.size, shown.size)) }
        if (shown.isEmpty()) item { InfoText(stringResource(R.string.debloat_no_match)) }
        itemsIndexed(shown, key = { _, it -> it.entry.packageName }) { i, it ->
            val on = it.state == Packages.State.ENABLED
            SegmentedListItem(
                onClick = { if (!it.protected) selected = it },
                shapes = ListItemDefaults.segmentedShapes(i, shown.size),
                colors = segmentColors(),
                supportingContent = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (it.entry.description.isNotBlank()) Text(it.entry.description)
                        Text(it.entry.packageName, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            RiskBadge(it.entry.risk)
                            val cs = MaterialTheme.colorScheme
                            when (it.state) {
                                Packages.State.DISABLED -> Badge(stringResource(R.string.common_off), cs.surfaceContainerHighest, cs.onSurfaceVariant)
                                Packages.State.UNINSTALLED -> Badge(stringResource(R.string.debloat_badge_removed), cs.surfaceContainerHighest, cs.onSurfaceVariant)
                                else -> Unit
                            }
                            if (it.protected) Badge(stringResource(R.string.debloat_badge_locked), cs.errorContainer, cs.onErrorContainer)
                            if (it.entry.breaks.isNotEmpty()) Badge(stringResource(R.string.debloat_badge_dependency), cs.tertiaryContainer, cs.onTertiaryContainer)
                        }
                    }
                },
                trailingContent = {
                    if (it.protected) {
                        Icon(Icons.Rounded.Lock, contentDescription = stringResource(R.string.debloat_protected))
                    } else if (it.state != Packages.State.UNINSTALLED) {
                        ToolSwitch(checked = on, enabled = ready) { v ->
                            request(it, if (v) PkgAction.ENABLE else PkgAction.DISABLE)
                        }
                    }
                },
            ) { Text(it.entry.name) }
        }
    }

    selected?.let { item ->
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(item.entry.name) },
            text = { Text(("${item.entry.description}\n\n" + breaksText(item.entry) + item.entry.packageName).trim()) },
            confirmButton = {
                Column {
                    PkgAction.entries.filter { a ->
                        when (a) {
                            PkgAction.DISABLE -> item.state == Packages.State.ENABLED
                            PkgAction.ENABLE -> item.state == Packages.State.DISABLED
                            PkgAction.UNINSTALL -> item.state != Packages.State.UNINSTALLED
                            PkgAction.RESTORE -> item.state == Packages.State.UNINSTALLED
                        }
                    }.forEach { a ->
                        TextButton(enabled = ready, onClick = { selected = null; request(item, a) }) { Text(a.label) }
                    }
                }
            },
            dismissButton = { TextButton(onClick = { selected = null }) { Text(stringResource(R.string.common_close)) } },
        )
    }
    pendingRisky?.let { (item, action) ->
        ConfirmDialog(
            title = "${item.entry.risk.label}: ${item.entry.name}",
            text = "${item.entry.description}\n\n" + breaksText(item.entry) +
                stringResource(R.string.debloat_confirm_body),
            confirm = action.label,
            destructive = true,
            onConfirm = { vm.perform(item, action) },
            onDismiss = { pendingRisky = null },
        )
    }
    if (batch) {
        val targets = vm.items.orEmpty().filter(::batchSafe)
        ConfirmDialog(
            title = pluralStringResource(R.plurals.debloat_batch_title, targets.size, targets.size),
            text = targets.joinToString("\n") { "• ${it.entry.name}" },
            confirm = stringResource(R.string.pkg_action_disable),
            onConfirm = vm::disableSafe,
            onDismiss = { batch = false },
        )
    }
    vm.pendingPreset?.let { p ->
        ConfirmDialog(
            title = pluralStringResource(R.plurals.debloat_import_title, p.changes.size, p.changes.size),
            text = (p.preset.model?.let { stringResource(R.string.debloat_import_from, it) + "\n\n" } ?: "") +
                p.changes.joinToString("\n") { (item, state) ->
                    "• ${item.entry.name}: " + if (state == Packages.State.UNINSTALLED) PkgAction.UNINSTALL.label.lowercase() else PkgAction.DISABLE.label.lowercase()
                } + "\n\n" + stringResource(R.string.debloat_import_body),
            confirm = stringResource(R.string.common_apply),
            destructive = true,
            onConfirm = vm::applyPreset,
            onDismiss = vm::dismissPreset,
        )
    }
}
