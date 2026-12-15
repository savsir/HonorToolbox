package com.savsir.honortoolbox.features.keys

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.data.Tweak
import com.savsir.honortoolbox.data.TweakStatus
import com.savsir.honortoolbox.ui.components.ConfidenceBadge
import com.savsir.honortoolbox.ui.components.ToolSwitch
import com.savsir.honortoolbox.ui.components.segmentColors

/** Technical location string for a tweak, e.g. `secure/key = 0 (1/0)` or package name + state. */
@Composable
fun tweakWhereText(status: TweakStatus): String {
    val absent = stringResource(R.string.setting_absent)
    return when (val t = status.tweak) {
        is Tweak.Setting -> stringResource(R.string.tweak_setting_where, t.ref.toString(), status.current ?: absent, t.onValue, t.offValue)
        is Tweak.Package -> "${t.packageName} · ${status.current?.lowercase() ?: absent}"
    }
}

/** One tweak with its badges, optional technical key/package line, and an on/off switch. */
@Composable
fun TweakRow(
    status: TweakStatus,
    index: Int,
    count: Int,
    enabled: Boolean,
    showTechnicalDetails: Boolean = true,
    onInspect: (() -> Unit)? = null,
    onToggle: (Boolean) -> Unit,
) {
    val t = status.tweak
    SegmentedListItem(
        onClick = { onInspect?.invoke() ?: status.isOn?.let { onToggle(!it) } },
        enabled = enabled && status.present,
        shapes = ListItemDefaults.segmentedShapes(index, count),
        colors = segmentColors(),
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (t.description.isNotBlank()) {
                    Text(t.description, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (showTechnicalDetails) {
                    Text(
                        tweakWhereText(status),
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ConfidenceBadge(t.confidence)
                    if (!status.matchesDevice) {
                        com.savsir.honortoolbox.ui.components.Badge(
                            stringResource(R.string.tweak_other_device),
                            MaterialTheme.colorScheme.errorContainer,
                            MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }
        },
        trailingContent = {
            when (val on = status.isOn) {
                null -> Text(if (status.present) "?" else stringResource(R.string.tweak_missing), color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> ToolSwitch(checked = on, enabled = enabled && status.present, onCheckedChange = onToggle)
            }
        },
    ) { Text(t.title) }
}
