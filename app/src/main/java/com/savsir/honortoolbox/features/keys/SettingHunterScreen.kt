package com.savsir.honortoolbox.features.keys

import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.app
import com.savsir.honortoolbox.core.SettingRef
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.core.SystemSettings
import com.savsir.honortoolbox.data.Confidence
import com.savsir.honortoolbox.data.DeviceMatch
import com.savsir.honortoolbox.data.KeyCategory
import com.savsir.honortoolbox.data.Tweak
import com.savsir.honortoolbox.str
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.LoadingBlock
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.Messenger
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.segmentColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** One key that differs between the two snapshots. */
data class SettingChange(val ref: SettingRef, val before: String?, val after: String?)

/** Keys that change on their own all the time and would drown the real change. */
private val NOISY = Regex("""(?i)(time|timestamp|_count$|last_|uptime|battery|volume_|alarm|wifi_.*rssi|_ms$|screen_brightness_float)""")

@Stable
class SettingHunterState(
    private val context: android.content.Context,
    private val scope: CoroutineScope,
    private val messenger: Messenger,
) {
    var baseline by mutableStateOf<Map<SettingRef, String>?>(null)
    var changes by mutableStateOf<List<SettingChange>?>(null)
    var busy by mutableStateOf(false)
    var hideNoise by mutableStateOf(true)
    val live = mutableStateListOf<String>()
    var adding by mutableStateOf<SettingChange?>(null)

    fun start() {
        busy = true
        changes = null
        live.clear()
        scope.launch {
            baseline = SystemSettings.snapshot()
            busy = false
            messenger.show(str(R.string.hunter_snapshot_taken))
        }
    }

    fun finish() {
        busy = true
        scope.launch {
            val before = baseline.orEmpty()
            val after = SystemSettings.snapshot()
            changes = (before.keys + after.keys)
                .filter { before[it] != after[it] }
                .map { SettingChange(it, before[it], after[it]) }
                .sortedBy { it.ref.toString() }
            baseline = null
            busy = false
        }
    }

    fun cancel() {
        baseline = null
    }

    fun saveUserTweak(tweak: Tweak) {
        adding = null
        runCatching { context.app.keyDatabase.addUserTweak(tweak) }
            .onSuccess { messenger.show(str(R.string.hunter_added, tweak.title)) }
            .onFailure { messenger.show(str(R.string.save_failed, it.message.orEmpty())) }
    }
}

@Composable
fun rememberSettingHunterState(active: Boolean): SettingHunterState {
    val context = LocalContext.current
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val state = remember { SettingHunterState(context, scope, messenger) }

    // Live key notifications while hunting
    DisposableEffect(active && state.baseline != null) {
        if (!active || state.baseline == null) return@DisposableEffect onDispose { }
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                val segs = uri?.pathSegments ?: return
                if (segs.size >= 2) {
                    val entry = "${segs[0]}/${segs[1]}"
                    state.live.remove(entry)
                    state.live.add(0, entry)
                    if (state.live.size > 30) state.live.removeAt(state.live.lastIndex)
                }
            }
        }
        val cr = context.contentResolver
        listOf(Settings.System.CONTENT_URI, Settings.Secure.CONTENT_URI, Settings.Global.CONTENT_URI).forEach {
            runCatching { cr.registerContentObserver(it, true, observer) }
        }
        onDispose { cr.unregisterContentObserver(observer) }
    }

    return state
}

/**
 * Finds the key behind a setting: snapshot all three tables, let the user flip the setting in the
 * system UI, snapshot again and show the difference. A content observer shows changing keys live
 * meanwhile, since the system notifies per key URI.
 */
fun LazyListScope.settingHunterItems(state: SettingHunterState, ready: Boolean) {
    item(key = "hunter-intro") {
        SegmentCard {
            Text(stringResource(R.string.hunter_how), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.hunter_steps))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    enabled = ready && !state.busy && state.baseline == null,
                    onClick = state::start,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.hunter_start)) }
                Button(
                    enabled = ready && !state.busy && state.baseline != null,
                    onClick = state::finish,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.hunter_finish)) }
            }
            if (state.baseline != null) {
                OutlinedButton(
                    onClick = state::cancel,
                    shapes = ButtonDefaults.shapes(),
                ) { Text(stringResource(R.string.common_cancel)) }
            }
        }
    }
    if (state.busy) item(key = "hunter-busy") { LoadingBlock() }
    if (state.baseline != null) {
        item(key = "hunter-live-h") { SectionHeader(stringResource(R.string.hunter_live)) }
        item(key = "hunter-live") {
            SegmentCard {
                if (state.live.isEmpty()) Text(stringResource(R.string.hunter_waiting))
                state.live.forEach { Text(it, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
    state.changes?.let { all ->
        val shown = if (state.hideNoise) all.filterNot { NOISY.containsMatchIn(it.ref.key) } else all
        item(key = "hunter-changed-h") { SectionHeader(stringResource(R.string.hunter_changed, shown.size)) }
        item(key = "hunter-noise") {
            FilterChip(
                selected = state.hideNoise,
                onClick = { state.hideNoise = !state.hideNoise },
                label = { Text(stringResource(R.string.hunter_hide_noise)) },
            )
        }
        if (shown.isEmpty()) item(key = "hunter-empty") { InfoText(stringResource(R.string.hunter_nothing)) }
        itemsIndexed(shown, key = { _, c -> "hunter-${c.ref}" }) { i, c ->
            SegmentedListItem(
                onClick = { state.adding = c },
                shapes = ListItemDefaults.segmentedShapes(i, shown.size),
                colors = segmentColors(),
                supportingContent = {
                    Text(
                        "${c.before ?: stringResource(R.string.setting_absent)} → ${c.after ?: stringResource(R.string.setting_deleted)}",
                        fontFamily = FontFamily.Monospace,
                    )
                },
                trailingContent = {
                    IconButton(onClick = { state.adding = c }) { Icon(Icons.Rounded.Add, stringResource(R.string.hunter_add)) }
                },
            ) { Text(c.ref.toString(), fontFamily = FontFamily.Monospace) }
        }
    }
}

@Composable
fun SettingHunterDialogs(state: SettingHunterState) {
    state.adding?.let { c ->
        AddKeyDialog(
            change = c,
            onDismiss = { state.adding = null },
            onSave = state::saveUserTweak,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddKeyDialog(change: SettingChange, onDismiss: () -> Unit, onSave: (Tweak) -> Unit) {
    val device = LocalContext.current.app.device
    var title by remember { mutableStateOf(change.ref.key) }
    var on by remember { mutableStateOf(change.after ?: "1") }
    var off by remember { mutableStateOf(change.before ?: "0") }
    var category by remember { mutableStateOf(KeyCategory.OTHER) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.hunter_add)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(change.ref.toString(), fontFamily = FontFamily.Monospace)
                OutlinedTextField(title, { title = it }, label = { Text(stringResource(R.string.hunter_field_title)) }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(on, { on = it }, label = { Text(stringResource(R.string.common_on)) }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(off, { off = it }, label = { Text(stringResource(R.string.common_off)) }, singleLine = true, modifier = Modifier.weight(1f))
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    KeyCategory.entries.forEach { k ->
                        FilterChip(selected = k == category, onClick = { category = k }, label = { Text(k.label) })
                    }
                }
                Text(stringResource(R.string.hunter_only_this_phone, device.model, device.magicOs ?: stringResource(R.string.hunter_unknown_version)),
                    style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank() && on != off, onClick = {
                val v = device.magicOsMajor
                onSave(
                    Tweak.Setting(
                        id = "user.${change.ref.table.id}.${change.ref.key}",
                        title = title.trim(),
                        description = str(R.string.hunter_found_desc),
                        category = category,
                        confidence = Confidence.USER,
                        devices = listOf(DeviceMatch(model = "^" + Regex.escape(device.model) + "$", magicOsMin = v, magicOsMax = v)),
                        recommended = null,
                        ref = change.ref,
                        onValue = on.trim(),
                        offValue = off.trim(),
                    )
                )
            }) { Text(stringResource(R.string.common_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
}
