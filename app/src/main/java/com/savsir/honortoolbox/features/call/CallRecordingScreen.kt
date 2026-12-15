package com.savsir.honortoolbox.features.call

import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontFamily
import androidx.core.content.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.app
import com.savsir.honortoolbox.core.KnownKeys
import com.savsir.honortoolbox.core.Packages
import com.savsir.honortoolbox.core.SettingRef
import com.savsir.honortoolbox.core.SettingsTable
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.core.SystemSettings
import com.savsir.honortoolbox.str
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.components.ActionRow
import com.savsir.honortoolbox.ui.components.CardNote
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.NoticeCard
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.TechDetails
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.ToolSwitch
import com.savsir.honortoolbox.ui.components.segmentColors
import com.savsir.honortoolbox.ui.components.segmentShape
import kotlinx.coroutines.launch

private const val KEY = KnownKeys.CALL_RECORDING
private const val PREF_ACCEPTED = "call_recording_legal_accepted"
private val DIALERS = listOf("com.hihonor.contacts", "com.huawei.contacts", "com.android.contacts", "com.android.dialer")

/**
 * Turns on Honor's own call recorder in the phone app (`enable_record_auto_key`). The table the key
 * lives in differs between builds, so it is looked up in all three before writing. Recording is
 * only offered after the legal notice has been accepted.
 */
@Composable
fun CallRecordingScreen(nav: Navigator) {
    val context = LocalContext.current
    val prefs = context.app.prefs
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    var accepted by remember { mutableStateOf(prefs.getBoolean(PREF_ACCEPTED, false)) }
    var ref by remember { mutableStateOf<SettingRef?>(null) }
    var value by remember { mutableStateOf<String?>(null) }
    var located by remember { mutableStateOf(false) }

    suspend fun reload() {
        val tables = SystemSettings.locate(KEY)
        located = tables.isNotEmpty()
        ref = SettingRef(tables.firstOrNull() ?: SettingsTable.SYSTEM, KEY)
        value = ref?.let { SystemSettings.get(it) }
    }
    LaunchedEffect(status) { if (status.isReady) reload() }

    ToolScaffold(needsShizuku = true, title = stringResource(R.string.home_call_recording), subtitle = stringResource(R.string.call_subtitle), onBack = nav::back) {
        item {
            NoticeCard(
                title = stringResource(R.string.call_legal_title),
                text = stringResource(R.string.call_legal_body),
                icon = Icons.Rounded.WarningAmber,
                collapsible = accepted,
                initiallyExpanded = !accepted,
            )
        }
        item {
            val toggleAccepted = {
                val next = !accepted
                accepted = next
                prefs.edit { putBoolean(PREF_ACCEPTED, next) }
            }
            SegmentedListItem(
                onClick = toggleAccepted,
                shapes = ListItemDefaults.segmentedShapes(0, 3),
                colors = segmentColors(),
                leadingContent = {
                    Checkbox(checked = accepted, onCheckedChange = {
                        accepted = it
                        prefs.edit { putBoolean(PREF_ACCEPTED, it) }
                    })
                },
            ) {
                Text(stringResource(R.string.call_legal_accept))
            }
        }
        item {
            SegmentCard(shape = segmentShape(1, 3)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.call_toggle), style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (value == "1") stringResource(R.string.call_state_on) else stringResource(R.string.common_off),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    ToolSwitch(
                        checked = value == "1",
                        enabled = accepted && status.isReady && ref != null,
                        onCheckedChange = { on ->
                            val r = ref ?: return@ToolSwitch
                            scope.launch {
                                val w = SystemSettings.putVerified(r, if (on) "1" else "0")
                                messenger.show(
                                    if (w.verified) str(if (on) R.string.call_on_done else R.string.common_turned_off)
                                    else str(R.string.write_failed_readback, w.after.toString())
                                )
                                reload()
                            }
                        },
                    )
                }
                if (status.isReady && !located) {
                    CardNote(stringResource(R.string.call_missing_key))
                }
                ActionRow(
                    stringResource(R.string.call_restart_dialer) to {
                        scope.launch {
                            val dialer = DIALERS.firstOrNull { Packages.exists(context, it) }
                            if (dialer == null) messenger.show(str(R.string.call_no_dialer))
                            else messenger.result(Packages.forceStop(dialer), str(R.string.call_dialer_restarted))
                        }
                    },
                    stringResource(R.string.call_open_dialpad) to {
                        runCatching { context.startActivity(Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    },
                    enabled = status.isReady,
                )
            }
        }
        item {
            TechDetails(shape = segmentShape(2, 3)) {
                Text(
                    "${ref ?: "system/$KEY"} = ${value ?: stringResource(R.string.setting_absent)}",
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item { InfoText(stringResource(R.string.call_where_files)) }
    }
}
