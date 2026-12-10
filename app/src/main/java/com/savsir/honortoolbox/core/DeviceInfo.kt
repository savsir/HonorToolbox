package com.savsir.honortoolbox.core

import android.annotation.SuppressLint
import android.os.Build

/** What this phone is, for the key database and the compatibility scan. */
data class DeviceInfo(
    val manufacturer: String,
    val brand: String,
    val model: String,
    val device: String,
    val sdk: Int,
    /** MagicOS / Magic UI version (`ro.build.version.magic`), e.g. "MagicOS_9.0.0". */
    val magicOs: String?,
    /** EMUI version on Huawei and older Honor phones. */
    val emui: String?,
    /** Build display id, which carries the region suffix (C00 = China, C431/C432 = Europe...). */
    val buildId: String,
    val region: String?,
) {
    val isHonor: Boolean get() = brand.equals("honor", true) || manufacturer.equals("honor", true)
    val isHuawei: Boolean get() = brand.equals("huawei", true) || manufacturer.equals("huawei", true)

    /** China ROM builds carry the C00 customization code (also C01 for some carriers). */
    val isChinaRom: Boolean get() = region == "cn" || Regex("""C0[0-1]E?\d*""").containsMatchIn(buildId)

    /** Major MagicOS version number, or null if unknown. */
    val magicOsMajor: Int?
        get() = magicOs?.let { Regex("""(\d+)""").find(it)?.groupValues?.get(1)?.toIntOrNull() }

    val summary: String
        get() = buildString {
            append("$brand $model")
            magicOs?.let { append(" · $it") } ?: emui?.let { append(" · EMUI $it") }
            append(" · Android ${Build.VERSION.RELEASE}")
        }

    companion object {
        fun current(): DeviceInfo = DeviceInfo(
            manufacturer = Build.MANUFACTURER,
            brand = Build.BRAND,
            model = Build.MODEL,
            device = Build.DEVICE,
            sdk = Build.VERSION.SDK_INT,
            magicOs = prop("ro.build.version.magic") ?: prop("ro.build.version.magicui"),
            emui = prop("ro.build.version.emui"),
            buildId = Build.DISPLAY,
            region = prop("ro.product.locale.region")?.lowercase()
                ?: prop("ro.hw.country")?.lowercase(),
        )

        /** android.os.SystemProperties is hidden but readable by reflection for ro.* props. */
        @SuppressLint("PrivateApi")
        fun prop(name: String): String? = runCatching {
            val cls = Class.forName("android.os.SystemProperties")
            cls.getMethod("get", String::class.java).invoke(null, name) as String
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }
}
