package com.savsir.honortoolbox.features.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.ui.components.ConnectedChoiceRow

/**
 * Theme Park-style colours per part of the Honor UI: a harmony that spreads suggested colours
 * over the [ThemeRegion]s, and a row per region that opens a picker for a colour of its own.
 * Used inside a card; the caller keeps the state.
 *
 * [onSetColor] gets the edited variant: a light pick derives the dark tone, a dark pick changes
 * only the dark colour. [onClear] hands a region back to the suggestion or the main colour.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColumnScope.RegionColorsContent(
    theme: ThemeSpec,
    harmony: RegionHarmony?,
    onHarmony: (RegionHarmony?) -> Unit,
    onSetColor: (region: ThemeRegion, argb: Long, editingDark: Boolean) -> Unit,
    onClear: (ThemeRegion) -> Unit,
    onClearAll: () -> Unit,
) {
    var editing by rememberSaveable { mutableStateOf<ThemeRegion?>(null) }

    Text(stringResource(R.string.region_harmony), style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        (listOf<RegionHarmony?>(null) + RegionHarmony.entries).forEach { h ->
            FilterChip(
                selected = h == harmony,
                onClick = { onHarmony(h) },
                label = { Text(h?.label ?: stringResource(R.string.region_harmony_none)) },
            )
        }
    }
    Text(
        stringResource(R.string.regions_info),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    ThemeRegion.entries.groupBy { it.category }.forEach { (category, regions) ->
        Text(
            category.label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 4.dp),
        )
        regions.forEach { region ->
            RegionRow(theme, region) { editing = region }
        }
    }

    if (theme.regions.isNotEmpty() || harmony != null) {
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

@Composable
private fun RegionRow(theme: ThemeSpec, region: ThemeRegion, onClick: () -> Unit) {
    val own = theme.regions[region]
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 4.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(region.label, style = MaterialTheme.typography.bodyMedium)
            Text(
                when {
                    own?.manual == true -> stringResource(R.string.region_manual)
                    own != null -> stringResource(R.string.region_suggested)
                    else -> region.description
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (own?.manual == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        RegionSwatches(theme, region)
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
                    onSetColor(if (variant == Variant.DARK) dark else light, variant == Variant.DARK)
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
