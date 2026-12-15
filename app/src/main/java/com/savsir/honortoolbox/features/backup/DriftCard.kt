package com.savsir.honortoolbox.features.backup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SyncProblem
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.app
import com.savsir.honortoolbox.core.Change
import com.savsir.honortoolbox.core.ChangeJournal
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.str
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.ShapedIcon
import kotlinx.coroutines.launch

private const val PREF_HIDDEN = "drift_hidden_signature"
private var lastDrifted: List<Change> = emptyList()

/** Identifies one set of reset changes, so that hiding the card lasts until something else resets. */
private fun signature(changes: List<Change>) = changes.map { it.id }.sorted().joinToString("|").hashCode().toString()

/**
 * Journal entries the phone no longer holds (after a system update or a reset), unless the user
 * hid the card for exactly this set. Empty while Shizuku is not running.
 */
class DriftState(val changes: List<Change>, val hide: () -> Unit, val refresh: () -> Unit)

@Composable
fun rememberDrift(): DriftState {
    val prefs = LocalContext.current.app.prefs
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    val journal by ChangeJournal.changes.collectAsStateWithLifecycle()
    var drifted by remember { mutableStateOf(if (status.isReady && journal.isNotEmpty()) lastDrifted else emptyList()) }
    var tick by remember { mutableStateOf(0) }
    var hidden by remember { mutableStateOf(prefs.getString(PREF_HIDDEN, null)) }

    val lastAutoRun by AutoReapply.lastRun.collectAsStateWithLifecycle()

    LaunchedEffect(status, journal, tick, lastAutoRun) {
        val result = if (status.isReady && journal.isNotEmpty()) ChangeJournal.driftedChanges() else emptyList()
        lastDrifted = result
        drifted = result
    }
    val visible = drifted.takeIf { it.isNotEmpty() && signature(it) != hidden }.orEmpty()
    return DriftState(
        changes = visible,
        hide = {
            val sig = signature(drifted)
            prefs.edit { putString(PREF_HIDDEN, sig) }
            hidden = sig
        },
        refresh = { tick++ },
    )
}

/** Home screen card: some changes were undone by the system; re-apply them or look closer. */
@Composable
fun DriftCard(drift: DriftState, onDetails: () -> Unit) {
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val count = drift.changes.size
    val cs = MaterialTheme.colorScheme

    SegmentCard(color = cs.tertiaryContainer) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ShapedIcon(
                icon = Icons.Rounded.SyncProblem,
                polygon = MaterialShapes.SoftBurst,
                container = cs.tertiary,
                content = cs.onTertiary,
                size = 40.dp,
            )
            Spacer(Modifier.width(12.dp))
            Text(
                pluralStringResource(R.plurals.drift_title, count, count),
                style = MaterialTheme.typography.titleMedium,
                color = cs.onTertiaryContainer,
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            stringResource(R.string.drift_body),
            color = cs.onTertiaryContainer,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                enabled = !busy,
                shapes = ButtonDefaults.shapes(),
                onClick = {
                    busy = true
                    scope.launch {
                        val ok = drift.changes.count { ChangeJournal.reapply(it) }
                        messenger.show(str(R.string.reapplied_count, ok, count))
                        busy = false
                        drift.refresh()
                    }
                },
            ) { Text(stringResource(R.string.reapply)) }
            TextButton(onClick = onDetails) { Text(stringResource(R.string.common_details)) }
            TextButton(onClick = drift.hide) { Text(stringResource(R.string.common_hide)) }
        }
    }
}

/**
 * Shown when the change journal could not be read or saved: without it, undo and re-apply after a
 * system update lose track of the original values.
 */
@Composable
fun JournalProblemCard(problem: String) {
    SegmentCard(color = MaterialTheme.colorScheme.errorContainer) {
        Text(stringResource(R.string.journal_problem_title), style = MaterialTheme.typography.titleMedium)
        Text(problem, color = MaterialTheme.colorScheme.onErrorContainer)
        TextButton(onClick = ChangeJournal::dismissStorageProblem) { Text(stringResource(R.string.common_ok)) }
    }
}
