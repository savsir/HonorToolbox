package com.savsir.honortoolbox.features.performance

import com.savsir.honortoolbox.ui.components.TechDetails
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.Screen
import com.savsir.honortoolbox.ui.components.ConnectedChoiceRow
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.LoadingBlock
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.ShizukuCard
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.segmentShape
import kotlinx.coroutines.launch

private val RATES = listOf(60, 90, 120)

@Composable
fun RefreshRateScreen(nav: Navigator) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    var state by remember { mutableStateOf<RefreshRate.State?>(null) }
    var report by remember { mutableStateOf<RefreshRate.Report?>(null) }
    var busy by remember { mutableStateOf(false) }

    suspend fun reload() { state = RefreshRate.state(context) }
    LaunchedEffect(status) { if (status.isReady) reload() }

    ToolScaffold(title = "Ekran akıcılığı", subtitle = "Ekranın saniyede kaç kez yenileneceğini seçin", onBack = nav::back) {
        item { ShizukuCard(onOpenSetup = { nav.go(Screen.SHIZUKU_SETUP) }, compact = true) }
        val s = state
        if (s == null) {
            if (status.isReady) item { LoadingBlock() }
            return@ToolScaffold
        }
        item {
            SegmentCard(shape = segmentShape(0, 2)) {
                Text("Şu an ${s.activeHz} Hz", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Yüksek değer daha akıcı görüntü, düşük değer daha uzun pil ömrü demektir. Bu ekranın desteklediği: ${s.supported.joinToString(" / ") { "$it Hz" }.ifEmpty { "bilinmiyor" }}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val locked = s.peak?.toFloatOrNull()?.takeIf { it == s.min?.toFloatOrNull() }?.toInt()
                ConnectedChoiceRow(
                    options = RATES,
                    selected = locked,
                    enabled = !busy,
                    onSelect = { hz ->
                        busy = true
                        scope.launch {
                            report = RefreshRate.lock(context, hz)
                            reload()
                            busy = false
                        }
                    },
                ) { "$it Hz" }
                OutlinedButton(
                    enabled = !busy,
                    onClick = { scope.launch { report = RefreshRate.reset(context); reload() } },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Otomatiğe dön (telefon kendisi seçsin)") }
            }
        }
        item {
            TechDetails(shape = segmentShape(1, 2)) {
                Text(
                    "system/peak_refresh_rate = ${s.peak ?: "—"}\n" +
                        "system/min_refresh_rate = ${s.min ?: "—"}\n" +
                        "system/user_refresh_rate = ${s.honor ?: "yok"}",
                    fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        report?.let { r ->
            item { SectionHeader("Sonuç") }
            item {
                SegmentCard(color = if (r.allVerified) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer) {
                    if (r.writes.isEmpty()) Text("Otomatik moda dönüldü. Ekran şimdi ${r.activeHz} Hz.")
                    if (r.writes.isNotEmpty()) {
                        val target = r.writes.first().requested.toFloatOrNull()?.toInt()
                        Text(
                            if (target == r.activeHz) "Ekran ${r.activeHz} Hz'de çalışıyor."
                            else "Ekran hâlâ ${r.activeHz} Hz'de; telefon hızı kendisi yönetiyor olabilir. " +
                                "Ayarlar > Ekran > Ekran yenileme hızı'ndan \"Yüksek\" seçip tekrar deneyin."
                        )
                    }
                    r.writes.forEach { w ->
                        Text(
                            "${if (w.verified) "✓" else "✗"} ${w.ref}: ${w.before ?: "—"} → ${w.after ?: "—"} (istenen ${w.requested})",
                            fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
        item { InfoText("Video ve harita gibi bazı uygulamalar kendi hızlarını seçebilir; buradaki ayar telefonun genel sınırını belirler.") }
    }
}
