package com.savsir.honortoolbox.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** One pill tab inside [ExpressiveFloatingTabBar]. */
data class FloatingTabItem<T>(
    val value: T,
    val label: String,
    val icon: ImageVector,
)

/**
 * Material 3 Expressive floating pill tab bar with animated leading icon expansion on the active
 * tab and an optional detached [actionButton] (FAB) on the trailing side.
 */
@Composable
fun <T> ExpressiveFloatingTabBar(
    items: List<FloatingTabItem<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    actionButton: (@Composable () -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    val colors = FloatingToolbarDefaults.standardFloatingToolbarColors(
        toolbarContainerColor = cs.surfaceContainerHigh,
        toolbarContentColor = cs.onSurface,
        fabContainerColor = cs.tertiaryContainer,
        fabContentColor = cs.onTertiaryContainer,
    )

    if (actionButton != null) {
        HorizontalFloatingToolbar(
            expanded = true,
            modifier = modifier,
            shape = FloatingToolbarDefaults.ContainerShape,
            expandedShadowElevation = 6.dp,
            contentPadding = PaddingValues(8.dp),
            colors = colors,
            floatingActionButton = actionButton,
        ) {
            FloatingTabRow(items = items, selected = selected, onSelect = onSelect)
        }
    } else {
        HorizontalFloatingToolbar(
            expanded = true,
            modifier = modifier,
            shape = FloatingToolbarDefaults.ContainerShape,
            expandedShadowElevation = 6.dp,
            contentPadding = PaddingValues(8.dp),
            colors = colors,
        ) {
            FloatingTabRow(items = items, selected = selected, onSelect = onSelect)
        }
    }
}

@Composable
private fun <T> FloatingTabRow(
    items: List<FloatingTabItem<T>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val density = LocalDensity.current
    val compactTabs = items.size >= 3
    val iconSizeDp = if (compactTabs) 16.dp else 18.dp
    val iconSlotPx = with(density) { (if (compactTabs) 22.dp else 26.dp).roundToPx() }
    val horizontalPad = if (compactTabs) 12.dp else 16.dp

    Row(
        modifier = Modifier.selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { index, item ->
            val isSelected = item.value == selected
            val iconFraction by animateFloatAsState(
                targetValue = if (isSelected) 1f else 0f,
                animationSpec = motion.fastSpatialSpec(),
                label = "tabIcon-$index",
            )
            val clampedFraction = iconFraction.coerceIn(0f, 1f)
            val iconWidthPx = (iconSlotPx * clampedFraction).roundToInt()

            val containerColor by animateColorAsState(
                targetValue = if (isSelected) cs.secondaryContainer else Color.Transparent,
                animationSpec = motion.fastEffectsSpec(),
                label = "tabContainer-$index",
            )
            val contentColor by animateColorAsState(
                targetValue = if (isSelected) cs.onSecondaryContainer else cs.onSurfaceVariant,
                animationSpec = motion.fastEffectsSpec(),
                label = "tabContent-$index",
            )
            ToggleButton(
                checked = isSelected,
                onCheckedChange = { onSelect(item.value) },
                modifier = Modifier.height(48.dp).semantics { role = Role.Tab },
                shapes = ToggleButtonShapes(
                    shape = CircleShape,
                    pressedShape = RoundedCornerShape(16.dp),
                    checkedShape = CircleShape,
                ),
                colors = ToggleButtonDefaults.colors(
                    containerColor = containerColor,
                    contentColor = contentColor,
                    checkedContainerColor = containerColor,
                    checkedContentColor = contentColor,
                ),
                elevation = null,
                contentPadding = PaddingValues(horizontal = horizontalPad, vertical = 0.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(with(density) { iconWidthPx.toDp() })
                        .height(iconSizeDp)
                        .clipToBounds(),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (iconWidthPx > 0) {
                        Icon(
                            item.icon,
                            contentDescription = null,
                            modifier = Modifier
                                .requiredSize(iconSizeDp)
                                .graphicsLayer {
                                    alpha = clampedFraction
                                    val scale = 0.6f + 0.4f * clampedFraction
                                    scaleX = scale
                                    scaleY = scale
                                },
                        )
                    }
                }
                Text(
                    item.label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

/**
 * Detached vibrant FAB paired with [ExpressiveFloatingTabBar], showing a morphing [LoadingIndicator]
 * when [busy] is true and a tooltip on long press.
 */
@Composable
fun ExpressiveFloatingActionButton(
    onClick: () -> Unit,
    label: String,
    icon: ImageVector,
    busy: Boolean = false,
    enabled: Boolean = true,
    iconKey: Any = icon,
) {
    val cs = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val container = if (enabled) cs.tertiaryContainer else cs.surfaceContainerHighest
    val content = if (enabled) cs.onTertiaryContainer else cs.onSurfaceVariant.copy(alpha = 0.55f)

    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
        modifier = Modifier.fillMaxSize(),
    ) {
        FloatingToolbarDefaults.VibrantFloatingActionButton(
            onClick = { if (enabled && !busy) onClick() },
            shape = CircleShape,
            containerColor = container,
            contentColor = content,
        ) {
            AnimatedContent(
                targetState = iconKey to busy,
                transitionSpec = {
                    (fadeIn(motion.fastEffectsSpec()) + scaleIn(motion.fastSpatialSpec(), initialScale = 0.8f)) togetherWith
                        (fadeOut(motion.fastEffectsSpec()) + scaleOut(motion.fastSpatialSpec(), targetScale = 0.8f))
                },
                label = "floatingActionIcon",
            ) { (_, isBusy) ->
                if (isBusy) {
                    LoadingIndicator(
                        modifier = Modifier.size(28.dp),
                        color = content,
                    )
                } else {
                    Icon(icon, contentDescription = label)
                }
            }
        }
    }
}
