package com.savsir.honortoolbox.features.theme

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.savsir.honortoolbox.ui.components.contentColorOn

private val Swatches: List<Long> = listOf(
    0xFF2B4BC8, 0xFF1A73E8, 0xFF00897B, 0xFF2E7D32, 0xFF7CB342, 0xFFF9A825,
    0xFFEF6C00, 0xFFD84315, 0xFFC62828, 0xFFAD1457, 0xFF6A1B9A, 0xFF4527A0,
    0xFF37474F, 0xFF000000, 0xFF121318, 0xFF1E2029, 0xFFF1F3FA, 0xFFFFFFFF,
)

private fun formatColorHex(argb: Long, showAlpha: Boolean): String =
    if (showAlpha) ThemeSpec.toHex(argb) else "#%06X".format(argb and 0xFFFFFF)

/**
 * Unified compact colour selector: optional wallpaper seed swatches, quick preset swatches,
 * a compact summary row with hex readout, and an expandable HSV/Hex custom picker.
 */
@Composable
fun ColorSelector(
    argb: Long,
    onChange: (Long) -> Unit,
    modifier: Modifier = Modifier,
    showWallpaper: Boolean = true,
    selectedSeed: Int? = null,
    style: MonetTheme.Style = MonetTheme.Style.TONAL_SPOT,
    onPickWallpaperSeed: ((Int) -> Unit)? = null,
    showAlpha: Boolean = false,
) {
    var customOpen by rememberSaveable { mutableStateOf(false) }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (showWallpaper && onPickWallpaperSeed != null) {
            WallpaperColorChooser(
                onPick = onPickWallpaperSeed,
                selectedSeed = selectedSeed,
                style = style,
            )
        }
        SwatchesRow(argb = argb, onSelect = onChange)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val previewShape = MaterialShapes.Cookie9Sided.toShape()
            Box(
                Modifier
                    .size(34.dp)
                    .background(Color(argb.toInt()), previewShape)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, previewShape)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                formatColorHex(argb, showAlpha),
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { customOpen = !customOpen }) {
                Text(if (customOpen) "Özel renk ayarla ▾" else "Özel renk ayarla ▸")
            }
        }
        AnimatedVisibility(customOpen) {
            ColorPicker(
                argb = argb,
                onChange = onChange,
                showAlpha = showAlpha,
                showSwatches = false,
            )
        }
    }
}

@Composable
private fun SwatchesRow(argb: Long, onSelect: (Long) -> Unit) {
    val currentRgb = argb and 0xFFFFFF
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(Swatches) { c ->
            val selected = (c and 0xFFFFFF) == currentRgb && ((argb ushr 24) and 0xFF) == 0xFFL
            val swatchColor = Color(c.toInt())
            Box(
                Modifier
                    .size(36.dp)
                    .background(swatchColor, CircleShape)
                    .border(
                        width = if (selected) 2.5.dp else 1.dp,
                        color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant,
                        shape = CircleShape,
                    )
                    .clickable { onSelect(c) },
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = null,
                        tint = contentColorOn(swatchColor),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

/** Hue/saturation/value sliders, optional alpha slider, a hex field and optional quick swatches. */
@Composable
fun ColorPicker(
    argb: Long,
    onChange: (Long) -> Unit,
    modifier: Modifier = Modifier,
    showAlpha: Boolean = false,
    showSwatches: Boolean = true,
) {
    val hsv = remember(argb) {
        FloatArray(3).also { android.graphics.Color.colorToHSV(argb.toInt(), it) }
    }
    val alpha = ((argb shr 24) and 0xFF).toInt()
    var hex by remember { mutableStateOf(formatColorHex(argb, showAlpha)) }
    LaunchedEffect(argb, showAlpha) {
        val parsed = ThemeSpec.parseHex(hex)
        val normalized = if (parsed != null && !showAlpha) 0xFF000000L or (parsed and 0xFFFFFF) else parsed
        if (normalized != argb) hex = formatColorHex(argb, showAlpha)
    }

    fun emit(h: Float = hsv[0], s: Float = hsv[1], v: Float = hsv[2], a: Int = if (showAlpha) alpha else 255) {
        val rgb = android.graphics.Color.HSVToColor(floatArrayOf(h, s, v)).toLong() and 0xFFFFFF
        onChange((a.toLong() shl 24) or rgb)
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(48.dp)
                    .background(Color(argb.toInt()), MaterialShapes.Cookie9Sided.toShape())
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialShapes.Cookie9Sided.toShape())
            )
            Spacer(Modifier.width(12.dp))
            OutlinedTextField(
                value = hex,
                onValueChange = { t ->
                    hex = t
                    ThemeSpec.parseHex(t)?.let { parsed ->
                        onChange(if (showAlpha) parsed else 0xFF000000L or (parsed and 0xFFFFFF))
                    }
                },
                label = { Text("Hex") },
                singleLine = true,
                isError = ThemeSpec.parseHex(hex) == null,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                modifier = Modifier.weight(1f),
            )
        }
        GradientSlider(
            "Ton", hsv[0] / 360f,
            Brush.horizontalGradient((0..6).map { Color.hsv(it * 60f % 360f, 1f, 1f) }),
        ) { emit(h = it * 360f) }
        GradientSlider(
            "Doygunluk", hsv[1],
            Brush.horizontalGradient(listOf(Color.hsv(hsv[0], 0f, hsv[2]), Color.hsv(hsv[0], 1f, hsv[2]))),
        ) { emit(s = it) }
        GradientSlider(
            "Parlaklık", hsv[2],
            Brush.horizontalGradient(listOf(Color.Black, Color.hsv(hsv[0], hsv[1], 1f))),
        ) { emit(v = it) }
        if (showAlpha) {
            GradientSlider(
                "Opaklık", alpha / 255f,
                Brush.horizontalGradient(listOf(Color.Transparent, Color(argb.toInt()).copy(alpha = 1f))),
            ) { emit(a = (it * 255).toInt()) }
        }
        if (showSwatches) {
            SwatchesRow(argb = argb, onSelect = onChange)
        }
    }
}

@Composable
private fun GradientSlider(label: String, value: Float, brush: Brush, onChange: (Float) -> Unit) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box(contentAlignment = Alignment.Center) {
            Box(Modifier.fillMaxWidth().height(10.dp).background(brush, CircleShape))
            Slider(value = value.coerceIn(0f, 1f), onValueChange = onChange, modifier = Modifier.fillMaxWidth())
        }
    }
}
