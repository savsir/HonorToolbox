package com.savsir.honortoolbox.features.wallpaper

import android.content.ComponentName
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FabPosition
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.app
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.str
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.components.CardNote
import com.savsir.honortoolbox.ui.components.ExpressiveFloatingActionButton
import com.savsir.honortoolbox.ui.components.ExpressiveFloatingTabBar
import com.savsir.honortoolbox.ui.components.FloatingTabItem
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.LoadingBlock
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.ShapedIcon
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.segmentColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Screens a live wallpaper is currently applied to. */
internal data class AppliedScreens(val onHome: Boolean, val onLock: Boolean) {
    val isApplied: Boolean get() = onHome || onLock
}

/** Returns which screens [component] is currently bound to. */
internal fun <T : Any> appliedScreens(component: T, home: T?, lock: T?): AppliedScreens =
    AppliedScreens(onHome = home == component, onLock = lock == component)

/**
 * Picks the initial or refreshed selection: preserves [currentSelection] when still present in
 * [available], otherwise pre-selects the active [home] or [lock] wallpaper.
 */
internal fun <T : Any> resolveSelectedWallpaper(
    currentSelection: T?,
    available: Collection<T>,
    home: T?,
    lock: T?,
): T? = when {
    currentSelection != null && currentSelection in available -> currentSelection
    home != null && home in available -> home
    lock != null && lock in available -> lock
    else -> null
}

/**
 * Binds any live wallpaper to the lock screen, the home screen or both. MagicOS's picker never
 * offers a third-party live wallpaper for the lock screen, but its keyguard renders one once the
 * service is bound there with the shell identity.
 */
@Composable
fun WallpaperScreen(nav: Navigator) {
    val context = LocalContext.current
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    var wallpapers by remember { mutableStateOf<List<LiveWallpaper>?>(null) }
    fun wallpaperName(component: ComponentName): String =
        wallpapers?.firstOrNull { it.component == component }?.label ?: component.packageName
    var selected by remember { mutableStateOf<ComponentName?>(null) }
    var userPicked by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf(Target.BOTH) }
    var busy by remember { mutableStateOf(false) }
    var current by remember { mutableStateOf<ShizukuWallpaperBinder.Current?>(null) }
    val selectedWallpaper = wallpapers?.firstOrNull { it.component == selected }

    LaunchedEffect(Unit) {
        val list = context.app.wallpapers.load()
        val c = withContext(Dispatchers.IO) { ShizukuWallpaperBinder.current(context) }
        wallpapers = list
        current = c
        selected = resolveSelectedWallpaper(
            currentSelection = if (userPicked) selected else null,
            available = list.map { it.component },
            home = c.home,
            lock = c.lock,
        )
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val list = wallpapers ?: return@LifecycleEventEffect
        scope.launch {
            val c = withContext(Dispatchers.IO) { ShizukuWallpaperBinder.current(context) }
            current = c
            selected = resolveSelectedWallpaper(
                currentSelection = if (userPicked) selected else null,
                available = list.map { it.component },
                home = c.home,
                lock = c.lock,
            )
        }
    }

    fun applySelected() {
        val wp = selectedWallpaper ?: return
        busy = true
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                ShizukuWallpaperBinder.apply(context, wp.component, target)
            }
            busy = false
            messenger.show(
                when (r) {
                    ShizukuWallpaperBinder.Result.Success -> str(R.string.wallpaper_applied, wp.label)
                    ShizukuWallpaperBinder.Result.ShizukuUnavailable -> str(R.string.shizuku_not_running)
                    ShizukuWallpaperBinder.Result.PermissionDenied -> str(R.string.wallpaper_no_permission)
                    is ShizukuWallpaperBinder.Result.Failed -> str(R.string.wallpaper_failed, r.reason)
                }
            )
            current = withContext(Dispatchers.IO) { ShizukuWallpaperBinder.current(context) }
        }
    }

    ToolScaffold(
        needsShizuku = true,
        title = stringResource(R.string.home_wallpaper),
        subtitle = stringResource(R.string.wallpaper_subtitle),
        onBack = nav::back,
        floatingActionButtonPosition = FabPosition.Center,
        floatingActionButton = {
            ExpressiveFloatingTabBar(
                items = listOf(
                    FloatingTabItem(Target.BOTH, stringResource(R.string.wallpaper_target_both_short), Icons.Rounded.Smartphone),
                    FloatingTabItem(Target.LOCK, stringResource(R.string.wallpaper_target_lock_short), Icons.Rounded.Lock),
                    FloatingTabItem(Target.HOME, stringResource(R.string.wallpaper_target_home_short), Icons.Rounded.Home),
                ),
                selected = target,
                onSelect = { target = it },
                actionButton = {
                    ExpressiveFloatingActionButton(
                        onClick = ::applySelected,
                        label = stringResource(R.string.common_apply),
                        icon = Icons.Rounded.Check,
                        busy = busy,
                        enabled = selectedWallpaper != null && status.isReady && !busy,
                    )
                },
            )
        },
    ) {
        current?.let { c ->
            item(key = "wallpaper-current") {
                val still = stringResource(R.string.wallpaper_still_image)
                val lock = if (!c.lockKnown) stringResource(R.string.common_unknown) else c.lock?.let(::wallpaperName) ?: still
                SegmentCard {
                    CardNote(stringResource(R.string.wallpaper_current, c.home?.let(::wallpaperName) ?: still, lock))
                    if (c.lock != null || !c.lockKnown) {
                        FilledTonalButton(
                            enabled = !busy,
                            shapes = ButtonDefaults.shapes(),
                            onClick = {
                                busy = true
                                scope.launch {
                                    val ok = withContext(Dispatchers.IO) { ShizukuWallpaperBinder.clearLock(context) }
                                    val fresh = withContext(Dispatchers.IO) { ShizukuWallpaperBinder.current(context) }
                                    current = fresh
                                    wallpapers?.let { list ->
                                        selected = resolveSelectedWallpaper(
                                            currentSelection = if (userPicked) selected else null,
                                            available = list.map { it.component },
                                            home = fresh.home,
                                            lock = fresh.lock,
                                        )
                                    }
                                    busy = false
                                    messenger.show(str(if (ok) R.string.wallpaper_lock_reset else R.string.wallpaper_reset_failed))
                                }
                            },
                        ) { Text(stringResource(R.string.wallpaper_reset_lock)) }
                    }
                }
            }
        }
        item(key = "wallpaper-header") { SectionHeader(stringResource(R.string.wallpaper_list_header)) }
        val list = wallpapers
        when {
            list == null -> item(key = "wallpaper-loading") { LoadingBlock() }
            list.isEmpty() -> item(key = "wallpaper-empty") { InfoText(stringResource(R.string.wallpaper_none)) }
            else -> itemsIndexed(list, key = { _, w -> w.component.flattenToString() }) { i, wp ->
                val isSelected = selected == wp.component
                val screens = appliedScreens(wp.component, current?.home, current?.lock)
                val selectThis = {
                    selected = wp.component
                    userPicked = true
                }
                SegmentedListItem(
                    selected = isSelected,
                    onClick = selectThis,
                    shapes = ListItemDefaults.segmentedShapes(i, list.size),
                    colors = segmentColors(),
                    leadingContent = {
                        val thumb = wp.thumbnail ?: wp.icon
                        if (thumb != null) {
                            Image(
                                thumb.asImageBitmap(), contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)),
                            )
                        } else {
                            ShapedIcon(Icons.Rounded.Wallpaper, polygon = MaterialShapes.Cookie7Sided, size = 52.dp)
                        }
                    },
                    trailingContent = { RadioButton(selected = isSelected, onClick = selectThis) },
                    supportingContent = {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(wp.description ?: wp.appLabel, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (screens.isApplied) {
                                AppliedScreenBadges(screens = screens, selected = isSelected)
                            }
                        }
                    },
                ) { Text(wp.label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}

@Composable
private fun AppliedScreenBadges(screens: AppliedScreens, selected: Boolean) {
    val cs = MaterialTheme.colorScheme
    // Selected SegmentedListItem uses secondaryContainer; switch screen pills to surfaceContainerLowest for crisp contrast
    val screenBg = if (selected) cs.surfaceContainerLowest else cs.secondaryContainer
    val screenFg = if (selected) cs.onSurface else cs.onSecondaryContainer
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ScreenBadge(Icons.Rounded.Check, stringResource(R.string.wallpaper_badge_set), cs.primary, cs.onPrimary)
        if (screens.onHome) {
            ScreenBadge(Icons.Rounded.Home, stringResource(R.string.wallpaper_home), screenBg, screenFg)
        }
        if (screens.onLock) {
            ScreenBadge(Icons.Rounded.Lock, stringResource(R.string.wallpaper_lock), screenBg, screenFg)
        }
    }
}

@Composable
private fun ScreenBadge(icon: ImageVector, text: String, container: Color, content: Color) {
    Surface(shape = CircleShape, color = container, contentColor = content) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(12.dp))
            Text(text, style = MaterialTheme.typography.labelSmall)
        }
    }
}
