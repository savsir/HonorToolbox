package com.savsir.honortoolbox

import com.savsir.honortoolbox.features.island.IslandLight
import com.savsir.honortoolbox.features.media.VolumeSkip
import com.savsir.honortoolbox.features.notiflight.NotificationLight
import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import com.savsir.honortoolbox.core.AppSettings
import com.savsir.honortoolbox.core.ChangeJournal
import com.savsir.honortoolbox.core.CommandLog
import com.savsir.honortoolbox.core.DeviceInfo
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.data.KeyDatabase
import com.savsir.honortoolbox.features.aod.AodAllDay
import com.savsir.honortoolbox.features.backup.AutoReapply
import com.savsir.honortoolbox.features.theme.ThemeRepository
import com.savsir.honortoolbox.features.theme.schedule.ThemeSchedule
import com.savsir.honortoolbox.features.theme.WallpaperWatch
import com.savsir.honortoolbox.features.wallpaper.LiveWallpaperRepository
import org.lsposed.hiddenapibypass.HiddenApiBypass

class HonorToolboxApp : Application() {

    companion object {
        /** Set first thing in [onCreate], before any other code of the app runs. */
        lateinit var instance: HonorToolboxApp
            private set
    }

    val device by lazy { DeviceInfo.current() }
    val keyDatabase by lazy { KeyDatabase(this) }
    val themes by lazy { ThemeRepository(this) }
    val wallpapers by lazy { LiveWallpaperRepository(this) }
    val prefs by lazy { getSharedPreferences("prefs", Context.MODE_PRIVATE) }

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(AppSettings.wrap(base))
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        AppSettings.init(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // SystemProperties is read by reflection for the MagicOS version
            runCatching { HiddenApiBypass.addHiddenApiExemptions("Landroid/os/SystemProperties") }
        }
        CommandLog.init(this)
        ChangeJournal.init(this)
        ShizukuManager.init(this)
        AutoReapply.init(this)
        AodAllDay.init()
        WallpaperWatch.init(this)
        VolumeSkip.startIfEnabled(this)
        IslandLight.startIfEnabled(this)
        NotificationLight.startIfEnabled(this)
        ThemeSchedule.init(this)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        AppSettings.applyToApp(this)
        // The system theme's colours may be the light's
        IslandLight.settingsChanged(this)
        NotificationLight.settingsChanged(this)
        ThemeSchedule.onConfigurationChanged(this)
    }
}

val Context.app: HonorToolboxApp get() = applicationContext as HonorToolboxApp

/** A string for code outside composition: snackbar messages, errors, notifications. */
fun str(@StringRes id: Int, vararg args: Any): String = HonorToolboxApp.instance.getString(id, *args)

/** A quantity string for code outside composition; [count] is also the first format argument. */
fun plural(@PluralsRes id: Int, count: Int, vararg args: Any): String =
    HonorToolboxApp.instance.resources.getQuantityString(id, count, count, *args)
