package com.savsir.honortoolbox.features.performance

import android.content.Context
import android.hardware.display.DisplayManager
import android.view.Display
import com.savsir.honortoolbox.core.SettingRef
import com.savsir.honortoolbox.core.SettingsTable
import com.savsir.honortoolbox.core.SystemSettings
import com.savsir.honortoolbox.core.VerifiedWrite
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Locks the refresh rate by setting AOSP's min and peak rate to the same value, plus the Honor
 * key when the phone has it. Every write is read back, and the rate the display actually runs at
 * is reported, because MagicOS may override the keys with its own adaptive logic.
 */
object RefreshRate {

    val PEAK = SettingRef(SettingsTable.SYSTEM, "peak_refresh_rate")
    val MIN = SettingRef(SettingsTable.SYSTEM, "min_refresh_rate")
    /** Honor/Huawei key that mirrors the choice in Display settings, on builds that have it. */
    val HONOR = SettingRef(SettingsTable.SYSTEM, "user_refresh_rate")

    data class Report(
        val writes: List<VerifiedWrite>,
        /** What the display runs at after the write. */
        val activeHz: Int,
    ) {
        val allVerified: Boolean get() = writes.all { it.verified }
    }

    data class State(val peak: String?, val min: String?, val honor: String?, val activeHz: Int, val supported: List<Int>)

    fun supportedRates(context: Context): List<Int> = display(context)?.supportedModes
        ?.map { it.refreshRate.roundToInt() }?.distinct()?.sorted() ?: emptyList()

    fun activeRate(context: Context): Int = display(context)?.refreshRate?.roundToInt() ?: 0

    private fun display(context: Context): Display? =
        context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)

    suspend fun state(context: Context) = State(
        peak = SystemSettings.get(PEAK),
        min = SystemSettings.get(MIN),
        honor = SystemSettings.get(HONOR),
        activeHz = activeRate(context),
        supported = supportedRates(context),
    )

    suspend fun lock(context: Context, hz: Int): Report {
        val value = "$hz.0"
        val writes = mutableListOf(
            SystemSettings.putVerified(PEAK, value),
            SystemSettings.putVerified(MIN, value),
        )
        // Only touch the Honor key when it exists; creating it on other builds does nothing useful
        if (SystemSettings.get(HONOR) != null) writes += SystemSettings.putVerified(HONOR, hz.toString())
        delay(600) // the display switches modes asynchronously
        return Report(writes, activeRate(context))
    }

    /** Back to the system's adaptive behaviour. */
    suspend fun reset(context: Context): Report {
        SystemSettings.delete(MIN)
        SystemSettings.delete(PEAK)
        delay(600)
        return Report(emptyList(), activeRate(context))
    }
}
