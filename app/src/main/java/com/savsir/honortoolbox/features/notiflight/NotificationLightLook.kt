package com.savsir.honortoolbox.features.notiflight

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.features.theme.ColorPicker
import com.savsir.honortoolbox.ui.components.CardNote
import com.savsir.honortoolbox.ui.components.ConnectedChoiceRow
import com.savsir.honortoolbox.ui.components.ExpressiveSheet
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** How the light looks, as the screen shows it; [NotificationLight] keeps the settings. */
internal data class LightLook(
    val place: NotificationLight.Place,
    val cameraEffect: CameraEffect,
    val edgeEffect: EdgeEffect,
    /** Null while the phone's own are taken. */
    val corners: CornerRadii?,
    val mode: NotificationLight.ColorMode,
    val color: Long,
    val strength: Int,
    val seconds: Float,
    val quiet: Boolean,
) {
    /** The name of the animation at the chosen place. */
    @get:StringRes
    val effectRes: Int
        get() = when (place) {
            NotificationLight.Place.CAMERA -> cameraEffect.labelRes
            NotificationLight.Place.EDGES -> edgeEffect.labelRes
        }

    companion object {
        fun current(context: Context) = LightLook(
            place = NotificationLight.place(context),
            cameraEffect = NotificationLight.cameraEffect(context),
            edgeEffect = NotificationLight.edgeEffect(context),
            corners = NotificationLight.corners(context),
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
    val scope = rememberCoroutineScope()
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
                    look = look.copy(place = it, seconds = NotificationLight.seconds(context))
                    show()
                },
            ) { stringResource(it.labelRes) }
            Label(stringResource(R.string.notif_light_effect))
            when (look.place) {
                NotificationLight.Place.CAMERA -> EffectChips(CameraEffect.entries, look.cameraEffect, { it.labelRes }) {
                    NotificationLight.setCameraEffect(context, it)
                    look = look.copy(cameraEffect = it)
                    show()
                }
                NotificationLight.Place.EDGES -> EffectChips(EdgeEffect.entries, look.edgeEffect, { it.labelRes }) {
                    NotificationLight.setEdgeEffect(context, it)
                    look = look.copy(edgeEffect = it, seconds = NotificationLight.seconds(context))
                    show()
                }
            }
            if (look.place == NotificationLight.Place.CAMERA) {
                CardNote(stringResource(R.string.notif_light_camera_note))
            } else {
                Label(stringResource(R.string.notif_light_corners))
                ConnectedChoiceRow(
                    options = listOf(false, true),
                    selected = look.corners != null,
                    onSelect = { manual ->
                        scope.launch {
                            val corners = if (manual) NotificationLight.cornersToEdit(context) else null
                            NotificationLight.setCorners(context, corners)
                            look = look.copy(corners = corners)
                            show()
                        }
                    },
                ) { stringResource(if (it) R.string.notif_light_corners_manual else R.string.notif_light_corners_auto) }
                look.corners?.let { corners ->
                    CardNote(stringResource(R.string.notif_light_corners_note))
                    CornerSlider(
                        R.string.notif_light_corner_top, corners.top,
                        onChange = { look = look.copy(corners = look.corners?.copy(top = it)) },
                        onDone = {
                            NotificationLight.setCorners(context, look.corners)
                            show()
                        },
                    )
                    CornerSlider(
                        R.string.notif_light_corner_bottom, corners.bottom,
                        onChange = { look = look.copy(corners = look.corners?.copy(bottom = it)) },
                        onDone = {
                            NotificationLight.setCorners(context, look.corners)
                            show()
                        },
                    )
                }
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
            val secondsRange = NotificationLight.secondsRange(context)
            Slider(
                value = look.seconds,
                onValueChange = { look = look.copy(seconds = (it * 2).roundToInt() / 2f) },
                onValueChangeFinished = {
                    NotificationLight.setSeconds(context, look.seconds)
                    show()
                },
                valueRange = secondsRange,
                // Half a second each, the ends not counted
                steps = ((secondsRange.endInclusive - secondsRange.start) * 2).roundToInt() - 1,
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
private fun CornerSlider(@StringRes labelRes: Int, value: Int, onChange: (Int) -> Unit, onDone: () -> Unit) {
    val range = NotificationLight.CORNER_RANGE
    Label(stringResource(labelRes, value))
    Slider(
        value = value.toFloat(),
        onValueChange = { onChange(it.roundToInt()) },
        onValueChangeFinished = onDone,
        valueRange = range.first.toFloat()..range.last.toFloat(),
    )
}

@Composable
private fun <T> EffectChips(options: List<T>, selected: T, labelRes: (T) -> Int, onSelect: (T) -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().selectableGroup(),
    ) {
        options.forEach { option ->
            FilterChip(
                selected = option == selected,
                onClick = { onSelect(option) },
                label = { Text(stringResource(labelRes(option))) },
                modifier = Modifier.semantics { role = Role.RadioButton },
            )
        }
    }
}

@Composable
private fun Label(text: String) = Text(text, style = MaterialTheme.typography.titleSmall)
