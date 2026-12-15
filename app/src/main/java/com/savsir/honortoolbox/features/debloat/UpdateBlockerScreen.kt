package com.savsir.honortoolbox.features.debloat

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.MaterialShapes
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.Packages
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.str
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.components.ConfirmDialog
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.NoticeCard
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.ShapedIcon
import com.savsir.honortoolbox.ui.components.TechDetails
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.ToolSwitch
import com.savsir.honortoolbox.ui.components.segmentShape
import kotlinx.coroutines.launch

/** Over-the-air update services: new Honor builds, then older Honor/Huawei builds. */
private val OUC_PACKAGES = listOf(
    "com.hihonor.ouc" to R.string.ub_new_honor,
    "com.huawei.android.hwouc" to R.string.ub_old_honor,
)

/** Blocks system updates by disabling the OTA client for the user; enabling it undoes the block. */
@Composable
fun UpdateBlockerScreen(nav: Navigator) {
    val context = LocalContext.current
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    var states by remember { mutableStateOf(OUC_PACKAGES.associate { it.first to Packages.state(context, it.first) }) }
    var confirm by remember { mutableStateOf<String?>(null) }

    fun reload() { states = OUC_PACKAGES.associate { it.first to Packages.state(context, it.first) } }
    LaunchedEffect(status) { reload() }
    val cs = MaterialTheme.colorScheme

    ToolScaffold(needsShizuku = true, title = stringResource(R.string.home_update_blocker), subtitle = stringResource(R.string.ub_subtitle), onBack = nav::back) {
        item {
            NoticeCard(
                title = stringResource(R.string.ub_warning_title),
                text = stringResource(R.string.ub_warning_body),
                icon = Icons.Rounded.WarningAmber,
                collapsible = true,
                initiallyExpanded = true,
            )
        }
        val present = OUC_PACKAGES.filter { states[it.first] != Packages.State.MISSING }
        if (present.isEmpty()) {
            item { InfoText(stringResource(R.string.ub_none)) }
        }
        present.forEachIndexed { i, (pkg, label) ->
            item(key = pkg) {
                val state = states[pkg]
                val blocked = state == Packages.State.DISABLED || state == Packages.State.UNINSTALLED
                SegmentCard(shape = segmentShape(i, present.size)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ShapedIcon(
                            icon = if (blocked) Icons.Rounded.Block else Icons.Rounded.SystemUpdate,
                            polygon = if (blocked) MaterialShapes.SoftBurst else MaterialShapes.Cookie6Sided,
                            container = if (blocked) cs.tertiaryContainer else cs.secondaryContainer,
                            content = if (blocked) cs.onTertiaryContainer else cs.onSecondaryContainer,
                            size = 42.dp,
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(if (blocked) R.string.ub_blocked else R.string.ub_enabled), style = MaterialTheme.typography.titleMedium)
                            Text(stringResource(label), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        }
                        ToolSwitch(checked = blocked, enabled = status.isReady) { block ->
                            if (block) confirm = pkg
                            else scope.launch {
                                val r = if (state == Packages.State.UNINSTALLED) Packages.restore(pkg) else Packages.enable(pkg)
                                messenger.result(r, str(R.string.ub_reenabled))
                                reload()
                            }
                        }
                    }
                }
            }
        }
        item {
            TechDetails {
                if (present.isNotEmpty()) {
                    Text(
                        present.joinToString("\n") { it.first },
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
                Text(
                    stringResource(R.string.ub_tech),
                    fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }

    confirm?.let { pkg ->
        ConfirmDialog(
            title = stringResource(R.string.ub_confirm_title),
            text = stringResource(R.string.ub_confirm_body),
            confirm = stringResource(R.string.ub_block),
            destructive = true,
            onConfirm = {
                scope.launch {
                    messenger.result(Packages.disable(pkg), str(R.string.ub_blocked))
                    reload()
                }
            },
            onDismiss = { confirm = null },
        )
    }
}
