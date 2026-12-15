package com.savsir.honortoolbox.features.performance

import android.app.StatusBarManager
import android.content.ComponentName
import android.graphics.drawable.Icon
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DashboardCustomize
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.str
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.Screen
import com.savsir.honortoolbox.ui.components.CardNote
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.ShapedIcon
import com.savsir.honortoolbox.ui.components.TechDetails
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.ToolSwitch
import com.savsir.honortoolbox.ui.components.segmentColor
import com.savsir.honortoolbox.ui.components.segmentColors
import com.savsir.honortoolbox.ui.components.segmentShape
import kotlinx.coroutines.launch

@Composable
fun PerformanceScreen(nav: Navigator) {
    val context = LocalContext.current
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    var current by remember { mutableStateOf<String?>(null) }
    var onValue by remember { mutableStateOf(PerformanceMode.onValue(context)) }
    var offValue by remember { mutableStateOf(PerformanceMode.offValue(context)) }

    val refreshRate = rememberRefreshRateController()

    suspend fun reload() { current = PerformanceMode.current() }
    LaunchedEffect(status) {
        if (status.isReady) {
            reload()
            refreshRate.reload()
        }
    }

    ToolScaffold(needsShizuku = true, title = stringResource(R.string.home_performance), subtitle = stringResource(R.string.perf_subtitle), onBack = nav::back) {
        item { SectionHeader(stringResource(R.string.tile_performance)) }
        item {
            val cs = MaterialTheme.colorScheme
            val motion = MaterialTheme.motionScheme
            val isOn = current == onValue
            val cardColor by animateColorAsState(
                targetValue = if (isOn) cs.primaryContainer else segmentColor,
                animationSpec = motion.defaultEffectsSpec(),
                label = "perfCardColor",
            )
            val titleColor = if (isOn) cs.onPrimaryContainer else cs.onSurface
            val bodyColor = if (isOn) cs.onPrimaryContainer.copy(alpha = 0.85f) else cs.onSurfaceVariant

            SegmentCard(shape = segmentShape(0, 3), color = cardColor) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ShapedIcon(
                        icon = Icons.Rounded.Bolt,
                        polygon = MaterialShapes.Cookie6Sided,
                        container = if (isOn) cs.primary else cs.secondaryContainer,
                        content = if (isOn) cs.onPrimary else cs.onSecondaryContainer,
                        size = 44.dp,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.tile_performance),
                            style = MaterialTheme.typography.titleMedium,
                            color = titleColor,
                        )
                        Text(
                            when (current) {
                                null -> stringResource(R.string.setting_not_found)
                                onValue -> stringResource(R.string.perf_state_on)
                                else -> stringResource(R.string.perf_state_off)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = bodyColor,
                        )
                    }
                    ToolSwitch(
                        checked = isOn,
                        enabled = status.isReady,
                        onCheckedChange = { on ->
                            scope.launch {
                                val w = PerformanceMode.set(context, on)
                                messenger.show(
                                    if (w.verified) str(if (on) R.string.perf_on else R.string.perf_off)
                                    else str(R.string.write_not_applied, w.before.toString(), w.requested, w.after.toString())
                                )
                                reload()
                            }
                        },
                    )
                }
                Text(
                    stringResource(R.string.perf_tradeoff),
                    style = MaterialTheme.typography.bodyMedium,
                    color = bodyColor,
                )
            }
        }
        item {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val requestTile = {
                    val sbm = context.getSystemService(StatusBarManager::class.java)
                    sbm.requestAddTileService(
                        ComponentName(context, PerformanceTileService::class.java),
                        context.getString(R.string.tile_performance),
                        Icon.createWithResource(context, R.drawable.ic_tile_performance),
                        context.mainExecutor,
                    ) { }
                }
                SegmentedListItem(
                    onClick = requestTile,
                    shapes = ListItemDefaults.segmentedShapes(1, 3),
                    colors = segmentColors(),
                    leadingContent = {
                        ShapedIcon(
                            icon = Icons.Rounded.DashboardCustomize,
                            polygon = MaterialShapes.Cookie4Sided,
                            size = 40.dp,
                        )
                    },
                    supportingContent = { Text(stringResource(R.string.perf_tile_body), maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    trailingContent = {
                        FilledTonalButton(
                            onClick = requestTile,
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Text(stringResource(R.string.perf_tile_add), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    },
                ) {
                    Text(stringResource(R.string.perf_tile_title))
                }
            } else {
                SegmentCard(shape = segmentShape(1, 3)) {
                    Text(stringResource(R.string.perf_tile_title), style = MaterialTheme.typography.titleMedium)
                    CardNote(stringResource(R.string.perf_tile_manual))
                }
            }
        }
        item {
            TechDetails(shape = segmentShape(2, 3), title = stringResource(R.string.perf_advanced_values)) {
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
        item { SectionHeader(stringResource(R.string.perf_refresh_header)) }
        refreshRateItems(refreshRate, ready = status.isReady)
    }
}
