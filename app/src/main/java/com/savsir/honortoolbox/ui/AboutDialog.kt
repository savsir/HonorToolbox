package com.savsir.honortoolbox.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.savsir.honortoolbox.BuildConfig
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.app
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.features.theme.OverlayApplier
import com.savsir.honortoolbox.str
import com.savsir.honortoolbox.ui.components.Badge
import com.savsir.honortoolbox.ui.components.ExpressiveSheet
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.ShapedIcon
import com.savsir.honortoolbox.ui.components.rememberLauncher
import com.savsir.honortoolbox.ui.components.urlIntent

/** App version and what is known about this phone, for bug reports and key contributions. */
@Composable
fun AboutDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val messenger = LocalMessenger.current
    val launch = rememberLauncher()
    val d = context.app.device
    val cs = MaterialTheme.colorScheme
    val osLine = d.magicOs?.let { "MagicOS $it" } ?: d.emui?.let { "EMUI $it" } ?: "—"
    val shizukuLine = ShizukuManager.serviceUid()?.let { if (it == 0) "root" else "shell (uid $it)" }
        ?: stringResource(R.string.about_shizuku_not_running)
    val copyText = stringResource(
        R.string.about_details,
        "${d.brand} ${d.model} (${d.device})",
        d.magicOs ?: "—",
        d.emui ?: "—",
        d.sdk,
        d.buildId,
        stringResource(if (d.isChinaRom) R.string.common_yes else R.string.common_no),
        stringResource(if (OverlayApplier.isSupported) R.string.about_overlay_supported else R.string.about_overlay_unsupported),
        shizukuLine,
    )

    val rows = listOf(
        stringResource(R.string.about_label_model) to "${d.brand} ${d.model} (${d.device})",
        stringResource(R.string.about_label_os) to "$osLine · Android ${Build.VERSION.RELEASE} (SDK ${d.sdk})",
        stringResource(R.string.about_label_build) to d.buildId,
        stringResource(R.string.about_label_china_rom) to stringResource(if (d.isChinaRom) R.string.common_yes else R.string.common_no),
        stringResource(R.string.about_label_overlay) to stringResource(if (OverlayApplier.isSupported) R.string.about_overlay_supported else R.string.about_overlay_unsupported),
        "Shizuku" to shizukuLine,
    )

    ExpressiveSheet(onDismiss = onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ShapedIcon(
                icon = Icons.Rounded.Build,
                polygon = MaterialShapes.Cookie9Sided,
                container = cs.primaryContainer,
                content = cs.onPrimaryContainer,
                size = 52.dp,
            )
            Spacer(Modifier.width(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Honor Toolbox", style = MaterialTheme.typography.headlineSmall)
                Badge("v${BuildConfig.VERSION_NAME}", cs.secondaryContainer, cs.onSecondaryContainer)
            }
        }

        val itemColors = ListItemDefaults.segmentedColors(containerColor = cs.surfaceContainerHigh)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            rows.forEachIndexed { i, (label, value) ->
                SegmentedListItem(
                    onClick = {},
                    shapes = ListItemDefaults.segmentedShapes(i, rows.size),
                    colors = itemColors,
                    trailingContent = {
                        Text(value, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    },
                ) {
                    Text(label, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        FilledTonalButton(
            onClick = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("HonorToolbox device info", copyText))
                messenger.show(str(R.string.common_copied))
            },
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.about_copy_info))
        }
        OutlinedButton(
            onClick = { launch(urlIntent(BuildConfig.SUPPORT_URL)) },
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Rounded.Forum, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.support_title))
        }
    }
}
