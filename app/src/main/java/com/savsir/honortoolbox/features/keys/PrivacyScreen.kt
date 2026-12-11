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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.app
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.data.KeyCategory
import com.savsir.honortoolbox.data.TweakStatus
import com.savsir.honortoolbox.features.debloat.OaidCard
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.Screen
import com.savsir.honortoolbox.ui.components.ConfirmDialog
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.LoadingBlock
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.ShizukuCard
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

    ToolScaffold(title = "Gizlilik ve reklamlar", subtitle = app.device.summary, onBack = nav::back) {
        item { ShizukuCard(onOpenSetup = { nav.go(Screen.SHIZUKU_SETUP) }, compact = true) }
        item {
            InfoText(
                "Sistem uygulamalarındaki reklamları, önerileri ve kullanım verisi gönderen servisleri kapatın. " +
                    "Yalnızca bu telefonda bulunanlar gösterilir; kapattıklarınızı istediğiniz zaman buradan tekrar açabilirsiniz."
            )
        }
        val list = items
        when {
            !status.isReady -> Unit
            list == null -> item { LoadingBlock() }
            list.isEmpty() -> item {
                SegmentCard {
                    Text("Bilinen $missing ayarın hiçbiri bu telefonda bulunamadı.")
                    TextButton(onClick = { nav.go(Screen.SETTING_HUNTER) }) { Text("Ayar avcısıyla kendin bul") }
                }
            }
            else -> {
                item {
                    Button(
                        onClick = { confirmAll = true },
                        enabled = recommendedOff(list).isNotEmpty(),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Önerilenlerin hepsini kapat") }
                }
                PRIVACY_CATEGORIES.forEach { category ->
                    val group = list.filter { it.tweak.category == category }
                    if (group.isEmpty()) return@forEach
                    item(key = "header-${category.id}") { SectionHeader("${category.label} (${group.size})") }
                    itemsIndexed(group, key = { _, s -> s.tweak.id }) { i, s ->
                        TweakRow(s, i, group.size, enabled = status.isReady) { on -> toggle(s, on) }
                    }
                }
                if (missing > 0) item { InfoText("Bu telefonda olmayan $missing ayar gizlendi.") }
            }
        }
        item { SectionHeader("Reklam kimliği (OAID)") }
        item { OaidCard() }
    }

    if (confirmAll) {
        val targets = recommendedOff(items.orEmpty())
        ConfirmDialog(
            title = "${targets.size} öğe kapatılsın mı?",
            text = targets.joinToString("\n") { "• ${it.tweak.title}" } + "\n\nHepsi bu ekrandan tekrar açılabilir.",
            confirm = "Kapat",
            onConfirm = {
                scope.launch {
                    val results = targets.map { TweakActions.set(it.tweak, false) }
                    messenger.show("${results.count { it.ok }} / ${results.size} kapatıldı")
                    reload()
                }
            },
            onDismiss = { confirmAll = false },
        )
    }
}
