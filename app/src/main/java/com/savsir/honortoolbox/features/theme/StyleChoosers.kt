package com.savsir.honortoolbox.features.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.ui.components.PlaceholderSwatch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A round swatch like the wallpaper colour picker's: one colour fills it, two split it top and
 * bottom, three put the first on top and the others side by side below. Null [colors] (still
 * being worked out) pulse as a placeholder; new colours slide in instead of snapping.
 */
@Composable
fun PaletteSwatch(colors: List<Long>?, selected: Boolean, modifier: Modifier = Modifier) {
    if (colors.isNullOrEmpty()) {
        PlaceholderSwatch(modifier = modifier)
        return
    }
    val ring = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent
    val c0 by animateColorAsState(Color(colors[0].toInt()), label = "swatch0")
    val c1 by animateColorAsState(Color(colors[1.coerceAtMost(colors.lastIndex)].toInt()), label = "swatch1")
    val c2 by animateColorAsState(Color(colors[2.coerceAtMost(colors.lastIndex)].toInt()), label = "swatch2")
    fun c(i: Int) = when (i) { 0 -> c0; 1 -> c1; else -> c2 }
    Box(
        modifier
            .size(48.dp)
            .border(3.dp, ring, CircleShape)
            .clip(CircleShape),
    ) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().weight(1f).background(c(0)))
            if (colors.size > 1) {
                Row(Modifier.fillMaxWidth().weight(1f)) {
                    Box(Modifier.fillMaxSize().weight(1f).background(c(1)))
                    Box(Modifier.fillMaxSize().weight(1f).background(c(2)))
                }
            } else {
                Box(Modifier.fillMaxWidth().weight(1f).background(c(0)))
            }
        }
    }
}

/** One choice of a [StyleRow]: its swatch with the label under it. */
@Composable
private fun StyleOption(
    label: String,
    colors: List<Long>?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
    ) {
        PaletteSwatch(colors, selected)
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun <T> StyleRow(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: @Composable (T) -> String,
    colors: (T) -> List<Long>?,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEach { option ->
            StyleOption(
                label = label(option),
                colors = colors(option),
                selected = option == selected,
                onClick = { onSelect(option) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** Material You palette styles, each shown with the accent tones it makes from [seed]. */
@Composable
fun MonetStyleChooser(
    seed: Int,
    selected: MonetTheme.Style,
    onSelect: (MonetTheme.Style) -> Unit,
) {
    // Eight Material You schemes: worked out off the main thread so the screen opens at once.
    val swatches by produceState<Map<MonetTheme.Style, List<Long>>?>(null, seed) {
        value = withContext(Dispatchers.Default) {
            MonetTheme.Style.entries.associateWith { style -> WallpaperPalette.swatchColors(seed, style) }
        }
    }
    StyleRow(
        options = MonetTheme.Style.entries,
        selected = selected,
        onSelect = onSelect,
        label = { it.label },
        colors = { swatches?.get(it) },
    )
}

/**
 * Ways to spread colours over the Honor areas: one colour, or a [RegionHarmony] shown with the
 * three colours it suggests for [color].
 */
@Composable
fun HarmonyChooser(
    color: ActiveColor,
    selected: RegionHarmony?,
    onSelect: (RegionHarmony?) -> Unit,
) = HarmonyChooser(color.light, color.dark, color.effectiveSeed(), color.style, selected, onSelect)

@Composable
fun HarmonyChooser(
    light: Long,
    dark: Long,
    seed: Int,
    style: MonetTheme.Style,
    selected: RegionHarmony?,
    onSelect: (RegionHarmony?) -> Unit,
) {
    val options = listOf<RegionHarmony?>(null) + RegionHarmony.entries
    val swatches by produceState<Map<RegionHarmony?, List<Long>>?>(null, light, dark, seed, style) {
        value = withContext(Dispatchers.Default) {
            options.associateWith { h ->
                if (h == null) listOf(light)
                else {
                    val s = RegionPalette.suggest(light, dark, seed, style, h)
                    listOf(ThemeRegion.QS_TILES, ThemeRegion.QS_SLIDERS, ThemeRegion.BOTTOM_TABS).map { s.getValue(it).light }
                }
            }
        }
    }
    StyleRow(
        options = options,
        selected = selected,
        onSelect = onSelect,
        label = { it?.label ?: stringResource(R.string.region_harmony_none) },
        colors = { if (it == null) listOf(light) else swatches?.get(it) },
    )
}
