package com.savsir.honortoolbox.features.theme

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.DashboardCustomize
import androidx.compose.material.icons.rounded.FormatPaint
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.FabPosition
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.features.icons.IconsTabDialogs
import com.savsir.honortoolbox.features.icons.rememberIconsTabState
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.components.ExpressiveFloatingActionButton
import com.savsir.honortoolbox.ui.components.ExpressiveFloatingTabBar
import com.savsir.honortoolbox.ui.components.FloatingTabItem
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.pageColor

/** How fast a Honor grid card grows into its page and back: a quick spring with no bounce. */
private val HonorCardBoundsTransform = BoundsTransform { _, _ ->
    spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 1500f, visibilityThreshold = Rect.VisibilityThreshold)
}

/** The tabs behind "Tema ve renkler", in tab order; [id] is the route argument. */
enum class ThemeTab(
    val id: String,
    @StringRes val label: Int,
    @StringRes val subtitle: Int,
    val icon: ImageVector,
) {
    MONET("renk", R.string.theme_tab_monet, R.string.theme_hub_sub_monet, Icons.Rounded.Palette),
    HONOR("honor", R.string.theme_tab_honor, R.string.theme_hub_sub_honor, Icons.Rounded.DashboardCustomize);

    companion object {
        /** "ikon" was the Icons tab, now a part of the Honor tab; "temalar" (saved themes) is gone. */
        fun of(id: String?) = if (id == "ikon") HONOR else entries.firstOrNull { it.id == id } ?: MONET
    }
}

/**
 * "Tema ve renkler", split by where a change lands: the Material You (Monet) palette, the Honor
 * Theme Manager colour and icon themes. Each tab's main action is its floating button.
 */
@Composable
fun ThemeHubScreen(nav: Navigator, initial: String?) {
    var tab by rememberSaveable { mutableStateOf(ThemeTab.of(initial)) }
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    val shizukuReady = status.isReady
    val messenger = LocalMessenger.current
    val activeColor = rememberActiveColor(shizukuReady)
    val iconsState = rememberIconsTabState(activeColor.state)
    val honor = rememberHonorColorsAction()

    val colorState = rememberColorTabState(activeColor, honor, shizukuReady)
    val context = LocalContext.current
    // Opened from the "wallpaper changed" notification: take the colour from the new wallpaper
    LaunchedEffect(Unit) {
        if (WallpaperWatch.consumeRefresh(context)) {
            honor.options.picked = null
            colorState.useWallpaper(null)
        }
    }

    // The Honor grid card opened into its own page; null shows the tabs
    var openSection by rememberSaveable { mutableStateOf<HonorSection?>(null) }
    BackHandler(enabled = openSection != null) { openSection = null }
    // Kept out here so coming back from a card finds the list where it was, not reset to the top
    val tabsListState = rememberLazyListState()
    val tabsTopBarState = rememberTopAppBarState()

    // The wallpaper the Honor theme takes, behind its previews
    val wallpaper = rememberWallpaperThumb(colorState.honor.options.picked)

    LivePreviewTheme(activeColor.state) {
        // The page colour behind both screens, so nothing else shows through mid-transition
        SharedTransitionLayout(Modifier.background(pageColor)) {
            AnimatedContent(
                targetState = openSection,
                // Whole pages are shared bounds that fade in the overlay; the screen underneath stays
                // fully opaque instead of cross-fading, which let the background flash through
                transitionSpec = { EnterTransition.None togetherWith ExitTransition.KeepUntilTransitionsFinished },
                label = "honorSection",
            ) { section ->
                // A grid card and its page share bounds, so the card grows into the page and back
                val cardBounds: @Composable (HonorSection) -> Modifier = { s ->
                    Modifier.sharedBounds(
                        sharedContentState = rememberSharedContentState("honor-${s.name}"),
                        animatedVisibilityScope = this@AnimatedContent,
                        enter = fadeIn(tween(150)),
                        exit = fadeOut(tween(150)),
                        boundsTransform = HonorCardBoundsTransform,
                        clipInOverlayDuringTransition = OverlayClip(HonorCardShape),
                    )
                }
                if (section == null) {
                    ToolScaffold(
                        needsShizuku = true,
                        title = stringResource(R.string.home_themes),
                        subtitle = stringResource(tab.subtitle),
                        onBack = nav::back,
                        help = if (tab == ThemeTab.MONET) {
                            stringResource(R.string.monet_info_body) + "\n\n" +
                                stringResource(if (exactColors(shizukuReady)) R.string.theme_system_exact else R.string.theme_system_monet)
                        } else null,
                        floatingActionButtonPosition = FabPosition.Center,
                        listState = tabsListState,
                        topBarState = tabsTopBarState,
                        floatingActionButton = {
                            ThemeFloatingTabBar(
                                selected = tab,
                                onSelect = { tab = it },
                                busy = colorState.busy != null || colorState.honor.building,
                                onAction = {
                                    when (tab) {
                                        ThemeTab.MONET -> colorState.applySystem(shizukuReady, messenger)
                                        ThemeTab.HONOR -> colorState.buildHonor(shizukuReady, iconsState.style, messenger)
                                    }
                                },
                            )
                        },
                    ) {
                        when (tab) {
                            ThemeTab.MONET -> monetTabContent(
                                state = colorState,
                                shizukuReady = shizukuReady,
                            )
                            ThemeTab.HONOR -> honorTabContent(
                                state = colorState,
                                icons = iconsState,
                                shizukuReady = shizukuReady,
                                wallpaper = wallpaper,
                                onOpen = { openSection = it },
                                cardBounds = cardBounds,
                            )
                        }
                    }
                } else if (section.hasPreviewPage) {
                    Box(cardBounds(section).fillMaxSize()) {
                        HonorPreviewPage(section, colorState, wallpaper, onBack = { openSection = null })
                    }
                } else {
                    Box(cardBounds(section).fillMaxSize()) {
                        ToolScaffold(
                            title = stringResource(section.label),
                            onBack = { openSection = null },
                            help = if (section == HonorSection.ICONS) stringResource(R.string.icons_info) else null,
                        ) {
                            honorSectionContent(
                                section = section,
                                state = colorState,
                                icons = iconsState,
                                shizukuReady = shizukuReady,
                                wallpaper = wallpaper,
                            )
                        }
                    }
                }
            }
        }

        ColorTabDialogs(colorState)
        IconsTabDialogs(iconsState, activeColor.state)
        honor.Dialogs()
    }
}

/**
 * Material 3 Expressive floating tab bar paired with a detached circular Build/Apply FAB.
 * Uses `tertiaryContainer` / `onTertiaryContainer` so the action button carries a distinct
 * Material You accent from the tab bar's `secondaryContainer` pill.
 */
@Composable
private fun ThemeFloatingTabBar(
    selected: ThemeTab,
    onSelect: (ThemeTab) -> Unit,
    busy: Boolean,
    onAction: () -> Unit,
) {
    val actionLabel = stringResource(
        if (selected == ThemeTab.MONET) R.string.theme_apply_phone else R.string.theme_build_honor
    )
    ExpressiveFloatingTabBar(
        items = ThemeTab.entries.map { FloatingTabItem(it, stringResource(it.label), it.icon) },
        selected = selected,
        onSelect = onSelect,
        actionButton = {
            ExpressiveFloatingActionButton(
                onClick = onAction,
                label = actionLabel,
                icon = if (selected == ThemeTab.MONET) Icons.Rounded.FormatPaint else Icons.Rounded.Build,
                busy = busy,
                iconKey = selected,
            )
        },
    )
}
