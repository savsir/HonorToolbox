package com.savsir.honortoolbox.features.performance

import android.content.Context
import com.savsir.honortoolbox.core.SettingRef
import com.savsir.honortoolbox.core.SettingsTable
import com.savsir.honortoolbox.core.SystemSettings
import com.savsir.honortoolbox.core.VerifiedWrite

/**
 * MagicOS/EMUI performance mode, stored in `system/SmartModeStatus`. The value for each mode is not
 * documented and has changed between versions, so the values the tile switches between are
 * settings of their own, defaulting to the community-reported ones.
 */
object PerformanceMode {

    val REF = SettingRef(SettingsTable.SYSTEM, "SmartModeStatus")

    private const val PREFS = "performance"
    private const val KEY_ON = "on_value"
    private const val KEY_OFF = "off_value"
    const val DEFAULT_ON = "3"
    const val DEFAULT_OFF = "1"

    /** Values reported for SmartModeStatus; labels are what users saw in Battery settings. */
    val KNOWN_VALUES = listOf(
        "1" to "Normal (bildirilen)",
        "3" to "Performans (bildirilen)",
        "4" to "Güç tasarrufu (bildirilen)",
    )

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun onValue(context: Context): String = prefs(context).getString(KEY_ON, DEFAULT_ON) ?: DEFAULT_ON
    fun offValue(context: Context): String = prefs(context).getString(KEY_OFF, DEFAULT_OFF) ?: DEFAULT_OFF

    fun setValues(context: Context, on: String, off: String) {
        prefs(context).edit().putString(KEY_ON, on).putString(KEY_OFF, off).apply()
    }

    suspend fun current(): String? = SystemSettings.get(REF)

    suspend fun isOn(context: Context): Boolean? = current()?.let { it == onValue(context) }

    suspend fun set(context: Context, on: Boolean): VerifiedWrite =
        SystemSettings.putVerified(REF, if (on) onValue(context) else offValue(context))
}
