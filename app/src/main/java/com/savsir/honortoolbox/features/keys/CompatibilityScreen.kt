package com.savsir.honortoolbox.features.keys

import androidx.compose.ui.res.stringResource
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.ui.components.InfoText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.app
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.data.Debloat
import com.savsir.honortoolbox.data.DebloatItem
import com.savsir.honortoolbox.data.TweakStatus
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.components.Badge
import com.savsir.honortoolbox.ui.components.ConfidenceBadge
import com.savsir.honortoolbox.ui.components.LoadingBlock
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.segmentColors
import kotlinx.coroutines.launch

/** Checks every database key and package against this phone and lists what is really there. */
@Composable
fun CompatibilityScreen(nav: Navigator, tabs: (@Composable () -> Unit)? = null) {
    val context = LocalContext.current
    val app = context.app
    val scope = rememberCoroutineScope()
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    var tweaks by remember { mutableStateOf<List<TweakStatus>?>(null) }
    var packages by remember { mutableStateOf<List<DebloatItem>?>(null) }
    var scanning by remember { mutableStateOf(false) }
    val d = app.device

    ToolScaffold(needsShizuku = true, header = tabs, title = stringResource(R.string.advanced_title), subtitle = stringResource(R.string.compat_subtitle), onBack = nav::back) {
        item {
            SegmentCard {
                Text(stringResource(R.string.compat_question), style = MaterialTheme.typography.titleMedium)
                InfoText(stringResource(R.string.compat_info))
                Button(enabled = status.isReady && !scanning, onClick = {
                    scanning = true
                    scope.launch {
                        tweaks = TweakActions.scan(context, app.keyDatabase.load(), d)
                        packages = Debloat.scan(context)
                        scanning = false
                    }
                }) { Text(stringResource(R.string.compat_scan)) }
            }
        }
        if (scanning) item { LoadingBlock() }
        tweaks?.let { list ->
            val present = list.filter { it.present }
            item { SectionHeader(stringResource(R.string.compat_settings_header, present.size, list.size)) }
            itemsIndexed(list.sortedByDescending { it.present }, key = { _, s -> s.tweak.id }) { i, s ->
                SegmentedListItem(
                    onClick = {},
                    shapes = ListItemDefaults.segmentedShapes(i, list.size),
                    colors = segmentColors(),
                    supportingContent = {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ConfidenceBadge(s.tweak.confidence)
                            val cs = MaterialTheme.colorScheme
                            if (s.present) Badge(stringResource(R.string.compat_present), cs.primaryContainer, cs.onPrimaryContainer)
                            else Badge(stringResource(R.string.tweak_missing), cs.surfaceContainerHighest, cs.onSurfaceVariant)
                            if (!s.matchesDevice) Badge(stringResource(R.string.compat_other_phone), cs.errorContainer, cs.onErrorContainer)
                        }
                    },
                ) { Text(s.tweak.title) }
            }
        }
        packages?.let { list ->
            item { SectionHeader(stringResource(R.string.compat_apps_header, list.size)) }
            item {
                SegmentCard {
                    list.groupBy { it.entry.risk }.forEach { (risk, items) ->
                        Text(stringResource(R.string.compat_risk_line, risk.label, items.size, items.count { it.state.name != "ENABLED" }))
                    }
                }
            }
        }
    }
}
