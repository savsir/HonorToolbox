package com.savsir.honortoolbox.features.theme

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
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp

private val Swatches: List<Long> = listOf(
    0xFF2B4BC8, 0xFF1A73E8, 0xFF00897B, 0xFF2E7D32, 0xFF7CB342, 0xFFF9A825,
    0xFFEF6C00, 0xFFD84315, 0xFFC62828, 0xFFAD1457, 0xFF6A1B9A, 0xFF4527A0,
    0xFF37474F, 0xFF000000, 0xFF121318, 0xFF1E2029, 0xFFF1F3FA, 0xFFFFFFFF,
)

/** Hue/saturation/value sliders, an alpha slider, a hex field and quick swatches. */
@Composable
fun ColorPicker(argb: Long, onChange: (Long) -> Unit, modifier: Modifier = Modifier) {
    val hsv = remember(argb) {
        FloatArray(3).also { android.graphics.Color.colorToHSV(argb.toInt(), it) }
    }
    val alpha = ((argb shr 24) and 0xFF).toInt()
    var hex by remember { mutableStateOf(ThemeSpec.toHex(argb)) }
    LaunchedEffect(argb) {
        if (ThemeSpec.parseHex(hex) != argb) hex = ThemeSpec.toHex(argb)
    }

    fun emit(h: Float = hsv[0], s: Float = hsv[1], v: Float = hsv[2], a: Int = alpha) {
        val rgb = android.graphics.Color.HSVToColor(floatArrayOf(h, s, v)).toLong() and 0xFFFFFF
        onChange((a.toLong() shl 24) or rgb)
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(56.dp)
                    .background(Color(argb.toInt()), MaterialShapes.Cookie9Sided.toShape())
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialShapes.Cookie9Sided.toShape())
            )
            Spacer(Modifier.width(16.dp))
            OutlinedTextField(
                value = hex,
                onValueChange = { t ->
                    hex = t
                    ThemeSpec.parseHex(t)?.let(onChange)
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
        GradientSlider(
            "Opaklık", alpha / 255f,
            Brush.horizontalGradient(listOf(Color.Transparent, Color(argb.toInt()).copy(alpha = 1f))),
        ) { emit(a = (it * 255).toInt()) }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(Swatches) { c ->
                Box(
                    Modifier.size(36.dp)
                        .background(Color(c.toInt()), CircleShape)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                        .clickable { onChange(c) }
                )
            }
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
