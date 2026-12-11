package com.savsir.honortoolbox.features.debloat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.app
import com.savsir.honortoolbox.core.Packages
import com.savsir.honortoolbox.core.ShellResult
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.data.Debloat
import com.savsir.honortoolbox.data.DebloatItem
import com.savsir.honortoolbox.data.Risk
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.Screen
import com.savsir.honortoolbox.ui.components.Badge
import com.savsir.honortoolbox.ui.components.ConfirmDialog
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.LoadingBlock
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.RiskBadge
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.ToolSwitch
import com.savsir.honortoolbox.ui.components.WarningCard
import com.savsir.honortoolbox.ui.components.segmentColors
import kotlinx.coroutines.launch

/** What to do with one package. All of them can be undone. */
private enum class PkgAction(val label: String) {
    DISABLE("Kapat"),
    ENABLE("Aç"),
    UNINSTALL("Kaldır"),
    RESTORE("Geri yükle"),
}

private suspend fun execute(action: PkgAction, pkg: String): ShellResult = when (action) {
    PkgAction.DISABLE -> Packages.disable(pkg)
    PkgAction.ENABLE -> Packages.enable(pkg)
    PkgAction.UNINSTALL -> Packages.uninstallForUser(pkg)
    PkgAction.RESTORE -> Packages.restore(pkg)
}

/** Safe to include in "turn off all safe apps": safe tier, on, not locked and breaking nothing known. */
private fun batchSafe(it: DebloatItem) =
    it.entry.risk == Risk.SAFE && it.state == Packages.State.ENABLED && !it.protected && it.entry.breaks.isEmpty()

/** "Kapatılırsa:" and the list of what breaks, followed by a blank line; empty when nothing is known. */
private fun breaksText(entry: com.savsir.honortoolbox.data.DebloatEntry) =
    if (entry.breaks.isEmpty()) "" else "Kapatılırsa:\n" + entry.breaks.joinToString("\n") { "• $it" } + "\n\n"

/**
 * Debloat for Honor packages, grouped as safe, medium and risky. Critical packages (system UI,
 * framework, launcher, keyboard...) are listed but locked. A filter narrows the list to China-only
 * apps; it starts on when the phone runs a China ROM.
 */
@Composable
fun DebloatScreen(nav: Navigator) {
    val context = LocalContext.current
    val device = context.app.device
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    var items by remember { mutableStateOf<List<DebloatItem>?>(null) }
    var chinaOnly by remember { mutableStateOf(device.isChinaRom) }
    var risks by remember { mutableStateOf(setOf(Risk.SAFE, Risk.MEDIUM)) }
    var query by remember { mutableStateOf("") }
    var includeUnknown by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<DebloatItem?>(null) }
    var pendingRisky by remember { mutableStateOf<Pair<DebloatItem, PkgAction>?>(null) }
    var batch by remember { mutableStateOf(false) }

    suspend fun reload() {
        items = Debloat.scan(context, includeUnknown)
    }
    LaunchedEffect(includeUnknown) { reload() }

    fun perform(item: DebloatItem, action: PkgAction) = scope.launch {
        val r = execute(action, item.entry.packageName)
        messenger.result(r, "${item.entry.name}: ${action.label.lowercase()}")
        reload()
    }

    fun request(item: DebloatItem, action: PkgAction) {
        if (item.protected) return
        val destructive = action == PkgAction.DISABLE || action == PkgAction.UNINSTALL
        val warn = item.entry.risk != Risk.SAFE || item.entry.breaks.isNotEmpty()
        if (destructive && warn) pendingRisky = item to action else perform(item, action)
    }

    ToolScaffold(
        needsShizuku = true,
        title = "Gereksiz uygulamalar",
        subtitle = "Kapattıklarınızı istediğiniz zaman geri açabilirsiniz",
        onBack = nav::back,
    ) {
        item {
            WarningCard(
                "Geri alınabilir, ama dikkatli olun",
                "Uygulamalar telefondan silinmez, yalnızca gizlenir veya durdurulur; istediğiniz zaman \"Aç\" ya da " +
                    "\"Geri yükle\" ile geri gelir. \"Riskli\" işaretli olanlar telefonun bazı özelliklerini bozabilir. " +
                    "Telefonun çalışması için gerekli olanlar kilitlidir ve kapatılamaz.",
            )
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, singleLine = true, shape = CircleShape,
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    placeholder = { Text("Uygulama ara") }, modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Risk.entries.forEach { r ->
                        FilterChip(selected = r in risks, onClick = { risks = if (r in risks) risks - r else risks + r }, label = { Text(r.label) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = chinaOnly, onClick = { chinaOnly = !chinaOnly }, label = { Text("Çin'e özel") })
                    FilterChip(selected = includeUnknown, onClick = { includeUnknown = !includeUnknown }, label = { Text("Listede olmayan Honor uygulamaları") })
                }
            }
        }
        val all = items
        if (all == null) {
            item { LoadingBlock() }
            return@ToolScaffold
        }
        if (chinaOnly) {
            item {
                SegmentCard {
                    Text(
                        if (device.isChinaRom) "Bu telefon Çin sürümü yazılım kullanıyor; yalnızca Çin'e özel uygulamalar gösteriliyor."
                        else "Yalnızca Çin'e özel uygulamalar gösteriliyor.",
                    )
                    Text(
                        "Çin sürümü telefonlarda 4.5G aramalar, 5G ve hızlı konum bulma için ağ ayarlarını da düzenlemeniz gerekebilir.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(onClick = { nav.go(Screen.NETWORK) }) { Text("Ağ ve konum ayarları") }
                }
            }
        }
        val shown = all.filter { it.entry.risk in risks }
            .filter { !chinaOnly || it.entry.china }
            .filter { query.isBlank() || it.entry.name.contains(query, true) || it.entry.packageName.contains(query, true) }
        val safeEnabled = all.filter(::batchSafe)
        if (safeEnabled.isNotEmpty()) {
            item {
                Button(onClick = { batch = true }, enabled = status.isReady, modifier = Modifier.fillMaxWidth()) {
                    Text("Güvenli ${safeEnabled.size} uygulamayı kapat")
                }
            }
        }
        item { SectionHeader("Bu telefonda ${shown.size} uygulama") }
        if (shown.isEmpty()) item { InfoText("Aramaya uyan uygulama yok.") }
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
                                Packages.State.DISABLED -> Badge("Kapalı", cs.surfaceContainerHighest, cs.onSurfaceVariant)
                                Packages.State.UNINSTALLED -> Badge("Kaldırıldı", cs.surfaceContainerHighest, cs.onSurfaceVariant)
                                else -> Unit
                            }
                            if (it.protected) Badge("Kapatılamaz", cs.errorContainer, cs.onErrorContainer)
                            if (it.entry.breaks.isNotEmpty()) Badge("Bağımlılık", cs.tertiaryContainer, cs.onTertiaryContainer)
                        }
                    }
                },
                trailingContent = {
                    if (it.protected) {
                        Icon(Icons.Rounded.Lock, contentDescription = "Korumalı")
                    } else if (it.state != Packages.State.UNINSTALLED) {
                        ToolSwitch(checked = on, enabled = status.isReady) { v ->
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
                        TextButton(enabled = status.isReady, onClick = { selected = null; request(item, a) }) { Text(a.label) }
                    }
                }
            },
            dismissButton = { TextButton(onClick = { selected = null }) { Text("Kapat") } },
        )
    }
    pendingRisky?.let { (item, action) ->
        ConfirmDialog(
            title = "${item.entry.risk.label}: ${item.entry.name}",
            text = "${item.entry.description}\n\n" + breaksText(item.entry) +
                "Bu işlem telefonun bazı özelliklerini bozabilir. Sorun olursa bu ekrandan " +
                "\"Aç\" veya \"Geri yükle\" ile geri alabilirsiniz. Devam edilsin mi?",
            confirm = action.label,
            destructive = true,
            onConfirm = { perform(item, action) },
            onDismiss = { pendingRisky = null },
        )
    }
    if (batch) {
        val targets = items.orEmpty().filter(::batchSafe)
        ConfirmDialog(
            title = "${targets.size} uygulama kapatılsın mı?",
            text = targets.joinToString("\n") { "• ${it.entry.name}" },
            confirm = "Kapat",
            onConfirm = {
                scope.launch {
                    val ok = targets.count { Packages.disable(it.entry.packageName).isSuccess }
                    messenger.show("$ok / ${targets.size} uygulama kapatıldı")
                    reload()
                }
            },
            onDismiss = { batch = false },
        )
    }
}
