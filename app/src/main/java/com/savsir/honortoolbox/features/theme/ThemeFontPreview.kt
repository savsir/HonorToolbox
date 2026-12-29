package com.savsir.honortoolbox.features.theme

import android.content.Context
import android.graphics.Typeface
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.ui.components.ConnectedChoiceRow
import com.savsir.honortoolbox.ui.components.segmentColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The phone's own font. Read from its file, as the default typeface is the applied theme's font
 * once a theme or font has been applied.
 */
private const val STOCK_FONT = "/system/fonts/HONORSansVFNormal.ttf"

/** A font ready to draw samples with, in its regular and bold weights. */
private class SampleFont(val regular: FontFamily, val bold: FontFamily)

private val DefaultSample = SampleFont(FontFamily.Default, FontFamily.Default)

@Composable
private fun rememberSampleFont(font: ThemeFont, custom: CustomFont?): SampleFont {
    val context = LocalContext.current
    // Another file picked as the custom font changes its stamp, not the choice
    val key = custom.takeIf { font == ThemeFont.CUSTOM }
    val sample by produceState(DefaultSample, font, key) {
        value = withContext(Dispatchers.IO) { runCatching { loadSampleFont(context, font) }.getOrNull() } ?: DefaultSample
    }
    return sample
}

/** Null when the font can't be opened. Blocking. */
private fun loadSampleFont(context: Context, font: ThemeFont): SampleFont? {
    fun builder() = when (font) {
        ThemeFont.ORIGINAL -> Typeface.Builder(File(STOCK_FONT))
        ThemeFont.PIXEL -> Typeface.Builder(context.assets, ThemeFont.PIXEL_ASSET)
        ThemeFont.CUSTOM -> Typeface.Builder(ThemeFont.customFile(context))
    }
    val regular = builder().setFontVariationSettings("'wght' 400").build() ?: return null
    // A font without a weight axis gets the same made-up bold the system gives it
    val variable = font != ThemeFont.CUSTOM || hasVariations(ThemeFont.customFile(context).readBytes())
    val bold = if (variable) builder().setFontVariationSettings("'wght' 700").setWeight(700).build() else null
    return SampleFont(FontFamily(regular), FontFamily(bold ?: Typeface.create(regular, Typeface.BOLD)))
}

/** The font card: one line of letters and digits in the chosen font. */
@Composable
fun FontCardPreview(font: ThemeFont, custom: CustomFont?) {
    val sample = rememberSampleFont(font, custom)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            stringResource(R.string.font_sample_letters),
            style = MaterialTheme.typography.headlineMedium,
            fontFamily = sample.bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            if (font == ThemeFont.CUSTOM && custom != null) custom.name else stringResource(font.label),
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = sample.regular,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The font page's preview: a title, a paragraph, small text and digits in the chosen font. */
@Composable
fun FontPagePreview(font: ThemeFont, custom: CustomFont?, modifier: Modifier = Modifier) {
    val sample = rememberSampleFont(font, custom)
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Column(
        modifier.background(segmentColor).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Text("12:30", style = type.displayLarge, fontFamily = sample.regular, color = scheme.primary, maxLines = 1)
        Text(stringResource(R.string.font_sample_title), style = type.headlineSmall, fontFamily = sample.bold, color = scheme.onSurface)
        Text(stringResource(R.string.font_sample_body), style = type.bodyLarge, fontFamily = sample.regular, color = scheme.onSurface)
        Text(stringResource(R.string.font_sample_letters), style = type.titleLarge, fontFamily = sample.bold, color = scheme.onSurface)
        Text("0123456789  % & @ # € ?!", style = type.bodyMedium, fontFamily = sample.regular, color = scheme.onSurfaceVariant)
    }
}

/**
 * The font page's controls: the phone's own font, the Pixel one or a file. Choosing the file asks
 * for one the first time; tapping its name picks another.
 */
@Composable
fun ThemeFontPicker(honor: HonorColorsAction) {
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) honor.importFont(uri)
    }
    // Any type: file apps often don't know .ttf, and the file is checked by its content anyway
    fun choose() = pick.launch(arrayOf("*/*"))
    val custom = honor.customFont
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ConnectedChoiceRow(
            options = ThemeFont.entries,
            selected = honor.font,
            onSelect = { if (it == ThemeFont.CUSTOM && custom == null) choose() else honor.pickFont(it) },
        ) { stringResource(it.label) }
        if (honor.font == ThemeFont.CUSTOM) {
            Text(
                if (custom != null) stringResource(R.string.font_custom_change, custom.name) else stringResource(R.string.font_missing),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = ::choose)
                    .padding(vertical = 8.dp),
            )
        } else {
            Text(
                stringResource(if (honor.font == ThemeFont.ORIGINAL) R.string.font_original_note else R.string.font_pixel_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
