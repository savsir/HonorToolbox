package com.savsir.honortoolbox.features.theme

import android.content.Context
import android.net.Uri
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.app
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.features.icons.IconStyle
import com.savsir.honortoolbox.str
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.Screen
import com.savsir.honortoolbox.ui.components.ConnectedChoiceRow
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.LoadingBlock
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.Messenger
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.WarningCard
import com.savsir.honortoolbox.ui.components.segmentColors
import com.savsir.honortoolbox.ui.components.segmentShape
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Where the main colour is picked from in the System tab. */
enum class ColorSource(@StringRes val label: Int) {
    WALLPAPER(R.string.color_source_wallpaper),
    PRESET(R.string.color_source_preset),
    CUSTOM(R.string.color_source_custom),
}

/** State behind the System and Honor tabs: the shared colour, applying it and undoing it. */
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
    var techOpen by mutableStateOf(false)

    /** The phone's colours were changed with this app, so there is something to undo. */
    val changed: Boolean get() = overlays.isNotEmpty() || hasMonetBackup

    fun reload() {
        scope.launch {
            overlays = if (ShizukuManager.status.value.isReady) OverlayApplier.installed() else emptyList()
            hasMonetBackup = MonetTheme.hasBackup(context)
        }
    }

    fun applyToPhone(exact: Boolean) {
        val c = activeColor.state
        val theme = c.toThemeSpec()
        busy = str(R.string.theme_applying_color)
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
        busy = str(R.string.theme_resetting)
        scope.launch {
            val r = try {
                val monet = if (MonetTheme.hasBackup(context)) {
                    listOf(OverlayApplier.Step(str(R.string.theme_step_palette_reset), "settings put secure", MonetTheme.reset(context)))
                } else emptyList()
                monet + OverlayApplier.removeAll()
            } finally {
                busy = null
            }
            activeColor.resetToSystem()
            reload()
            when {
                r.isEmpty() -> messenger.show(str(R.string.theme_already_system))
                r.all { it.result.isSuccess } -> messenger.show(str(R.string.theme_reset_done))
                else -> steps = r
            }
        }
    }

    fun saveAsTheme(nav: Navigator) {
        val repo = context.app.themes
        scope.launch {
            val existing = repo.list().map { it.name }
            var uniqueName = str(R.string.theme_accent_name)
            var index = 2
            while (uniqueName in existing) {
                uniqueName = str(R.string.theme_accent_name_n, index)
                index++
            }
            val spec = activeColor.state.toThemeSpec(uniqueName)
            repo.save(spec)
            messenger.show(str(R.string.theme_saved_to_mine, spec.name))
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

/** Exact overlays can be written (root), so light and dark get their own colour. */
private fun exactColors(shizukuReady: Boolean) = shizukuReady && MonetTheme.overlaysPossible

/**
 * System tab: the main colour and where it comes from, applied system-wide with the floating
 * button. Per-area colours live in the Honor tab, so the preview here shows the main colour alone.
 */
fun LazyListScope.systemTabContent(
    state: ColorTabState,
    shizukuReady: Boolean,
) {
    val exact = exactColors(shizukuReady)
    val c = state.activeColor.state

    if (!OverlayApplier.isSupported) {
        item(key = "system-compat") {
            InfoText(stringResource(R.string.theme_needs_android12))
        }
    }

    item(key = "system-status") {
        StatusCard(state, shizukuReady)
    }

    item(key = "system-preview-header") { SectionHeader(stringResource(R.string.theme_preview)) }
    item(key = "system-preview") {
        CompactThemePreview(c.toThemeSpec().copy(regions = emptyMap()))
    }

    item(key = "system-color-header") { SectionHeader(stringResource(R.string.theme_main_color)) }
    item(key = "system-color") {
        var source by rememberSaveable { mutableStateOf(ColorSource.WALLPAPER) }
        SegmentCard(shape = segmentShape(0, if (exact) 1 else 2)) {
            ConnectedChoiceRow(ColorSource.entries, source, { source = it }) { stringResource(it.label) }
            if (exact) {
                ConnectedChoiceRow(listOf(false, true), state.editingDark, { state.editingDark = it }) {
                    stringResource(if (it) R.string.theme_dark else R.string.theme_light)
                }
            }
            val argb = if (exact && state.editingDark) c.dark else c.light
            val pick: (Long) -> Unit = { state.activeColor.pickColor(it, state.editingDark, exact) }
            when (source) {
                ColorSource.WALLPAPER -> WallpaperColorChooser(
                    onPick = { seed -> state.activeColor.pickWallpaperSeed(seed) },
                    selectedSeed = c.seed,
                    style = c.style,
                )
                ColorSource.PRESET -> SwatchesRow(argb = argb, onSelect = pick)
                ColorSource.CUSTOM -> ColorPicker(argb = argb, onChange = pick, showAlpha = false, showSwatches = false)
            }
            if (source != ColorSource.CUSTOM) CurrentColorLine(argb)
            Text(
                stringResource(if (exact) R.string.theme_system_exact else R.string.theme_system_monet),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (!exact) {
        item(key = "system-style") {
            SegmentCard(shape = segmentShape(1, 2)) {
                Text(stringResource(R.string.theme_palette_style), style = MaterialTheme.typography.titleSmall)
                ConnectedChoiceRow(
                    MonetTheme.Style.entries,
                    c.style,
                    { state.activeColor.setStyle(it, exact = false) },
                ) { it.label }
            }
        }
    }
}

/** What the phone uses right now, with the way back when this app changed it. */
@Composable
private fun StatusCard(state: ColorTabState, shizukuReady: Boolean) {
    SegmentCard(
        color = if (state.changed) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(if (state.changed) R.string.theme_status_changed else R.string.theme_status_system),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            if (state.changed) {
                TextButton(enabled = shizukuReady, onClick = state::resetColors) {
                    Text(stringResource(R.string.theme_reset_short))
                }
            }
        }
    }
}

@Composable
private fun CurrentColorLine(argb: Long) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ColorPreviewSwatch(argb = argb, showAlpha = false, size = 28.dp)
        Text(formatColorHex(argb, false), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
    }
}

/**
 * Honor tab: everything that goes into the Theme Manager colour theme — the colour of each area,
 * which areas it covers, the icons and the wallpaper. It is built with the floating button.
 */
fun LazyListScope.honorTabContent(
    state: ColorTabState,
    shizukuReady: Boolean,
    iconStyle: IconStyle,
    iconPreview: List<ImageBitmap>,
    onEditMainColor: () -> Unit,
) {
    val honor = state.honor
    val controller = state.activeColor
    val c = controller.state
    val colorTheme = c.toThemeSpec()

    if (!honor.available) {
        item(key = "honor-missing") {
            WarningCard(stringResource(R.string.icons_no_theme_manager), stringResource(R.string.theme_honor_missing))
        }
    }
    item(key = "honor-info") { InfoText(stringResource(R.string.theme_honor_body)) }

    item(key = "honor-preview") {
        CompactThemePreview(colorTheme)
    }

    item(key = "honor-main") {
        SegmentCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                    listOf(c.light, c.dark).forEach { argb ->
                        Box(
                            Modifier
                                .size(28.dp)
                                .background(Color(argb.toInt()), CircleShape)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                        )
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.theme_main_color), style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(R.string.theme_main_color_from_system),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = onEditMainColor) { Text(stringResource(R.string.common_change)) }
            }
        }
    }

    item(key = "honor-regions-header") { SectionHeader(stringResource(R.string.regions_header)) }
    item(key = "honor-regions") {
        SegmentCard {
            RegionColorsContent(
                theme = colorTheme,
                harmony = c.harmony,
                onHarmony = controller::setHarmony,
                onSetColor = { region, argb, dark -> controller.setRegionColor(region, argb, dark, exact = dark) },
                onClear = controller::clearRegion,
                onClearAll = controller::clearRegions,
                included = honor.groups,
                onIncluded = honor::setIncluded,
            )
        }
    }

    item(key = "honor-pack-header") { SectionHeader(stringResource(R.string.hnt_contents)) }
    item(key = "honor-icons") {
        SegmentCard(shape = segmentShape(0, 2)) {
            HonorIconsOption(honor.options, iconStyle, preview = iconPreview)
        }
    }
    item(key = "honor-wallpaper") {
        SegmentCard(shape = segmentShape(1, 2)) {
            HonorWallpaperOption(honor.options)
        }
    }
    if (!shizukuReady) {
        item(key = "honor-shizuku") { InfoText(stringResource(R.string.hnt_needs_shizuku)) }
    }
}

/** Builds the Honor theme from the shared colour, or says why it can't yet. */
fun ColorTabState.buildHonor(shizukuReady: Boolean, iconStyle: IconStyle, messenger: Messenger) {
    when {
        !honor.available -> messenger.show(str(R.string.theme_honor_missing))
        !shizukuReady -> messenger.show(str(R.string.hnt_needs_shizuku))
        honor.building -> Unit
        else -> honor.build(activeColor.state.toThemeSpec(), iconStyle, activeColor.state)
    }
}

/** Applies the main colour system-wide, or says why it can't. */
fun ColorTabState.applySystem(shizukuReady: Boolean, messenger: Messenger) {
    when {
        !OverlayApplier.isSupported -> messenger.show(str(R.string.theme_needs_android12))
        !shizukuReady -> messenger.show(str(R.string.theme_needs_shizuku))
        else -> applyToPhone(exactColors(shizukuReady))
    }
}

@Composable
fun ColorTabDialogs(state: ColorTabState) {
    state.busy?.let { ApplyingDialog(it) }
    state.steps?.let { StepsDialog(it) { state.steps = null } }
    if (state.techOpen) TechDialog(state) { state.techOpen = false }
}

/** How the colour reaches the system, the command it runs and the overlays this app installed. */
@Composable
private fun TechDialog(state: ColorTabState, onDismiss: () -> Unit) {
    val c = state.activeColor.state
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.common_tech_details)) },
        text = {
            SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.theme_tech_body), style = MaterialTheme.typography.bodySmall)
                    Text(
                        "cmd overlay fabricate --user 0 --target android --name htb_accent_light_0 " +
                            "android:color/accent_device_default_light 0x1c 0x%08x".format(c.light and 0xFFFFFFFF),
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (state.overlays.isNotEmpty()) {
                        Text(stringResource(R.string.theme_active_overlays), style = MaterialTheme.typography.titleSmall)
                        state.overlays.forEach { (id, on) ->
                            Text("${if (on) "●" else "○"} $id", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_close)) } },
    )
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
                    messenger.show(str(R.string.theme_imported, theme.name))
                    nav.go(Screen.THEME_EDITOR, theme.name)
                }
                .onFailure { messenger.show(str(R.string.import_failed, it.message.orEmpty())) }
        }
    }
    val state = remember(openDoc) { SavedThemesState(openDoc) }
    LaunchedEffect(Unit) { state.themes = repo.list() }
    return state
}

/**
 * Saved themes list: keep the current colours as a theme, open one in the editor, start a new
 * one or import a shared file.
 */
fun LazyListScope.savedThemesContent(
    state: SavedThemesState,
    nav: Navigator,
    current: ActiveColor,
    onSaveCurrent: () -> Unit,
) {
    item(key = "saved-info") {
        InfoText(stringResource(R.string.theme_saved_info))
    }
    item(key = "saved-current") {
        SegmentedListItem(
            onClick = onSaveCurrent,
            shapes = ListItemDefaults.segmentedShapes(0, 1),
            colors = segmentColors(),
            leadingContent = { Swatches(current.toThemeSpec()) },
            supportingContent = { Text(stringResource(R.string.theme_save_current_body)) },
        ) { Text(stringResource(R.string.theme_save_current)) }
    }
    item(key = "saved-header") { SectionHeader(stringResource(R.string.theme_tab_saved)) }
    val list = state.themes
    when {
        list == null -> item(key = "saved-loading") { LoadingBlock() }
        list.isEmpty() -> item(key = "saved-empty") {
            InfoText(stringResource(R.string.theme_saved_empty))
        }
        else -> itemsIndexed(list, key = { _, t -> t.name }) { i, t ->
            SegmentedListItem(
                onClick = { nav.go(Screen.THEME_EDITOR, t.name) },
                shapes = ListItemDefaults.segmentedShapes(i, list.size),
                colors = segmentColors(),
                leadingContent = { Swatches(t) },
                supportingContent = { Text("${t.author.ifBlank { stringResource(R.string.theme_own) }} · ${t.style.label}") },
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
