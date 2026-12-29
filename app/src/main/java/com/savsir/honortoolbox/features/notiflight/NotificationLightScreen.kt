package com.savsir.honortoolbox.features.notiflight

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.Notifications
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.components.CardNote
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.LoadingBlock
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.ShapedIcon
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.ToolSwitch
import com.savsir.honortoolbox.ui.components.segmentColors
import com.savsir.honortoolbox.ui.components.segmentShape

/** Turns [NotificationLight] on or off; below that how the light looks and when it is shown, in one line each, and the chosen apps. */
@SuppressLint("InlinedApi")
@Composable
fun NotificationLightScreen(nav: Navigator) {
    val context = LocalContext.current
    val vm: NotificationLightViewModel = viewModel()
    val shizuku by ShizukuManager.status.collectAsStateWithLifecycle()
    val state by NotificationLight.state.collectAsStateWithLifecycle()
    var on by remember { mutableStateOf(NotificationLight.isEnabled(context)) }
    val lookState = remember { mutableStateOf(LightLook.current(context)) }
    val look by lookState
    var adding by rememberSaveable { mutableStateOf(false) }
    var editingLook by rememberSaveable { mutableStateOf(false) }
    var editingWhen by rememberSaveable { mutableStateOf(false) }
    var open by remember { mutableStateOf<NotifyingApp?>(null) }
    val doNotDisturb = rememberDoNotDisturb()
    // The switch needs Android 13, which also asks before showing the service's notification
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(shizuku.isReady) { if (shizuku.isReady) vm.reload() }

    val apps = vm.apps
    if (adding && apps != null) {
        BackHandler { adding = false }
        AddAppsScreen(vm, apps, onOpen = { open = it }, onBack = { adding = false })
    } else if (editingLook) {
        BackHandler { editingLook = false }
        LookScreen(
            state = lookState,
            canTry = state == NotificationLight.State.WATCHING,
            onBack = { editingLook = false },
        )
    } else {
        ToolScaffold(
            title = stringResource(R.string.notif_light_title),
            subtitle = stringResource(R.string.notif_light_subtitle),
            onBack = nav::back,
            needsShizuku = true,
            help = stringResource(R.string.notif_light_info) + "\n\n" + stringResource(R.string.island_bank),
        ) {
            if (!NotificationLight.supported) {
                item(key = "unsupported") { InfoText(stringResource(R.string.island_unsupported)) }
            }
            item(key = "toggle") {
                val silenced = on && look.quiet && doNotDisturb
                SegmentCard(shape = segmentShape(0, if (on) 3 else 1)) {
                    SwitchRow(
                        title = stringResource(R.string.notif_light_toggle),
                        note = stringResource(
                            when {
                                !on -> R.string.common_off
                                state != NotificationLight.State.WATCHING -> R.string.helper_waiting
                                vm.chosen.isEmpty() -> R.string.notif_light_state_no_apps
                                silenced -> R.string.notif_light_state_dnd
                                else -> R.string.notif_light_state_on
                            },
                        ),
                        checked = on,
                        enabled = on || (NotificationLight.supported && shizuku.isReady),
                        warn = silenced,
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

            item(key = "look") {
                SettingsRow(
                    title = stringResource(R.string.notif_light_look),
                    summary = stringResource(
                        R.string.notif_light_look_summary,
                        stringResource(look.place.labelRes), stringResource(look.effectRes), look.seconds,
                    ),
                    icon = Icons.Rounded.Palette,
                    index = 1,
                ) { editingLook = true }
            }
            item(key = "when") {
                val times = listOfNotNull(
                    stringResource(R.string.notif_light_when_on),
                    if (look.aod) stringResource(R.string.notif_light_when_aod) else null,
                    if (look.screenOff) stringResource(R.string.notif_light_when_off) else null,
                )
                SettingsRow(
                    title = stringResource(R.string.notif_light_when),
                    summary = times.joinToString(" · "),
                    icon = Icons.Rounded.Schedule,
                    index = 2,
                ) { editingWhen = true }
            }

            item(key = "apps") { SectionHeader(stringResource(R.string.notif_light_section_chosen)) }
            when {
                apps != null -> {
                    val chosen = vm.chosenApps(apps)
                    itemsIndexed(chosen, key = { _, app -> app.packageName }) { i, app ->
                        AppRow(vm, app, i, chosen.size + 1, onClick = { open = app }) {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
                        }
                    }
                    item(key = "add") {
                        SegmentedListItem(
                            onClick = {
                                vm.query = ""
                                adding = true
                            },
                            shapes = ListItemDefaults.segmentedShapes(chosen.size, chosen.size + 1),
                            colors = segmentColors(),
                            leadingContent = { ShapedIcon(Icons.Rounded.Add) },
                        ) { Text(stringResource(R.string.notif_light_add)) }
                    }
                }
                vm.failed -> item(key = "failed") {
                    SegmentCard {
                        CardNote(stringResource(R.string.notif_light_apps_failed))
                        Button(onClick = vm::reload, enabled = shizuku.isReady, shapes = ButtonDefaults.shapes()) {
                            Text(stringResource(R.string.common_retry))
                        }
                    }
                }
                shizuku.isReady -> item(key = "loading") { LoadingBlock() }
                else -> item(key = "not-ready") { InfoText(stringResource(R.string.shizuku_not_ready)) }
            }
        }
    }

    open?.let { item -> ChannelSheet(item, vm) { open = null } }
    if (editingWhen) WhenSheet(lookState) { editingWhen = false }
}

/** Opens settings; [index] is its place in the group of three below the title. */
@Composable
private fun SettingsRow(title: String, summary: String, icon: ImageVector, index: Int, onClick: () -> Unit) {
    SegmentedListItem(
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(index, 3),
        colors = segmentColors(),
        leadingContent = { ShapedIcon(icon) },
        supportingContent = { Text(summary, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        trailingContent = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null) },
    ) { Text(title) }
}

/** Whether do not disturb is on, also when that changes while the screen is shown. */
@Composable
private fun rememberDoNotDisturb(): Boolean {
    val context = LocalContext.current
    val manager = remember { context.getSystemService(NotificationManager::class.java) }
    fun read() = manager.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL
    var on by remember { mutableStateOf(read()) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                on = read()
            }
        }
        ContextCompat.registerReceiver(
            context, receiver, IntentFilter(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        onDispose { context.unregisterReceiver(receiver) }
    }
    return on
}

@Composable
internal fun SwitchRow(
    title: String,
    note: String,
    checked: Boolean,
    enabled: Boolean = true,
    warn: Boolean = false,
    onChange: (Boolean) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(note, style = MaterialTheme.typography.bodySmall, color = if (warn) cs.error else cs.onSurfaceVariant)
        }
        ToolSwitch(checked = checked, enabled = enabled, onCheckedChange = onChange)
    }
}
