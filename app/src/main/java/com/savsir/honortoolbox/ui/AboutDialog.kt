package com.savsir.honortoolbox.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import com.savsir.honortoolbox.BuildConfig
import com.savsir.honortoolbox.R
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
                stringResource(
                    R.string.about_details,
                    "${d.brand} ${d.model} (${d.device})",
                    d.magicOs ?: "—",
                    d.emui ?: "—",
                    d.sdk,
                    d.buildId,
                    stringResource(if (d.isChinaRom) R.string.common_yes else R.string.common_no),
                    stringResource(if (OverlayApplier.isSupported) R.string.about_overlay_supported else R.string.about_overlay_unsupported),
                    ShizukuManager.serviceUid()?.let { if (it == 0) "root" else "shell (uid $it)" }
                        ?: stringResource(R.string.about_shizuku_not_running),
                ),
                fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
            )
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_close)) } },
    )
}
