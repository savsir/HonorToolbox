package com.savsir.honortoolbox.features.keys

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.app
import com.savsir.honortoolbox.data.Debloat
import com.savsir.honortoolbox.data.DebloatItem
import com.savsir.honortoolbox.data.TweakStatus
import com.savsir.honortoolbox.ui.components.Badge
import com.savsir.honortoolbox.ui.components.CardNote
import com.savsir.honortoolbox.ui.components.ConfidenceBadge
import com.savsir.honortoolbox.ui.components.LoadingBlock
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.segmentColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Stable
class CompatibilityState(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    private val app = context.app
    var tweaks by mutableStateOf<List<TweakStatus>?>(null)
    var packages by mutableStateOf<List<DebloatItem>?>(null)
    var scanning by mutableStateOf(false)

    fun scan() {
        scanning = true
        scope.launch {
            tweaks = TweakActions.scan(context, app.keyDatabase.load(), app.device)
            packages = Debloat.scan(context)
            scanning = false
        }
    }
}

@Composable
fun rememberCompatibilityState(): CompatibilityState {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    return remember { CompatibilityState(context, scope) }
}

/** Checks every database key and package against this phone and lists what is really there. */
fun LazyListScope.compatibilityItems(state: CompatibilityState, ready: Boolean) {
    item(key = "compat-scan") {
        SegmentCard {
            Text(stringResource(R.string.compat_question), style = MaterialTheme.typography.titleMedium)
            CardNote(stringResource(R.string.compat_info))
            Button(
                enabled = ready && !state.scanning,
                onClick = state::scan,
                shapes = ButtonDefaults.shapes(),
            ) { Text(stringResource(R.string.compat_scan)) }
        }
    }
    if (state.scanning) item(key = "compat-loading") { LoadingBlock() }
    state.tweaks?.let { list ->
        val present = list.filter { it.present }
        item(key = "compat-settings-h") { SectionHeader(stringResource(R.string.compat_settings_header, present.size, list.size)) }
        itemsIndexed(list.sortedByDescending { it.present }, key = { _, s -> "compat-${s.tweak.id}" }) { i, s ->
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
    state.packages?.let { list ->
        item(key = "compat-apps-h") { SectionHeader(stringResource(R.string.compat_apps_header, list.size)) }
        item(key = "compat-apps") {
            SegmentCard {
                list.groupBy { it.entry.risk }.forEach { (risk, items) ->
                    Text(stringResource(R.string.compat_risk_line, risk.label, items.size, items.count { it.state.name != "ENABLED" }))
                }
            }
        }
    }
}
