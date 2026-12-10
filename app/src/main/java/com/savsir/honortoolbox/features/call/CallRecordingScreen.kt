package com.savsir.honortoolbox.features.call

import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.core.content.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.app
import com.savsir.honortoolbox.core.Packages
import com.savsir.honortoolbox.core.SettingRef
import com.savsir.honortoolbox.core.SettingsTable
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.core.SystemSettings
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.Screen
import com.savsir.honortoolbox.ui.components.ActionRow
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.ShizukuCard
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.ToolSwitch
import com.savsir.honortoolbox.ui.components.WarningCard
import com.savsir.honortoolbox.ui.components.segmentShape
import kotlinx.coroutines.launch

private const val KEY = "enable_record_auto_key"
private const val PREF_ACCEPTED = "call_recording_legal_accepted"
private val DIALERS = listOf("com.hihonor.contacts", "com.huawei.contacts", "com.android.contacts", "com.android.dialer")

/**
 * Turns on Honor's own call recorder in the phone app (`enable_record_auto_key`). The table the key
 * lives in differs between builds, so it is looked up in all three before writing. Recording is
 * only offered after the legal notice has been accepted.
 */
@Composable
fun CallRecordingScreen(nav: Navigator) {
    val context = LocalContext.current
    val prefs = context.app.prefs
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    var accepted by remember { mutableStateOf(prefs.getBoolean(PREF_ACCEPTED, false)) }
    var ref by remember { mutableStateOf<SettingRef?>(null) }
    var value by remember { mutableStateOf<String?>(null) }
    var located by remember { mutableStateOf(false) }

    suspend fun reload() {
        val tables = SystemSettings.locate(KEY)
        located = tables.isNotEmpty()
        ref = SettingRef(tables.firstOrNull() ?: SettingsTable.SYSTEM, KEY)
        value = ref?.let { SystemSettings.get(it) }
    }
    LaunchedEffect(status) { if (status.isReady) reload() }

    ToolScaffold(title = "Arama kaydı", subtitle = "Telefonun yerleşik arama kaydını açın", onBack = nav::back) {
        item {
            WarningCard(
                "Yasal uyarı",
                "Türkiye dahil birçok ülkede, karşı taraf bilmeden ve izin vermeden görüşme kaydetmek suçtur (TCK 133, KVKK). " +
                    "Kaydı yalnızca konuştuğunuz kişilere haber verip izinlerini aldığınızda kullanın. " +
                    "Sorumluluk tamamen size aittir.",
            )
        }
        item {
            SegmentCard(shape = segmentShape(0, 2)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = accepted, onCheckedChange = {
                        accepted = it
                        prefs.edit { putBoolean(PREF_ACCEPTED, it) }
                    })
                    Text("Uyarıyı okudum; kaydı yalnızca yasal olduğu durumlarda kullanacağım.")
                }
            }
        }
        item { ShizukuCard(onOpenSetup = { nav.go(Screen.SHIZUKU_SETUP) }, compact = true) }
        item {
            SegmentCard(shape = segmentShape(1, 2)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Arama kaydını aç", style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (value == "1") "Açık: aramalarda kayıt düğmesi görünür" else "Kapalı",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            "${ref ?: "system/$KEY"} = ${value ?: "yok"}",
                            fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline,
                        )
                    }
                    ToolSwitch(
                        checked = value == "1",
                        enabled = accepted && status.isReady && ref != null,
                        onCheckedChange = { on ->
                            val r = ref ?: return@ToolSwitch
                            scope.launch {
                                val w = SystemSettings.putVerified(r, if (on) "1" else "0")
                                messenger.show(
                                    if (w.verified) (if (on) "Açıldı; değişikliğin görünmesi için arama uygulamasını yeniden başlatın" else "Kapatıldı")
                                    else "Ayar uygulanamadı (okunan ${w.after})"
                                )
                                reload()
                            }
                        },
                    )
                }
                if (status.isReady && !located) {
                    InfoText("Bu ayar telefonda henüz hiç kullanılmamış; açtığınızda oluşturulur. Aramada kayıt düğmesi görünmezse telefonunuzun yazılımı bu özelliği desteklemiyor olabilir.")
                }
                ActionRow(
                    "Arama uygulamasını yeniden başlat" to {
                        scope.launch {
                            val dialer = DIALERS.firstOrNull { Packages.exists(context, it) }
                            if (dialer == null) messenger.show("Arama uygulaması bulunamadı")
                            else messenger.result(Packages.forceStop(dialer), "Arama uygulaması yeniden başlatıldı")
                        }
                    },
                    "Tuş takımını aç" to {
                        runCatching { context.startActivity(Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    },
                    enabled = status.isReady,
                )
            }
        }
        item { InfoText("Kayıtları Dosyalar uygulamasında genellikle Sounds/CallRecord veya Kayıtlar klasöründe bulabilirsiniz.") }
    }
}
