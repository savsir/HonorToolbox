package com.savsir.honortoolbox

import com.savsir.honortoolbox.features.theme.schedule.ThemeScheduleScreen
import com.savsir.honortoolbox.features.island.IslandLightScreen
import com.savsir.honortoolbox.features.media.VolumeSkipScreen
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.savsir.honortoolbox.core.AppSettings
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.core.ThemeMode
import com.savsir.honortoolbox.features.china.NetworkScreen
import com.savsir.honortoolbox.features.backup.BackupScreen
import com.savsir.honortoolbox.features.debloat.DebloatScreen
import com.savsir.honortoolbox.features.debloat.UpdateBlockerScreen
import com.savsir.honortoolbox.features.aod.AodScreen
import com.savsir.honortoolbox.features.keys.AdvancedScreen
import com.savsir.honortoolbox.features.keys.PrivacyScreen
import com.savsir.honortoolbox.features.notiflight.NotificationLightScreen
import com.savsir.honortoolbox.features.profile.WorkProfileScreen
import com.savsir.honortoolbox.features.tiles.QuickTilesScreen
import com.savsir.honortoolbox.features.transparency.TransparencyScreen
import com.savsir.honortoolbox.features.settings.SettingsScreen
import com.savsir.honortoolbox.features.setup.ShizukuSetupScreen
import com.savsir.honortoolbox.features.theme.ThemeEditorScreen
import com.savsir.honortoolbox.features.theme.ThemeHubScreen
import com.savsir.honortoolbox.features.theme.WallpaperWatch
import com.savsir.honortoolbox.features.update.AppUpdateScreen
import com.savsir.honortoolbox.features.wallpaper.WallpaperScreen
import com.savsir.honortoolbox.ui.HomeScreen
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.Route
import com.savsir.honortoolbox.ui.RouteViewModels
import com.savsir.honortoolbox.ui.Screen
import com.savsir.honortoolbox.ui.components.CommandLogSheet
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.LocalOpenCommandLog
import com.savsir.honortoolbox.ui.components.LocalOpenSetup
import com.savsir.honortoolbox.ui.components.Messenger
import com.savsir.honortoolbox.ui.rememberNavigator
import com.savsir.honortoolbox.ui.theme.HonorToolboxTheme

class MainActivity : ComponentActivity() {

    /** A theme file opened from another app, waiting to be imported. */
    private var pendingImport by mutableStateOf<String?>(null)

    /** The "Tema ve renkler" tab to open, from the "wallpaper changed" notification. */
    private var pendingThemeTab by mutableStateOf<String?>(null)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppSettings.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            pendingImport = importUri(intent)
            pendingThemeTab = themeTab(intent)
        }
        setContent {
            val themeMode by AppSettings.themeMode.collectAsStateWithLifecycle()
            val dynamicColor by AppSettings.dynamicColor.collectAsStateWithLifecycle()
            val dark = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            // Status and navigation bar icons follow the app's theme, not the phone's
            DisposableEffect(dark) {
                val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose {}
            }
            HonorToolboxTheme(darkTheme = dark, dynamicColor = dynamicColor) {
                AppRoot(
                    pendingImport = pendingImport,
                    onImportHandled = { pendingImport = null },
                    pendingThemeTab = pendingThemeTab,
                    onThemeTabHandled = { pendingThemeTab = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        importUri(intent)?.let { pendingImport = it }
        themeTab(intent)?.let { pendingThemeTab = it }
    }

    /** The tab a tap on the "wallpaper changed" notification opens; asks it to refresh the colour. */
    private fun themeTab(intent: Intent?): String? =
        intent?.getStringExtra(WallpaperWatch.EXTRA_TAB)?.also { WallpaperWatch.requestRefresh(this) }

    private fun importUri(intent: Intent?): String? =
        intent?.takeIf { it.action == Intent.ACTION_VIEW }?.data?.toString()
}

@Composable
private fun AppRoot(
    pendingImport: String?,
    onImportHandled: () -> Unit,
    pendingThemeTab: String?,
    onThemeTabHandled: () -> Unit,
) {
    val nav = rememberNavigator()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val messenger = remember { Messenger(snackbar, scope) }
    val context = LocalContext.current
    var showLog by remember { mutableStateOf(false) }
    val routeViewModels: RouteViewModels = viewModel()

    // Shizuku can be started or stopped while the app is in the background
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { ShizukuManager.refresh() }

    LaunchedEffect(pendingImport) {
        val uri = pendingImport ?: return@LaunchedEffect
        onImportHandled()
        val repo = context.app.themes
        runCatching { repo.importFrom(Uri.parse(uri)) }
            .onSuccess { theme ->
                repo.save(theme)
                messenger.show(str(R.string.theme_imported, theme.name))
                nav.go(Screen.THEME_EDITOR, theme.name)
            }
            .onFailure { messenger.show(str(R.string.theme_import_failed, it.message.orEmpty())) }
    }

    LaunchedEffect(pendingThemeTab) {
        val tab = pendingThemeTab ?: return@LaunchedEffect
        onThemeTabHandled()
        nav.go(Screen.THEMES, tab)
    }

    BackHandler(enabled = nav.canGoBack) { nav.back() }

    CompositionLocalProvider(
        LocalMessenger provides messenger,
        LocalOpenCommandLog provides { showLog = true },
        LocalOpenSetup provides { nav.go(Screen.SHIZUKU_SETUP) },
    ) {
        Box(Modifier.fillMaxSize()) {
            val motion = MaterialTheme.motionScheme
            val stateHolder = rememberSaveableStateHolder()
            val transition = updateTransition(targetState = nav.current, label = "screen")
            val seenIds = remember { mutableSetOf<Long>() }

            LaunchedEffect(transition.currentState, transition.targetState, nav.depth) {
                seenIds.add(transition.currentState.id)
                seenIds.add(transition.targetState.id)
                nav.entries.forEach { seenIds.add(it.id) }
                if (transition.currentState == transition.targetState) {
                    withFrameNanos {}
                    val activeIds = nav.entries.mapTo(mutableSetOf()) { it.id }
                    val stale = seenIds - activeIds
                    stale.forEach {
                        stateHolder.removeState(it)
                        routeViewModels.clear(it)
                    }
                    seenIds.removeAll(stale)
                }
            }

            transition.AnimatedContent(
                transitionSpec = {
                    val forward = nav.forward
                    val enter = slideInHorizontally(motion.defaultSpatialSpec()) { w ->
                        if (forward) w / 4 else -w / 4
                    } + fadeIn(motion.defaultEffectsSpec())
                    val exit = slideOutHorizontally(motion.defaultSpatialSpec()) { w ->
                        if (forward) -w / 4 else w / 4
                    } + fadeOut(motion.fastEffectsSpec())
                    enter togetherWith exit
                },
                contentKey = { it.id },
            ) { route ->
                stateHolder.SaveableStateProvider(route.id) {
                    val owner = remember(route.id) { routeViewModels.owner(route.id) }
                    CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
                        ScreenContent(route, nav)
                    }
                }
            }
            SnackbarHost(
                snackbar,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp),
            ) { data ->
                Snackbar(
                    snackbarData = data,
                    shape = RoundedCornerShape(20.dp),
                )
            }
        }
        if (showLog) CommandLogSheet(onDismiss = { showLog = false })
    }
}

@Composable
private fun ScreenContent(route: Route, nav: Navigator) {
    when (route.screen) {
        Screen.HOME -> HomeScreen(nav)
        Screen.WALLPAPER -> WallpaperScreen(nav)
        Screen.THEMES -> ThemeHubScreen(nav, route.arg)
        Screen.THEME_EDITOR -> ThemeEditorScreen(nav, route.arg)
        Screen.TRANSPARENCY -> TransparencyScreen(nav)
        Screen.AOD -> AodScreen(nav)
        Screen.PRIVACY -> PrivacyScreen(nav)
        Screen.ADVANCED -> AdvancedScreen(nav, route.arg)
        Screen.VOLUME_SKIP -> VolumeSkipScreen(nav)
        Screen.ISLAND_LIGHT -> IslandLightScreen(nav)
        Screen.NOTIFICATION_LIGHT -> NotificationLightScreen(nav)
        Screen.QUICK_TILES -> QuickTilesScreen(nav)
        Screen.THEME_SCHEDULE -> ThemeScheduleScreen(nav)
        Screen.BACKUP -> BackupScreen(nav)
        Screen.DEBLOAT -> DebloatScreen(nav)
        Screen.WORK_PROFILE -> WorkProfileScreen(nav)
        Screen.UPDATE_BLOCKER -> UpdateBlockerScreen(nav)
        Screen.NETWORK -> NetworkScreen(nav)
        Screen.SHIZUKU_SETUP -> ShizukuSetupScreen(nav)
        Screen.APP_UPDATE -> AppUpdateScreen(nav)
        Screen.SETTINGS -> SettingsScreen(nav)
    }
}
