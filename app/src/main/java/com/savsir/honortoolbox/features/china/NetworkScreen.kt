package com.savsir.honortoolbox.features.china

import com.savsir.honortoolbox.ui.components.TechDetails
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.text.font.FontFamily
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.core.SettingRef
import com.savsir.honortoolbox.core.SettingsTable
import com.savsir.honortoolbox.core.Shell
import com.savsir.honortoolbox.core.ShellResult
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.core.SystemSettings
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.Screen
import com.savsir.honortoolbox.ui.components.ActionRow
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.ShizukuCard
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.ToolSwitch
import com.savsir.honortoolbox.ui.components.WarningCard
import com.savsir.honortoolbox.ui.components.segmentShape
import kotlinx.coroutines.launch

private val VOLTE = SettingRef(SettingsTable.GLOBAL, "volte_vt_enabled")
private val AGPS = SettingRef(SettingsTable.GLOBAL, "assisted_gps_enabled")
private val NETWORK_MODE = SettingRef(SettingsTable.GLOBAL, "preferred_network_mode")

/** Carrier config keys that gate VoLTE, video calling and Wi-Fi calling in the UI. */
private val CARRIER_KEYS = listOf(
    "carrier_volte_available_bool",
    "carrier_vt_available_bool",
    "carrier_wfc_ims_available_bool",
)

/** Hidden "phone info" screens where the preferred network type (NR/5G included) can be set. */
private val RADIO_INFO = listOf(
    "com.android.phone/.settings.RadioInfo",
    "com.android.settings/.RadioInfo",
    "com.android.settings/.Settings\$TestingSettingsActivity",
)

@Composable
fun NetworkScreen(nav: Navigator) {
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    var volte by remember { mutableStateOf<String?>(null) }
    var agps by remember { mutableStateOf<String?>(null) }
    var mode by remember { mutableStateOf<String?>(null) }
    var output by remember { mutableStateOf<String?>(null) }

    suspend fun reload() {
        volte = SystemSettings.get(VOLTE)
        agps = SystemSettings.get(AGPS)
        mode = SystemSettings.get(NETWORK_MODE)
    }
    LaunchedEffect(status) { if (status.isReady) reload() }

    fun show(results: List<Pair<String, ShellResult>>) {
        output = results.joinToString("\n\n") { (cmd, r) -> "$ $cmd\n[${r.exitCode}] ${r.output}" }
    }

    fun runCommands(vararg cmds: String) = scope.launch { show(Shell.runAll(cmds.toList())); reload() }

    ToolScaffold(title = "Ağ ve konum", subtitle = "4.5G (VoLTE), 5G ve konum ayarları", onBack = nav::back) {
        item { ShizukuCard(onOpenSetup = { nav.go(Screen.SHIZUKU_SETUP) }, compact = true) }
        item {
            WarningCard(
                "Operatörünüz desteklemelidir",
                "Bu ayarlar yalnızca operatörünüzün ve telefonunuzun desteklediği özellikleri açabilir. Özellikle Çin sürümü " +
                    "telefonlarda işe yarar. Bir şey ters giderse aynı düğmelerle eski hâline döndürebilirsiniz.",
            )
        }

        item { SectionHeader("4.5G aramalar (VoLTE)") }
        item {
            SegmentCard(shape = segmentShape(0, 2)) {
                SwitchLine("4.5G ile arama (VoLTE)", volte, status.isReady) { on ->
                    scope.launch {
                        val w = SystemSettings.putVerified(VOLTE, if (on) "1" else "0")
                        messenger.show(if (w.verified) (if (on) "VoLTE açıldı" else "VoLTE kapatıldı") else "Ayar uygulanamadı (okunan ${w.after})")
                        reload()
                    }
                }
                ActionRow(
                    "IMS aç" to { runCommands("cmd phone ims enable -s 0") },
                    "IMS kapat" to { runCommands("cmd phone ims disable -s 0") },
                    enabled = status.isReady,
                )
            }
        }
        item {
            TechDetails(shape = segmentShape(1, 2), title = "Gelişmiş: operatör yapılandırması") {
                InfoText("VoLTE açılmıyorsa operatör ayarlarını zorla etkinleştirmeyi deneyin. Bazı sürümlerde çalışmaz.")
                Text(CARRIER_KEYS.joinToString("\n"), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                ActionRow(
                    "Zorla aç" to {
                        runCommands(*CARRIER_KEYS.map { "cmd phone cc set-value -p $it true" }.toTypedArray())
                    },
                    "Sıfırla" to { runCommands("cmd phone cc clear-values") },
                    enabled = status.isReady,
                )
            }
        }

        item { SectionHeader("5G") }
        item {
            SegmentCard {
                InfoText(
                    "5G'yi açmanın güvenli yolu telefonun gizli \"Telefon bilgisi\" ekranıdır. Aşağıdaki düğmeyle açın, " +
                        "\"Tercih edilen ağ türü\" listesinden içinde \"NR\" geçen seçeneği seçin (NR = 5G)."
                )
                Text("global/preferred_network_mode = ${mode ?: "—"}", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                ActionRow(
                    "Telefon bilgisini aç" to {
                        scope.launch {
                            val tried = mutableListOf<Pair<String, ShellResult>>()
                            for (c in RADIO_INFO) {
                                val cmd = "am start -n ${Shell.quote(c)}"
                                val r = Shell.run(cmd)
                                tried += cmd to r
                                if (r.isSuccess && !r.output.contains("Error", true)) break
                            }
                            show(tried)
                        }
                    },
                    enabled = status.isReady,
                )
            }
        }

        item { SectionHeader("Konum (GPS)") }
        item {
            SegmentCard {
                SwitchLine("Hızlı konum bulma (A-GPS)", agps, status.isReady) { on ->
                    scope.launch {
                        val w = SystemSettings.putVerified(AGPS, if (on) "1" else "0")
                        messenger.show(if (w.verified) (if (on) "Hızlı konum bulma açıldı" else "Hızlı konum bulma kapatıldı") else "Ayar uygulanamadı (okunan ${w.after})")
                        reload()
                    }
                }
                InfoText(
                    "Çin sürümü telefonlar konum bulmak için Çin'deki sunuculara bağlanabilir; bu yüzden konum ilk açılışta " +
                        "geç bulunur. Bu sunucu root olmadan değiştirilemez, ama hızlı konum bulmayı açmak yine de yardımcı olur."
                )
                ActionRow(
                    "Konumu aç" to { runCommands("cmd location set-location-enabled true") },
                    "Konum sunucusunu göster" to { runCommands("dumpsys location | grep -iE 'supl|lpp|xtra|ntp_server' | head -40") },
                    enabled = status.isReady,
                )
            }
        }

        output?.let { text ->
            item { SectionHeader("Sonuç (teknik çıktı)") }
            item {
                SegmentCard {
                    Text(text.take(4000), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun SwitchLine(label: String, value: String?, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label)
            Text(when (value) { null -> "Bu telefonda bulunamadı"; "1" -> "Açık"; else -> "Kapalı" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        ToolSwitch(checked = value == "1", enabled = enabled, onCheckedChange = onChange)
    }
}
