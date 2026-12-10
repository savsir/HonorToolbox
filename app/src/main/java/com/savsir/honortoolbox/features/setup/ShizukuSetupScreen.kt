package com.savsir.honortoolbox.features.setup

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.core.ShizukuStatus
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.components.TechDetails
import com.savsir.honortoolbox.ui.components.ConnectedChoiceRow
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.ShapedIcon
import com.savsir.honortoolbox.ui.components.ShizukuCard
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.rememberLauncher
import com.savsir.honortoolbox.ui.components.segmentShape
import com.savsir.honortoolbox.ui.components.urlIntent

private data class Step(
    val title: String,
    val body: String,
    /** Null when the app cannot tell whether the step is done. */
    val done: Boolean?,
    val actions: List<Pair<String, () -> Any?>> = emptyList(),
)

private enum class Mode(val label: String) { SETUP("İlk kurulum"), REBOOT("Telefon yeniden başladıysa") }

private fun globalInt(context: Context, key: String): Int? =
    runCatching { Settings.Global.getInt(context.contentResolver, key) }.getOrNull()

private fun developerSettings() = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)

/** The wireless debugging page has no public action; this component exists on Android 11+ Settings. */
private fun wirelessDebugging() = Intent().setComponent(
    ComponentName("com.android.settings", "com.android.settings.Settings\$WirelessDebuggingActivity")
)

/**
 * Step-by-step Shizuku setup tuned for MagicOS, and a short checklist for after a reboot, when
 * MagicOS turns wireless debugging off and Shizuku has to be started again.
 */
@Composable
fun ShizukuSetupScreen(nav: Navigator) {
    val context = LocalContext.current
    val launch = rememberLauncher()
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    var mode by remember { mutableStateOf(if (ShizukuManager.isInstalled()) Mode.REBOOT else Mode.SETUP) }
    var tick by remember { mutableIntStateOf(0) }

    // Re-check developer settings whenever the user comes back from the Settings app
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { ShizukuManager.refresh(); tick++ }

    val devOn = remember(tick) { globalInt(context, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED)?.let { it == 1 } }
    val adbOn = remember(tick) { globalInt(context, Settings.Global.ADB_ENABLED)?.let { it == 1 } }
    val wifiAdbOn = remember(tick) { globalInt(context, "adb_wifi_enabled")?.let { it == 1 } }
    val installed = status != ShizukuStatus.NOT_INSTALLED
    val running = status == ShizukuStatus.READY || status == ShizukuStatus.PERMISSION_NEEDED || status == ShizukuStatus.OUTDATED

    val openShizuku: () -> Unit = { ShizukuManager.launchIntent()?.let(launch) }
    val openWireless: () -> Unit = { if (!launch(wirelessDebugging())) launch(developerSettings()) }
    val openShizukuApp: () -> Unit = {
        launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ShizukuManager.PACKAGE}")))
    }

    val setupSteps = listOf(
        Step(
            "Shizuku'yu kurun",
            "Shizuku ücretsiz bir yardımcı uygulamadır; Honor Toolbox'ın sistem ayarlarını değiştirebilmesi için gereklidir. Play Store veya GitHub'dan kurun.",
            installed,
            listOf("İndir" to { launch(urlIntent(ShizukuManager.DOWNLOAD_URL)) }),
        ),
        Step(
            "Geliştirici seçeneklerini açın",
            "Ayarlar > Telefon hakkında > Yapı numarası'na art arda 7 kez dokunun ve ekran kilidi şifrenizi girin. \"Artık geliştiricisiniz\" yazısı çıkınca bu adım tamamdır.",
            devOn,
            listOf("Telefon hakkında" to { launch(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)) }),
        ),
        Step(
            "Hata ayıklamayı açın",
            "Ayarlar > Sistem > Geliştirici seçenekleri'nde önce \"USB hata ayıklama\"yı, sonra \"Kablosuz hata ayıklama\"yı açın. " +
                "Bunun için telefonun bir Wi-Fi ağına bağlı olması gerekir (internet olmasa da olur).",
            if (adbOn == null && wifiAdbOn == null) null else (adbOn == true && wifiAdbOn != false),
            listOf("Geliştirici seçenekleri" to { launch(developerSettings()) }, "Kablosuz hata ayıklama" to openWireless),
        ),
        Step(
            "Shizuku'nun kapanmasını önleyin",
            "Honor telefonlar pil tasarrufu için Shizuku'yu kendiliğinden kapatabilir. Ayarlar > Uygulamalar > Uygulama başlatma'da " +
                "Shizuku'yu \"Manuel yönet\"e alıp üç seçeneği de açın. Ardından pil optimizasyonundan da Shizuku'yu çıkarın.",
            null,
            listOf(
                "Shizuku uygulama bilgisi" to openShizukuApp,
                "Pil optimizasyonu" to { launch(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) },
            ),
        ),
        Step(
            "Shizuku'yu başlatın",
            "Shizuku'yu açıp \"Kablosuz hata ayıklama ile başlat\" > \"Eşleştirme\"ye dokunun. Sonra Kablosuz hata ayıklama " +
                "ekranında \"Eşleştirme koduyla cihaz eşleştir\"e dokunun ve çıkan 6 haneli kodu Shizuku'nun bildirimine yazın. " +
                "Son olarak Shizuku'da \"Başlat\"a dokunun. Bu eşleştirmeyi yalnızca bir kez yaparsınız.",
            running,
            listOf("Shizuku'yu aç" to openShizuku, "Kablosuz hata ayıklama" to openWireless),
        ),
        Step(
            "Honor Toolbox'a izin verin",
            "Çıkan pencerede \"Her zaman izin ver\"i seçin.",
            status == ShizukuStatus.READY,
            listOf("İzin iste" to { ShizukuManager.requestPermission() }),
        ),
    )

    val rebootSteps = listOf(
        Step(
            "Wi-Fi'ye bağlanın",
            "Kablosuz hata ayıklama yalnızca telefon bir Wi-Fi ağına bağlıyken açılır.",
            null,
            listOf("Wi-Fi" to { launch(Intent(Settings.ACTION_WIFI_SETTINGS)) }),
        ),
        Step(
            "Kablosuz hata ayıklamayı tekrar açın",
            "Telefon her yeniden başladığında bu ayar kapanır. Aşağıdaki düğmeyle açıp tekrar etkinleştirin.",
            wifiAdbOn,
            listOf("Kablosuz hata ayıklama" to openWireless),
        ),
        Step(
            "Shizuku'yu başlatın",
            "Shizuku'yu açıp \"Başlat\"a dokunun. Tekrar kod girmeniz gerekmez. " +
                "İpucu: Shizuku ayarlarındaki otomatik başlatma seçeneğiyle bu adımı kısaltabilirsiniz (Android 13+).",
            running,
            listOf("Shizuku'yu aç" to openShizuku),
        ),
        Step(
            "Bitti",
            "Shizuku çalışmaya başladıktan sonra kablosuz hata ayıklamayı kapatabilirsiniz; Shizuku telefon yeniden başlayana kadar çalışır.",
            status == ShizukuStatus.READY,
        ),
    )

    val steps = if (mode == Mode.SETUP) setupSteps else rebootSteps
    ToolScaffold(title = "Kurulum yardımcısı", subtitle = "Shizuku'yu adım adım kurun", onBack = nav::back) {
        item { ShizukuCard(onOpenSetup = {}) }
        item { ConnectedChoiceRow(Mode.entries, mode, { mode = it }) { it.label } }
        steps.forEachIndexed { i, step ->
            item(key = "${mode.name}-$i") { StepCard(i, steps.size, step) }
        }
        item {
            TechDetails {
                InfoText(
                    "Shizuku sürümü: ${ShizukuManager.serviceVersion() ?: "—"} · " +
                        "çalışma kimliği: ${ShizukuManager.serviceUid()?.let { if (it == 0) "root" else "shell" } ?: "—"} · " +
                        "Android ${Build.VERSION.RELEASE}"
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StepCard(index: Int, count: Int, step: Step) {
    val cs = MaterialTheme.colorScheme
    SegmentCard(shape = segmentShape(index, count)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (step.done == true) {
                ShapedIcon(Icons.Rounded.Check, polygon = MaterialShapes.Cookie9Sided, container = cs.primary, content = cs.onPrimary)
            } else {
                Box(
                    Modifier.size(40.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    ShapedIcon(Icons.Rounded.Check, polygon = MaterialShapes.Cookie9Sided, container = cs.surfaceContainerHighest, content = cs.surfaceContainerHighest)
                    Text("${index + 1}", style = MaterialTheme.typography.titleMedium, color = cs.onSurfaceVariant)
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(step.title, style = MaterialTheme.typography.titleMedium)
                if (step.done == null) Text("Bu adımı kendiniz kontrol edin", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
            }
        }
        Text(step.body, style = MaterialTheme.typography.bodyMedium)
        if (step.actions.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                step.actions.forEach { (label, action) -> FilledTonalButton(onClick = { action() }) { Text(label) } }
            }
        }
    }
}
