package com.savsir.honortoolbox.features.debloat

import android.content.ComponentName
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.core.Packages
import com.savsir.honortoolbox.core.Shell
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.SegmentCard
import kotlinx.coroutines.launch

private const val OAID_PACKAGE = "com.hihonor.id"
private const val OAID_ACTIVITY = "com.hihonor.id.oaid.ui.IntelligentRecommendActivity"

/**
 * Shortcut to Honor's personalised-ads (OAID) switch, which is buried in Honor ID. The activity
 * path is verified on MagicOS 10; on other versions it may be missing or not exported, so the
 * card tries a direct start first and the shell (`am start`) second.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OaidCard() {
    val context = LocalContext.current
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    val installed = remember { Packages.exists(context, OAID_PACKAGE) }

    fun openDirect(): Boolean = runCatching {
        context.startActivity(
            Intent().setComponent(ComponentName(OAID_PACKAGE, OAID_ACTIVITY)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        true
    }.getOrDefault(false)

    fun openOaid() {
        if (openDirect()) return
        if (!status.isReady) {
            messenger.show("Ekran açılamadı; Shizuku'yu başlatıp tekrar deneyin")
            return
        }
        scope.launch {
            val r = Shell.run("am start -n $OAID_PACKAGE/$OAID_ACTIVITY")
            val failed = !r.isSuccess || r.output.contains("Error", ignoreCase = true)
            messenger.show(if (failed) "Açılamadı: ${r.output.take(140)}" else "Açıldı")
        }
    }

    SegmentCard {
        Text("Kişiselleştirilmiş reklam", style = MaterialTheme.typography.titleMedium)
        Text(
            "Honor telefonlar size özel reklam göstermek için bir reklam kimliği (OAID) kullanır. Bu ayar Honor ID'nin " +
                "içinde, menülerde zor bulunan bir ekranda; oradan kişiselleştirilmiş reklamları kapatıp kimliği sıfırlayabilirsiniz.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            if (installed) "MagicOS 10'da denendi. Diğer sürümlerde bu ekran bulunmayabilir; o zaman Ayarlar > Güvenlik ve " +
                "gizlilik > Diğer ayarlar > Reklamlar ve gizlilik yolunu deneyin (menü adları sürüme göre değişir)."
            else "Bu telefonda Honor ID uygulaması yok; gizlilik ayarlarından reklam ayarını arayın.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = installed, onClick = ::openOaid) { Text("Reklam ayarını aç") }
            OutlinedButton(onClick = {
                runCatching {
                    context.startActivity(Intent(android.provider.Settings.ACTION_PRIVACY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }.onFailure { messenger.show("Gizlilik ayarları açılamadı") }
            }) { Text("Gizlilik ayarları") }
        }
    }
}
