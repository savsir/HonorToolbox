package com.savsir.honortoolbox.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.SettingsInputAntenna
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.app
import com.savsir.honortoolbox.core.ChangeJournal
import com.savsir.honortoolbox.features.backup.DriftCard
import com.savsir.honortoolbox.features.backup.JournalProblemCard
import com.savsir.honortoolbox.features.backup.rememberDrift
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.ShapedIcon
import com.savsir.honortoolbox.ui.components.ShizukuCard
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.segmentColors
import androidx.compose.material3.ListItemDefaults

private data class Entry(
    val screen: Screen,
    val icon: ImageVector,
    val title: String,
    val subtitle: String,
    val arg: String? = null,
)

private data class Section(val title: String, val polygon: RoundedPolygon, val entries: List<Entry>)

private val sections = listOf(
    Section(
        "Görünüm", MaterialShapes.Flower, listOf(
            Entry(Screen.WALLPAPER, Icons.Rounded.Wallpaper, "Canlı duvar kağıdı", "Hareketli duvar kağıdını kilit ekranına da koy"),
            Entry(Screen.THEMES, Icons.Rounded.Palette, "Tema ve renkler", "Sistem rengi, Honor uygulamaları ve ikonlar"),
        )
    ),
    Section(
        "Sistem", MaterialShapes.Cookie6Sided, listOf(
            Entry(Screen.PERFORMANCE, Icons.Rounded.Bolt, "Performans ve ekran", "Performans modu ve 60 / 90 / 120 Hz ekran akıcılığı"),
            Entry(Screen.NETWORK, Icons.Rounded.SettingsInputAntenna, "Ağ ve konum", "4.5G (VoLTE), 5G ve daha hızlı konum bulma"),
            Entry(Screen.CALL_RECORDING, Icons.Rounded.Call, "Arama kaydı", "Honor'un yerleşik arama kaydını aç"),
            Entry(Screen.UPDATE_BLOCKER, Icons.Rounded.Block, "Sistem güncellemelerini durdur", "Otomatik güncellemeleri geçici olarak beklet"),
        )
    ),
    Section(
        "Gizlilik ve uygulamalar", MaterialShapes.Clover4Leaf, listOf(
            Entry(Screen.PRIVACY, Icons.Rounded.Campaign, "Gizlilik ve reklamlar", "Reklamları, önerileri, veri toplamayı ve reklam kimliğini kapat"),
            Entry(Screen.DEBLOAT, Icons.Rounded.DeleteSweep, "Gereksiz uygulamaları kapat", "Çin'e özel olanlar dahil; hangilerinin güvenle kapatılabileceği belirtilir"),
        )
    ),
    Section(
        "Gelişmiş", MaterialShapes.Cookie9Sided, listOf(
            Entry(Screen.BACKUP, Icons.Rounded.SettingsBackupRestore, "Yedekle ve geri yükle", "Yaptığın değişiklikleri yeniden uygula, geri al veya dosyaya kaydet"),
            Entry(Screen.ADVANCED, Icons.Rounded.Search, "Gelişmiş araçlar", "Ayar avcısı, gizli ayar listesi ve cihaz uyumluluğu"),
        )
    ),
)

@Composable
fun HomeScreen(nav: Navigator) {
    val device = LocalContext.current.app.device
    var menuOpen by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    val drift = rememberDrift()
    val journalProblem by ChangeJournal.storageProblem.collectAsStateWithLifecycle()

    ToolScaffold(
        title = "Honor Toolbox",
        subtitle = device.summary,
        actions = {
            Box {
                IconButton(onClick = { menuOpen = true }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "Diğer")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Kurulum yardımcısı") },
                        leadingIcon = { Icon(Icons.Rounded.Build, contentDescription = null) },
                        onClick = { menuOpen = false; nav.go(Screen.SHIZUKU_SETUP) },
                    )
                    DropdownMenuItem(
                        text = { Text("Uygulama güncellemesi") },
                        leadingIcon = { Icon(Icons.Rounded.SystemUpdate, contentDescription = null) },
                        onClick = { menuOpen = false; nav.go(Screen.APP_UPDATE) },
                    )
                    DropdownMenuItem(
                        text = { Text("Hakkında") },
                        leadingIcon = { Icon(Icons.Rounded.Info, contentDescription = null) },
                        onClick = { menuOpen = false; showAbout = true },
                    )
                }
            }
        },
    ) {
        item(key = "shizuku") { ShizukuCard(onOpenSetup = { nav.go(Screen.SHIZUKU_SETUP) }) }
        journalProblem?.let { p -> item(key = "journal-problem") { JournalProblemCard(p) } }
        if (drift.changes.isNotEmpty()) item(key = "drift") { DriftCard(drift, onDetails = { nav.go(Screen.BACKUP) }) }
        sections.forEach { section ->
            item(key = section.title) { SectionHeader(section.title) }
            section.entries.forEachIndexed { i, e ->
                item(key = e.screen.name + (e.arg ?: "")) {
                    SegmentedListItem(
                        onClick = { nav.go(e.screen, e.arg) },
                        shapes = ListItemDefaults.segmentedShapes(i, section.entries.size),
                        colors = segmentColors(),
                        leadingContent = { ShapedIcon(e.icon, polygon = section.polygon, size = 44.dp) },
                        trailingContent = {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, modifier = Modifier.size(24.dp))
                        },
                        supportingContent = { Text(e.subtitle, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    ) {
                        Text(e.title)
                    }
                }
            }
        }
    }
    if (showAbout) AboutDialog(onDismiss = { showAbout = false })
}
