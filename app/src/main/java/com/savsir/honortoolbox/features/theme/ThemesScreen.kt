package com.savsir.honortoolbox.features.theme

import android.content.Context
import android.net.Uri
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.savsir.honortoolbox.app
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.Screen
import com.savsir.honortoolbox.ui.components.ConnectedChoiceRow
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.LoadingBlock
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.Messenger
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.TechDetails
import com.savsir.honortoolbox.ui.components.segmentColors
import com.savsir.honortoolbox.ui.components.segmentShape
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Shared title of every tab of the theme screen. */
internal const val THEME_HUB_TITLE = "Tema ve renkler"

@Stable
class ColorTabState internal constructor(
    private val context: Context,
    private val scope: CoroutineScope,
    private val messenger: Messenger,
    val activeColor: ActiveColorController,
    val honor: HonorColorsAction,
) {
    var editingDark by mutableStateOf(false)
    var overlays by mutableStateOf<List<Pair<String, Boolean>>>(emptyList())
    var hasMonetBackup by mutableStateOf(MonetTheme.hasBackup(context))
    var steps by mutableStateOf<List<OverlayApplier.Step>?>(null)
    var busy by mutableStateOf<String?>(null)

    fun reload() {
        scope.launch {
            overlays = if (ShizukuManager.status.value.isReady) OverlayApplier.installed() else emptyList()
            hasMonetBackup = MonetTheme.hasBackup(context)
        }
    }

    fun applyToPhone(exact: Boolean) {
        val c = activeColor.state
        val theme = c.toThemeSpec()
        busy = "Renk uygulanıyor…"
        scope.launch {
            try {
                steps = if (exact) OverlayApplier.apply(context, theme, setOf(ThemeRole.ACCENT))
                else MonetTheme.applySeed(context, c.light, c.style)
            } finally {
                busy = null
            }
            reload()
        }
    }

    fun resetColors() {
        busy = "Telefonun kendi rengine dönülüyor…"
        scope.launch {
            val r = try {
                val monet = if (MonetTheme.hasBackup(context)) {
                    listOf(OverlayApplier.Step("Sistem renk paleti eski hâline", "settings put secure", MonetTheme.reset(context)))
                } else emptyList()
                monet + OverlayApplier.removeAll()
            } finally {
                busy = null
            }
            activeColor.resetToSystem()
            reload()
            when {
                r.isEmpty() -> messenger.show("Zaten telefonun kendi rengi kullanılıyor")
                r.all { it.result.isSuccess } -> messenger.show("Telefonun kendi renklerine dönüldü")
                else -> steps = r
            }
        }
    }

    fun saveAsTheme(nav: Navigator) {
        val repo = context.app.themes
        scope.launch {
            val existing = repo.list().map { it.name }
            var uniqueName = "Vurgu rengi"
            var index = 2
            while (uniqueName in existing) {
                uniqueName = "Vurgu rengi $index"
                index++
            }
            val spec = activeColor.state.toThemeSpec(uniqueName)
            repo.save(spec)
            messenger.show("\"${spec.name}\" Temalarım'a kaydedildi")
            nav.go(Screen.THEME_EDITOR, spec.name)
        }
    }
}

@Composable
fun rememberColorTabState(
    activeColor: ActiveColorController,
    honor: HonorColorsAction,
    shizukuReady: Boolean,
): ColorTabState {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val messenger = LocalMessenger.current
    val state = remember(context, scope, messenger, activeColor, honor) {
        ColorTabState(context, scope, messenger, activeColor, honor)
    }
    LaunchedEffect(shizukuReady) {
        state.reload()
    }
    return state
}

/**
 * One colour, two places to put it: the system accent (Material You palette, or exact overlays
 * with root) and Honor's own apps (a Theme Manager colour theme). Also previews and undoes both.
 */
fun LazyListScope.colorTabContent(
    state: ColorTabState,
    nav: Navigator,
    shizukuReady: Boolean,
    onOpenSaved: () -> Unit,
) {
    val exact = shizukuReady && MonetTheme.overlaysPossible
    val c = state.activeColor.state
    val colorTheme = c.toThemeSpec()

    if (!OverlayApplier.isSupported) {
        item(key = "color-compat") {
            InfoText("Telefon geneli renk Android 12 veya daha yenisini gerektirir. Honor uygulamalarının rengini ve ikonları yine de değiştirebilirsiniz.")
        }
    }

    item(key = "color-preview-header") { SectionHeader("Önizleme") }
    item(key = "color-preview") {
        CompactThemePreview(colorTheme)
    }

    item(key = "color-pick-header") { SectionHeader("1 · Renk seçin") }
    item(key = "color-pick") {
        SegmentCard {
            if (exact) {
                ConnectedChoiceRow(listOf(false, true), state.editingDark, { state.editingDark = it }) {
                    if (it) "Koyu tema" else "Açık tema"
                }
            }
            ColorSelector(
                argb = if (exact && state.editingDark) c.dark else c.light,
                onChange = { state.activeColor.pickColor(it, state.editingDark, exact) },
                showWallpaper = true,
                selectedSeed = c.seed,
                style = c.style,
                onPickWallpaperSeed = { seed -> state.activeColor.pickWallpaperSeed(seed) },
                showAlpha = false,
            )
            if (!exact) {
                Text("Renk tonu", style = MaterialTheme.typography.titleSmall)
                ConnectedChoiceRow(
                    MonetTheme.Style.entries,
                    c.style,
                    { state.activeColor.setStyle(it, exact = false) },
                ) { it.label }
            }
        }
    }

    item(key = "color-apply-header") { SectionHeader("2 · Uygula") }
    item(key = "color-apply-system") {
        SegmentCard(shape = segmentShape(0, 2)) {
            Text("Telefon geneli", style = MaterialTheme.typography.titleMedium)
            Text(
                if (exact) "Sistem genelindeki vurgu rengini birebir uygular."
                else "Google ve Material You uygulamalarına anında uygulanır.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                enabled = shizukuReady && OverlayApplier.isSupported,
                onClick = { state.applyToPhone(exact) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Telefona uygula") }
        }
    }
    item(key = "color-apply-honor") {
        SegmentCard(shape = segmentShape(1, 2)) {
            Text("Honor uygulamaları", style = MaterialTheme.typography.titleMedium)
            Text(
                if (state.honor.available) "Ayarlar, Kontrol Merkezi ve isteğe bağlı ikonlar için Tema Yöneticisi paketi."
                else "Bu telefonda Honor Tema yöneticisi bulunamadı.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                enabled = shizukuReady && state.honor.available && !state.honor.building,
                onClick = {
                    state.honor.start(
                        theme = colorTheme,
                        showRoles = false,
                        includeSurfacesByDefault = false,
                        sharedColor = c,
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Honor teması oluştur") }
        }
    }

    item(key = "color-status-header") { SectionHeader("Durum ve araçlar") }
    item(key = "color-status") {
        SegmentCard(shape = segmentShape(0, 2)) {
            Text(
                if (state.overlays.isNotEmpty() || state.hasMonetBackup) "Telefon geneli renk bu uygulamayla değiştirildi."
                else "Telefonun kendi renkleri kullanılıyor."
            )
            OutlinedButton(
                enabled = shizukuReady,
                onClick = state::resetColors,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Telefonun kendi rengine dön") }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { state.saveAsTheme(nav) }) {
                    Text("Temalarım'a kaydet")
                }
                TextButton(onClick = onOpenSaved) {
                    Text("Ayrıntılı tema →")
                }
            }
        }
    }
    item(key = "color-tech") {
        TechDetails(shape = segmentShape(1, 2)) {
            InfoText(
                "Root olmadan: renk, Settings.Secure.theme_customization_overlay_packages ayarına Material You " +
                    "tohum rengi (system_palette) olarak yazılır; SystemUI tüm paleti bundan üretir. " +
                    "Honor'un kendi uygulamaları için Tema Yöneticisi'ne .hnt paketi eklenir. " +
                    "Root'lu Shizuku ile renkler doğrudan fabricated overlay olarak da uygulanabilir."
            )
            Text(
                "cmd overlay fabricate --user 0 --target android --name htb_accent_light_0 " +
                    "android:color/accent_device_default_light 0x1c 0x%08x".format(c.light and 0xFFFFFFFF),
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodySmall,
            )
            if (state.overlays.isNotEmpty()) {
                Text("Etkin overlay'ler:", style = MaterialTheme.typography.titleSmall)
                state.overlays.forEach { (id, on) ->
                    Text("${if (on) "●" else "○"} $id", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
fun ColorTabDialogs(state: ColorTabState) {
    state.busy?.let { ApplyingDialog(it) }
    state.steps?.let { StepsDialog(it) { state.steps = null } }
}

@Stable
class SavedThemesState internal constructor(
    val openDoc: ManagedActivityResultLauncher<Array<String>, Uri?>,
) {
    var themes by mutableStateOf<List<ThemeSpec>?>(null)
}

@Composable
fun rememberSavedThemesState(nav: Navigator): SavedThemesState {
    val context = LocalContext.current
    val repo = context.app.themes
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val openDoc = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            runCatching { repo.importFrom(uri) }
                .onSuccess { theme ->
                    repo.save(theme)
                    messenger.show("\"${theme.name}\" içe aktarıldı")
                    nav.go(Screen.THEME_EDITOR, theme.name)
                }
                .onFailure { messenger.show("İçe aktarılamadı: ${it.message}") }
        }
    }
    val state = remember(openDoc) { SavedThemesState(openDoc) }
    LaunchedEffect(Unit) { state.themes = repo.list() }
    return state
}

/** Saved themes list: open one in the editor, start a new one or import a shared file. */
fun LazyListScope.savedThemesContent(state: SavedThemesState, nav: Navigator) {
    item(key = "saved-info") {
        InfoText("Her arayüz rolünü ayrı renklendirin, önizlemede görün ve .htbtheme olarak paylaşın.")
    }
    val list = state.themes
    when {
        list == null -> item(key = "saved-loading") { LoadingBlock() }
        list.isEmpty() -> item(key = "saved-empty") {
            InfoText("Henüz tema yok. Başlamak için \"Yeni tema\"ya dokunun.")
        }
        else -> itemsIndexed(list, key = { _, t -> t.name }) { i, t ->
            SegmentedListItem(
                onClick = { nav.go(Screen.THEME_EDITOR, t.name) },
                shapes = ListItemDefaults.segmentedShapes(i, list.size),
                colors = segmentColors(),
                leadingContent = { Swatches(t) },
                supportingContent = { Text("${t.author.ifBlank { "Kendi temanız" }} · ${t.style.label}") },
            ) { Text(t.name) }
        }
    }
}

@Composable
private fun Swatches(t: ThemeSpec) {
    Row(horizontalArrangement = Arrangement.spacedBy((-8).dp)) {
        listOf(ThemeRole.ACCENT, ThemeRole.CARD, ThemeRole.PAGE).forEach { role ->
            Box(Modifier.size(28.dp).background(Color(t.color(role, Variant.LIGHT).toInt()), CircleShape))
        }
    }
}
