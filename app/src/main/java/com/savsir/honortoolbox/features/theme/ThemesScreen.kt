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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.app
import com.savsir.honortoolbox.core.ShizukuManager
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
import com.savsir.honortoolbox.ui.components.TechDetails
import com.savsir.honortoolbox.ui.components.segmentColors
import com.savsir.honortoolbox.ui.components.segmentShape
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Shared title of every tab of the theme screen. */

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
            InfoText(stringResource(R.string.theme_needs_android12))
        }
    }

    item(key = "color-preview-header") { SectionHeader(stringResource(R.string.theme_preview)) }
    item(key = "color-preview") {
        CompactThemePreview(colorTheme)
    }

    item(key = "color-pick-header") { SectionHeader(stringResource(R.string.theme_step_pick)) }
    item(key = "color-pick") {
        SegmentCard {
            if (exact) {
                ConnectedChoiceRow(listOf(false, true), state.editingDark, { state.editingDark = it }) {
                    stringResource(if (it) R.string.theme_dark else R.string.theme_light)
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
                Text(stringResource(R.string.theme_palette_style), style = MaterialTheme.typography.titleSmall)
                ConnectedChoiceRow(
                    MonetTheme.Style.entries,
                    c.style,
                    { state.activeColor.setStyle(it, exact = false) },
                ) { it.label }
            }
        }
    }

    item(key = "color-regions-header") { SectionHeader(stringResource(R.string.regions_header)) }
    item(key = "color-regions") {
        val controller = state.activeColor
        SegmentCard {
            RegionColorsContent(
                theme = colorTheme,
                harmony = c.harmony,
                onHarmony = controller::setHarmony,
                onSetColor = { region, argb, dark -> controller.setRegionColor(region, argb, dark, exact = dark) },
                onClear = controller::clearRegion,
                onClearAll = controller::clearRegions,
            )
        }
    }

    item(key = "color-apply-header") { SectionHeader(stringResource(R.string.theme_step_apply)) }
    item(key = "color-apply-system") {
        SegmentCard(shape = segmentShape(0, 2)) {
            Text(stringResource(R.string.theme_system_wide), style = MaterialTheme.typography.titleMedium)
            Text(
                if (exact) stringResource(R.string.theme_system_exact)
                else stringResource(R.string.theme_system_monet),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                enabled = shizukuReady && OverlayApplier.isSupported,
                onClick = { state.applyToPhone(exact) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.theme_apply_phone)) }
        }
    }
    item(key = "color-apply-honor") {
        SegmentCard(shape = segmentShape(1, 2)) {
            Text(stringResource(R.string.theme_honor_apps), style = MaterialTheme.typography.titleMedium)
            Text(
                if (state.honor.available) stringResource(R.string.theme_honor_body)
                else stringResource(R.string.theme_honor_missing),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                enabled = shizukuReady && state.honor.available && !state.honor.building,
                onClick = {
                    state.honor.start(
                        theme = colorTheme,
                        showRoles = false,
                        sharedColor = c,
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.theme_build_honor)) }
        }
    }

    item(key = "color-status-header") { SectionHeader(stringResource(R.string.theme_status_tools)) }
    item(key = "color-status") {
        SegmentCard(shape = segmentShape(0, 2)) {
            Text(
                if (state.overlays.isNotEmpty() || state.hasMonetBackup) stringResource(R.string.theme_status_changed)
                else stringResource(R.string.theme_status_system)
            )
            OutlinedButton(
                enabled = shizukuReady,
                onClick = state::resetColors,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.theme_reset)) }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { state.saveAsTheme(nav) }) {
                    Text(stringResource(R.string.theme_save_to_mine))
                }
                TextButton(onClick = onOpenSaved) {
                    Text(stringResource(R.string.theme_detailed))
                }
            }
        }
    }
    item(key = "color-tech") {
        TechDetails(shape = segmentShape(1, 2)) {
            InfoText(
                stringResource(R.string.theme_tech_body)
            )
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

/** Saved themes list: open one in the editor, start a new one or import a shared file. */
fun LazyListScope.savedThemesContent(state: SavedThemesState, nav: Navigator) {
    item(key = "saved-info") {
        InfoText(stringResource(R.string.theme_saved_info))
    }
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
