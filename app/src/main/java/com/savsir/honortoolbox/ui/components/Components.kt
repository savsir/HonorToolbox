package com.savsir.honortoolbox.ui.components

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.FabPosition
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.TopAppBarState
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.ShellResult
import com.savsir.honortoolbox.data.Confidence
import com.savsir.honortoolbox.data.Risk
import androidx.graphics.shapes.RoundedPolygon
import com.savsir.honortoolbox.str
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/* ---------- App-wide locals ---------- */

/** Shows a short message in the app's snackbar. */
class Messenger(private val host: SnackbarHostState, private val scope: CoroutineScope) {
    fun show(text: String) {
        scope.launch {
            host.currentSnackbarData?.dismiss()
            host.showSnackbar(text)
        }
    }

    /** "Done" or the command's error, whichever applies. */
    fun result(r: ShellResult, success: String = str(R.string.common_applied)) {
        show(resultText(r, success))
    }
}

val LocalMessenger = compositionLocalOf<Messenger> { error("Messenger not provided") }

/** Opens the command log sheet. */
val LocalOpenCommandLog = compositionLocalOf<() -> Unit> { {} }

/** Opens the Shizuku setup assistant. */
val LocalOpenSetup = compositionLocalOf<() -> Unit> { {} }

/* ---------- Colours ---------- */

val pageColor: Color
    @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surfaceContainer

val segmentColor: Color
    @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surfaceBright

fun contentColorOn(background: Color): Color =
    if (background.luminance() > 0.179f) Color.Black else Color.White

/* ---------- Scaffold ---------- */

/**
 * The frame of every screen: a large flexible top bar that collapses into a small one on scroll,
 * on the page colour, with the content as a lazy list of segments.
 */
@Composable
fun ToolScaffold(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    /** Shows the compact Shizuku status card as the first item, for screens that run shell commands. */
    needsShizuku: Boolean = false,
    /** Drawn above everything else in the list, e.g. tabs of a screen made of several tools. */
    header: (@Composable () -> Unit)? = null,
    actions: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    floatingActionButtonPosition: FabPosition = FabPosition.End,
    /** Pass hoisted states to keep the scroll and the collapsed bar when the scaffold leaves and comes back. */
    listState: LazyListState = rememberLazyListState(),
    topBarState: TopAppBarState = rememberTopAppBarState(),
    content: LazyListScope.() -> Unit,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(topBarState)
    val openSetup = LocalOpenSetup.current
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = pageColor,
        floatingActionButton = floatingActionButton,
        floatingActionButtonPosition = floatingActionButtonPosition,
        topBar = { ToolTopBar(title, subtitle, onBack, actions, scrollBehavior) },
    ) { padding ->
        val fabBottomPad = if (floatingActionButtonPosition == FabPosition.Center) 108.dp else 96.dp
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding() + 4.dp,
                bottom = padding.calculateBottomPadding() + fabBottomPad,
            ),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (header != null) item(key = "header") { header() }
            if (needsShizuku) item(key = "shizuku-card") { ShizukuCard(onOpenSetup = openSetup, compact = true) }
            content()
        }
    }
}

@Composable
private fun ToolTopBar(
    title: String,
    subtitle: String?,
    onBack: (() -> Unit)?,
    actions: @Composable () -> Unit,
    scrollBehavior: TopAppBarScrollBehavior?,
    /** A one-line bar, for pages that need the height for their content. */
    compact: Boolean = false,
) {
    val openLog = LocalOpenCommandLog.current
    val navigationIcon: @Composable () -> Unit = {
        if (onBack != null) {
            IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.common_back))
            }
        }
    }
    val barActions: @Composable RowScope.() -> Unit = {
        actions()
        IconButton(onClick = openLog, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.Rounded.Terminal, contentDescription = stringResource(R.string.command_log_title))
        }
    }
    val colors = TopAppBarDefaults.topAppBarColors(
        containerColor = pageColor,
        scrolledContainerColor = pageColor,
    )
    if (compact) {
        TopAppBar(
            title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = navigationIcon,
            actions = barActions,
            colors = colors,
            scrollBehavior = scrollBehavior,
        )
    } else {
        LargeFlexibleTopAppBar(
            title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            subtitle = subtitle?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
            navigationIcon = navigationIcon,
            actions = barActions,
            colors = colors,
            scrollBehavior = scrollBehavior,
        )
    }
}

/**
 * A page made of one big preview and the controls that change it: the preview takes all the
 * height the top bar and the [controls] (pinned to the bottom of the screen) leave. [preview] gets
 * the space as its modifier's constraints.
 */
@Composable
fun PreviewScaffold(
    title: String,
    onBack: (() -> Unit)?,
    preview: @Composable BoxScope.() -> Unit,
    controls: @Composable ColumnScope.() -> Unit,
) {
    Scaffold(
        containerColor = pageColor,
        topBar = { ToolTopBar(title, null, onBack, {}, null, compact = true) },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center, content = preview)
            controls()
        }
    }
}

/* ---------- Building blocks ---------- */

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 16.dp, top = 20.dp, bottom = 8.dp),
    )
}

/** Resting shape of item [index] in a segmented group of [count]. */
@Composable
fun segmentShape(index: Int, count: Int): Shape = ListItemDefaults.segmentedShapes(index, count).shape

@Composable
fun segmentColors(): ListItemColors = ListItemDefaults.segmentedColors(containerColor = segmentColor)

/** Non-interactive segment holding free-form content. */
@Composable
fun SegmentCard(
    modifier: Modifier = Modifier,
    shape: Shape = segmentShape(0, 1),
    color: Color = segmentColor,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(modifier = modifier.fillMaxWidth(), shape = shape, color = color) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

/** Icon inside one of the expressive Material shapes. */
@Composable
fun ShapedIcon(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    polygon: RoundedPolygon = MaterialShapes.Cookie4Sided,
    container: Color = MaterialTheme.colorScheme.secondaryContainer,
    content: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    size: Dp = 40.dp,
) {
    Box(
        modifier = modifier.size(size).background(container, polygon.toShape()),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(size * 0.5f))
    }
}

/** Single choice as a connected button group. */
@Composable
fun <T> ConnectedChoiceRow(
    options: List<T>,
    selected: T?,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    label: @Composable (T) -> String,
) {
    Row(
        modifier = modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        options.forEachIndexed { i, option ->
            ToggleButton(
                checked = option == selected,
                onCheckedChange = { onSelect(option) },
                enabled = enabled,
                modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
                shapes = when (i) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
            ) {
                Text(label(option), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Switch with a check or cross in the thumb. */
@Composable
fun ToolSwitch(checked: Boolean, enabled: Boolean = true, onCheckedChange: ((Boolean) -> Unit)?) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        thumbContent = {
            Icon(
                if (checked) Icons.Rounded.Check else Icons.Rounded.Close,
                contentDescription = null,
                modifier = Modifier.size(SwitchDefaults.IconSize),
            )
        },
    )
}

/** Small pill label, e.g. "Doğrulandı" or "Riskli". */
@Composable
fun Badge(text: String, container: Color, content: Color, modifier: Modifier = Modifier) {
    Surface(shape = CircleShape, color = container, contentColor = content, modifier = modifier) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

@Composable
fun ConfidenceBadge(confidence: Confidence) {
    val cs = MaterialTheme.colorScheme
    val (bg, fg) = when (confidence) {
        Confidence.VERIFIED -> cs.primaryContainer to cs.onPrimaryContainer
        Confidence.COMMUNITY -> cs.secondaryContainer to cs.onSecondaryContainer
        Confidence.UNVERIFIED -> cs.surfaceContainerHighest to cs.onSurfaceVariant
        Confidence.USER -> cs.tertiaryContainer to cs.onTertiaryContainer
    }
    Badge(confidence.label, bg, fg)
}

@Composable
fun RiskBadge(risk: Risk) {
    val cs = MaterialTheme.colorScheme
    val (bg, fg) = when (risk) {
        Risk.SAFE -> cs.primaryContainer to cs.onPrimaryContainer
        Risk.MEDIUM -> cs.tertiaryContainer to cs.onTertiaryContainer
        Risk.RISKY -> cs.errorContainer to cs.onErrorContainer
    }
    Badge(risk.label, bg, fg)
}

/** Amber notice card for warnings that must be read before acting. */
@Composable
fun WarningCard(title: String, text: String, modifier: Modifier = Modifier) {
    SegmentCard(modifier = modifier, color = MaterialTheme.colorScheme.errorContainer) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
            Spacer(Modifier.width(12.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onErrorContainer)
        }
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer)
    }
}

/** Plain explanatory text inside a list. */
@Composable
fun InfoText(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = { onDismiss(); onConfirm() }) {
                Text(confirm, color = if (destructive) MaterialTheme.colorScheme.error else Color.Unspecified)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
}

/** A row of tonal buttons that wraps onto the segment's width. */
@Composable
fun ActionRow(vararg actions: Pair<String, () -> Any?>, enabled: Boolean = true) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        actions.forEach { (label, onClick) ->
            FilledTonalButton(onClick = { onClick() }, enabled = enabled, modifier = Modifier.weight(1f)) {
                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun Visible(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(visible) { content() }
}

/** Starts [intent], or reports that nothing on the phone handles it. */
@Composable
fun rememberLauncher(): (Intent) -> Boolean {
    val context = LocalContext.current
    val messenger = LocalMessenger.current
    return { intent ->
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: ActivityNotFoundException) {
            messenger.show(str(R.string.launcher_not_found))
            false
        } catch (_: SecurityException) {
            messenger.show(str(R.string.launcher_not_allowed))
            false
        }
    }
}

fun urlIntent(url: String) = Intent(Intent.ACTION_VIEW, Uri.parse(url))

/** Centered expressive loading indicator as a list item. */
@Composable
fun LoadingBlock(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        androidx.compose.material3.LoadingIndicator()
    }
}

/**
 * A softly pulsing filled [shape] standing in for content that is still being read or drawn,
 * e.g. wallpaper colours or icon previews, so the layout keeps its size while it waits.
 */
@Composable
fun Modifier.loadingPulse(shape: Shape = CircleShape): Modifier {
    val alpha by rememberInfiniteTransition(label = "loadingPulse").animateFloat(
        initialValue = 0.35f,
        targetValue = 0.8f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "loadingPulseAlpha",
    )
    val color = MaterialTheme.colorScheme.surfaceContainerHighest
    val description = stringResource(R.string.common_loading)
    return this
        .semantics { contentDescription = description }
        .clip(shape)
        .drawBehind { drawRect(color, alpha = alpha) }
}

/** An empty [size] box of [shape] pulsing with [loadingPulse]. */
@Composable
fun PlaceholderSwatch(size: Dp = 48.dp, shape: Shape = CircleShape, modifier: Modifier = Modifier) {
    Box(modifier.size(size).loadingPulse(shape))
}

/**
 * Collapsed-by-default card for technical details (setting keys, shell commands, package names)
 * so everyday users see plain language first and curious users can still look under the hood.
 */
@Composable
fun TechDetails(
    modifier: Modifier = Modifier,
    shape: Shape = segmentShape(0, 1),
    title: String = stringResource(R.string.common_tech_details),
    content: @Composable ColumnScope.() -> Unit,
) = ExpandableSection(title, modifier, shape, content)

/** A card that shows only [title] until tapped, for options most people never need. */
@Composable
fun ExpandableSection(
    title: String,
    modifier: Modifier = Modifier,
    shape: Shape = segmentShape(0, 1),
    content: @Composable ColumnScope.() -> Unit,
) {
    var open by rememberSaveable(title) { mutableStateOf(false) }
    SegmentCard(modifier = modifier, shape = shape) {
        TextButton(onClick = { open = !open }, modifier = Modifier.fillMaxWidth()) {
            Text(
                (if (open) "▾ " else "▸ ") + title,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        AnimatedVisibility(open) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
        }
    }
}
