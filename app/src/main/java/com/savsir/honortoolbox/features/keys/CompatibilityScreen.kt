package com.savsir.honortoolbox.features.keys

import com.savsir.honortoolbox.ui.components.InfoText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.app
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.data.Debloat
import com.savsir.honortoolbox.data.DebloatItem
import com.savsir.honortoolbox.data.TweakStatus
import com.savsir.honortoolbox.features.theme.OverlayApplier
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.Screen
import com.savsir.honortoolbox.ui.components.Badge
import com.savsir.honortoolbox.ui.components.ConfidenceBadge
import com.savsir.honortoolbox.ui.components.LoadingBlock
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.ShizukuCard
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.segmentColors
import kotlinx.coroutines.launch

/** Checks every database key and package against this phone and lists what is really there. */
@Composable
fun CompatibilityScreen(nav: Navigator) {
    val context = LocalContext.current
    val app = context.app
    val scope = rememberCoroutineScope()
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    var tweaks by remember { mutableStateOf<List<TweakStatus>?>(null) }
    var packages by remember { mutableStateOf<List<DebloatItem>?>(null) }
    var scanning by remember { mutableStateOf(false) }
    val d = app.device

    ToolScaffold(title = "Cihaz uyumluluğu", subtitle = d.summary, onBack = nav::back) {
        item { ShizukuCard(onOpenSetup = { nav.go(Screen.SHIZUKU_SETUP) }, compact = true) }
        item {
            SegmentCard {
                Text("Telefonunuz", style = MaterialTheme.typography.titleMedium)
                InfoText("\"Tara\"ya dokunun; bu uygulamadaki ayarlardan hangilerinin telefonunuzda çalıştığı listelenir.")
                Text(
                    "Model: ${d.brand} ${d.model} (${d.device})\n" +
                        "MagicOS: ${d.magicOs ?: "—"}   EMUI: ${d.emui ?: "—"}\n" +
                        "Android SDK: ${d.sdk}\n" +
                        "Yapı: ${d.buildId}\n" +
                        "Çin sürümü: ${if (d.isChinaRom) "evet" else "hayır"}\n" +
                        "Tema uygulama: ${if (OverlayApplier.isSupported) "destekleniyor" else "yok (Android 12 gerekir)"}\n" +
                        "Shizuku: ${ShizukuManager.serviceUid()?.let { if (it == 0) "root" else "shell (uid $it)" } ?: "çalışmıyor"}",
                    fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
                )
                Button(enabled = status.isReady && !scanning, onClick = {
                    scanning = true
                    scope.launch {
                        tweaks = TweakActions.scan(context, app.keyDatabase.load(), d)
                        packages = Debloat.scan(context)
                        scanning = false
                    }
                }) { Text("Tara") }
            }
        }
        if (scanning) item { LoadingBlock() }
        tweaks?.let { list ->
            val present = list.filter { it.present }
            item { SectionHeader("Ayarlar: ${list.size} ayardan ${present.size} tanesi bu telefonda var") }
            itemsIndexed(list.sortedByDescending { it.present }, key = { _, s -> s.tweak.id }) { i, s ->
                SegmentedListItem(
                    onClick = {},
                    shapes = ListItemDefaults.segmentedShapes(i, list.size),
                    colors = segmentColors(),
                    supportingContent = {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ConfidenceBadge(s.tweak.confidence)
                            val cs = MaterialTheme.colorScheme
                            if (s.present) Badge("Var", cs.primaryContainer, cs.onPrimaryContainer)
                            else Badge("Bu telefonda yok", cs.surfaceContainerHighest, cs.onSurfaceVariant)
                            if (!s.matchesDevice) Badge("Başka telefon için", cs.errorContainer, cs.onErrorContainer)
                        }
                    },
                ) { Text(s.tweak.title) }
            }
        }
        packages?.let { list ->
            item { SectionHeader("Kapatılabilecek uygulamalar: ${list.size}") }
            item {
                SegmentCard {
                    list.groupBy { it.entry.risk }.forEach { (risk, items) ->
                        Text("${risk.label}: ${items.size}  (${items.count { it.state.name != "ENABLED" }} kapalı)")
                    }
                }
            }
        }
    }
}
