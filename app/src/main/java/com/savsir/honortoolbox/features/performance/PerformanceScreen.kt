package com.savsir.honortoolbox.features.performance

import com.savsir.honortoolbox.ui.components.TechDetails
import android.app.StatusBarManager
import android.content.ComponentName
import android.graphics.drawable.Icon
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.Screen
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.ShizukuCard
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.ToolSwitch
import com.savsir.honortoolbox.ui.components.segmentShape
import kotlinx.coroutines.launch

@Composable
fun PerformanceScreen(nav: Navigator) {
    val context = LocalContext.current
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    var current by remember { mutableStateOf<String?>(null) }
    var onValue by remember { mutableStateOf(PerformanceMode.onValue(context)) }
    var offValue by remember { mutableStateOf(PerformanceMode.offValue(context)) }

    val refreshRate = rememberRefreshRateController()

    suspend fun reload() { current = PerformanceMode.current() }
    LaunchedEffect(status) {
        if (status.isReady) {
            reload()
            refreshRate.reload()
        }
    }

    ToolScaffold(title = "Performans ve ekran", subtitle = "Hız, pil ve ekran akıcılığı", onBack = nav::back) {
        item { ShizukuCard(onOpenSetup = { nav.go(Screen.SHIZUKU_SETUP) }, compact = true) }
        item { SectionHeader("Performans modu") }
        item {
            SegmentCard(shape = segmentShape(0, 3)) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text("Performans modu", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    ToolSwitch(
                        checked = current == onValue,
                        enabled = status.isReady,
                        onCheckedChange = { on ->
                            scope.launch {
                                val w = PerformanceMode.set(context, on)
                                messenger.show(
                                    if (w.verified) (if (on) "Performans modu açıldı" else "Performans modu kapatıldı")
                                    else "Değişiklik uygulanamadı (önce ${w.before}, istenen ${w.requested}, okunan ${w.after})"
                                )
                                reload()
                            }
                        },
                    )
                }
                Text(
                    when (current) {
                        null -> "Bu telefonda bu ayar bulunamadı"
                        onValue -> "Şu an açık: telefon tam hızda çalışıyor"
                        else -> "Şu an kapalı: telefon pil tasarrufunu gözetiyor"
                    } + "\nDaha hızlı çalışır ama daha çok pil harcar.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            SegmentCard(shape = segmentShape(1, 3)) {
                Text("Bildirim panelinden aç/kapat", style = MaterialTheme.typography.titleMedium)
                InfoText("Bildirim paneline bir düğme ekleyin; performans modunu oradan tek dokunuşla açıp kapatın.")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    Button(onClick = {
                        val sbm = context.getSystemService(StatusBarManager::class.java)
                        sbm.requestAddTileService(
                            ComponentName(context, PerformanceTileService::class.java),
                            context.getString(R.string.tile_performance),
                            Icon.createWithResource(context, R.drawable.ic_tile_performance),
                            context.mainExecutor,
                        ) { }
                    }) { Text("Düğmeyi ekle") }
                } else {
                    Text("Bildirim panelinde düzenle simgesine dokunup \"Performans modu\" düğmesini panele sürükleyin.")
                }
            }
        }
        item {
            TechDetails(shape = segmentShape(2, 3), title = "Gelişmiş: ayar değerleri") {
                InfoText(
                    "Ayar anahtarı: system/SmartModeStatus. Değerler MagicOS sürümüne göre değişebilir. Anahtar çalışmazsa " +
                        "pil ayarlarından performans modunu açıp kapatırken Ayar avcısını çalıştırarak doğru değerleri bulun."
                )
                PerformanceMode.KNOWN_VALUES.forEach { (v, label) -> Text("$v → $label") }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(onValue, { onValue = it.trim() }, label = { Text("Açık değeri") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(offValue, { offValue = it.trim() }, label = { Text("Kapalı değeri") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        enabled = onValue.isNotEmpty() && offValue.isNotEmpty() && onValue != offValue,
                        onClick = { PerformanceMode.setValues(context, onValue, offValue); messenger.show("Kaydedildi") },
                        modifier = Modifier.weight(1f),
                    ) { Text("Kaydet") }
                    OutlinedButton(onClick = { nav.go(Screen.SETTING_HUNTER) }, modifier = Modifier.weight(1f)) { Text("Ayar avcısı") }
                }
            }
        }
        item { SectionHeader("Ekran yenileme hızı") }
        refreshRateItems(refreshRate, ready = status.isReady)
    }
}
