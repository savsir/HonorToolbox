package com.savsir.honortoolbox.features.theme.schedule

import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.str
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.components.CardNote
import com.savsir.honortoolbox.ui.components.ConnectedChoiceRow
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.ToolSwitch
import com.savsir.honortoolbox.ui.components.segmentShape
import kotlinx.coroutines.launch
import java.util.Calendar

/** Settings of [ThemeSchedule]: the day and night themes, and when to switch. */
@Composable
fun ThemeScheduleScreen(nav: Navigator) {
    val context = LocalContext.current
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val shizuku by ShizukuManager.status.collectAsStateWithLifecycle()
    val lastRun by ThemeSchedule.lastRun.collectAsStateWithLifecycle()

    var enabled by remember { mutableStateOf(ThemeSchedule.isEnabled(context)) }
    var mode by remember { mutableStateOf(ThemeSchedule.mode(context)) }
    var day by remember { mutableStateOf(ThemeSchedule.dayTheme(context)) }
    var night by remember { mutableStateOf(ThemeSchedule.nightTheme(context)) }
    var dayStart by remember { mutableStateOf(ThemeSchedule.dayStart(context)) }
    var nightStart by remember { mutableStateOf(ThemeSchedule.nightStart(context)) }
    var themes by remember { mutableStateOf<List<ThemeSchedule.ThemeFile>?>(null) }
    var picking by remember { mutableStateOf<Boolean?>(null) } // true: night theme, false: day theme
    var pickingTime by remember { mutableStateOf<Boolean?>(null) } // true: night start, false: day start
    var applying by remember { mutableStateOf(false) }

    LaunchedEffect(shizuku.isReady) {
        if (shizuku.isReady) themes = ThemeSchedule.listThemes()
    }

    fun labelOf(file: String?) = file?.let { ThemeSchedule.ThemeFile(it).label }
    val bothChosen = day != null && night != null

    ToolScaffold(
        needsShizuku = true,
        title = stringResource(R.string.theme_schedule_title),
        subtitle = stringResource(R.string.theme_schedule_subtitle),
        onBack = nav::back,
    ) {
        item(key = "info") { InfoText(stringResource(R.string.theme_schedule_info)) }

        item(key = "toggle") {
            SegmentCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.theme_schedule_toggle), style = MaterialTheme.typography.titleMedium)
                        Text(
                            when {
                                !bothChosen -> stringResource(R.string.theme_schedule_pick_both)
                                !enabled -> stringResource(R.string.theme_schedule_state_off)
                                mode == ThemeSchedule.Mode.DARK_MODE -> stringResource(R.string.theme_schedule_state_dark_mode)
                                else -> stringResource(
                                    R.string.theme_schedule_state_next,
                                    formatTime(context, ThemeSchedule.nextSwitchMillis(context)),
                                )
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    ToolSwitch(
                        checked = enabled,
                        enabled = enabled || (shizuku.isReady && bothChosen),
                        onCheckedChange = { on ->
                            ThemeSchedule.setEnabled(context, on)
                            enabled = on
                        },
                    )
                }
                lastRun?.let { run ->
                    CardNote(
                        if (run.error == null) {
                            stringResource(R.string.theme_schedule_last_ok, labelOf(run.file) ?: run.file, formatTime(context, run.timeMillis))
                        } else {
                            stringResource(R.string.theme_schedule_last_failed, labelOf(run.file) ?: run.file, run.error)
                        }
                    )
                }
            }
        }

        item(key = "themes-header") { SectionHeader(stringResource(R.string.theme_schedule_themes)) }
        item(key = "day-theme") {
            ThemeRow(
                index = 0,
                night = false,
                label = labelOf(day),
                onClick = { picking = false },
            )
        }
        item(key = "night-theme") {
            ThemeRow(
                index = 1,
                night = true,
                label = labelOf(night),
                onClick = { picking = true },
            )
        }

        item(key = "when-header") { SectionHeader(stringResource(R.string.theme_schedule_when)) }
        item(key = "mode") {
            SegmentCard(shape = segmentShape(0, if (mode == ThemeSchedule.Mode.TIMES) 3 else 1)) {
                ConnectedChoiceRow(
                    options = ThemeSchedule.Mode.entries,
                    selected = mode,
                    onSelect = {
                        mode = it
                        ThemeSchedule.setMode(context, it)
                    },
                ) {
                    stringResource(
                        if (it == ThemeSchedule.Mode.TIMES) R.string.theme_schedule_mode_times else R.string.theme_schedule_mode_dark,
                    )
                }
                CardNote(
                    stringResource(
                        if (mode == ThemeSchedule.Mode.TIMES) R.string.theme_schedule_mode_times_note
                        else R.string.theme_schedule_mode_dark_note,
                    )
                )
            }
        }
        if (mode == ThemeSchedule.Mode.TIMES) {
            item(key = "day-start") {
                TimeRow(1, 3, stringResource(R.string.theme_schedule_day_start), dayStart) { pickingTime = false }
            }
            item(key = "night-start") {
                TimeRow(2, 3, stringResource(R.string.theme_schedule_night_start), nightStart) { pickingTime = true }
            }
        }

        item(key = "apply-now") {
            SegmentCard(modifier = Modifier.padding(top = 16.dp)) {
                Text(stringResource(R.string.theme_schedule_apply_now_body), style = MaterialTheme.typography.bodyMedium)
                FilledTonalButton(
                    enabled = shizuku.isReady && bothChosen && !applying,
                    onClick = {
                        applying = true
                        scope.launch {
                            val r = ThemeSchedule.sync(context, force = true)
                            applying = false
                            messenger.show(
                                when {
                                    r == null -> str(R.string.theme_schedule_pick_both)
                                    r.isSuccess -> str(R.string.theme_schedule_applied, r.stdout)
                                    else -> str(R.string.common_error, r.output)
                                }
                            )
                        }
                    },
                ) { Text(stringResource(R.string.theme_schedule_apply_now)) }
            }
        }
    }

    picking?.let { forNight ->
        ThemePickerDialog(
            themes = themes,
            selected = if (forNight) night else day,
            title = stringResource(if (forNight) R.string.theme_schedule_night_theme else R.string.theme_schedule_day_theme),
            onPick = { file ->
                if (forNight) {
                    night = file
                    ThemeSchedule.setNightTheme(context, file)
                } else {
                    day = file
                    ThemeSchedule.setDayTheme(context, file)
                }
                picking = null
            },
            onDismiss = { picking = null },
        )
    }

    pickingTime?.let { forNight ->
        TimePickerDialog(
            minutes = if (forNight) nightStart else dayStart,
            onPick = { m ->
                if (forNight) {
                    nightStart = m
                    ThemeSchedule.setNightStart(context, m)
                } else {
                    dayStart = m
                    ThemeSchedule.setDayStart(context, m)
                }
                pickingTime = null
            },
            onDismiss = { pickingTime = null },
        )
    }
}

@Composable
private fun ThemeRow(index: Int, night: Boolean, label: String?, onClick: () -> Unit) {
    val shape = segmentShape(index, 2)
    SegmentCard(modifier = Modifier.clip(shape).clickable(onClick = onClick), shape = shape) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (night) Icons.Rounded.DarkMode else Icons.Rounded.LightMode,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                Text(
                    stringResource(if (night) R.string.theme_schedule_night_theme else R.string.theme_schedule_day_theme),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    label ?: stringResource(R.string.theme_schedule_not_chosen),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun TimeRow(index: Int, count: Int, title: String, minutes: Int, onClick: () -> Unit) {
    val context = LocalContext.current
    val shape = segmentShape(index, count)
    SegmentCard(modifier = Modifier.clip(shape).clickable(onClick = onClick), shape = shape) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text(
                formatMinutes(context, minutes),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun ThemePickerDialog(
    themes: List<ThemeSchedule.ThemeFile>?,
    selected: String?,
    title: String,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            when {
                themes == null -> Text(stringResource(R.string.common_loading))
                themes.isEmpty() -> Text(stringResource(R.string.theme_schedule_no_themes))
                else -> Column(Modifier.verticalScroll(rememberScrollState())) {
                    themes.forEach { t ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectable(selected = t.file == selected, role = Role.RadioButton) { onPick(t.file) }
                                .padding(vertical = 4.dp),
                        ) {
                            RadioButton(selected = t.file == selected, onClick = null)
                            Text(t.label, modifier = Modifier.padding(start = 12.dp))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
}

@Composable
private fun TimePickerDialog(minutes: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val state = rememberTimePickerState(minutes / 60, minutes % 60, DateFormat.is24HourFormat(context))
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { TimePicker(state = state) },
        confirmButton = { TextButton(onClick = { onPick(state.hour * 60 + state.minute) }) { Text(stringResource(R.string.common_ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
}

private fun formatMinutes(context: android.content.Context, minutes: Int): String {
    val cal = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, minutes / 60)
        set(Calendar.MINUTE, minutes % 60)
    }
    return DateFormat.getTimeFormat(context).format(cal.time)
}

private fun formatTime(context: android.content.Context, millis: Long): String =
    DateFormat.getTimeFormat(context).format(java.util.Date(millis))
