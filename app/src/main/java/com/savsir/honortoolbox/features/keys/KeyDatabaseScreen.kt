package com.savsir.honortoolbox.features.keys

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.app
import com.savsir.honortoolbox.data.Confidence
import com.savsir.honortoolbox.data.KeyCategory
import com.savsir.honortoolbox.data.Tweak
import com.savsir.honortoolbox.str
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.components.ConfidenceBadge
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.LoadingBlock
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.segmentColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/**
 * Browses the key database (bundled, community and the user's own keys), downloads the community
 * file and exports the user's keys to send upstream.
 */
@Composable
fun KeyDatabaseScreen(nav: Navigator, tabs: (@Composable () -> Unit)? = null) {
    val context = LocalContext.current
    val app = context.app
    val db = app.keyDatabase
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    var tweaks by remember { mutableStateOf<List<Tweak>?>(null) }
    var onlyThisDevice by remember { mutableStateOf(true) }
    var category by remember { mutableStateOf<KeyCategory?>(null) }
    var community by remember { mutableStateOf(db.communityInfo()) }
    var reloadTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(reloadTick) { tweaks = db.load() }

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(db.exportUserTweaks().toByteArray()) }
                }
            }.onSuccess { messenger.show(str(R.string.keys_exported)) }
                .onFailure { messenger.show(str(R.string.export_failed, it.message.orEmpty())) }
        }
    }

    ToolScaffold(header = tabs, title = stringResource(R.string.advanced_title), subtitle = stringResource(R.string.keys_subtitle), onBack = nav::back) {
        item {
            SegmentCard {
                Text(stringResource(R.string.keys_community_title), style = MaterialTheme.typography.titleMedium)
                Text(
                    community?.let { (time, n) ->
                        stringResource(R.string.keys_community_info, n, DateFormat.getDateTimeInstance().format(Date(time)))
                    } ?: stringResource(R.string.keys_community_none),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FilledTonalButton(onClick = {
                        scope.launch {
                            runCatching { db.updateCommunity() }
                                .onSuccess { messenger.show(str(R.string.keys_downloaded, it)); community = db.communityInfo(); reloadTick++ }
                                .onFailure { messenger.show(str(R.string.download_failed, it.message.orEmpty())) }
                        }
                    }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.app_update_update)) }
                    OutlinedButton(
                        onClick = { export.launch("honortoolbox-keys-${app.device.model}.json") },
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.keys_share_mine)) }
                }
                InfoText(
                    stringResource(R.string.keys_share_body)
                )
            }
        }
        item {
            Column {
                FilterChip(selected = onlyThisDevice, onClick = { onlyThisDevice = !onlyThisDevice }, label = { Text(stringResource(R.string.keys_only_this_phone)) })
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    FilterChip(selected = category == null, onClick = { category = null }, label = { Text(stringResource(R.string.common_all)) })
                    listOf(KeyCategory.ADS, KeyCategory.TELEMETRY, KeyCategory.DISPLAY).forEach { k ->
                        FilterChip(selected = category == k, onClick = { category = if (category == k) null else k }, label = { Text(k.label) })
                    }
                }
            }
        }
        val all = tweaks
        if (all == null) {
            item { LoadingBlock() }
            return@ToolScaffold
        }
        val shown = all
            .filter { !onlyThisDevice || it.appliesTo(app.device) }
            .filter { category == null || it.category == category }
        KeyCategory.entries.forEach { cat ->
            val group = shown.filter { it.category == cat }
            if (group.isEmpty()) return@forEach
            item(key = "h-${cat.id}") { SectionHeader("${cat.label} (${group.size})") }
            itemsIndexed(group, key = { _, t -> t.id }) { i, t ->
                SegmentedListItem(
                    onClick = {},
                    shapes = ListItemDefaults.segmentedShapes(i, group.size),
                    colors = segmentColors(),
                    supportingContent = {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                when (t) {
                                    is Tweak.Setting -> "${t.ref}  ${t.onValue}/${t.offValue}"
                                    is Tweak.Package -> t.packageName
                                },
                                fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
                            )
                            if (t.devices.isNotEmpty()) {
                                Text(
                                    t.devices.joinToString { d ->
                                        listOfNotNull(d.brand, d.model, d.magicOsMin?.let { "MagicOS $it+" }, d.magicOsMax?.let { "≤$it" }).joinToString(" ")
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            ConfidenceBadge(t.confidence)
                        }
                    },
                    trailingContent = if (t.confidence == Confidence.USER) {
                        {
                            IconButton(onClick = {
                                runCatching { db.removeUserTweak(t.id) }
                                    .onFailure { messenger.show(str(R.string.delete_failed, it.message.orEmpty())) }
                                reloadTick++
                            }) {
                                Icon(Icons.Rounded.Delete, stringResource(R.string.common_delete))
                            }
                        }
                    } else null,
                ) { Text(t.title) }
            }
        }
        if (shown.isEmpty()) item { InfoText(stringResource(R.string.keys_no_match)) }
    }
}
