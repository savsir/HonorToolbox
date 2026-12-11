package com.savsir.honortoolbox.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import com.savsir.honortoolbox.BuildConfig
import com.savsir.honortoolbox.app
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.features.theme.OverlayApplier

/** App version and what is known about this phone, for bug reports and key contributions. */
@Composable
fun AboutDialog(onDismiss: () -> Unit) {
    val d = LocalContext.current.app.device
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Honor Toolbox ${BuildConfig.VERSION_NAME}") },
        text = {
            Text(
                "Model: ${d.brand} ${d.model} (${d.device})\n" +
                    "MagicOS: ${d.magicOs ?: "—"}   EMUI: ${d.emui ?: "—"}\n" +
                    "Android SDK: ${d.sdk}\n" +
                    "Yapı: ${d.buildId}\n" +
                    "Çin sürümü: ${if (d.isChinaRom) "evet" else "hayır"}\n" +
                    "Tema uygulama: ${if (OverlayApplier.isSupported) "destekleniyor" else "yok (Android 12 gerekir)"}\n" +
                    "Shizuku: ${ShizukuManager.serviceUid()?.let { if (it == 0) "root" else "shell (uid $it)" } ?: "çalışmıyor"}",
                fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
            )
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Kapat") } },
    )
}
