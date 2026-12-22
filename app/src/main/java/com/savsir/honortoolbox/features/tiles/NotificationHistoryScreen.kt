package com.savsir.honortoolbox.features.tiles

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.str
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.components.AddTileCard
import com.savsir.honortoolbox.ui.components.CardNote
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.ShapedIcon
import com.savsir.honortoolbox.ui.components.TechDetails
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.segmentShape
import kotlinx.coroutines.launch

@Composable
fun NotificationHistoryScreen(nav: Navigator) {
    val context = LocalContext.current
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    val exists = remember { NotificationHistory.exists(context) }
    var opening by remember { mutableStateOf(false) }

    ToolScaffold(
        needsShizuku = true,
        title = stringResource(R.string.tile_notification_history),
        subtitle = stringResource(R.string.nh_subtitle),
        onBack = nav::back,
    ) {
        item { SectionHeader(stringResource(R.string.tile_notification_history)) }
        item {
            SegmentCard(shape = segmentShape(0, 3)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ShapedIcon(icon = Icons.Rounded.History, polygon = MaterialShapes.Cookie6Sided, size = 44.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.nh_card_title), style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(if (exists) R.string.nh_card_state else R.string.tile_not_on_phone),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                CardNote(stringResource(R.string.nh_body))
                Button(
                    enabled = exists && status.isReady && !opening,
                    onClick = {
                        opening = true
                        scope.launch {
                            try {
                                val r = NotificationHistory.open()
                                if (!r.isSuccess) messenger.show(str(R.string.tile_open_failed))
                            } finally {
                                opening = false
                            }
                        }
                    },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.nh_open_now)) }
            }
        }
        item {
            AddTileCard(
                service = NotificationHistoryTileService::class.java,
                tileLabel = stringResource(R.string.tile_notification_history),
                tileIcon = R.drawable.ic_tile_notification_history,
                title = stringResource(R.string.nh_tile_title),
                body = stringResource(R.string.nh_tile_body),
                button = stringResource(R.string.perf_tile_add),
                manual = stringResource(R.string.nh_tile_manual),
                index = 1,
                count = 3,
            )
        }
        item {
            TechDetails(shape = segmentShape(2, 3), title = stringResource(R.string.nh_how_title)) {
                CardNote(stringResource(R.string.nh_how_body))
                Text(NotificationHistory.COMPONENT.flattenToShortString(), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
