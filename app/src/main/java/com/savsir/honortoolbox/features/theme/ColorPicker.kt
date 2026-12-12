package com.savsir.honortoolbox.features.theme

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.ui.components.contentColorOn
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

private val Swatches: List<Long> = listOf(
    0xFF2B4BC8, 0xFF1A73E8, 0xFF00897B, 0xFF2E7D32, 0xFF7CB342, 0xFFF9A825,
    0xFFEF6C00, 0xFFD84315, 0xFFC62828, 0xFFAD1457, 0xFF6A1B9A, 0xFF4527A0,
    0xFF37474F, 0xFF000000, 0xFF121318, 0xFF1E2029, 0xFFF1F3FA, 0xFFFFFFFF,
)

private val ColorSliderTrackHeight = 18.dp
private val ColorSliderThumbSize = 26.dp
private val CheckerCellSize = 6.dp

internal fun formatColorHex(argb: Long, showAlpha: Boolean): String =
    if (showAlpha) ThemeSpec.toHex(argb) else "#%06X".format(argb and 0xFFFFFF)

/** Pure-Kotlin HSV colour state that preserves hue/saturation across achromatic edits and 360° wraps. */
internal data class HsvColor(
    val hue: Float,
    val saturation: Float,
    val value: Float,
    val alpha: Int = 255,
) {
    /** Normalizes [hue] into `[0f, 360f)` so Compose `Color.hsv` never receives `360f`. */
    fun normalizedHue(): Float {
        val h = hue % 360f
        return if (h < 0f) h + 360f else h
    }

    fun toArgb(includeAlpha: Boolean = true): Long {
        val h = normalizedHue()
        val s = saturation.coerceIn(0f, 1f)
        val v = value.coerceIn(0f, 1f)
        val c = v * s
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m = v - c
        val (r1, g1, b1) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val r = ((r1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val g = ((g1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val b = ((b1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val a = if (includeAlpha) alpha.coerceIn(0, 255) else 255
        return ((a.toLong() and 0xFFL) shl 24) or
            ((r.toLong() and 0xFFL) shl 16) or
            ((g.toLong() and 0xFFL) shl 8) or
            (b.toLong() and 0xFFL)
    }

    companion object {
        fun fromArgb(argb: Long, fallbackHue: Float = 0f): HsvColor {
            val a = ((argb ushr 24) and 0xFFL).toInt()
            val r = ((argb ushr 16) and 0xFFL) / 255f
            val g = ((argb ushr 8) and 0xFFL) / 255f
            val b = (argb and 0xFFL) / 255f
            val max = maxOf(r, g, b)
            val min = minOf(r, g, b)
            val delta = max - min
            val v = max
            val s = if (max == 0f) 0f else delta / max
            val h = if (delta == 0f) {
                fallbackHue.coerceIn(0f, 360f)
            } else {
                val raw = when (max) {
                    r -> 60f * (((g - b) / delta) % 6f)
                    g -> 60f * (((b - r) / delta) + 2f)
                    else -> 60f * (((r - g) / delta) + 4f)
                }
                (raw % 360f).let { if (it < 0f) it + 360f else it }
            }
            return HsvColor(h, s, v, a)
        }
    }
}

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
            ColorPreviewSwatch(argb = argb, showAlpha = showAlpha, size = 34.dp)
            Spacer(Modifier.width(10.dp))
            Text(
                formatColorHex(argb, showAlpha),
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { customOpen = !customOpen }) {
                Text(stringResource(R.string.picker_custom) + if (customOpen) " ▾" else " ▸")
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
internal fun SwatchesRow(argb: Long, onSelect: (Long) -> Unit) {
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
    val effectiveArgb = if (showAlpha) (argb and 0xFFFFFFFFL) else (0xFF000000L or (argb and 0xFFFFFFL))
    var hsv by remember { mutableStateOf(HsvColor.fromArgb(effectiveArgb)) }
    var lastEmitted by remember { mutableStateOf<Long?>(effectiveArgb) }
    if (effectiveArgb != lastEmitted) {
        hsv = HsvColor.fromArgb(effectiveArgb, fallbackHue = hsv.hue)
        lastEmitted = effectiveArgb
    }

    var hex by remember { mutableStateOf(formatColorHex(effectiveArgb, showAlpha)) }
    LaunchedEffect(effectiveArgb, showAlpha) {
        val parsed = ThemeSpec.parseHex(hex)
        val normalized = if (parsed != null && !showAlpha) 0xFF000000L or (parsed and 0xFFFFFF) else parsed
        if (normalized != effectiveArgb) hex = formatColorHex(effectiveArgb, showAlpha)
    }

    fun updateHsv(next: HsvColor) {
        hsv = next
        val nextArgb = next.toArgb(includeAlpha = showAlpha)
        lastEmitted = nextArgb
        onChange(nextArgb)
    }

    val safeHue = hsv.normalizedHue()
    val currentRgbColor = Color.hsv(safeHue, hsv.saturation, hsv.value)

    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ColorPreviewSwatch(argb = effectiveArgb, showAlpha = showAlpha, size = 48.dp)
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
            label = stringResource(R.string.picker_hue),
            valueText = "${hsv.hue.roundToInt()}°",
            value = hsv.hue / 360f,
            colors = (0..6).map { Color.hsv((it * 60f) % 360f, 1f, 1f) },
            thumbColor = Color.hsv(safeHue, 1f, 1f),
            onChange = { updateHsv(hsv.copy(hue = (it * 360f).coerceIn(0f, 360f))) },
        )
        GradientSlider(
            label = stringResource(R.string.picker_saturation),
            valueText = stringResource(R.string.common_percent, (hsv.saturation * 100f).roundToInt()),
            value = hsv.saturation,
            colors = listOf(Color.hsv(safeHue, 0f, hsv.value), Color.hsv(safeHue, 1f, hsv.value)),
            thumbColor = currentRgbColor,
            onChange = { updateHsv(hsv.copy(saturation = it.coerceIn(0f, 1f))) },
        )
        GradientSlider(
            label = stringResource(R.string.picker_brightness),
            valueText = stringResource(R.string.common_percent, (hsv.value * 100f).roundToInt()),
            value = hsv.value,
            colors = listOf(Color.Black, Color.hsv(safeHue, hsv.saturation, 1f)),
            thumbColor = currentRgbColor,
            onChange = { updateHsv(hsv.copy(value = it.coerceIn(0f, 1f))) },
        )
        if (showAlpha) {
            GradientSlider(
                label = stringResource(R.string.picker_opacity),
                valueText = stringResource(R.string.common_percent, (hsv.alpha * 100f / 255f).roundToInt()),
                value = hsv.alpha / 255f,
                colors = listOf(currentRgbColor.copy(alpha = 0f), currentRgbColor.copy(alpha = 1f)),
                thumbColor = currentRgbColor.copy(alpha = hsv.alpha / 255f),
                onChange = { updateHsv(hsv.copy(alpha = (it * 255f).roundToInt().coerceIn(0, 255))) },
                showCheckerboard = true,
            )
        }
        if (showSwatches) {
            SwatchesRow(argb = argb, onSelect = onChange)
        }
    }
}

@Composable
internal fun ColorPreviewSwatch(argb: Long, showAlpha: Boolean, size: Dp) {
    val previewShape = MaterialShapes.Cookie9Sided.toShape()
    val checkerLight = MaterialTheme.colorScheme.surfaceContainerLowest
    val checkerDark = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
    val effectiveColor = Color(
        (if (showAlpha) (argb and 0xFFFFFFFFL) else (0xFF000000L or (argb and 0xFFFFFFL))).toInt()
    )
    Box(
        Modifier
            .size(size)
            .clip(previewShape)
            .drawBehind {
                if (showAlpha) {
                    drawCheckerboard(
                        left = 0f,
                        top = 0f,
                        width = this.size.width,
                        height = this.size.height,
                        cellSizePx = CheckerCellSize.toPx(),
                        light = checkerLight,
                        dark = checkerDark,
                    )
                }
                drawRect(color = effectiveColor)
            }
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, previewShape)
    )
}

@Composable
private fun GradientSlider(
    label: String,
    valueText: String,
    value: Float,
    colors: List<Color>,
    thumbColor: Color,
    onChange: (Float) -> Unit,
    showCheckerboard: Boolean = false,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isDragged by interactionSource.collectIsDraggedAsState()
    val isPressed by interactionSource.collectIsPressedAsState()
    val active = isDragged || isPressed
    val thumbScale by animateFloatAsState(
        targetValue = if (active) 1.12f else 1f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "colorSliderThumbScale",
    )
    val checkerLight = MaterialTheme.colorScheme.surfaceContainerLowest
    val checkerDark = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
    val trackBorderColor = MaterialTheme.colorScheme.outlineVariant

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                valueText,
                style = MaterialTheme.typography.labelMedium,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val coercedValue = value.coerceIn(0f, 1f)
        val sliderState = remember { SliderState(value = coercedValue) }
        sliderState.value = coercedValue
        Slider(
            state = sliderState,
            onValueChange = onChange,
            modifier = Modifier.fillMaxWidth(),
            interactionSource = interactionSource,
            thumb = {
                Box(
                    Modifier
                        .size(ColorSliderThumbSize)
                        .graphicsLayer {
                            scaleX = thumbScale
                            scaleY = thumbScale
                            shadowElevation = (if (active) 5.dp else 2.dp).toPx()
                            shape = CircleShape
                            clip = false
                        }
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        val outerRadius = size.minDimension / 2f
                        val outerStroke = 0.75.dp.toPx()
                        val ringWidth = 3.dp.toPx()
                        val innerRadius = (outerRadius - ringWidth).coerceAtLeast(0f)

                        drawCircle(color = Color.White, radius = outerRadius)
                        drawCircle(
                            color = Color.Black.copy(alpha = 0.24f),
                            radius = outerRadius - outerStroke / 2f,
                            style = Stroke(outerStroke),
                        )

                        if (showCheckerboard) {
                            val innerPath = Path().apply {
                                addOval(
                                    Rect(
                                        left = center.x - innerRadius,
                                        top = center.y - innerRadius,
                                        right = center.x + innerRadius,
                                        bottom = center.y + innerRadius,
                                    )
                                )
                            }
                            clipPath(innerPath) {
                                drawCheckerboard(
                                    left = center.x - innerRadius,
                                    top = center.y - innerRadius,
                                    width = innerRadius * 2f,
                                    height = innerRadius * 2f,
                                    cellSizePx = 4.dp.toPx(),
                                    light = checkerLight,
                                    dark = checkerDark,
                                )
                                drawCircle(color = thumbColor, radius = innerRadius)
                            }
                        } else {
                            drawCircle(color = thumbColor, radius = innerRadius)
                        }

                        drawCircle(
                            color = Color.Black.copy(alpha = 0.14f),
                            radius = innerRadius,
                            style = Stroke(0.5.dp.toPx()),
                        )
                    }
                }
            },
            track = {
                Canvas(Modifier.fillMaxWidth().height(ColorSliderTrackHeight)) {
                    // Slider measures track at (maxWidth - thumbWidth); extend by thumbRadius on both ends
                    // so the pill aligns flush with the container while keeping [0, size.width] aligned to thumb centers.
                    val capExtend = (ColorSliderThumbSize / 2).toPx()
                    val left = -capExtend
                    val right = size.width + capExtend
                    val fullWidth = right - left
                    val radius = size.height / 2f
                    val pillPath = Path().apply {
                        addRoundRect(RoundRect(left, 0f, right, size.height, CornerRadius(radius, radius)))
                    }
                    clipPath(pillPath) {
                        if (showCheckerboard) {
                            drawCheckerboard(
                                left = left,
                                top = 0f,
                                width = fullWidth,
                                height = size.height,
                                cellSizePx = CheckerCellSize.toPx(),
                                light = checkerLight,
                                dark = checkerDark,
                            )
                        }
                        val isRtl = layoutDirection == LayoutDirection.Rtl
                        val brush = Brush.horizontalGradient(
                            colors = colors,
                            startX = if (isRtl) size.width else 0f,
                            endX = if (isRtl) 0f else size.width,
                            tileMode = TileMode.Clamp,
                        )
                        drawRect(
                            brush = brush,
                            topLeft = Offset(left, 0f),
                            size = Size(fullWidth, size.height),
                        )
                    }
                    val borderStroke = 1.dp.toPx()
                    val halfBorder = borderStroke / 2f
                    drawRoundRect(
                        color = trackBorderColor,
                        topLeft = Offset(left + halfBorder, halfBorder),
                        size = Size(fullWidth - borderStroke, size.height - borderStroke),
                        cornerRadius = CornerRadius(radius - halfBorder, radius - halfBorder),
                        style = Stroke(borderStroke),
                    )
                }
            },
        )
    }
}

private fun DrawScope.drawCheckerboard(
    left: Float,
    top: Float,
    width: Float,
    height: Float,
    cellSizePx: Float,
    light: Color,
    dark: Color,
) {
    drawRect(color = light, topLeft = Offset(left, top), size = Size(width, height))
    val cols = ceil(width / cellSizePx).toInt()
    val rows = ceil(height / cellSizePx).toInt()
    for (row in 0 until rows) {
        for (col in 0 until cols) {
            if (((row + col) and 1) == 1) {
                val x = left + col * cellSizePx
                val y = top + row * cellSizePx
                val cellW = minOf(cellSizePx, left + width - x)
                val cellH = minOf(cellSizePx, top + height - y)
                if (cellW > 0f && cellH > 0f) {
                    drawRect(
                        color = dark,
                        topLeft = Offset(x, y),
                        size = Size(cellW, cellH),
                    )
                }
            }
        }
    }
}
