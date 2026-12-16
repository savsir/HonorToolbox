package com.savsir.honortoolbox.features.media

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.Notifications
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.ToolSwitch
import com.savsir.honortoolbox.ui.components.rememberLauncher
import com.savsir.honortoolbox.ui.components.segmentShape

/** Turns [VolumeSkip] on or off and sets how long a press counts as a long press. */
@Composable
fun VolumeSkipScreen(nav: Navigator) {
    val context = LocalContext.current
    val launch = rememberLauncher()
    val shizuku by ShizukuManager.status.collectAsStateWithLifecycle()
    val state by VolumeSkip.state.collectAsStateWithLifecycle()
    var enabled by remember { mutableStateOf(VolumeSkip.isEnabled(context)) }
    var longPress by remember { mutableFloatStateOf(VolumeSkip.longPressMs(context).toFloat()) }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val ignoresBattery = remember {
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
    }

    ToolScaffold(
        title = stringResource(R.string.volume_skip_title),
        subtitle = stringResource(R.string.volume_skip_subtitle),
        onBack = nav::back,
    ) {
        item { InfoText(stringResource(R.string.volume_skip_info)) }
        item {
            SegmentCard(shape = segmentShape(0, 2)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.volume_skip_toggle), style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(
                                when {
                                    !enabled -> R.string.volume_skip_state_off
                                    state == VolumeSkip.State.LISTENING -> R.string.volume_skip_state_listening
                                    else -> R.string.volume_skip_state_waiting
                                },
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    ToolSwitch(
                        checked = enabled,
                        enabled = enabled || shizuku.isReady,
                        onCheckedChange = { on ->
                            if (on && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !Notifications.canNotify(context)) {
                                askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                            VolumeSkip.setEnabled(context, on)
                            enabled = on
                        },
                    )
                }
            }
        }
        item {
            SegmentCard(shape = segmentShape(1, 2)) {
                Text(
                    stringResource(R.string.volume_skip_long_press, longPress.toInt()),
                    style = MaterialTheme.typography.titleSmall,
                )
                Slider(
                    value = longPress,
                    onValueChange = { longPress = it },
                    onValueChangeFinished = { VolumeSkip.setLongPressMs(context, longPress.toInt()) },
                    valueRange = VolumeSkip.LONG_PRESS_RANGE.first.toFloat()..VolumeSkip.LONG_PRESS_RANGE.last.toFloat(),
                    steps = (VolumeSkip.LONG_PRESS_RANGE.last - VolumeSkip.LONG_PRESS_RANGE.first) / 100 - 1,
                )
            }
        }
        if (!ignoresBattery) {
            item {
                SegmentCard {
                    Text(stringResource(R.string.volume_skip_battery), style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(onClick = {
                        launch(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                    }) { Text(stringResource(R.string.volume_skip_battery_button)) }
                }
            }
        }
    }
}
