package com.savsir.honortoolbox.features.notiflight

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.features.theme.ColorPicker
import com.savsir.honortoolbox.ui.components.CardNote
import com.savsir.honortoolbox.ui.components.ConnectedChoiceRow
import com.savsir.honortoolbox.ui.components.ExpressiveSheet
import kotlin.math.roundToInt

/** How the light looks, as the screen shows it; [NotificationLight] keeps the settings. */
internal data class LightLook(
    val place: NotificationLight.Place,
    val gap: Int,
    val mode: NotificationLight.ColorMode,
    val color: Long,
    val strength: Int,
    val seconds: Float,
    val quiet: Boolean,
) {
    companion object {
        fun current(context: Context) = LightLook(
            place = NotificationLight.place(context),
            gap = NotificationLight.gap(context),
            mode = NotificationLight.colorMode(context),
            color = NotificationLight.color(context),
            strength = NotificationLight.strength(context),
            seconds = NotificationLight.seconds(context),
            quiet = NotificationLight.quiet(context),
        )
    }
}

/**
 * The settings of the light's look. Each change shows the light once. Takes the [state] itself, as a tap on
 * a slider changes the value and ends the change before anything is composed again.
 */
@Composable
internal fun LookSheet(state: MutableState<LightLook>, canTry: Boolean, onDismiss: () -> Unit) {
    var look by state
    val context = LocalContext.current
    fun show() = NotificationLight.preview(context, waitMs = 300)

    ExpressiveSheet(onDismiss = onDismiss, title = stringResource(R.string.notif_light_look)) {
        FilledTonalButton(
            onClick = { NotificationLight.preview(context) },
            enabled = canTry,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.island_try)) }
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
        ) {
            Label(stringResource(R.string.notif_light_place))
            ConnectedChoiceRow(
                options = NotificationLight.Place.entries,
                selected = look.place,
                onSelect = {
                    NotificationLight.setPlace(context, it)
                    look = look.copy(place = it)
                    show()
                },
            ) { stringResource(it.labelRes) }
            if (look.place == NotificationLight.Place.CAMERA) {
                Label(stringResource(R.string.notif_light_gap, look.gap))
                Slider(
                    value = look.gap.toFloat(),
                    onValueChange = { look = look.copy(gap = it.roundToInt()) },
                    onValueChangeFinished = {
                        NotificationLight.setGap(context, look.gap)
                        show()
                    },
                    valueRange = NotificationLight.GAP_RANGE.first.toFloat()..NotificationLight.GAP_RANGE.last.toFloat(),
                )
                CardNote(stringResource(R.string.notif_light_camera_note))
            }

            Label(stringResource(R.string.island_color))
            ConnectedChoiceRow(
                options = NotificationLight.ColorMode.entries,
                selected = look.mode,
                onSelect = {
                    NotificationLight.setColorMode(context, it)
                    look = look.copy(mode = it)
                    show()
                },
            ) { stringResource(it.labelRes) }
            when (look.mode) {
                NotificationLight.ColorMode.APP -> CardNote(stringResource(R.string.notif_light_color_app_note))
                NotificationLight.ColorMode.CUSTOM -> ColorPicker(
                    argb = look.color,
                    onChange = {
                        NotificationLight.setColor(context, it)
                        look = look.copy(color = it)
                        show()
                    },
                )
                else -> Unit
            }

            Label(stringResource(R.string.island_strength, look.strength))
            Slider(
                value = look.strength.toFloat(),
                onValueChange = { look = look.copy(strength = it.roundToInt()) },
                onValueChangeFinished = {
                    NotificationLight.setStrength(context, look.strength)
                    show()
                },
                valueRange = NotificationLight.STRENGTH_RANGE.first.toFloat()..NotificationLight.STRENGTH_RANGE.last.toFloat(),
            )
            Label(stringResource(R.string.notif_light_seconds, look.seconds))
            Slider(
                value = look.seconds,
                onValueChange = { look = look.copy(seconds = (it * 2).roundToInt() / 2f) },
                onValueChangeFinished = {
                    NotificationLight.setSeconds(context, look.seconds)
                    show()
                },
                valueRange = NotificationLight.SECONDS_RANGE,
                steps = 8,
            )

            SwitchRow(
                title = stringResource(R.string.notif_light_quiet),
                note = stringResource(R.string.notif_light_quiet_note),
                checked = look.quiet,
            ) {
                NotificationLight.setQuiet(context, it)
                look = look.copy(quiet = it)
            }
        }
    }
}

@Composable
private fun Label(text: String) = Text(text, style = MaterialTheme.typography.titleSmall)
