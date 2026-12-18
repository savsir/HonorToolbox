package com.savsir.honortoolbox.features.theme

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.ui.components.ConnectedChoiceRow

private val THUMB_W = 96.dp
private val THUMB_H = 120.dp
private val ThumbShape = RoundedCornerShape(16.dp)

/** Frame rows skipped by a thumbnail: the status bar, so the clock fills it. */
private const val THUMB_CROP_TOP = 150f

/**
 * The lock screen clock page's controls: every [ClockStyle] as a small live preview in a
 * scrolling row, so new styles only add a card. A style with [ClockStyle.hasOptions] opens its
 * layout, alignment and size rows under the cards; its card already shows the picked ones.
 */
@Composable
fun ColumnScope.ClockStylePicker(
    theme: ThemeSpec,
    wallpaper: ImageBitmap?,
    clock: LockClock,
    onPick: (LockClock) -> Unit,
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(horizontal = 2.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        items(ClockStyle.entries, key = { it.id }) { style ->
            ClockStyleCard(
                theme = theme,
                wallpaper = wallpaper,
                // The layout and alignment are kept while another style is picked
                clock = clock.copy(style = style),
                selected = style == clock.style,
                onClick = { onPick(clock.copy(style = style)) },
            )
        }
    }
    AnimatedVisibility(
        visible = clock.style.hasOptions,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ClockOptionRow(stringResource(R.string.clock_layout_label)) {
                ConnectedChoiceRow(ClockLayout.entries, clock.layout, { onPick(clock.copy(layout = it)) }) { stringResource(it.label) }
            }
            ClockOptionRow(stringResource(R.string.clock_align_label)) {
                ConnectedChoiceRow(ClockAlign.entries, clock.align, { onPick(clock.copy(align = it)) }) { stringResource(it.label) }
            }
            ClockOptionRow(stringResource(R.string.clock_size_label)) {
                ConnectedChoiceRow(ClockSize.entries, clock.size, { onPick(clock.copy(size = it)) }) { stringResource(it.label) }
            }
        }
    }
}

@Composable
private fun ClockStyleCard(
    theme: ThemeSpec,
    wallpaper: ImageBitmap?,
    clock: LockClock,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val ring = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .width(THUMB_W)
            .clip(ThumbShape)
            .clickable(onClick = onClick)
            .semantics {
                role = Role.RadioButton
                this.selected = selected
            },
    ) {
        LockScreenPreview(
            theme = theme,
            wallpaper = wallpaper,
            clock = clock,
            cropTop = THUMB_CROP_TOP,
            modifier = Modifier
                .size(THUMB_W, THUMB_H)
                .border(3.dp, ring, ThumbShape)
                .clip(ThumbShape),
        )
        Text(
            stringResource(clock.style.label),
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A small [title] over one option's choices. */
@Composable
private fun ClockOptionRow(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        content()
    }
}
