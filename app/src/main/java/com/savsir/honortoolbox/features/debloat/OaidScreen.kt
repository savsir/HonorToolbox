package com.savsir.honortoolbox.features.debloat

import android.content.ComponentName
import android.content.Intent
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.core.Packages
import com.savsir.honortoolbox.core.Shell
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.segmentShape
import kotlinx.coroutines.launch

private const val OAID_PACKAGE = "com.hihonor.id"
private const val OAID_ACTIVITY = "com.hihonor.id.oaid.ui.IntelligentRecommendActivity"

/**
 * Shortcut to Honor's personalised-ads (OAID) switch, which is buried in Honor ID. The activity
 * path is verified on MagicOS 10; on other versions it may be missing or not exported, so the
 * screen tries a direct start first and the shell (`am start`) second.
 */
@Composable
fun OaidScreen(nav: Navigator) {
    val context = LocalContext.current
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    val installed = Packages.exists(context, OAID_PACKAGE)

    fun openDirect(): Boolean = runCatching {
        context.startActivity(
            Intent().setComponent(ComponentName(OAID_PACKAGE, OAID_ACTIVITY)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        true
    }.getOrDefault(false)

    ToolScaffold(title = "Kişiselleştirilmiş reklam", subtitle = "İlgi alanlarınıza göre reklam gösterilmesini kapatın", onBack = nav::back) {
        item {
            InfoText(
                "Honor telefonlar, size özel reklam göstermek için bir reklam kimliği (OAID) kullanır. Aşağıdaki düğme bu ayarın " +
                    "bulunduğu, menülerde zor bulunan ekranı açar; oradan kişiselleştirilmiş reklamları kapatıp kimliği sıfırlayabilirsiniz."
            )
        }
        item {
            SegmentCard(shape = segmentShape(0, 2)) {
                Text(
                    if (installed) "MagicOS 10'da denendi. Diğer sürümlerde bu ekran bulunmayabilir."
                    else "Bu telefonda Honor ID uygulaması yok, bu yüzden ekran açılamıyor.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(enabled = installed, onClick = {
                    if (!openDirect()) {
                        if (status.isReady) {
                            scope.launch {
                                val r = Shell.run("am start -n $OAID_PACKAGE/$OAID_ACTIVITY")
                                val failed = !r.isSuccess || r.output.contains("Error", ignoreCase = true)
                                messenger.show(if (failed) "Açılamadı: ${r.output.take(140)}" else "Açıldı")
                            }
                        } else {
                            messenger.show("Ekran açılamadı; Shizuku'yu başlatıp tekrar deneyin")
                        }
                    }
                }) { Text("Reklam ayarını aç") }
            }
        }
        item {
            SegmentCard(shape = segmentShape(1, 2)) {
                Text("Bulunamazsa", style = MaterialTheme.typography.titleSmall)
                Text("Ayarlar > Güvenlik ve gizlilik > Diğer ayarlar > Reklamlar ve gizlilik yolunu deneyin (menü adları sürüme göre değişir).")
                OutlinedButton(onClick = {
                    runCatching {
                        context.startActivity(Intent(android.provider.Settings.ACTION_PRIVACY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }.onFailure { messenger.show("Gizlilik ayarları açılamadı") }
                }) { Text("Gizlilik ayarlarını aç") }
            }
        }
    }
}
