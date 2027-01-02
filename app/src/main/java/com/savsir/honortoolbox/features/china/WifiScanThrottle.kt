package com.savsir.honortoolbox.features.china

import android.content.Context
import android.os.Build
import android.os.IBinder
import com.savsir.honortoolbox.core.CommandLog
import com.savsir.honortoolbox.core.LoggedCommand
import com.savsir.honortoolbox.core.ShellResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.lsposed.hiddenapibypass.HiddenApiBypass
import rikka.shizuku.ShizukuBinderWrapper
import rikka.shizuku.SystemServiceHelper
import java.lang.reflect.InvocationTargetException

/**
 * Android's "Wi-Fi scan throttling" developer option (Android 11+), which limits how often apps may
 * scan for networks. MagicOS removed the option from its Settings app, but the Wi-Fi service still
 * has the switch.
 *
 * The service keeps the value in its own store, not in a settings table, and `cmd wifi` has no
 * command for it, so the service is called directly with Shizuku's identity. The shell holds the
 * `NETWORK_SETTINGS` permission the setter asks for.
 */
object WifiScanThrottle {

    /** Whether scans are limited now, or null when the phone does not have the switch. */
    suspend fun read(): Boolean? = withContext(Dispatchers.IO) {
        runCatching { isEnabled(service()) }.getOrNull()
    }

    /** Succeeds only once the new value is read back. */
    suspend fun set(enabled: Boolean): ShellResult = withContext(Dispatchers.IO) {
        val result = runCatching {
            val wifi = service()
            wifi.javaClass.getMethod("setScanThrottleEnabled", Boolean::class.javaPrimitiveType).invoke(wifi, enabled)
            val now = isEnabled(wifi)
            if (now == enabled) ShellResult(0, "", "") else ShellResult.failure("isScanThrottleEnabled = $now")
        }.getOrElse { t ->
            val cause = (t as? InvocationTargetException)?.targetException ?: t
            ShellResult.failure("${cause.javaClass.simpleName}: ${cause.message}")
        }
        CommandLog.add(LoggedCommand("IWifiManager.setScanThrottleEnabled($enabled)", result, System.currentTimeMillis()))
        result
    }

    private fun isEnabled(wifi: Any): Boolean =
        wifi.javaClass.getMethod("isScanThrottleEnabled").invoke(wifi) as Boolean

    private fun service(): Any {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            HiddenApiBypass.addHiddenApiExemptions("Landroid/net/wifi/IWifiManager")
        }
        val binder = SystemServiceHelper.getSystemService(Context.WIFI_SERVICE) ?: error("no wifi service")
        return Class.forName("android.net.wifi.IWifiManager\$Stub")
            .getMethod("asInterface", IBinder::class.java)
            .invoke(null, ShizukuBinderWrapper(binder))
            ?: error("IWifiManager.asInterface returned null")
    }
}
