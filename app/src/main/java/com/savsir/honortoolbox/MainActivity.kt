package com.savsir.honortoolbox

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.data.KeyCategory
import com.savsir.honortoolbox.features.china.ChinaRomScreen
import com.savsir.honortoolbox.features.china.NetworkScreen
import com.savsir.honortoolbox.features.call.CallRecordingScreen
import com.savsir.honortoolbox.features.debloat.DebloatScreen
import com.savsir.honortoolbox.features.debloat.OaidScreen
import com.savsir.honortoolbox.features.debloat.UpdateBlockerScreen
import com.savsir.honortoolbox.features.keys.CompatibilityScreen
import com.savsir.honortoolbox.features.keys.KeyDatabaseScreen
import com.savsir.honortoolbox.features.keys.SettingHunterScreen
import com.savsir.honortoolbox.features.keys.TweakListScreen
import com.savsir.honortoolbox.features.performance.PerformanceScreen
import com.savsir.honortoolbox.features.performance.RefreshRateScreen
import com.savsir.honortoolbox.features.setup.ShizukuSetupScreen
import com.savsir.honortoolbox.features.theme.AccentOverlayScreen
import com.savsir.honortoolbox.features.icons.IconsScreen
import com.savsir.honortoolbox.features.theme.ThemeEditorScreen
import com.savsir.honortoolbox.features.theme.ThemesScreen
import com.savsir.honortoolbox.features.update.AppUpdateScreen
import com.savsir.honortoolbox.features.wallpaper.WallpaperScreen
import com.savsir.honortoolbox.ui.HomeScreen
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.Route
import com.savsir.honortoolbox.ui.Screen
import com.savsir.honortoolbox.ui.components.CommandLogSheet
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.LocalOpenCommandLog
import com.savsir.honortoolbox.ui.components.Messenger
import com.savsir.honortoolbox.ui.rememberNavigator
import com.savsir.honortoolbox.ui.theme.HonorToolboxTheme

class MainActivity : ComponentActivity() {

    /** A theme file opened from another app, waiting to be imported. */
    private var pendingImport by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) pendingImport = importUri(intent)
        setContent {
            HonorToolboxTheme {
                AppRoot(pendingImport = pendingImport, onImportHandled = { pendingImport = null })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        importUri(intent)?.let { pendingImport = it }
    }

    private fun importUri(intent: Intent?): String? =
        intent?.takeIf { it.action == Intent.ACTION_VIEW }?.data?.toString()
}

@Composable
private fun AppRoot(pendingImport: String?, onImportHandled: () -> Unit) {
    val nav = rememberNavigator()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val messenger = remember { Messenger(snackbar, scope) }
    val context = LocalContext.current
    var showLog by remember { mutableStateOf(false) }

    // Shizuku can be started or stopped while the app is in the background
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { ShizukuManager.refresh() }

    LaunchedEffect(pendingImport) {
        val uri = pendingImport ?: return@LaunchedEffect
        onImportHandled()
        val repo = context.app.themes
        runCatching { repo.importFrom(Uri.parse(uri)) }
            .onSuccess { theme ->
                repo.save(theme)
                messenger.show("\"${theme.name}\" içe aktarıldı")
                nav.go(Screen.THEME_EDITOR, theme.name)
            }
            .onFailure { messenger.show("Tema içe aktarılamadı: ${it.message}") }
    }

    BackHandler(enabled = nav.canGoBack) { nav.back() }

    CompositionLocalProvider(
        LocalMessenger provides messenger,
        LocalOpenCommandLog provides { showLog = true },
    ) {
        Box(Modifier.fillMaxSize()) {
            val motion = MaterialTheme.motionScheme
            AnimatedContent(
                targetState = nav.current,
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
                label = "screen",
            ) { route ->
                ScreenContent(route, nav)
            }
            SnackbarHost(
                snackbar,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp),
            )
        }
        if (showLog) CommandLogSheet(onDismiss = { showLog = false })
    }
}

@Composable
private fun ScreenContent(route: Route, nav: Navigator) {
    when (route.screen) {
        Screen.HOME -> HomeScreen(nav)
        Screen.WALLPAPER -> WallpaperScreen(nav)
        Screen.THEMES -> ThemesScreen(nav)
        Screen.THEME_EDITOR -> ThemeEditorScreen(nav, route.arg)
        Screen.ACCENT_OVERLAY -> AccentOverlayScreen(nav)
        Screen.ICONS -> IconsScreen(nav)
        Screen.PERFORMANCE -> PerformanceScreen(nav)
        Screen.REFRESH_RATE -> RefreshRateScreen(nav)
        Screen.ADS -> TweakListScreen(
            nav, KeyCategory.ADS, "Reklam ve öneriler",
            "Sistem uygulamalarındaki reklamları, önerileri ve tanıtımları kapatın. Yalnızca bu telefonda çalışanlar gösterilir.",
        )
        Screen.TELEMETRY -> TweakListScreen(
            nav, KeyCategory.TELEMETRY, "Veri toplama",
            "Telefonun nasıl kullanıldığına dair veri gönderen servisler. Kapattıklarınızı istediğiniz zaman buradan tekrar açabilirsiniz.",
        )
        Screen.SETTING_HUNTER -> SettingHunterScreen(nav)
        Screen.KEY_DATABASE -> KeyDatabaseScreen(nav)
        Screen.COMPATIBILITY -> CompatibilityScreen(nav)
        Screen.DEBLOAT -> DebloatScreen(nav)
        Screen.UPDATE_BLOCKER -> UpdateBlockerScreen(nav)
        Screen.OAID -> OaidScreen(nav)
        Screen.CHINA_ROM -> ChinaRomScreen(nav)
        Screen.NETWORK -> NetworkScreen(nav)
        Screen.CALL_RECORDING -> CallRecordingScreen(nav)
        Screen.SHIZUKU_SETUP -> ShizukuSetupScreen(nav)
        Screen.APP_UPDATE -> AppUpdateScreen(nav)
    }
}
