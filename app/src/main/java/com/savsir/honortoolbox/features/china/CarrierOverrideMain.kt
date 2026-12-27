package com.savsir.honortoolbox.features.china

import android.os.IBinder
import android.os.PersistableBundle
import java.lang.reflect.InvocationTargetException

/**
 * Command-line entry point run as the system user (uid 1000) through root:
 *
 *     su 1000 -c 'CLASSPATH=<this apk> app_process /system/bin com.savsir.honortoolbox.features.china.CarrierOverrideMain \
 *         <subId> <key>=<string value>...'
 *
 * Writes persistent carrier config overrides with `ICarrierConfigLoader.overrideConfig`. The phone
 * service refuses the shell, and accepts a persistent override only from a system app's uid, which
 * rules out plain root (uid 0) too. The override is stored per SIM and survives a reboot without root.
 *
 * Only the given keys change: the service merges them into the overrides already there.
 *
 * Prints `OK` or `ERR <reason>`. Like OverlayMain it never calls System.exit.
 *
 * Kept by name in proguard-rules.pro.
 */
object CarrierOverrideMain {

    @JvmStatic
    fun main(args: Array<String>) {
        try {
            val subId = args.firstOrNull()?.toIntOrNull() ?: error("missing subId")
            val values = PersistableBundle()
            args.drop(1).forEach { values.putString(it.substringBefore('='), it.substringAfter('=')) }
            check(!values.isEmpty) { "nothing to write" }

            val binder = Class.forName("android.os.ServiceManager")
                .getMethod("getService", String::class.java)
                .invoke(null, "carrier_config") as? IBinder ?: error("no carrier_config service")
            val loader = Class.forName("com.android.internal.telephony.ICarrierConfigLoader\$Stub")
                .getMethod("asInterface", IBinder::class.java)
                .invoke(null, binder)
            Class.forName("com.android.internal.telephony.ICarrierConfigLoader")
                .getMethod(
                    "overrideConfig",
                    Int::class.javaPrimitiveType,
                    PersistableBundle::class.java,
                    Boolean::class.javaPrimitiveType,
                )
                .invoke(loader, subId, values, true)
            println("OK")
        } catch (t: Throwable) {
            val cause = (t as? InvocationTargetException)?.targetException ?: t
            println("ERR ${cause.javaClass.name}: ${cause.message}")
        }
    }
}
