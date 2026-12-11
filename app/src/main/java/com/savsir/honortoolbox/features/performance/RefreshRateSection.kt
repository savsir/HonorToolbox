package com.savsir.honortoolbox.features.performance

import android.content.Context
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import com.savsir.honortoolbox.ui.components.ConnectedChoiceRow
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.LoadingBlock
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.TechDetails
import com.savsir.honortoolbox.ui.components.segmentShape
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private val RATES = listOf(60, 90, 120)

/** State and actions of the refresh rate section, kept by the screen that shows it. */
@Stable
class RefreshRateController(private val context: Context, private val scope: CoroutineScope) {
    var state by mutableStateOf<RefreshRate.State?>(null)
        private set
    var report by mutableStateOf<RefreshRate.Report?>(null)
        private set
    var busy by mutableStateOf(false)
        private set

    suspend fun reload() { state = RefreshRate.state(context) }

    fun lock(hz: Int) {
        busy = true
        scope.launch {
            report = RefreshRate.lock(context, hz)
            reload()
            busy = false
        }
    }

    fun reset() {
        scope.launch {
            report = RefreshRate.reset(context)
            reload()
        }
    }
}

@Composable
fun rememberRefreshRateController(): RefreshRateController {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    return remember(context, scope) { RefreshRateController(context.applicationContext, scope) }
}

/** Locks the display at 60, 90 or 120 Hz, or returns it to automatic, and reports the rate it really runs at. */
fun LazyListScope.refreshRateItems(c: RefreshRateController, ready: Boolean) {
    val s = c.state
    if (s == null) {
        if (ready) item { LoadingBlock() }
        return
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
                enabled = !c.busy,
                onSelect = c::lock,
            ) { "$it Hz" }
            OutlinedButton(
                enabled = !c.busy,
                onClick = c::reset,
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
    c.report?.let { r ->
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
