package com.savsir.honortoolbox.features.setup

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.core.ShizukuStatus
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.components.CardNote
import com.savsir.honortoolbox.ui.components.ConnectedChoiceRow
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.ShapedStepBadge
import com.savsir.honortoolbox.ui.components.ShizukuCard
import com.savsir.honortoolbox.ui.components.TechDetails
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.rememberLauncher
import com.savsir.honortoolbox.ui.components.segmentShape
import com.savsir.honortoolbox.ui.components.urlIntent

private data class Step(
    val title: String,
    val body: String,
    /** Null when the app cannot tell whether the step is done. */
    val done: Boolean?,
    val actions: List<Pair<String, () -> Any?>> = emptyList(),
)

private enum class Mode(@StringRes val label: Int) { SETUP(R.string.setup_mode_first), REBOOT(R.string.setup_mode_reboot) }

private fun globalInt(context: Context, key: String): Int? =
    runCatching { Settings.Global.getInt(context.contentResolver, key) }.getOrNull()

private fun developerSettings() = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)

/** The wireless debugging page has no public action; this component exists on Android 11+ Settings. */
private fun wirelessDebugging() = Intent().setComponent(
    ComponentName("com.android.settings", "com.android.settings.Settings\$WirelessDebuggingActivity")
)

/**
 * Step-by-step Shizuku setup tuned for MagicOS, and a short checklist for after a reboot, when
 * MagicOS turns wireless debugging off and Shizuku has to be started again.
 */
@Composable
fun ShizukuSetupScreen(nav: Navigator) {
    val context = LocalContext.current
    val launch = rememberLauncher()
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    var mode by remember { mutableStateOf(if (ShizukuManager.isInstalled()) Mode.REBOOT else Mode.SETUP) }
    var tick by remember { mutableIntStateOf(0) }

    // Re-check developer settings whenever the user comes back from the Settings app
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { ShizukuManager.refresh(); tick++ }

    val devOn = remember(tick) { globalInt(context, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED)?.let { it == 1 } }
    val adbOn = remember(tick) { globalInt(context, Settings.Global.ADB_ENABLED)?.let { it == 1 } }
    val wifiAdbOn = remember(tick) { globalInt(context, "adb_wifi_enabled")?.let { it == 1 } }
    val installed = status != ShizukuStatus.NOT_INSTALLED
    val running = status == ShizukuStatus.READY || status == ShizukuStatus.PERMISSION_NEEDED || status == ShizukuStatus.OUTDATED

    val openShizuku: () -> Unit = { ShizukuManager.launchIntent()?.let(launch) }
    val openWireless: () -> Unit = { if (!launch(wirelessDebugging())) launch(developerSettings()) }
    val openShizukuApp: () -> Unit = {
        launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ShizukuManager.PACKAGE}")))
    }

    val setupSteps = listOf(
        Step(
            stringResource(R.string.setup_install),
            stringResource(R.string.setup_install_body),
            installed,
            listOf(stringResource(R.string.shizuku_download) to { launch(urlIntent(ShizukuManager.DOWNLOAD_URL)) }),
        ),
        Step(
            stringResource(R.string.setup_dev),
            stringResource(R.string.setup_dev_body),
            devOn,
            listOf(stringResource(R.string.setup_about_phone) to { launch(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)) }),
        ),
        Step(
            stringResource(R.string.setup_debug),
            stringResource(R.string.setup_debug_body),
            if (adbOn == null && wifiAdbOn == null) null else (adbOn == true && wifiAdbOn != false),
            listOf(stringResource(R.string.setup_dev_options) to { launch(developerSettings()) }, stringResource(R.string.setup_wireless_debugging) to openWireless),
        ),
        Step(
            stringResource(R.string.setup_keep),
            stringResource(R.string.setup_keep_body),
            null,
            listOf(
                stringResource(R.string.setup_shizuku_app_info) to openShizukuApp,
                stringResource(R.string.setup_battery_opt) to { launch(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) },
            ),
        ),
        Step(
            stringResource(R.string.setup_start),
            stringResource(R.string.setup_start_body),
            running,
            listOf(stringResource(R.string.shizuku_open) to openShizuku, stringResource(R.string.setup_wireless_debugging) to openWireless),
        ),
        Step(
            stringResource(R.string.setup_allow),
            stringResource(R.string.setup_allow_body),
            status == ShizukuStatus.READY,
            listOf(stringResource(R.string.setup_request_permission) to { ShizukuManager.requestPermission() }),
        ),
    )

    val rebootSteps = listOf(
        Step(
            stringResource(R.string.setup_wifi),
            stringResource(R.string.setup_wifi_body),
            null,
            listOf("Wi-Fi" to { launch(Intent(Settings.ACTION_WIFI_SETTINGS)) }),
        ),
        Step(
            stringResource(R.string.setup_wireless_again),
            stringResource(R.string.setup_wireless_again_body),
            wifiAdbOn,
            listOf(stringResource(R.string.setup_wireless_debugging) to openWireless),
        ),
        Step(
            stringResource(R.string.setup_start),
            stringResource(R.string.setup_restart_body),
            running,
            listOf(stringResource(R.string.shizuku_open) to openShizuku),
        ),
        Step(
            stringResource(R.string.setup_done),
            stringResource(R.string.setup_done_body),
            status == ShizukuStatus.READY,
        ),
    )

    val steps = if (mode == Mode.SETUP) setupSteps else rebootSteps
    val detectable = steps.filter { it.done != null }
    val doneCount = detectable.count { it.done == true }
    val progress by animateFloatAsState(
        targetValue = if (detectable.isEmpty()) 0f else doneCount.toFloat() / detectable.size,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "setupProgress",
    )

    ToolScaffold(
        showCommandLog = true,
        title = stringResource(R.string.setup_assistant),
        subtitle = stringResource(R.string.setup_subtitle),
        onBack = nav::back,
    ) {
        item { ShizukuCard(onOpenSetup = {}) }
        item { ConnectedChoiceRow(Mode.entries, mode, { mode = it }) { stringResource(it.label) } }
        if (detectable.isNotEmpty()) {
            item {
                SegmentCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(R.string.setup_progress, doneCount, detectable.size),
                            style = MaterialTheme.typography.titleSmall,
                        )
                    }
                    LinearWavyProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        steps.forEachIndexed { i, step ->
            item(key = "${mode.name}-$i") { StepCard(i, steps.size, step) }
        }
        item {
            TechDetails {
                CardNote(
                    stringResource(
                        R.string.setup_tech,
                        ShizukuManager.serviceVersion()?.toString() ?: "—",
                        ShizukuManager.serviceUid()?.let { if (it == 0) "root" else "shell" } ?: "—",
                        Build.VERSION.RELEASE,
                    )
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StepCard(index: Int, count: Int, step: Step) {
    val cs = MaterialTheme.colorScheme
    SegmentCard(shape = segmentShape(index, count)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ShapedStepBadge(
                number = index + 1,
                done = step.done == true,
                polygon = MaterialShapes.Cookie9Sided,
            )
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(step.title, style = MaterialTheme.typography.titleMedium)
                if (step.done == null) Text(stringResource(R.string.setup_check_yourself), style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
            }
        }
        Text(step.body, style = MaterialTheme.typography.bodyMedium)
        if (step.actions.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                step.actions.forEach { (label, action) ->
                    FilledTonalButton(onClick = { action() }, shapes = ButtonDefaults.shapes()) { Text(label) }
                }
            }
        }
    }
}
