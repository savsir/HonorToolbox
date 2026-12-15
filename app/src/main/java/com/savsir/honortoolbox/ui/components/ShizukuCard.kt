package com.savsir.honortoolbox.ui.components

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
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
 * Shizuku is ready, for use at the top of feature screens. When ready and non-compact, renders a
 * single-row status pill so tools stay immediately visible.
 */
@Composable
fun ShizukuCard(onOpenSetup: () -> Unit, compact: Boolean = false) {
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    if (compact && status.isReady) return
    val launch = rememberLauncher()
    val cs = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme

    AnimatedContent(
        targetState = status,
        transitionSpec = {
            fadeIn(motion.defaultEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec())
        },
        label = "shizukuCard",
    ) { current ->
        val text = describe(current)
        if (current.isReady) {
            Surface(
                onClick = onOpenSetup,
                shape = RoundedCornerShape(24.dp),
                color = cs.primaryContainer,
                contentColor = cs.onPrimaryContainer,
                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ShapedIcon(
                        icon = Icons.Rounded.CheckCircle,
                        polygon = MaterialShapes.Cookie9Sided,
                        container = cs.primary,
                        content = cs.onPrimary,
                        size = 34.dp,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(text.title),
                            style = MaterialTheme.typography.titleSmall,
                            color = cs.onPrimaryContainer,
                        )
                        Text(
                            stringResource(text.body),
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onPrimaryContainer.copy(alpha = 0.82f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = cs.onPrimaryContainer.copy(alpha = 0.7f),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        } else {
            SegmentCard(color = cs.tertiaryContainer) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ShapedIcon(
                        icon = when (current) {
                            ShizukuStatus.NOT_INSTALLED -> Icons.Rounded.Download
                            ShizukuStatus.OUTDATED -> Icons.Rounded.Update
                            ShizukuStatus.PERMISSION_NEEDED -> Icons.Rounded.Key
                            ShizukuStatus.NOT_RUNNING -> Icons.Rounded.PlayArrow
                            ShizukuStatus.READY -> Icons.Rounded.CheckCircle
                        },
                        polygon = MaterialShapes.SoftBurst,
                        container = cs.tertiary,
                        content = cs.onTertiary,
                        size = 48.dp,
                    )
                    Spacer(Modifier.width(16.dp))
                    Column {
                        Text(
                            stringResource(text.title),
                            style = MaterialTheme.typography.titleMedium,
                            color = cs.onTertiaryContainer,
                        )
                        Text(
                            stringResource(text.body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = cs.onTertiaryContainer,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (current) {
                        ShizukuStatus.NOT_INSTALLED, ShizukuStatus.OUTDATED ->
                            Button(
                                onClick = { launch(urlIntent(ShizukuManager.DOWNLOAD_URL)) },
                                shapes = ButtonDefaults.shapes(),
                            ) { Text(stringResource(R.string.shizuku_download)) }
                        ShizukuStatus.NOT_RUNNING ->
                            Button(
                                onClick = { ShizukuManager.launchIntent()?.let(launch) },
                                shapes = ButtonDefaults.shapes(),
                            ) { Text(stringResource(R.string.shizuku_open)) }
                        ShizukuStatus.PERMISSION_NEEDED ->
                            Button(
                                onClick = { ShizukuManager.requestPermission() },
                                shapes = ButtonDefaults.shapes(),
                            ) { Text(stringResource(R.string.shizuku_grant)) }
                        ShizukuStatus.READY -> Unit
                    }
                    OutlinedButton(
                        onClick = onOpenSetup,
                        shapes = ButtonDefaults.shapes(),
                    ) { Text(stringResource(R.string.setup_assistant)) }
                }
            }
        }
    }
}
