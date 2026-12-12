package com.savsir.honortoolbox.ui.components

import androidx.annotation.StringRes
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.core.ShizukuStatus

private data class StatusText(@StringRes val title: Int, @StringRes val body: Int)

private fun describe(status: ShizukuStatus) = when (status) {
    ShizukuStatus.NOT_INSTALLED -> StatusText(
        R.string.shizuku_not_installed,
        R.string.shizuku_not_installed_body,
    )
    ShizukuStatus.NOT_RUNNING -> StatusText(
        R.string.shizuku_not_running,
        R.string.shizuku_not_running_body,
    )
    ShizukuStatus.OUTDATED -> StatusText(R.string.shizuku_outdated, R.string.shizuku_outdated_body)
    ShizukuStatus.PERMISSION_NEEDED -> StatusText(R.string.shizuku_permission, R.string.shizuku_permission_body)
    ShizukuStatus.READY -> StatusText(R.string.shizuku_ready, R.string.shizuku_ready_body)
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
                Text(stringResource(text.title), style = MaterialTheme.typography.titleMedium,
                    color = if (ready) cs.onPrimaryContainer else cs.onTertiaryContainer)
                Text(stringResource(text.body), style = MaterialTheme.typography.bodyMedium,
                    color = if (ready) cs.onPrimaryContainer else cs.onTertiaryContainer)
            }
        }
        if (!ready) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when (status) {
                    ShizukuStatus.NOT_INSTALLED, ShizukuStatus.OUTDATED ->
                        Button(onClick = { launch(urlIntent(ShizukuManager.DOWNLOAD_URL)) }) { Text(stringResource(R.string.shizuku_download)) }
                    ShizukuStatus.NOT_RUNNING ->
                        Button(onClick = { ShizukuManager.launchIntent()?.let(launch) }) { Text(stringResource(R.string.shizuku_open)) }
                    ShizukuStatus.PERMISSION_NEEDED ->
                        Button(onClick = { ShizukuManager.requestPermission() }) { Text(stringResource(R.string.shizuku_grant)) }
                    ShizukuStatus.READY -> Unit
                }
                OutlinedButton(onClick = onOpenSetup) { Text(stringResource(R.string.setup_assistant)) }
            }
        }
    }
}
