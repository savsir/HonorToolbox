package com.savsir.honortoolbox.features.notiflight

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.ui.components.ExpressiveSheet
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.PlaceholderSwatch
import com.savsir.honortoolbox.ui.components.SearchField
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.segmentColors

/** The apps that are not chosen yet. A tap adds one, another tap takes it back. */
@Composable
internal fun AddAppsScreen(
    vm: NotificationLightViewModel,
    apps: List<NotifyingApp>,
    onOpen: (NotifyingApp) -> Unit,
    onBack: () -> Unit,
) {
    // The ones added here stay in their place
    val before = remember { vm.chosen.keys }
    ToolScaffold(
        title = stringResource(R.string.notif_light_add),
        subtitle = stringResource(R.string.notif_light_add_note),
        onBack = onBack,
    ) {
        item(key = "search") { SearchField(vm.query) { vm.query = it } }
        item(key = "filter") {
            FilterChip(
                selected = vm.showBackground,
                onClick = { vm.showBackground = !vm.showBackground },
                label = { Text(stringResource(R.string.notif_light_show_system)) },
            )
        }
        val query = vm.query.trim()
        val found = apps.filter {
            it.packageName !in before && (vm.showBackground || !it.background) &&
                (query.isEmpty() || it.label.contains(query, true) || it.packageName.contains(query, true))
        }
        if (found.isEmpty()) item(key = "no-match") { InfoText(stringResource(R.string.debloat_no_match)) }
        itemsIndexed(found, key = { _, app -> app.packageName }) { i, app ->
            val added = app.packageName in vm.chosen
            AppRow(
                vm, app, i, found.size,
                onClick = {
                    when {
                        added -> vm.remove(app)
                        app.channels.any { it.sounding } -> vm.add(app)
                        // All of them are silent, so they have to be chosen one by one
                        else -> onOpen(app)
                    }
                },
            ) {
                Icon(
                    if (added) Icons.Rounded.Check else Icons.Rounded.Add,
                    contentDescription = stringResource(if (added) R.string.common_remove else R.string.common_add),
                    tint = if (added) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item(key = "apps-note") { InfoText(stringResource(R.string.notif_light_apps_note)) }
    }
}

/** Row [index] of [count] with [app] and what is chosen of it. */
@Composable
internal fun AppRow(
    vm: NotificationLightViewModel,
    app: NotifyingApp,
    index: Int,
    count: Int,
    onClick: () -> Unit,
    trailing: @Composable () -> Unit,
) {
    val ids = vm.chosen[app.packageName]
    SegmentedListItem(
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(index, count),
        colors = segmentColors(),
        leadingContent = { AppIcon(vm, app.packageName) },
        trailingContent = trailing,
        supportingContent = {
            Text(
                when {
                    ids == null -> pluralStringResource(R.plurals.notif_light_channels, app.channels.size, app.channels.size)
                    ids.isEmpty() -> stringResource(R.string.notif_light_all)
                    else -> app.channels.filter { it.id in ids }.joinToString { it.name }
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
    ) { Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

@Composable
private fun AppIcon(vm: NotificationLightViewModel, pkg: String) {
    val icon by produceState(vm.cachedIcon(pkg), pkg) { value = vm.icon(pkg) }
    icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(40.dp)) } ?: PlaceholderSwatch(40.dp)
}

/** The categories of one app to choose from. */
@Composable
internal fun ChannelSheet(app: NotifyingApp, vm: NotificationLightViewModel, onDismiss: () -> Unit) {
    ExpressiveSheet(onDismiss = onDismiss, title = app.label, subtitle = stringResource(R.string.notif_light_sheet_note)) {
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false)) {
            if (app.channels.any { it.sounding }) {
                item {
                    SwitchRow(
                        title = stringResource(R.string.notif_light_all),
                        note = stringResource(R.string.notif_light_all_note),
                        checked = vm.chosen[app.packageName]?.isEmpty() == true,
                    ) { vm.setAll(app, it) }
                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                }
            }
            items(app.channels) { channel ->
                val checked = vm.isChosen(app, channel)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                        .toggleable(checked, role = Role.Checkbox) { vm.setChannel(app, channel, it) }
                        .padding(vertical = 8.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(channel.name, style = MaterialTheme.typography.bodyLarge)
                        if (!channel.sounding) {
                            Text(
                                stringResource(
                                    if (channel.blocked) R.string.notif_light_channel_off else R.string.notif_light_channel_silent,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Checkbox(checked = checked, onCheckedChange = null)
                }
            }
        }
        if (app.packageName in vm.chosen) {
            OutlinedButton(
                onClick = {
                    vm.remove(app)
                    onDismiss()
                },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.common_remove)) }
        }
    }
}
