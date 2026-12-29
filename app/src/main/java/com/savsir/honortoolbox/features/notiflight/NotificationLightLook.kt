package com.savsir.honortoolbox.features.notiflight

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.ToolScaffold
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** How the light looks and when it is shown, as the screen has it; [NotificationLight] keeps the settings. */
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
    val aod: Boolean,
    val screenOff: Boolean,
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
            aod = NotificationLight.aod(context),
            screenOff = NotificationLight.screenOff(context),
        )
    }
}

/**
 * The settings of the light's look. Each change shows the light once. Takes the [state] itself, as a tap on
 * a slider changes the value and ends the change before anything is composed again.
 */
@Composable
internal fun LookScreen(state: MutableState<LightLook>, canTry: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    ToolScaffold(
        title = stringResource(R.string.notif_light_look),
        onBack = onBack,
        help = stringResource(R.string.notif_light_look_info),
        floatingActionButton = {
            if (canTry) {
                ExtendedFloatingActionButton(
                    onClick = { NotificationLight.preview(context) },
                    icon = { Icon(Icons.Rounded.PlayArrow, contentDescription = null) },
                    text = { Text(stringResource(R.string.island_try)) },
                )
            }
        },
    ) {
        item(key = "effect-header") { SectionHeader(stringResource(R.string.notif_light_section_effect)) }
        item(key = "effect") { SegmentCard { EffectSettings(state) } }
        item(key = "color-header") { SectionHeader(stringResource(R.string.island_color)) }
        item(key = "color") { SegmentCard { ColorSettings(state) } }
        item(key = "amount-header") { SectionHeader(stringResource(R.string.notif_light_section_amount)) }
        item(key = "amount") { SegmentCard { AmountSettings(state) } }
    }
}

/** Shows the light once a control has come to rest. */
private fun showLook(context: Context) = NotificationLight.preview(context, waitMs = 300)

/** Where the light is and how it moves, and the corners it follows along the edges. */
@Composable
private fun EffectSettings(state: MutableState<LightLook>) {
    var look by state
    val context = LocalContext.current
    ConnectedChoiceRow(
        options = NotificationLight.Place.entries,
        selected = look.place,
        onSelect = {
            NotificationLight.setPlace(context, it)
            look = look.copy(place = it, seconds = NotificationLight.seconds(context))
            showLook(context)
        },
    ) { stringResource(it.labelRes) }
    when (look.place) {
        NotificationLight.Place.CAMERA -> EffectChips(CameraEffect.entries, look.cameraEffect, { it.labelRes }) {
            NotificationLight.setCameraEffect(context, it)
            look = look.copy(cameraEffect = it)
            showLook(context)
        }
        NotificationLight.Place.EDGES -> {
            EffectChips(EdgeEffect.entries, look.edgeEffect, { it.labelRes }) {
                NotificationLight.setEdgeEffect(context, it)
                look = look.copy(edgeEffect = it, seconds = NotificationLight.seconds(context))
                showLook(context)
            }
            CornerSettings(state)
        }
    }
}

@Composable
private fun CornerSettings(state: MutableState<LightLook>) {
    var look by state
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Label(stringResource(R.string.notif_light_corners))
    ConnectedChoiceRow(
        options = listOf(false, true),
        selected = look.corners != null,
        onSelect = { manual ->
            scope.launch {
                val corners = if (manual) NotificationLight.cornersToEdit(context) else null
                NotificationLight.setCorners(context, corners)
                look = look.copy(corners = corners)
                showLook(context)
            }
        },
    ) { stringResource(if (it) R.string.notif_light_corners_manual else R.string.notif_light_corners_auto) }
    val corners = look.corners ?: return
    val save = {
        NotificationLight.setCorners(context, look.corners)
        showLook(context)
    }
    CardNote(stringResource(R.string.notif_light_corners_note))
    CornerSlider(
        R.string.notif_light_corner_top, corners.top,
        onChange = { look = look.copy(corners = look.corners?.copy(top = it)) }, onDone = save,
    )
    CornerSlider(
        R.string.notif_light_corner_bottom, corners.bottom,
        onChange = { look = look.copy(corners = look.corners?.copy(bottom = it)) }, onDone = save,
    )
}

@Composable
private fun ColorSettings(state: MutableState<LightLook>) {
    var look by state
    val context = LocalContext.current
    ConnectedChoiceRow(
        options = NotificationLight.ColorMode.entries,
        selected = look.mode,
        onSelect = {
            NotificationLight.setColorMode(context, it)
            look = look.copy(mode = it)
            showLook(context)
        },
    ) { stringResource(it.labelRes) }
    when (look.mode) {
        NotificationLight.ColorMode.APP -> CardNote(stringResource(R.string.notif_light_color_app_note))
        NotificationLight.ColorMode.CUSTOM -> ColorPicker(
            argb = look.color,
            onChange = {
                NotificationLight.setColor(context, it)
                look = look.copy(color = it)
                showLook(context)
            },
        )
        else -> Unit
    }
}

/** How long and how strong. */
@Composable
private fun AmountSettings(state: MutableState<LightLook>) {
    var look by state
    val context = LocalContext.current
    Label(stringResource(R.string.notif_light_seconds, look.seconds))
    val secondsRange = NotificationLight.secondsRange(context)
    Slider(
        value = look.seconds,
        onValueChange = { look = look.copy(seconds = (it * 2).roundToInt() / 2f) },
        onValueChangeFinished = {
            NotificationLight.setSeconds(context, look.seconds)
            showLook(context)
        },
        valueRange = secondsRange,
        // Half a second each, the ends not counted
        steps = ((secondsRange.endInclusive - secondsRange.start) * 2).roundToInt() - 1,
    )
    Label(stringResource(R.string.island_strength, look.strength))
    Slider(
        value = look.strength.toFloat(),
        onValueChange = { look = look.copy(strength = it.roundToInt()) },
        onValueChangeFinished = {
            NotificationLight.setStrength(context, look.strength)
            showLook(context)
        },
        valueRange = NotificationLight.STRENGTH_RANGE.first.toFloat()..NotificationLight.STRENGTH_RANGE.last.toFloat(),
    )
}

/** In which situations the light is shown besides a screen that is on. */
@Composable
internal fun WhenSheet(state: MutableState<LightLook>, onDismiss: () -> Unit) {
    var look by state
    val context = LocalContext.current
    ExpressiveSheet(
        onDismiss = onDismiss,
        title = stringResource(R.string.notif_light_when),
        subtitle = stringResource(R.string.notif_light_when_note),
    ) {
        SwitchRow(
            title = stringResource(R.string.notif_light_aod),
            note = stringResource(R.string.notif_light_aod_note),
            checked = look.aod,
        ) {
            NotificationLight.setAod(context, it)
            look = look.copy(aod = it)
        }
        SwitchRow(
            title = stringResource(R.string.notif_light_screen_off),
            note = stringResource(R.string.notif_light_screen_off_note),
            checked = look.screenOff,
        ) {
            NotificationLight.setScreenOff(context, it)
            look = look.copy(screenOff = it)
        }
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
