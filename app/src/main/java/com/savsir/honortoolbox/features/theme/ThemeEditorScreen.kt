package com.savsir.honortoolbox.features.theme

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.app
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.str
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.Screen
import com.savsir.honortoolbox.ui.components.ConfirmDialog
import com.savsir.honortoolbox.ui.components.ConnectedChoiceRow
import com.savsir.honortoolbox.ui.components.ExpandableSection
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.LoadingBlock
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.ShowMessages
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.segmentColors
import com.savsir.honortoolbox.ui.components.segmentShape
import kotlinx.coroutines.launch

/**
 * Edits one theme: colour per role and light/dark variant with a live preview of the Settings
 * screen and the control center, applying it to the phone and Honor's apps, saving, export and
 * the overlay map.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ThemeEditorScreen(nav: Navigator, name: String?) {
    val context = LocalContext.current
    val repo = context.app.themes
    val scope = rememberCoroutineScope()
    val vm: ThemeEditorViewModel = viewModel { ThemeEditorViewModel(name) }
    ShowMessages(vm.messages)
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    val honor = rememberHonorColorsAction(
        onOpenIcons = { nav.go(Screen.THEMES, ThemeTab.HONOR.id) },
    )

    var theme by vm::theme
    /** The harmony last suggested in this editor; the theme file keeps only the resulting colours. */
    var regionHarmony by remember { mutableStateOf<RegionHarmony?>(null) }
    val savedName = vm.savedName
    var variant by remember { mutableStateOf(Variant.LIGHT) }
    var role by remember { mutableStateOf(ThemeRole.ACCENT) }
    var preview by remember { mutableStateOf(PreviewKind.SETTINGS) }
    var applyDialog by remember { mutableStateOf(false) }
    var steps by vm::steps
    val applying = vm.applying
    var confirmDelete by remember { mutableStateOf(false) }
    var targetsOpen by remember { mutableStateOf(false) }

    val exportDoc = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) vm.exportTo(uri)
    }

    fun save(t: ThemeSpec) = vm.save(t)

    fun applyToPhone(t: ThemeSpec) {
        if (MonetTheme.overlaysPossible) {
            applyDialog = true
            return
        }
        vm.applySeed(t)
    }

    val t = theme
    ToolScaffold(
        needsShizuku = true,
        title = t?.name ?: stringResource(R.string.editor_title),
        subtitle = stringResource(R.string.editor_subtitle),
        onBack = nav::back,
        actions = {
            if (t != null) {
                IconButton(onClick = {
                    scope.launch {
                        val file = repo.exportForShare(t)
                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                        val send = Intent(Intent.ACTION_SEND)
                            .setType("application/json")
                            .putExtra(Intent.EXTRA_STREAM, uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        context.startActivity(Intent.createChooser(send, str(R.string.editor_share_theme)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.Share, stringResource(R.string.common_share)) }
                if (savedName != null) {
                    IconButton(onClick = { confirmDelete = true }, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.Rounded.Delete, stringResource(R.string.common_delete))
                    }
                }
            }
        },
    ) {
        if (t == null) {
            item { LoadingBlock() }
            return@ToolScaffold
        }

        item { SectionHeader(stringResource(R.string.theme_preview)) }
        item {
            SegmentCard {
                ConnectedChoiceRow(PreviewKind.entries, preview, { preview = it }) { it.label }
                ConnectedChoiceRow(Variant.entries, variant, { variant = it }) { stringResource(if (it == Variant.LIGHT) R.string.variant_light_title else R.string.variant_dark_title) }
                Box(Modifier.fillMaxWidth().padding(horizontal = 32.dp)) {
                    ThemePreview(t, variant, preview)
                }
            }
        }

        item { SectionHeader(stringResource(if (variant == Variant.LIGHT) R.string.editor_colors_light else R.string.editor_colors_dark)) }
        item {
            SegmentCard(shape = segmentShape(0, 2)) {
                Text(stringResource(R.string.editor_accents), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        ThemeRole.ACCENT,
                        ThemeRole.CONTROL_CENTER,
                        ThemeRole.SETTINGS_ICON,
                        ThemeRole.FLOATING,
                    ).forEach { r ->
                        FilterChip(
                            selected = r == role,
                            onClick = { role = r },
                            label = { Text(r.label) },
                            leadingIcon = {
                                Box(Modifier.size(16.dp).background(Color(t.color(r, variant).toInt()), CircleShape))
                            },
                        )
                    }
                }
                Text(stringResource(R.string.editor_surfaces), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        ThemeRole.CARD,
                        ThemeRole.PAGE,
                        ThemeRole.BAR,
                    ).forEach { r ->
                        FilterChip(
                            selected = r == role,
                            onClick = { role = r },
                            label = { Text(r.label) },
                            leadingIcon = {
                                Box(Modifier.size(16.dp).background(Color(t.color(r, variant).toInt()), CircleShape))
                            },
                        )
                    }
                }
                ColorSelector(
                    argb = t.color(role, variant),
                    onChange = { theme = t.with(role, variant, it) },
                    showWallpaper = false,
                    showAlpha = MonetTheme.overlaysPossible,
                )
                TextButton(onClick = {
                    val other = if (variant == Variant.LIGHT) Variant.DARK else Variant.LIGHT
                    theme = t.with(role, other, t.color(role, variant))
                }) { Text(stringResource(if (variant == Variant.LIGHT) R.string.editor_copy_to_dark else R.string.editor_copy_to_light)) }
            }
        }
        item {
            ExpandableSection(stringResource(R.string.editor_fill_from_wallpaper), shape = segmentShape(1, 2)) {
                Text(stringResource(R.string.theme_palette_style), style = MaterialTheme.typography.titleSmall)
                ConnectedChoiceRow(
                    MonetTheme.Style.entries, t.style, { theme = t.copy(style = it) },
                ) { it.label }
                WallpaperColorChooser(
                    style = t.style,
                    onPick = { seed ->
                        theme = t.withWallpaperSeed(seed, t.style)
                        vm.messages.send(str(R.string.editor_filled_from_wallpaper))
                    },
                )
            }
        }

        item { SectionHeader(stringResource(R.string.regions_header)) }
        item {
            SegmentCard {
                Text(stringResource(R.string.theme_styles), style = MaterialTheme.typography.titleSmall)
                val accentLight = t.color(ThemeRole.ACCENT, Variant.LIGHT)
                HarmonyChooser(
                    light = accentLight,
                    dark = t.color(ThemeRole.ACCENT, Variant.DARK),
                    seed = accentLight.toInt(),
                    style = t.style,
                    selected = regionHarmony,
                    onSelect = {
                        regionHarmony = it
                        theme = t.withHarmony(it)
                    },
                )
                RegionColorsContent(
                    theme = t,
                    canReset = t.regions.isNotEmpty() || regionHarmony != null,
                    onSetColor = { region, argb, dark -> theme = t.withRegionColor(region, argb, dark, exact = dark) },
                    onClear = { region -> theme = t.copy(regions = t.regions - region).withHarmony(regionHarmony) },
                    onClearAll = {
                        regionHarmony = null
                        theme = t.copy(regions = emptyMap())
                    },
                    included = honor.groups,
                    onIncluded = honor::setIncluded,
                    onControlCenterTone = { theme = t.copy(controlCenterTone = it) },
                    onIconPlate = { theme = t.copy(iconPlate = it) },
                )
            }
        }

        item { SectionHeader(stringResource(R.string.common_apply)) }
        item {
            SegmentCard {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { applyToPhone(t) },
                        enabled = status.isReady && OverlayApplier.isSupported,
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.theme_system_wide)) }
                    Button(
                        onClick = { honor.start(t) },
                        enabled = status.isReady && honor.available && !honor.building,
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.theme_honor_apps)) }
                }
                Text(
                    buildString {
                        if (status.isReady && !MonetTheme.overlaysPossible) {
                            append(str(R.string.editor_no_root_note, t.style.label)).append(' ')
                        }
                        append(
                            if (honor.available) str(R.string.editor_honor_note)
                            else str(R.string.theme_honor_missing)
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item { SectionHeader(stringResource(R.string.editor_save_share)) }
        item {
            SegmentCard {
                OutlinedTextField(
                    value = t.name, onValueChange = { theme = t.copy(name = it.take(60)) },
                    label = { Text(stringResource(R.string.editor_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = t.author, onValueChange = { theme = t.copy(author = it.take(60)) },
                    label = { Text(stringResource(R.string.editor_author)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { save(t) }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.common_save)) }
                    OutlinedButton(
                        onClick = { exportDoc.launch(ThemeRepository.fileName(t.name)) },
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.editor_export_file)) }
                }
            }
        }

        item {
            TextButton(onClick = { targetsOpen = !targetsOpen }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                Text(
                    (if (targetsOpen) "▾ " else "▸ ") + stringResource(R.string.editor_targets),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (targetsOpen) {
            item {
                InfoText(
                    stringResource(R.string.editor_targets_body)
                )
            }
            itemsIndexed(t.targets) { i, target ->
                var lookup by remember(target) { mutableStateOf<String?>(null) }
                SegmentedListItem(
                    onClick = {},
                    shapes = ListItemDefaults.segmentedShapes(i, t.targets.size + 1),
                    colors = segmentColors(),
                    leadingContent = {
                        Box(Modifier.size(28.dp).background(Color(t.color(target.role, target.variant).toInt()), CircleShape))
                    },
                    supportingContent = {
                        Column {
                            Text("${target.targetPackage} · ${target.resource}", fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.bodySmall)
                            lookup?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                        }
                    },
                    trailingContent = {
                        Row {
                            IconButton(enabled = status.isReady, onClick = {
                                scope.launch {
                                    val r = OverlayApplier.lookup(target.targetPackage, target.resource)
                                    lookup = if (r.isSuccess) "✓ ${r.stdout.lineSequence().firstOrNull().orEmpty()}" else "✗ ${r.output.take(80)}"
                                }
                            }) { Icon(Icons.Rounded.Verified, stringResource(R.string.editor_verify)) }
                            IconButton(onClick = { theme = t.copy(targets = t.targets - target) }) {
                                Icon(Icons.Rounded.Delete, stringResource(R.string.common_remove))
                            }
                        }
                    },
                ) { Text("${target.role.label} · ${stringResource(if (target.variant == Variant.LIGHT) R.string.variant_light else R.string.variant_dark)}") }
            }
            item {
                AddTargetCard(
                    shapeIndex = t.targets.size, count = t.targets.size + 1,
                    onAdd = { theme = t.copy(targets = t.targets + it) },
                    onReset = { theme = t.copy(targets = ThemeSpec.DEFAULT_TARGETS) },
                )
            }
        }
    }

    if (applyDialog && t != null) {
        ApplyDialog(
            onDismiss = { applyDialog = false },
            onApply = { roles ->
                applyDialog = false
                vm.applyOverlays(t, roles)
            },
        )
    }
    if (applying) ApplyingDialog()
    honor.Dialogs()
    steps?.let { s -> StepsDialog(s) { steps = null } }
    if (confirmDelete) {
        ConfirmDialog(
            title = stringResource(R.string.editor_delete_title),
            text = stringResource(R.string.editor_delete_body, savedName.orEmpty()),
            confirm = stringResource(R.string.common_delete),
            destructive = true,
            onConfirm = { vm.delete(); nav.back() },
            onDismiss = { confirmDelete = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddTargetCard(shapeIndex: Int, count: Int, onAdd: (OverlayTarget) -> Unit, onReset: () -> Unit) {
    var role by remember { mutableStateOf(ThemeRole.CONTROL_CENTER) }
    var variant by remember { mutableStateOf(Variant.LIGHT) }
    var pkg by remember { mutableStateOf("com.android.systemui") }
    var res by remember { mutableStateOf("") }
    SegmentCard(shape = segmentShape(shapeIndex, count)) {
        Text(stringResource(R.string.editor_add_target), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ThemeRole.entries.forEach { r -> FilterChip(selected = r == role, onClick = { role = r }, label = { Text(r.label) }) }
        }
        ConnectedChoiceRow(Variant.entries, variant, { variant = it }) { stringResource(if (it == Variant.LIGHT) R.string.variant_light_title else R.string.variant_dark_title) }
        OutlinedTextField(pkg, { pkg = it.trim() }, label = { Text(stringResource(R.string.editor_target_package)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(
            res, { res = it.trim() }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.editor_resource)) }, placeholder = { Text(stringResource(R.string.editor_resource_hint, pkg)) },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(
                enabled = pkg.isNotBlank() && res.contains(":color/"),
                onClick = { onAdd(OverlayTarget(role, variant, pkg, res)); res = "" },
            ) { Text(stringResource(R.string.common_add)) }
            TextButton(onClick = onReset) { Text(stringResource(R.string.editor_reset_targets)) }
        }
    }
}

@Composable
private fun ApplyDialog(onDismiss: () -> Unit, onApply: (Set<ThemeRole>) -> Unit) {
    var roles by remember { mutableStateOf(ThemeRole.entries.toSet()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.editor_which_colors)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                ThemeRole.entries.forEach { r ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = r in roles, onCheckedChange = { roles = if (it) roles + r else roles - r })
                        Text(r.label)
                    }
                }
                Text(
                    stringResource(R.string.theme_restart_apps_hint),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onApply(roles) }, enabled = roles.isNotEmpty()) { Text(stringResource(R.string.common_apply)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
}
