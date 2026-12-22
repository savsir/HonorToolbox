package com.savsir.honortoolbox.features.tiles

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.features.performance.PerformanceMode
import com.savsir.honortoolbox.features.performance.PerformanceTileService
import com.savsir.honortoolbox.str
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.Screen
import com.savsir.honortoolbox.ui.components.AddTileCard
import com.savsir.honortoolbox.ui.components.CardNote
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.TechDetails
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.segmentShape

/** The app's Quick Settings tiles: a card to add each one, with what it needs to work. */
@Composable
fun QuickTilesScreen(nav: Navigator) {
    val context = LocalContext.current
    val messenger = LocalMessenger.current
    var onValue by remember { mutableStateOf(PerformanceMode.onValue(context)) }
    var offValue by remember { mutableStateOf(PerformanceMode.offValue(context)) }
    val historyExists = remember { NotificationHistory.exists(context) }

    ToolScaffold(
        needsShizuku = true,
        title = stringResource(R.string.quick_tiles_title),
        subtitle = stringResource(R.string.quick_tiles_subtitle),
        onBack = nav::back,
    ) {
        item { SectionHeader(stringResource(R.string.tile_performance)) }
        item {
            AddTileCard(
                service = PerformanceTileService::class.java,
                tileLabel = stringResource(R.string.tile_performance),
                tileIcon = R.drawable.ic_tile_performance,
                title = stringResource(R.string.perf_tile_title),
                body = stringResource(R.string.perf_tile_body),
                button = stringResource(R.string.perf_tile_add),
                manual = stringResource(R.string.perf_tile_manual),
                index = 0,
                count = 2,
            )
        }
        item {
            TechDetails(shape = segmentShape(1, 2), title = stringResource(R.string.perf_advanced_values)) {
                CardNote(stringResource(R.string.perf_advanced_body))
                PerformanceMode.KNOWN_VALUES.forEach { (v, label) -> Text("$v → $label") }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(onValue, { onValue = it.trim() }, label = { Text(stringResource(R.string.perf_on_value)) }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(offValue, { offValue = it.trim() }, label = { Text(stringResource(R.string.perf_off_value)) }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        enabled = onValue.isNotEmpty() && offValue.isNotEmpty() && onValue != offValue,
                        onClick = { PerformanceMode.setValues(context, onValue, offValue); messenger.show(str(R.string.saved)) },
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.common_save)) }
                    OutlinedButton(
                        onClick = { nav.go(Screen.ADVANCED, "hunter") },
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.hunter_title)) }
                }
            }
        }

        item { SectionHeader(stringResource(R.string.tile_notification_history)) }
        item {
            AddTileCard(
                service = NotificationHistoryTileService::class.java,
                tileLabel = stringResource(R.string.tile_notification_history),
                tileIcon = R.drawable.ic_tile_notification_history,
                title = stringResource(R.string.nh_tile_title),
                body = stringResource(if (historyExists) R.string.nh_tile_body else R.string.tile_not_on_phone),
                button = stringResource(R.string.perf_tile_add),
                manual = stringResource(R.string.nh_tile_manual),
                index = 0,
                count = 2,
            )
        }
        item {
            TechDetails(shape = segmentShape(1, 2), title = stringResource(R.string.nh_how_title)) {
                CardNote(stringResource(R.string.nh_how_body))
                Text(NotificationHistory.COMPONENT.flattenToShortString(), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
