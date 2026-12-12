package com.savsir.honortoolbox

import android.app.Application
import android.content.Context
import android.os.Build
import com.savsir.honortoolbox.core.ChangeJournal
import com.savsir.honortoolbox.core.DeviceInfo
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.data.KeyDatabase
import com.savsir.honortoolbox.features.backup.AutoReapply
import com.savsir.honortoolbox.features.theme.ThemeRepository
import com.savsir.honortoolbox.features.wallpaper.LiveWallpaperRepository
import org.lsposed.hiddenapibypass.HiddenApiBypass

class HonorToolboxApp : Application() {

    val device by lazy { DeviceInfo.current() }
    val keyDatabase by lazy { KeyDatabase(this) }
    val themes by lazy { ThemeRepository(this) }
    val wallpapers by lazy { LiveWallpaperRepository(this) }
    val prefs by lazy { getSharedPreferences("prefs", Context.MODE_PRIVATE) }

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // SystemProperties is read by reflection for the MagicOS version
            runCatching { HiddenApiBypass.addHiddenApiExemptions("Landroid/os/SystemProperties") }
        }
        ChangeJournal.init(this)
        ShizukuManager.init(this)
        AutoReapply.init(this)
    }
}

val Context.app: HonorToolboxApp get() = applicationContext as HonorToolboxApp
