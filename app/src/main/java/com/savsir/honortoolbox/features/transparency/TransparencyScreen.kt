package com.savsir.honortoolbox.features.transparency

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.str
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.components.CardNote
import com.savsir.honortoolbox.ui.components.ConnectedChoiceRow
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.TechDetails
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.WarningCard
import com.savsir.honortoolbox.ui.components.segmentShape
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Glass transparency, with a slider that goes past the end of the system's own one. */
@Composable
fun TransparencyScreen(nav: Navigator) {
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    var loaded by remember { mutableStateOf(false) }
    var current by remember { mutableStateOf<Int?>(null) }
    var effectOn by remember { mutableStateOf(true) }
    var slider by remember { mutableFloatStateOf(GlassTransparency.DEFAULT.toFloat()) }

    suspend fun reload() {
        effectOn = GlassTransparency.isEffectOn()
        current = GlassTransparency.current()
        current?.let { slider = it.toFloat() }
        loaded = true
    }

    fun setLevel(value: Int) {
        slider = value.toFloat()
        scope.launch {
            val w = GlassTransparency.set(value)
            if (!w.verified) {
                messenger.show(str(R.string.write_not_applied, w.before.toString(), w.requested, w.after.toString()))
            }
            reload()
        }
    }

    // On every resume, since the system's own slider may have moved the value in between
    LifecycleResumeEffect(status) {
        if (status.isReady) scope.launch { reload() }
        onPauseOrDispose { }
    }

    val available = status.isReady && current != null
    val value = slider.roundToInt()

    ToolScaffold(
        needsShizuku = true,
        title = stringResource(R.string.glass_title),
        subtitle = stringResource(R.string.glass_subtitle),
        onBack = nav::back,
    ) {
        if (available && !effectOn) {
            item(key = "glass-off") {
                WarningCard(stringResource(R.string.glass_off_title), stringResource(R.string.glass_off_body))
            }
        }
        item(key = "glass-header") { SectionHeader(stringResource(R.string.glass_level)) }
        item(key = "glass-slider") {
            SegmentCard(shape = segmentShape(0, 2)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(
                            when {
                                loaded && current == null -> R.string.setting_not_found
                                value > GlassTransparency.SYSTEM_MAX -> R.string.glass_above_system
                                else -> R.string.glass_within_system
                            }
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    if (available) {
                        Text(
                            value.toString(),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Slider(
                    value = slider,
                    onValueChange = { slider = it },
                    onValueChangeFinished = { setLevel(slider.roundToInt()) },
                    valueRange = 0f..GlassTransparency.MAX.toFloat(),
                    enabled = available,
                )
                ConnectedChoiceRow(
                    options = listOf(GlassTransparency.DEFAULT, GlassTransparency.SYSTEM_MAX, GlassTransparency.MAX),
                    selected = value,
                    onSelect = ::setLevel,
                    enabled = available,
                ) {
                    stringResource(
                        when (it) {
                            GlassTransparency.DEFAULT -> R.string.glass_preset_default
                            GlassTransparency.SYSTEM_MAX -> R.string.glass_preset_system_max
                            else -> R.string.glass_preset_max
                        }
                    )
                }
                CardNote(stringResource(R.string.glass_body))
            }
        }
        item(key = "glass-tech") {
            TechDetails(shape = segmentShape(1, 2), title = stringResource(R.string.glass_tech_title)) {
                CardNote(stringResource(R.string.glass_tech_body))
            }
        }
    }
}
