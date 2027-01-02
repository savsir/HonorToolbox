package com.savsir.honortoolbox.features.china

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontFamily
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.KnownKeys
import com.savsir.honortoolbox.core.Shell
import com.savsir.honortoolbox.core.ShellResult
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.core.SystemSettings
import com.savsir.honortoolbox.str
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.components.ActionRow
import com.savsir.honortoolbox.ui.components.CardNote
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.TechDetails
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.ToolSwitch
import com.savsir.honortoolbox.ui.components.segmentShape
import kotlinx.coroutines.launch

private val VOLTE = KnownKeys.VOLTE
private val AGPS = KnownKeys.ASSISTED_GPS
private val NETWORK_MODE = KnownKeys.PREFERRED_NETWORK_MODE

/** Carrier config keys that gate VoLTE, video calling and Wi-Fi calling in the UI. */
private val CARRIER_KEYS = listOf(
    "carrier_volte_available_bool",
    "carrier_vt_available_bool",
    "carrier_wfc_ims_available_bool",
)

/** Hidden "phone info" screens where the preferred network type (NR/5G included) can be set. */
private val RADIO_INFO = listOf(
    "com.android.phone/.settings.RadioInfo",
    "com.android.settings/.RadioInfo",
    "com.android.settings/.Settings\$TestingSettingsActivity",
)

@Composable
fun NetworkScreen(nav: Navigator) {
    val context = LocalContext.current
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    var volte by remember { mutableStateOf<String?>(null) }
    var agps by remember { mutableStateOf<String?>(null) }
    var mode by remember { mutableStateOf<String?>(null) }
    var hdIcon by remember { mutableStateOf<HdIcon.State?>(null) }
    var hdIconBusy by remember { mutableStateOf(false) }
    var scanThrottle by remember { mutableStateOf<Boolean?>(null) }
    var output by remember { mutableStateOf<String?>(null) }

    suspend fun reload() {
        volte = SystemSettings.get(VOLTE)
        agps = SystemSettings.get(AGPS)
        mode = SystemSettings.get(NETWORK_MODE)
    }
    LaunchedEffect(status) {
        if (status.isReady) {
            reload()
            scanThrottle = WifiScanThrottle.read()
            hdIcon = HdIcon.read()
        }
    }

    fun show(results: List<Pair<String, ShellResult>>) {
        output = results.joinToString("\n\n") { (cmd, r) -> "$ $cmd\n[${r.exitCode}] ${r.output}" }
    }

    fun runCommands(vararg cmds: String) = scope.launch { show(Shell.runAll(cmds.toList())); reload() }

    ToolScaffold(needsShizuku = true, title = stringResource(R.string.home_network), subtitle = stringResource(R.string.net_subtitle), onBack = nav::back, help = stringResource(R.string.net_carrier_body)) {
        item { SectionHeader(stringResource(R.string.net_volte_header)) }
        item {
            SegmentCard(shape = segmentShape(0, 2)) {
                SwitchLine(stringResource(R.string.net_volte), volte, status.isReady) { on ->
                    scope.launch {
                        val w = SystemSettings.putVerified(VOLTE, if (on) "1" else "0")
                        messenger.show(if (w.verified) str(if (on) R.string.net_volte_on else R.string.net_volte_off) else str(R.string.write_failed_readback, w.after.toString()))
                        reload()
                    }
                }
                ActionRow(
                    stringResource(R.string.net_ims_on) to { runCommands("cmd phone ims enable -s 0") },
                    stringResource(R.string.net_ims_off) to { runCommands("cmd phone ims disable -s 0") },
                    enabled = status.isReady,
                )
            }
        }
        item {
            TechDetails(shape = segmentShape(1, 2), title = stringResource(R.string.net_carrier_config)) {
                CardNote(stringResource(R.string.net_carrier_config_body))
                Text(CARRIER_KEYS.joinToString("\n"), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                ActionRow(
                    stringResource(R.string.net_force_on) to {
                        runCommands(*CARRIER_KEYS.map { "cmd phone cc set-value -p $it true" }.toTypedArray())
                    },
                    stringResource(R.string.common_reset) to { runCommands("cmd phone cc clear-values") },
                    enabled = status.isReady,
                )
            }
        }

        item { SectionHeader(stringResource(R.string.net_hd_icon_header)) }
        item {
            SegmentCard {
                HdIconLine(hdIcon, enabled = status.isReady && !hdIconBusy) { hide ->
                    scope.launch {
                        hdIconBusy = true
                        try {
                            val r = HdIcon.setHidden(hide)
                            messenger.show(
                                if (r.isSuccess) str(if (hide) R.string.net_hd_icon_hidden else R.string.net_hd_icon_shown)
                                else str(R.string.net_hd_icon_failed, r.output),
                            )
                            hdIcon = HdIcon.read()
                        } finally {
                            hdIconBusy = false
                        }
                    }
                }
            }
        }

        item { SectionHeader("5G") }
        item {
            SegmentCard {
                CardNote(stringResource(R.string.net_5g_body))
                Text("global/preferred_network_mode = ${mode ?: "—"}", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                ActionRow(
                    stringResource(R.string.net_open_phone_info) to {
                        scope.launch {
                            val tried = mutableListOf<Pair<String, ShellResult>>()
                            for (c in RADIO_INFO) {
                                val cmd = "am start -n ${Shell.quote(c)}"
                                val r = Shell.run(cmd)
                                tried += cmd to r
                                if (r.isSuccess && !r.output.contains("Error", true)) break
                            }
                            show(tried)
                        }
                    },
                    enabled = status.isReady,
                )
            }
        }

        item { SectionHeader("Wi-Fi") }
        item {
            SegmentCard {
                SwitchLine(
                    stringResource(R.string.net_scan_throttle),
                    scanThrottle?.let { if (it) "1" else "0" },
                    status.isReady && scanThrottle != null,
                ) { on ->
                    scope.launch {
                        val r = WifiScanThrottle.set(on)
                        messenger.show(
                            if (r.isSuccess) str(if (on) R.string.net_scan_throttle_on else R.string.net_scan_throttle_off)
                            else str(R.string.net_scan_throttle_failed, r.output),
                        )
                        scanThrottle = WifiScanThrottle.read()
                    }
                }
                CardNote(stringResource(R.string.net_scan_throttle_body))
            }
        }

        item { SectionHeader(stringResource(R.string.net_location_header)) }
        item {
            SegmentCard {
                SwitchLine(stringResource(R.string.net_agps), agps, status.isReady) { on ->
                    scope.launch {
                        val w = SystemSettings.putVerified(AGPS, if (on) "1" else "0")
                        messenger.show(if (w.verified) str(if (on) R.string.net_agps_on else R.string.net_agps_off) else str(R.string.write_failed_readback, w.after.toString()))
                        reload()
                    }
                }
                CardNote(stringResource(R.string.net_supl_body))
                ActionRow(
                    stringResource(R.string.net_location_on) to { runCommands("cmd location set-location-enabled true") },
                    stringResource(R.string.net_show_supl) to { runCommands("dumpsys location | grep -iE 'supl|lpp|xtra|ntp_server' | head -40") },
                    enabled = status.isReady,
                )
            }
        }

        output?.let { text ->
            item { SectionHeader(stringResource(R.string.net_output_header)) }
            item {
                SegmentCard {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.net_output_header),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("output", text))
                            messenger.show(str(R.string.common_copied))
                        }) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = stringResource(R.string.common_copy))
                        }
                        IconButton(onClick = { output = null }) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.common_clear))
                        }
                    }
                    Text(text.take(4000), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

/** [state] is null until it has been read. */
@Composable
private fun HdIconLine(state: HdIcon.State?, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.net_hd_icon))
            Text(
                stringResource(if (state?.sims?.isEmpty() == true) R.string.net_hd_icon_none else R.string.net_hd_icon_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        ToolSwitch(
            checked = state?.hidden == true,
            enabled = enabled && state != null && state.hasRoot && state.sims.isNotEmpty(),
            onCheckedChange = onChange,
        )
    }
    if (state?.sims?.isEmpty() != true) {
        CardNote(stringResource(if (state?.hasRoot == false) R.string.net_hd_icon_no_root else R.string.net_hd_icon_root))
    }
}

@Composable
private fun SwitchLine(label: String, value: String?, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label)
            Text(when (value) { null -> stringResource(R.string.net_not_found); "1" -> stringResource(R.string.common_on); else -> stringResource(R.string.common_off) }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        ToolSwitch(checked = value == "1", enabled = enabled, onCheckedChange = onChange)
    }
}
