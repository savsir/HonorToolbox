package com.savsir.honortoolbox.features.transparency

import com.savsir.honortoolbox.core.KnownKeys
import com.savsir.honortoolbox.core.SystemSettings
import com.savsir.honortoolbox.core.VerifiedWrite

/**
 * How transparent MagicOS draws its glass surfaces (home screen folders and dock, control center),
 * stored in `system/transparency_value`. The system's own slider stops at 100, but the launcher and
 * SystemUI read the raw value and carry on their blur curves past it.
 */
object GlassTransparency {

    /** What the system falls back to when the key is not set. */
    const val DEFAULT = 60

    /** End of the system's own slider. */
    const val SYSTEM_MAX = 100

    /**
     * The real ceiling: the system server copies the value into a 7-bit field of the configuration
     * (mask 0x7F) at startup, so 128 would wrap around to 0. The launcher's glass blur also reaches
     * zero at about this value, so there is nothing to gain above it.
     */
    const val MAX = 127

    private const val MODE_ON = "1"

    /** Current value, or null when this phone does not have the setting. */
    suspend fun current(): Int? = SystemSettings.get(KnownKeys.GLASS_TRANSPARENCY)?.toIntOrNull()

    /** Whether the transparency effect itself is on; the value changes nothing while it is off. */
    suspend fun isEffectOn(): Boolean = SystemSettings.get(KnownKeys.GLASS_MODE) == MODE_ON

    suspend fun set(value: Int): VerifiedWrite =
        SystemSettings.putVerified(KnownKeys.GLASS_TRANSPARENCY, value.coerceIn(0, MAX).toString())
}
