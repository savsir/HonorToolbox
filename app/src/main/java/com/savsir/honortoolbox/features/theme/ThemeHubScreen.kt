package com.savsir.honortoolbox.features.theme

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.features.icons.IconsTabDialogs
import com.savsir.honortoolbox.features.icons.rememberIconsTabState
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.ToolScaffold

/** The tabs behind "Tema ve renkler", in tab order; [id] is the route argument. */
enum class ThemeTab(val id: String, @StringRes val label: Int, @StringRes val subtitle: Int) {
    MONET("renk", R.string.theme_tab_monet, R.string.theme_hub_sub_monet),
    HONOR("honor", R.string.theme_tab_honor, R.string.theme_hub_sub_honor);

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

    val tabs: @Composable () -> Unit = {
        PrimaryTabRow(selectedTabIndex = tab.ordinal, containerColor = Color.Transparent) {
            ThemeTab.entries.forEach { t ->
                Tab(selected = t == tab, onClick = { tab = t }, text = { Text(stringResource(t.label), maxLines = 1) })
            }
        }
    }

    // The Honor grid card opened into its own page; null shows the tabs
    var openSection by rememberSaveable { mutableStateOf<HonorSection?>(null) }
    BackHandler(enabled = openSection != null) { openSection = null }

    // The wallpaper the Honor theme takes, behind its previews
    val wallpaper = rememberWallpaperThumb(colorState.honor.options.picked)

    val buildHonorFab: @Composable () -> Unit = {
        ExtendedFloatingActionButton(
            onClick = { colorState.buildHonor(shizukuReady, iconsState.style, messenger) },
            icon = { Icon(Icons.Rounded.Palette, null) },
            text = { Text(stringResource(R.string.theme_build_honor)) },
        )
    }

    LivePreviewTheme(activeColor.state) {
        SharedTransitionLayout {
            AnimatedContent(
                targetState = openSection,
                transitionSpec = { fadeIn(tween(250, delayMillis = 50)) togetherWith fadeOut(tween(200)) },
                label = "honorSection",
            ) { section ->
                // A grid card and its page share bounds, so the card grows into the page and back
                val cardBounds: @Composable (HonorSection) -> Modifier = { s ->
                    Modifier.sharedBounds(
                        sharedContentState = rememberSharedContentState("honor-${s.name}"),
                        animatedVisibilityScope = this@AnimatedContent,
                        clipInOverlayDuringTransition = OverlayClip(HonorCardShape),
                    )
                }
                if (section == null) {
                    ToolScaffold(
                        needsShizuku = true,
                        header = tabs,
                        title = stringResource(R.string.home_themes),
                        subtitle = stringResource(tab.subtitle),
                        onBack = nav::back,
                        floatingActionButton = {
                            when (tab) {
                                ThemeTab.MONET -> ExtendedFloatingActionButton(
                                    onClick = { colorState.applySystem(shizukuReady, messenger) },
                                    icon = { Icon(Icons.Rounded.PhoneAndroid, null) },
                                    text = { Text(stringResource(R.string.theme_apply_phone)) },
                                )
                                ThemeTab.HONOR -> buildHonorFab()
                            }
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
                } else {
                    Box(cardBounds(section).fillMaxSize()) {
                        ToolScaffold(
                            title = stringResource(section.label),
                            onBack = { openSection = null },
                            floatingActionButton = buildHonorFab,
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
