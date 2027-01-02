package com.savsir.honortoolbox.features.aod

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.str
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.components.CardNote
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.TechDetails
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.ToolSwitch
import com.savsir.honortoolbox.ui.components.WarningCard
import com.savsir.honortoolbox.ui.components.segmentShape
import kotlinx.coroutines.launch

/** The all-day always-on display, also on phones whose own settings do not offer it. */
@Composable
fun AodScreen(nav: Navigator) {
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    var state by remember { mutableStateOf<AodAllDay.State?>(null) }

    // On every resume, since the mode and the AOD switch can be changed in the phone's settings
    LifecycleResumeEffect(status) {
        if (status.isReady) scope.launch { state = AodAllDay.read() }
        onPauseOrDispose { }
    }

    val s = state
    ToolScaffold(
        needsShizuku = true,
        title = stringResource(R.string.aod_title),
        subtitle = stringResource(R.string.aod_subtitle),
        onBack = nav::back,
    ) {
        if (s != null && s.supported && !s.aodOn) {
            item(key = "aod-off") {
                WarningCard(stringResource(R.string.aod_off_title), stringResource(R.string.aod_off_body))
            }
        }
        item(key = "aod-all-day") {
            SegmentCard(shape = segmentShape(0, 2)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.aod_all_day))
                        Text(
                            stringResource(if (s?.supported == false) R.string.setting_not_found else R.string.aod_all_day_sub),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    ToolSwitch(
                        checked = s?.allDay == true,
                        enabled = status.isReady && s?.supported == true,
                        onCheckedChange = { on ->
                            scope.launch {
                                val w = AodAllDay.set(on)
                                messenger.show(
                                    if (w.verified) str(if (on) R.string.aod_all_day_on else R.string.aod_all_day_off)
                                    else str(R.string.write_failed_readback, w.after.toString()),
                                )
                                state = AodAllDay.read()
                            }
                        },
                    )
                }
                CardNote(stringResource(R.string.aod_all_day_body))
                if (s?.hiddenBySystem == true) CardNote(stringResource(R.string.aod_hidden_body))
            }
        }
        item(key = "aod-tech") {
            TechDetails(shape = segmentShape(1, 2)) {
                CardNote(stringResource(R.string.aod_tech_body))
            }
        }
    }
}
