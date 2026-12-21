package com.savsir.honortoolbox.features.performance

import android.content.Context
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.KnownKeys
import com.savsir.honortoolbox.core.SystemSettings
import com.savsir.honortoolbox.core.VerifiedWrite
import com.savsir.honortoolbox.str

/**
 * MagicOS power mode, stored in `system/SmartModeStatus`. The values are not documented; the ones
 * here are what System Manager writes on MagicOS 11 (`PowerModeControl`). They may differ on other
 * versions, so the values the tile switches between are settings of their own.
 */
object PerformanceMode {

    val REF = KnownKeys.PERFORMANCE_MODE

    private const val PREFS = "performance"
    private const val KEY_ON = "on_value"
    private const val KEY_OFF = "off_value"

    const val BALANCED = "1"
    const val SUPER_SAVER = "3"
    const val SAVER = "4"
    const val PERFORMANCE = "5"
    const val DEFAULT_ON = PERFORMANCE
    const val DEFAULT_OFF = BALANCED

    /** SmartModeStatus values with the mode each one stands for. */
    val KNOWN_VALUES: List<Pair<String, String>>
        get() = listOf(
            PERFORMANCE to str(R.string.perf_value_performance),
            BALANCED to str(R.string.perf_value_balanced),
            SAVER to str(R.string.perf_value_saver),
            SUPER_SAVER to str(R.string.perf_value_super_saver),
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
