package com.savsir.honortoolbox.features.icons

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.features.theme.ActiveColor
import com.savsir.honortoolbox.features.theme.ColorSelector
import com.savsir.honortoolbox.features.theme.HntKind
import com.savsir.honortoolbox.features.theme.MonetTheme
import com.savsir.honortoolbox.features.theme.ThemeManagerFiles
import com.savsir.honortoolbox.features.theme.ThemeManagerReadyDialog
import com.savsir.honortoolbox.str
import com.savsir.honortoolbox.ui.components.ConnectedChoiceRow
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.PlaceholderSwatch
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.ToolSwitch
import com.savsir.honortoolbox.ui.components.segmentShape
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Number of installed apps shown in the live preview. */
private const val PREVIEW_COUNT = 12

@Stable
class IconsTabState internal constructor(
    val context: Context,
    private val scope: CoroutineScope,
    initialSeed: Int,
    val hasThemeManager: Boolean,
) {
    /** Every launcher app, read in the background; null until then. */
    var allApps by mutableStateOf<List<IconPack.App>?>(null)
    var style by mutableStateOf(IconStyle.load(context))
    var lastMonetSeed by mutableStateOf(style.monetSeed ?: initialSeed)
    var editingForeground by mutableStateOf(false)
    var progress by mutableStateOf<Pair<Int, Int>?>(null)
    var done by mutableStateOf(false)
    var failure by mutableStateOf<String?>(null)
    var showAllPreview by mutableStateOf(false)
    /** The live preview icons; null until the first set is drawn. */
    var preview by mutableStateOf<List<ImageBitmap>?>(null)

    fun update(s: IconStyle) {
        style = s
        s.save(context)
    }

    fun buildIconTheme(shared: ActiveColor) {
        progress = 0 to 0
        scope.launch {
            try {
                val file = IconPack.build(context, style, shared = shared) { d, t -> progress = d to t }
                val r = ThemeManagerFiles.install(file)
                if (r.isSuccess) done = true else failure = r.output.ifBlank { str(R.string.file_copy_failed) }
            } catch (e: Exception) {
                failure = e.message ?: e.javaClass.simpleName
            } finally {
                progress = null
            }
        }
    }
}

@Composable
fun rememberIconsTabState(activeColor: ActiveColor): IconsTabState {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val hasThemeManager = remember { ThemeManagerFiles.isInstalled(context) }
    val state = remember(context, scope) {
        IconsTabState(context, scope, activeColor.effectiveSeed(), hasThemeManager)
    }

    // Listing apps loads every label: keep it off the main thread so the screen opens at once.
    LaunchedEffect(state) {
        if (state.allApps == null) state.allApps = withContext(Dispatchers.IO) { IconPack.apps(context) }
    }

    val allApps = state.allApps
    LaunchedEffect(state.style, activeColor, allApps) {
        if (allApps == null) return@LaunchedEffect
        val previewApps = allApps.take(PREVIEW_COUNT)
        state.preview = withContext(Dispatchers.Default) {
            val (bg, fg) = state.style.colors(context, activeColor)
            previewApps.mapNotNull { app ->
                IconRenderer.loadIcon(context, app.info)?.let {
                    runCatching {
                        IconRenderer.render(
                            it,
                            state.style,
                            bg,
                            fg,
                            size = 144,
                            packageName = app.packageName,
                            context = context,
                        ).asImageBitmap()
                    }.getOrNull()
                }
            }
        }
    }
    return state
}

/**
 * Pixel-style themed icons for MagicOS, shown in the Honor tab (which warns when Theme Manager
 * is missing): every app's icon redrawn as one glyph on a chosen
 * shape and colours, packed as an icon theme for Honor's Theme Manager.
 */
fun LazyListScope.iconsTabContent(
    state: IconsTabState,
    sharedColor: ActiveColor,
    shizukuReady: Boolean,
) {
    val style = state.style
    item(key = "icons-info") {
        InfoText(stringResource(R.string.icons_info))
    }

    item(key = "icons-preview") {
        val previewShape = segmentShape(0, 4)
        val apps = state.allApps
        SegmentCard(
            modifier = Modifier.clip(previewShape).clickable(enabled = apps != null) { state.showAllPreview = true },
            shape = previewShape,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.theme_preview), style = MaterialTheme.typography.titleSmall)
                AnimatedVisibility(apps != null, enter = fadeIn()) {
                    Text(
                        stringResource(R.string.icons_see_all, apps?.size ?: 0),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            // The first preview is drawn in the background: pulse in its place until it is ready.
            // Later style changes keep the old icons on screen until the new ones are drawn.
            Crossfade(state.preview, label = "iconsPreview") { ready ->
                val placeholder = style.shape.polygon.toShape()
                val cells: List<ImageBitmap?> = ready ?: List(PREVIEW_COUNT) { null }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    cells.chunked(6).forEach { row ->
                        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            row.forEach { icon ->
                                if (icon == null) PlaceholderSwatch(shape = placeholder)
                                else Image(icon, contentDescription = null, modifier = Modifier.size(48.dp))
                            }
                            repeat(6 - row.size) { Box(Modifier.size(48.dp)) }
                        }
                    }
                }
            }
        }
    }

    item(key = "icons-shape") {
        SegmentCard(shape = segmentShape(1, 4)) {
            Text(stringResource(R.string.icons_shape, style.shape.label), style = MaterialTheme.typography.titleSmall)
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(IconShape.entries, key = { it.name }) { shape ->
                    val selected = shape == style.shape
                    val outline = shape.polygon.toShape()
                    Box(
                        Modifier
                            .size(48.dp)
                            .background(
                                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
                                outline,
                            )
                            .then(
                                if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, outline)
                                else Modifier
                            )
                            .clip(outline)
                            .clickable { state.update(style.copy(shape = shape)) }
                    )
                }
            }
        }
    }

    item(key = "icons-colors") {
        SegmentCard(shape = segmentShape(2, 4)) {
            Text(stringResource(R.string.theme_tab_colors), style = MaterialTheme.typography.titleSmall)
            ConnectedChoiceRow(IconPalette.entries, style.palette, { state.update(style.copy(palette = it)) }) { it.label }
            if (style.palette != IconPalette.CUSTOM) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.icons_vivid), style = MaterialTheme.typography.titleSmall)
                        Text(
                            stringResource(R.string.icons_vivid_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    ToolSwitch(style.vivid) { state.update(style.copy(vivid = it)) }
                }
            }
            if (style.palette == IconPalette.CUSTOM) {
                ConnectedChoiceRow(listOf(false, true), state.editingForeground, { state.editingForeground = it }) {
                    stringResource(if (it) R.string.icons_glyph else R.string.role_page)
                }
                ColorSelector(
                    argb = if (state.editingForeground) style.customForeground else style.customBackground,
                    onChange = {
                        state.update(
                            if (state.editingForeground) style.copy(customForeground = it)
                            else style.copy(customBackground = it)
                        )
                    },
                    showWallpaper = false,
                    showAlpha = false,
                )
            } else {
                ConnectedChoiceRow(
                    listOf(false, true),
                    style.monetSeed != null,
                    { useCustomSeed ->
                        val fallbackSeed = if (sharedColor.hasUserSelection) sharedColor.effectiveSeed() else state.lastMonetSeed
                        state.update(style.copy(monetSeed = if (useCustomSeed) fallbackSeed else null))
                    },
                ) { stringResource(if (it) R.string.icons_other_color else R.string.role_accent) }
                val activeSeed = style.monetSeed
                if (activeSeed != null) {
                    ColorSelector(
                        argb = activeSeed.toLong() and 0xFFFFFFFFL,
                        onChange = { argb ->
                            val s = argb.toInt()
                            state.lastMonetSeed = s
                            state.update(style.copy(monetSeed = s))
                        },
                        showWallpaper = true,
                        selectedSeed = activeSeed,
                        style = style.monetStyle,
                        onPickWallpaperSeed = { seed ->
                            state.lastMonetSeed = seed
                            state.update(style.copy(monetSeed = seed))
                        },
                        showAlpha = false,
                    )
                    Text(stringResource(R.string.theme_palette_style), style = MaterialTheme.typography.titleSmall)
                    ConnectedChoiceRow(
                        MonetTheme.Style.entries,
                        style.monetStyle,
                        { state.update(style.copy(monetStyle = it)) },
                    ) { it.label }
                } else {
                    val (bg, fg) = remember(style, sharedColor) { style.colors(state.context, sharedColor) }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                            Box(
                                Modifier
                                    .size(22.dp)
                                    .background(Color(bg), CircleShape)
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                            )
                            Box(
                                Modifier
                                    .size(22.dp)
                                    .background(Color(fg), CircleShape)
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                            )
                        }
                        Text(
                            if (sharedColor.hasUserSelection) stringResource(R.string.icons_uses_selected)
                            else stringResource(R.string.icons_uses_system),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    item(key = "icons-tuning") {
        SegmentCard(shape = segmentShape(3, 4)) {
            Text(stringResource(R.string.icons_fine_tuning), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.icons_app_monochrome), style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(R.string.icons_app_monochrome_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                ToolSwitch(style.useAppMonochrome) { state.update(style.copy(useAppMonochrome = it)) }
            }
            Text(
                stringResource(R.string.icons_glyph_size, stringResource(R.string.common_percent, (style.glyphScale * 100).toInt())),
                style = MaterialTheme.typography.titleSmall,
            )
            Slider(
                value = style.glyphScale,
                onValueChange = { state.style = style.copy(glyphScale = it) },
                onValueChangeFinished = { state.style.save(state.context) },
                valueRange = IconStyle.MIN_GLYPH_SCALE..IconStyle.MAX_GLYPH_SCALE,
            )
        }
    }

    item(key = "icons-build") {
        Button(
            enabled = shizukuReady && state.hasThemeManager && state.progress == null,
            onClick = { state.buildIconTheme(sharedColor) },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        ) { Text(stringResource(R.string.icons_build)) }
    }
}

@Composable
fun IconsTabDialogs(state: IconsTabState, sharedColor: ActiveColor) {
    state.progress?.let { (d, t) ->
        AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            title = { Text(stringResource(R.string.icons_drawing)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    LinearWavyProgressIndicator(
                        progress = { if (t == 0) 0f else d / t.toFloat() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(if (t == 0) stringResource(R.string.icons_reading_apps) else "$d / $t", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
        )
    }
    if (state.done) ThemeManagerReadyDialog(HntKind.ICONS) { state.done = false }
    state.failure?.let {
        AlertDialog(
            onDismissRequest = { state.failure = null },
            title = { Text(stringResource(R.string.icons_build_failed)) },
            text = { Text(it) },
            confirmButton = { TextButton(onClick = { state.failure = null }) { Text(stringResource(R.string.common_ok)) } },
        )
    }
    if (state.showAllPreview) {
        AllIconsPreviewDialog(
            apps = state.allApps.orEmpty(),
            style = state.style,
            sharedColor = sharedColor,
            onDismiss = { state.showAllPreview = false },
        )
    }
}

@Composable
private fun AllIconsPreviewDialog(
    apps: List<IconPack.App>,
    style: IconStyle,
    sharedColor: ActiveColor,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    val (bg, fg) = remember(style, sharedColor) { style.colors(context, sharedColor) }
    val shapeOutline = style.shape.polygon.toShape()
    val cache = remember(style, sharedColor) { mutableStateMapOf<String, ImageBitmap>() }

    val trimmed = query.trim()
    val filtered = remember(apps, trimmed) {
        if (trimmed.isEmpty()) {
            apps
        } else {
            apps.filter {
                it.label.contains(trimmed, ignoreCase = true) ||
                    it.packageName.contains(trimmed, ignoreCase = true)
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.icons_all_previews, filtered.size),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_close)) }
                }

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.icons_search)) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            TextButton(onClick = { query = "" }) { Text(stringResource(R.string.common_clear)) }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 8.dp),
                )

                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 76.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .navigationBarsPadding(),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(filtered, key = { "${it.packageName}/${it.className}" }) { app ->
                        val key = "${app.packageName}/${app.className}"
                        val bmp = cache[key]
                        if (bmp == null) {
                            LaunchedEffect(key, style, sharedColor) {
                                val rendered = withContext(Dispatchers.Default) {
                                    IconRenderer.loadIcon(context, app.info)?.let {
                                        runCatching {
                                            IconRenderer.render(
                                                it,
                                                style,
                                                bg,
                                                fg,
                                                size = 144,
                                                packageName = app.packageName,
                                                context = context,
                                            ).asImageBitmap()
                                        }.getOrNull()
                                    }
                                }
                                if (rendered != null) {
                                    cache[key] = rendered
                                }
                            }
                        }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (bmp != null) {
                                Image(
                                    bmp,
                                    contentDescription = app.label,
                                    modifier = Modifier.size(56.dp),
                                )
                            } else {
                                Box(Modifier.size(56.dp).background(Color(bg), shapeOutline))
                            }
                            Text(
                                app.label,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }
    }
}
