package com.savsir.honortoolbox.features.debloat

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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.core.Packages
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.Screen
import com.savsir.honortoolbox.ui.components.TechDetails
import com.savsir.honortoolbox.ui.components.ConfirmDialog
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.ShizukuCard
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.ToolSwitch
import com.savsir.honortoolbox.ui.components.WarningCard
import kotlinx.coroutines.launch

/** Over-the-air update services: new Honor builds, then older Honor/Huawei builds. */
private val OUC_PACKAGES = listOf(
    "com.hihonor.ouc" to "Yeni Honor (MagicOS)",
    "com.huawei.android.hwouc" to "Eski Honor / Huawei (EMUI, Magic UI)",
)

/** Blocks system updates by disabling the OTA client for the user; enabling it undoes the block. */
@Composable
fun UpdateBlockerScreen(nav: Navigator) {
    val context = LocalContext.current
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    var states by remember { mutableStateOf(OUC_PACKAGES.associate { it.first to Packages.state(context, it.first) }) }
    var confirm by remember { mutableStateOf<String?>(null) }

    fun reload() { states = OUC_PACKAGES.associate { it.first to Packages.state(context, it.first) } }
    LaunchedEffect(status) { reload() }

    ToolScaffold(title = "Sistem güncellemelerini durdur", subtitle = "Otomatik güncellemeleri geçici olarak bekletin", onBack = nav::back) {
        item { ShizukuCard(onOpenSetup = { nav.go(Screen.SHIZUKU_SETUP) }, compact = true) }
        item {
            WarningCard(
                "Güvenlik yamaları da durur",
                "Güncellemeleri durdurursanız telefonunuz güvenlik düzeltmelerini de alamaz. Bunu yalnızca sorunlu olduğunu " +
                    "bildiğiniz bir güncellemeyi bir süre bekletmek için kullanın, sonra tekrar açın.",
            )
        }
        val present = OUC_PACKAGES.filter { states[it.first] != Packages.State.MISSING }
        if (present.isEmpty()) {
            item { InfoText("Bu telefonda tanınan bir güncelleme servisi bulunamadı.") }
        }
        present.forEachIndexed { i, (pkg, label) ->
            item(key = pkg) {
                val state = states[pkg]
                val blocked = state == Packages.State.DISABLED || state == Packages.State.UNINSTALLED
                SegmentCard(shape = com.savsir.honortoolbox.ui.components.segmentShape(i, present.size)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                            Text(if (blocked) "Güncellemeler durduruldu" else "Güncellemeler açık", style = MaterialTheme.typography.titleMedium)
                            Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(pkg, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                        }
                        ToolSwitch(checked = blocked, enabled = status.isReady) { block ->
                            if (block) confirm = pkg
                            else scope.launch {
                                val r = if (state == Packages.State.UNINSTALLED) Packages.restore(pkg) else Packages.enable(pkg)
                                messenger.result(r, "Güncellemeler tekrar açıldı")
                                reload()
                            }
                        }
                    }
                }
            }
        }
        item {
            TechDetails {
                Text(
                    "durdur: pm disable-user --user 0 <paket>\ngeri al: pm enable --user 0 <paket>",
                    fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }

    confirm?.let { pkg ->
        ConfirmDialog(
            title = "Güncellemeler durdurulsun mu?",
            text = "Telefon artık güncelleme denetlemeyecek ve Ayarlar > Sistem > Yazılım güncellemesi açılmayabilir. İstediğiniz zaman bu ekrandan tekrar açabilirsiniz.",
            confirm = "Engelle",
            destructive = true,
            onConfirm = {
                scope.launch {
                    messenger.result(Packages.disable(pkg), "Güncellemeler durduruldu")
                    reload()
                }
            },
            onDismiss = { confirm = null },
        )
    }
}
