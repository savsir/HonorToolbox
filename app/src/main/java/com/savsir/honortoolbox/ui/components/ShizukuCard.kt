package com.savsir.honortoolbox.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.core.ShizukuStatus

private data class StatusText(val title: String, val body: String)

private fun describe(status: ShizukuStatus) = when (status) {
    ShizukuStatus.NOT_INSTALLED -> StatusText(
        "Shizuku kurulu değil",
        "Bu uygulama ayarları değiştirmek için ücretsiz Shizuku uygulamasına ihtiyaç duyar. Root veya bilgisayar gerekmez.",
    )
    ShizukuStatus.NOT_RUNNING -> StatusText(
        "Shizuku çalışmıyor",
        "Telefon her yeniden başladığında Shizuku kapanır. Kurulum yardımcısındaki adımlarla tekrar başlatın.",
    )
    ShizukuStatus.OUTDATED -> StatusText("Shizuku eski", "Shizuku'nun güncel sürümünü kurun.")
    ShizukuStatus.PERMISSION_NEEDED -> StatusText("İzin gerekli", "Honor Toolbox'ın Shizuku'yu kullanmasına izin verin.")
    ShizukuStatus.READY -> StatusText("Shizuku hazır", "Tüm özellikler kullanılabilir.")
}

/**
 * Shizuku status with the one action that moves it forward. [compact] hides the card entirely while
 * Shizuku is ready, for use at the top of feature screens.
 */
@Composable
fun ShizukuCard(onOpenSetup: () -> Unit, compact: Boolean = false) {
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    if (compact && status.isReady) return
    val launch = rememberLauncher()
    val text = describe(status)
    val cs = MaterialTheme.colorScheme
    val ready = status.isReady
    SegmentCard(color = if (ready) cs.primaryContainer else cs.tertiaryContainer) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ShapedIcon(
                icon = when (status) {
                    ShizukuStatus.READY -> Icons.Rounded.CheckCircle
                    ShizukuStatus.NOT_INSTALLED -> Icons.Rounded.Download
                    ShizukuStatus.OUTDATED -> Icons.Rounded.Update
                    ShizukuStatus.PERMISSION_NEEDED -> Icons.Rounded.Key
                    ShizukuStatus.NOT_RUNNING -> Icons.Rounded.PlayArrow
                },
                polygon = if (ready) MaterialShapes.Cookie9Sided else MaterialShapes.SoftBurst,
                container = if (ready) cs.primary else cs.tertiary,
                content = if (ready) cs.onPrimary else cs.onTertiary,
                size = 48.dp,
            )
            Spacer(Modifier.width(16.dp))
            Column {
                Text(text.title, style = MaterialTheme.typography.titleMedium,
                    color = if (ready) cs.onPrimaryContainer else cs.onTertiaryContainer)
                Text(text.body, style = MaterialTheme.typography.bodyMedium,
                    color = if (ready) cs.onPrimaryContainer else cs.onTertiaryContainer)
            }
        }
        if (!ready) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when (status) {
                    ShizukuStatus.NOT_INSTALLED, ShizukuStatus.OUTDATED ->
                        Button(onClick = { launch(urlIntent(ShizukuManager.DOWNLOAD_URL)) }) { Text("İndir") }
                    ShizukuStatus.NOT_RUNNING ->
                        Button(onClick = { ShizukuManager.launchIntent()?.let(launch) }) { Text("Shizuku'yu aç") }
                    ShizukuStatus.PERMISSION_NEEDED ->
                        Button(onClick = { ShizukuManager.requestPermission() }) { Text("İzin ver") }
                    ShizukuStatus.READY -> Unit
                }
                OutlinedButton(onClick = onOpenSetup) { Text("Kurulum yardımcısı") }
            }
        }
    }
}
