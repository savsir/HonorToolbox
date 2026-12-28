package com.savsir.honortoolbox.features.notiflight

import android.Manifest
import android.annotation.SuppressLint
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.Notifications
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.features.theme.ColorPicker
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.components.CardNote
import com.savsir.honortoolbox.ui.components.ConnectedChoiceRow
import com.savsir.honortoolbox.ui.components.ExpressiveSheet
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.LoadingBlock
import com.savsir.honortoolbox.ui.components.PlaceholderSwatch
import com.savsir.honortoolbox.ui.components.SearchField
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.ToolSwitch
import com.savsir.honortoolbox.ui.components.segmentColors
import com.savsir.honortoolbox.ui.components.segmentShape
import kotlin.math.roundToInt

/** Turns [NotificationLight] on or off, sets how it looks and for which apps and categories it shows. */
@SuppressLint("InlinedApi")
@Composable
fun NotificationLightScreen(nav: Navigator) {
    val context = LocalContext.current
    val vm: NotificationLightViewModel = viewModel()
    val shizuku by ShizukuManager.status.collectAsStateWithLifecycle()
    val state by NotificationLight.state.collectAsStateWithLifecycle()
    var on by remember { mutableStateOf(NotificationLight.isEnabled(context)) }
    var place by remember { mutableStateOf(NotificationLight.place(context)) }
    var gap by remember { mutableFloatStateOf(NotificationLight.gap(context).toFloat()) }
    var mode by remember { mutableStateOf(NotificationLight.colorMode(context)) }
    var color by remember { mutableStateOf(NotificationLight.color(context)) }
    var strength by remember { mutableFloatStateOf(NotificationLight.strength(context).toFloat()) }
    var seconds by remember { mutableFloatStateOf(NotificationLight.seconds(context)) }
    var quiet by remember { mutableStateOf(NotificationLight.quiet(context)) }
    var open by remember { mutableStateOf<NotifyingApp?>(null) }
    // The switch needs Android 13, which also asks before showing the service's notification
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(shizuku.isReady) { if (shizuku.isReady) vm.reload() }

    ToolScaffold(
        title = stringResource(R.string.notif_light_title),
        subtitle = stringResource(R.string.notif_light_subtitle),
        onBack = nav::back,
        needsShizuku = true,
        help = stringResource(R.string.notif_light_info) + "\n\n" + stringResource(R.string.island_bank),
    ) {
        if (!NotificationLight.supported) item(key = "unsupported") { InfoText(stringResource(R.string.island_unsupported)) }
        item(key = "toggle") {
            SegmentCard(shape = segmentShape(0, if (on) 5 else 1)) {
                SwitchRow(
                    title = stringResource(R.string.notif_light_toggle),
                    note = stringResource(
                        when {
                            !on -> R.string.common_off
                            state != NotificationLight.State.WATCHING -> R.string.helper_waiting
                            vm.chosen.isEmpty() -> R.string.notif_light_state_no_apps
                            else -> R.string.notif_light_state_on
                        },
                    ),
                    checked = on,
                    enabled = on || (NotificationLight.supported && shizuku.isReady),
                ) { checked ->
                    if (checked && !Notifications.canNotify(context)) {
                        askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    NotificationLight.setEnabled(context, checked)
                    on = checked
                }
            }
        }
        // Nothing below matters while the light is off
        if (!on) return@ToolScaffold
        item(key = "place") {
            SegmentCard(shape = segmentShape(1, 5)) {
                Text(stringResource(R.string.notif_light_place), style = MaterialTheme.typography.titleSmall)
                ConnectedChoiceRow(
                    options = NotificationLight.Place.entries,
                    selected = place,
                    onSelect = {
                        NotificationLight.setPlace(context, it)
                        place = it
                    },
                ) { stringResource(it.labelRes) }
                if (place == NotificationLight.Place.CAMERA) {
                    Text(
                        stringResource(R.string.notif_light_gap, gap.roundToInt()),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    SettingSlider(gap, NotificationLight.GAP_RANGE, { gap = it }) {
                        NotificationLight.setGap(context, gap.roundToInt())
                        NotificationLight.preview(context)
                    }
                    CardNote(stringResource(R.string.notif_light_camera_note))
                }
            }
        }
        item(key = "color") {
            SegmentCard(shape = segmentShape(2, 5)) {
                Text(stringResource(R.string.island_color), style = MaterialTheme.typography.titleSmall)
                // Too many for one row
                NotificationLight.ColorMode.entries.chunked(3).forEach { row ->
                    ConnectedChoiceRow(
                        options = row,
                        selected = mode,
                        onSelect = {
                            NotificationLight.setColorMode(context, it)
                            mode = it
                        },
                    ) { stringResource(it.labelRes) }
                }
                when (mode) {
                    NotificationLight.ColorMode.APP -> CardNote(stringResource(R.string.notif_light_color_app_note))
                    NotificationLight.ColorMode.ICON -> CardNote(stringResource(R.string.notif_light_color_icon_note))
                    else -> Unit
                }
                if (mode == NotificationLight.ColorMode.CUSTOM) {
                    ColorPicker(
                        argb = color,
                        onChange = {
                            NotificationLight.setColor(context, it)
                            color = it
                        },
                    )
                }
            }
        }
        item(key = "strength") {
            SegmentCard(shape = segmentShape(3, 5)) {
                Text(
                    stringResource(R.string.island_strength, strength.roundToInt()),
                    style = MaterialTheme.typography.titleSmall,
                )
                SettingSlider(strength, NotificationLight.STRENGTH_RANGE, { strength = it }) {
                    NotificationLight.setStrength(context, strength.roundToInt())
                }
                Text(
                    stringResource(R.string.notif_light_seconds, seconds),
                    style = MaterialTheme.typography.titleSmall,
                )
                Slider(
                    value = seconds,
                    onValueChange = { seconds = (it * 2).roundToInt() / 2f },
                    onValueChangeFinished = { NotificationLight.setSeconds(context, seconds) },
                    valueRange = NotificationLight.SECONDS_RANGE,
                    steps = 8,
                )
                FilledTonalButton(
                    onClick = { NotificationLight.preview(context) },
                    enabled = state == NotificationLight.State.WATCHING,
                ) { Text(stringResource(R.string.island_try)) }
            }
        }
        item(key = "quiet") {
            SegmentCard(shape = segmentShape(4, 5)) {
                SwitchRow(
                    title = stringResource(R.string.notif_light_quiet),
                    note = stringResource(R.string.notif_light_quiet_note),
                    checked = quiet,
                ) {
                    NotificationLight.setQuiet(context, it)
                    quiet = it
                }
            }
        }

        val apps = vm.apps
        when {
            apps != null -> {
                item(key = "search") { SearchField(vm.query) { vm.query = it } }
                val query = vm.query.trim()
                val found = apps.filter {
                    query.isEmpty() || it.label.contains(query, true) || it.packageName.contains(query, true)
                }
                val (chosen, others) = found.partition { it.packageName in vm.chosen }
                if (found.isEmpty()) item(key = "no-match") { InfoText(stringResource(R.string.debloat_no_match)) }
                if (chosen.isNotEmpty()) {
                    item(key = "chosen") { SectionHeader(stringResource(R.string.notif_light_section_chosen, chosen.size)) }
                    appRows(chosen, vm) { open = it }
                }
                if (others.isNotEmpty()) {
                    item(key = "others") { SectionHeader(stringResource(R.string.notif_light_section_others, others.size)) }
                    appRows(others, vm) { open = it }
                }
                item(key = "apps-note") { InfoText(stringResource(R.string.notif_light_apps_note)) }
            }
            vm.failed -> item(key = "failed") {
                SegmentCard(Modifier.padding(top = 20.dp)) {
                    CardNote(stringResource(R.string.notif_light_apps_failed))
                    Button(onClick = vm::reload, enabled = shizuku.isReady, shapes = ButtonDefaults.shapes()) {
                        Text(stringResource(R.string.common_retry))
                    }
                }
            }
            shizuku.isReady -> item(key = "loading") { LoadingBlock() }
        }
    }

    open?.let { item -> ChannelSheet(item, vm) { open = null } }
}

@Composable
private fun SwitchRow(
    title: String, note: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        ToolSwitch(checked = checked, enabled = enabled, onCheckedChange = onChange)
    }
}

@Composable
private fun SettingSlider(value: Float, range: IntRange, onChange: (Float) -> Unit, onDone: () -> Unit) {
    Slider(
        value = value,
        onValueChange = onChange,
        onValueChangeFinished = onDone,
        valueRange = range.first.toFloat()..range.last.toFloat(),
    )
}

private fun LazyListScope.appRows(
    apps: List<NotifyingApp>,
    vm: NotificationLightViewModel,
    onClick: (NotifyingApp) -> Unit,
) {
    itemsIndexed(apps, key = { _, app -> app.packageName }) { i, app ->
        val ids = vm.chosen[app.packageName]
        SegmentedListItem(
            onClick = { onClick(app) },
            shapes = ListItemDefaults.segmentedShapes(i, apps.size),
            colors = segmentColors(),
            leadingContent = { AppIcon(vm, app.packageName) },
            supportingContent = {
                Text(
                    when {
                        ids == null -> pluralStringResource(R.plurals.notif_light_channels, app.channels.size, app.channels.size)
                        ids.isEmpty() -> stringResource(R.string.notif_light_all)
                        else -> app.channels.filter { it.id in ids }.joinToString { it.name }
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
        ) { Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

@Composable
private fun AppIcon(vm: NotificationLightViewModel, pkg: String) {
    val icon by produceState(vm.cachedIcon(pkg), pkg) { value = vm.icon(pkg) }
    icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(40.dp)) } ?: PlaceholderSwatch(40.dp)
}

/** The categories of one app to choose from. */
@Composable
private fun ChannelSheet(app: NotifyingApp, vm: NotificationLightViewModel, onDismiss: () -> Unit) {
    ExpressiveSheet(onDismiss = onDismiss, title = app.label, subtitle = stringResource(R.string.notif_light_sheet_note)) {
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false)) {
            item {
                SwitchRow(
                    title = stringResource(R.string.notif_light_all),
                    note = stringResource(R.string.notif_light_all_note),
                    checked = vm.chosen[app.packageName]?.isEmpty() == true,
                ) { vm.setAll(app, it) }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
            }
            items(app.channels) { channel ->
                val checked = vm.isChosen(app, channel)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                        .toggleable(checked, role = Role.Checkbox) { vm.setChannel(app, channel, it) }
                        .padding(vertical = 8.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(channel.name, style = MaterialTheme.typography.bodyLarge)
                        if (!channel.sounding) {
                            Text(
                                stringResource(
                                    if (channel.blocked) R.string.notif_light_channel_off else R.string.notif_light_channel_silent,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Checkbox(checked = checked, onCheckedChange = null)
                }
            }
        }
    }
}
