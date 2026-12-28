package com.savsir.honortoolbox.features.theme

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.ui.components.ConnectedChoiceRow
import com.savsir.honortoolbox.ui.components.ToolSwitch

/**
 * Theme Park-style colours per part of the Honor UI: the [ThemeRegion]s under collapsible
 * category headings, each opening a picker for a colour of its own (the harmony that suggests
 * colours is chosen beside it with [HarmonyChooser]). Used inside a card; the caller keeps the state.
 *
 * [onSetColor] gets the edited variant: a light pick derives the dark tone, a dark pick changes
 * only the dark colour. [onClear] hands a region back to the suggestion or the main colour.
 * With [included], each region also gets a switch that puts it in the Honor theme or leaves it
 * on the phone's own colour. With [onControlCenterTone], the Control Center category also offers
 * the dark or light tone, each also vivid, for its "on" colours. With [onIconPlate], the Settings
 * category offers a gradient or flat icon plate.
 */
@Composable
fun ColumnScope.RegionColorsContent(
    theme: ThemeSpec,
    /** Something differs from the main colour (own colours or a suggestion), so it can be reset. */
    canReset: Boolean,
    onSetColor: (region: ThemeRegion, argb: Long, editingDark: Boolean) -> Unit,
    onClear: (ThemeRegion) -> Unit,
    onClearAll: () -> Unit,
    included: Set<ThemeRegion>? = null,
    onIncluded: ((ThemeRegion, Boolean) -> Unit)? = null,
    onControlCenterTone: ((ControlCenterTone) -> Unit)? = null,
    onIconPlate: ((IconPlate) -> Unit)? = null,
) {
    var editing by rememberSaveable { mutableStateOf<ThemeRegion?>(null) }
    var open by rememberSaveable { mutableStateOf(emptyList<String>()) }

    Text(
        stringResource(R.string.regions_info),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    ThemeRegion.entries.groupBy { it.category }.forEach { (category, regions) ->
        val expanded = category.name in open
        CategoryHeader(
            theme = theme,
            category = category,
            regions = regions,
            included = included,
            expanded = expanded,
            onClick = { open = if (expanded) open - category.name else open + category.name },
        )
        AnimatedVisibility(expanded) {
            Column {
                if (category == RegionCategory.CONTROL_CENTER && onControlCenterTone != null) {
                    Text(
                        stringResource(R.string.cc_tone_title),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(start = 4.dp, top = 8.dp),
                    )
                    val tone = theme.controlCenterTone
                    ConnectedChoiceRow(
                        listOf(false, true),
                        tone.light,
                        { onControlCenterTone(ControlCenterTone.of(light = it, vivid = tone.vivid)) },
                    ) { stringResource(if (it) R.string.cc_tone_light else R.string.cc_tone_dark) }
                    OptionRow(R.string.icons_vivid, R.string.cc_tone_vivid_body, tone.vivid) {
                        onControlCenterTone(ControlCenterTone.of(tone.light, vivid = it))
                    }
                }
                if (category == RegionCategory.SETTINGS && onIconPlate != null) {
                    OptionRow(R.string.icon_plate_gradient, R.string.icon_plate_gradient_body, theme.iconPlate == IconPlate.GRADIENT) {
                        onIconPlate(if (it) IconPlate.GRADIENT else IconPlate.FLAT)
                    }
                }
                regions.forEach { region ->
                    RegionRow(
                        theme = theme,
                        region = region,
                        included = included?.let { region in it },
                        onIncluded = onIncluded?.let { set -> { on: Boolean -> set(region, on) } },
                    ) { editing = region }
                }
            }
        }
    }

    if (canReset) {
        TextButton(onClick = onClearAll, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.regions_reset_all))
        }
    }

    editing?.let { region ->
        RegionColorSheet(
            theme = theme,
            region = region,
            onSetColor = { argb, dark -> onSetColor(region, argb, dark) },
            onClear = {
                onClear(region)
                editing = null
            },
            onDismiss = { editing = null },
        )
    }
}

/** A category-wide option: title and explanation with a switch. */
@Composable
private fun OptionRow(@StringRes title: Int, @StringRes body: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp, bottom = 4.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.bodyMedium)
            Text(
                stringResource(body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        ToolSwitch(checked, onCheckedChange = onChange)
    }
}

/** A category's heading: its regions' colours at a glance and how many have a colour of their own. */
@Composable
private fun CategoryHeader(
    theme: ThemeSpec,
    category: RegionCategory,
    regions: List<ThemeRegion>,
    included: Set<ThemeRegion>?,
    expanded: Boolean,
    onClick: () -> Unit,
) {
    val own = regions.count { theme.regions[it]?.manual == true }
    val off = included?.let { set -> regions.count { it !in set } } ?: 0
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(category.label, style = MaterialTheme.typography.titleSmall)
            Text(
                buildList {
                    add(pluralStringResource(R.plurals.region_cat_count, regions.size, regions.size))
                    if (own > 0) add(pluralStringResource(R.plurals.region_cat_own, own, own))
                    if (off > 0) add(pluralStringResource(R.plurals.region_cat_off, off, off))
                }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
            regions.forEach { region ->
                Box(
                    Modifier
                        .size(20.dp)
                        .background(Color(region.color(theme, Variant.LIGHT).toInt()), CircleShape)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                )
            }
        }
        Icon(
            if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun RegionRow(
    theme: ThemeSpec,
    region: ThemeRegion,
    included: Boolean?,
    onIncluded: ((Boolean) -> Unit)?,
    onClick: () -> Unit,
) {
    val own = theme.regions[region]
    val inTheme = included != false
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = inTheme, onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 4.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(region.label, style = MaterialTheme.typography.bodyMedium)
            Text(
                when {
                    !inTheme -> stringResource(R.string.region_excluded)
                    own?.manual == true -> stringResource(R.string.region_manual)
                    own != null -> stringResource(R.string.region_suggested)
                    else -> region.description
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (inTheme && own?.manual == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (inTheme) RegionSwatches(theme, region)
        if (included != null && onIncluded != null) {
            ToolSwitch(checked = included, onCheckedChange = onIncluded)
        }
    }
}

@Composable
private fun RegionSwatches(theme: ThemeSpec, region: ThemeRegion) {
    Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
        (if (region.singleVariant) listOf(Variant.LIGHT) else Variant.entries).forEach { v ->
            Box(
                Modifier
                    .size(24.dp)
                    .background(Color(region.color(theme, v).toInt()), CircleShape)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RegionColorSheet(
    theme: ThemeSpec,
    region: ThemeRegion,
    onSetColor: (argb: Long, editingDark: Boolean) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    var editingDark by rememberSaveable(region) { mutableStateOf(false) }
    val variant = if (editingDark && !region.singleVariant) Variant.DARK else Variant.LIGHT
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(region.label, style = MaterialTheme.typography.titleLarge)
                    Text(
                        region.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                RegionSwatches(theme, region)
            }
            if (region.singleVariant) {
                Text(
                    stringResource(R.string.region_single_variant),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                ConnectedChoiceRow(listOf(false, true), editingDark, { editingDark = it }) {
                    stringResource(if (it) R.string.theme_dark else R.string.theme_light)
                }
                Text(
                    stringResource(if (editingDark) R.string.region_dark_hint else R.string.region_light_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (region.whiteContentContrast != null) {
                Text(
                    stringResource(R.string.region_contrast_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            ColorSelector(
                argb = region.baseColor(theme, variant),
                onChange = { onSetColor(it, variant == Variant.DARK) },
                showWallpaper = true,
                style = theme.style,
                onPickWallpaperSeed = { seed ->
                    val (light, dark) = WallpaperPalette.accent(seed, theme.style)
                    // Control Center regions keep one colour: the tone their [ControlCenterTone] reads
                    val color = when {
                        region.singleVariant -> {
                            val tone = theme.controlCenterTone
                            tone.plate(if (tone.variant == Variant.DARK) dark else light)
                        }
                        variant == Variant.DARK -> dark
                        else -> light
                    }
                    onSetColor(color, variant == Variant.DARK)
                },
                showAlpha = false,
            )
            OutlinedButton(
                onClick = onClear,
                enabled = theme.regions[region] != null,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.region_reset)) }
        }
    }
}
