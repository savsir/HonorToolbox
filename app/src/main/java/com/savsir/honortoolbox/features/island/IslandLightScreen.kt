package com.savsir.honortoolbox.features.island

import android.Manifest
import android.annotation.SuppressLint
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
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
import com.savsir.honortoolbox.features.theme.ColorPicker
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.components.CardNote
import com.savsir.honortoolbox.ui.components.ConnectedChoiceRow
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.ToolSwitch
import com.savsir.honortoolbox.ui.components.segmentShape

/** Turns [IslandLight] on or off and sets its colours and strength. */
@SuppressLint("InlinedApi")
@Composable
fun IslandLightScreen(nav: Navigator) {
    val context = LocalContext.current
    val shizuku by ShizukuManager.status.collectAsStateWithLifecycle()
    val state by IslandLight.state.collectAsStateWithLifecycle()
    var on by remember { mutableStateOf(IslandLight.isEnabled(context)) }
    var mode by remember { mutableStateOf(IslandLight.colorMode(context)) }
    var color by remember { mutableStateOf(IslandLight.color(context)) }
    var strength by remember { mutableFloatStateOf(IslandLight.strength(context).toFloat()) }
    // The switch needs Android 13, which also asks before showing the service's notification
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    ToolScaffold(
        title = stringResource(R.string.island_title),
        subtitle = stringResource(R.string.island_subtitle),
        onBack = nav::back,
        showCommandLog = true,
        help = stringResource(R.string.island_info) + "\n\n" + stringResource(R.string.island_bank),
    ) {
        if (!IslandLight.supported) item { InfoText(stringResource(R.string.island_unsupported)) }
        item {
            SegmentCard(shape = segmentShape(0, 3)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.island_toggle), style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(
                                when {
                                    !on -> R.string.island_state_off
                                    state == IslandLight.State.WATCHING -> R.string.island_state_on
                                    else -> R.string.island_state_waiting
                                },
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    ToolSwitch(
                        checked = on,
                        enabled = on || (IslandLight.supported && shizuku.isReady),
                        onCheckedChange = { checked ->
                            if (checked && !Notifications.canNotify(context)) {
                                askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                            IslandLight.setEnabled(context, checked)
                            on = checked
                        },
                    )
                }
            }
        }
        item {
            SegmentCard(shape = segmentShape(1, 3)) {
                Text(stringResource(R.string.island_color), style = MaterialTheme.typography.titleSmall)
                ConnectedChoiceRow(
                    options = IslandLight.ColorMode.entries,
                    selected = mode,
                    onSelect = {
                        IslandLight.setColorMode(context, it)
                        mode = it
                    },
                ) { stringResource(it.labelRes) }
                when (mode) {
                    IslandLight.ColorMode.COVER -> CardNote(stringResource(R.string.island_color_cover_note))
                    IslandLight.ColorMode.CUSTOM -> ColorPicker(
                        argb = color,
                        onChange = {
                            IslandLight.setColor(context, it)
                            color = it
                        },
                    )
                    else -> Unit
                }
            }
        }
        item {
            SegmentCard(shape = segmentShape(2, 3)) {
                Text(
                    stringResource(R.string.island_strength, strength.toInt()),
                    style = MaterialTheme.typography.titleSmall,
                )
                Slider(
                    value = strength,
                    onValueChange = { strength = it },
                    onValueChangeFinished = { IslandLight.setStrength(context, strength.toInt()) },
                    valueRange = IslandLight.STRENGTH_RANGE.first.toFloat()..IslandLight.STRENGTH_RANGE.last.toFloat(),
                )
                FilledTonalButton(
                    onClick = { IslandLight.preview(context) },
                    enabled = on && state == IslandLight.State.WATCHING,
                ) { Text(stringResource(R.string.island_try)) }
            }
        }
    }
}
