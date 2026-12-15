package com.savsir.honortoolbox.features.performance

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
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
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.ui.components.ConnectedChoiceRow
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.LoadingBlock
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.TechDetails
import com.savsir.honortoolbox.ui.components.segmentShape
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private val RATE_OPTIONS: List<Int?> = listOf(null, 60, 90, 120)

/** State and actions of the refresh rate section, kept by the screen that shows it. */
@Stable
class RefreshRateController(private val context: Context, private val scope: CoroutineScope) {
    var state by mutableStateOf<RefreshRate.State?>(null)
        private set
    var report by mutableStateOf<RefreshRate.Report?>(null)
        private set
    var busy by mutableStateOf(false)
        private set

    suspend fun reload() { state = RefreshRate.state(context) }

    fun lock(hz: Int) {
        busy = true
        scope.launch {
            report = RefreshRate.lock(context, hz)
            reload()
            busy = false
        }
    }

    fun reset() {
        busy = true
        scope.launch {
            report = RefreshRate.reset(context)
            reload()
            busy = false
        }
    }
}

@Composable
fun rememberRefreshRateController(): RefreshRateController {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    return remember(context, scope) { RefreshRateController(context.applicationContext, scope) }
}

/** Locks the display at 60, 90 or 120 Hz, or returns it to automatic, and reports the rate it really runs at. */
fun LazyListScope.refreshRateItems(c: RefreshRateController, ready: Boolean) {
    val s = c.state
    if (s == null) {
        if (ready) item { LoadingBlock() }
        return
    }
    item {
        val cs = MaterialTheme.colorScheme
        SegmentCard(shape = segmentShape(0, 2)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    stringResource(R.string.tile_hz, s.activeHz),
                    style = MaterialTheme.typography.displaySmall,
                    color = cs.primary,
                )
                val locked = s.peak?.toFloatOrNull()?.takeIf { it == s.min?.toFloatOrNull() }?.toInt()
                Surface(
                    shape = CircleShape,
                    color = if (locked != null) cs.primaryContainer else cs.secondaryContainer,
                    contentColor = if (locked != null) cs.onPrimaryContainer else cs.onSecondaryContainer,
                ) {
                    Text(
                        if (locked != null) stringResource(R.string.tile_hz, locked) else stringResource(R.string.tile_refresh_adaptive),
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
            Text(
                stringResource(
                    R.string.refresh_body,
                    s.supported.joinToString(" / ") { "$it Hz" }.ifEmpty { stringResource(R.string.common_unknown) },
                ),
                color = cs.onSurfaceVariant,
            )
            val locked = s.peak?.toFloatOrNull()?.takeIf { it == s.min?.toFloatOrNull() }?.toInt()
            val selectedOption: Int? = if (locked in RATE_OPTIONS) locked else null
            ConnectedChoiceRow(
                options = RATE_OPTIONS,
                selected = selectedOption,
                enabled = !c.busy,
                onSelect = { opt -> if (opt == null) c.reset() else c.lock(opt) },
            ) { opt ->
                if (opt == null) stringResource(R.string.refresh_auto_short) else "$opt Hz"
            }
        }
    }
    item {
        TechDetails(shape = segmentShape(1, 2)) {
            Text(
                "system/peak_refresh_rate = ${s.peak ?: "—"}\n" +
                    "system/min_refresh_rate = ${s.min ?: "—"}\n" +
                    "system/user_refresh_rate = ${s.honor ?: stringResource(R.string.setting_absent)}",
                fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
            )
        }
    }
    c.report?.let { r ->
        item {
            SegmentCard(color = if (r.allVerified) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer) {
                if (r.writes.isEmpty()) Text(stringResource(R.string.refresh_auto_done, r.activeHz))
                if (r.writes.isNotEmpty()) {
                    val target = r.writes.first().requested.toFloatOrNull()?.toInt()
                    Text(
                        if (target == r.activeHz) stringResource(R.string.refresh_running, r.activeHz)
                        else stringResource(R.string.refresh_still, r.activeHz)
                    )
                }
                r.writes.forEach { w ->
                    Text(
                        "${if (w.verified) "✓" else "✗"} ${w.ref}: ${w.before ?: "—"} → ${w.after ?: "—"} (${stringResource(R.string.write_requested, w.requested)})",
                        fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
    item { InfoText(stringResource(R.string.refresh_footer)) }
}
