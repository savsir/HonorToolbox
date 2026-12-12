package com.savsir.honortoolbox.features.keys

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.app
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.data.KeyCategory
import com.savsir.honortoolbox.data.TweakStatus
import com.savsir.honortoolbox.features.debloat.OaidCard
import com.savsir.honortoolbox.str
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.Screen
import com.savsir.honortoolbox.ui.components.ConfirmDialog
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.LoadingBlock
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.ToolScaffold
import kotlinx.coroutines.launch

/** The key database categories shown on the privacy screen, in display order. */
private val PRIVACY_CATEGORIES = listOf(KeyCategory.ADS, KeyCategory.TELEMETRY)

/**
 * Ads, recommendations and telemetry in one place: the database entries of those categories that
 * exist on this phone, each with a switch, one button that applies every recommended "off", and a
 * shortcut to Honor's personalised-ads (OAID) switch.
 */
@Composable
fun PrivacyScreen(nav: Navigator) {
    val context = LocalContext.current
    val app = context.app
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    var items by remember { mutableStateOf<List<TweakStatus>?>(null) }
    var missing by remember { mutableIntStateOf(0) }
    var confirmAll by remember { mutableStateOf(false) }

    suspend fun reload() {
        val all = app.keyDatabase.load().filter { it.category in PRIVACY_CATEGORIES }
        val scanned = TweakActions.scan(context, all, app.device)
        items = scanned.filter { it.present }
        missing = scanned.count { !it.present }
    }
    LaunchedEffect(status) { if (status.isReady) reload() }

    fun toggle(s: TweakStatus, on: Boolean) = scope.launch {
        val r = TweakActions.set(s.tweak, on)
        messenger.show(r.message)
        val fresh = TweakActions.refresh(context, s)
        items = items?.map { if (it.tweak.id == s.tweak.id) fresh else it }
    }

    fun recommendedOff(list: List<TweakStatus>) = list.filter { it.tweak.recommended == "off" && it.isOn == true }

    ToolScaffold(needsShizuku = true, title = stringResource(R.string.home_privacy), subtitle = app.device.summary, onBack = nav::back) {
        item {
            InfoText(
                stringResource(R.string.privacy_info)
            )
        }
        val list = items
        when {
            !status.isReady -> Unit
            list == null -> item { LoadingBlock() }
            list.isEmpty() -> item {
                SegmentCard {
                    Text(pluralStringResource(R.plurals.privacy_none_found, missing, missing))
                    TextButton(onClick = { nav.go(Screen.ADVANCED, "hunter") }) { Text(stringResource(R.string.privacy_find_yourself)) }
                }
            }
            else -> {
                item {
                    Button(
                        onClick = { confirmAll = true },
                        enabled = recommendedOff(list).isNotEmpty(),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.privacy_turn_off_recommended)) }
                }
                PRIVACY_CATEGORIES.forEach { category ->
                    val group = list.filter { it.tweak.category == category }
                    if (group.isEmpty()) return@forEach
                    item(key = "header-${category.id}") { SectionHeader("${category.label} (${group.size})") }
                    itemsIndexed(group, key = { _, s -> s.tweak.id }) { i, s ->
                        TweakRow(s, i, group.size, enabled = status.isReady) { on -> toggle(s, on) }
                    }
                }
                if (missing > 0) item { InfoText(pluralStringResource(R.plurals.privacy_hidden, missing, missing)) }
            }
        }
        item { SectionHeader(stringResource(R.string.privacy_oaid_header)) }
        item { OaidCard() }
    }

    if (confirmAll) {
        val targets = recommendedOff(items.orEmpty())
        ConfirmDialog(
            title = pluralStringResource(R.plurals.privacy_batch_title, targets.size, targets.size),
            text = targets.joinToString("\n") { "• ${it.tweak.title}" } + "\n\n" + stringResource(R.string.privacy_batch_body),
            confirm = stringResource(R.string.pkg_action_disable),
            onConfirm = {
                scope.launch {
                    val results = targets.map { TweakActions.set(it.tweak, false) }
                    messenger.show(str(R.string.privacy_batch_done, results.count { it.ok }, results.size))
                    reload()
                }
            },
            onDismiss = { confirmAll = false },
        )
    }
}
