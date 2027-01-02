package com.savsir.honortoolbox.features.aod

import android.os.SystemClock
import com.savsir.honortoolbox.core.Change
import com.savsir.honortoolbox.core.ChangeJournal
import com.savsir.honortoolbox.core.KnownKeys
import com.savsir.honortoolbox.core.Shell
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.core.SystemSettings
import com.savsir.honortoolbox.core.VerifiedWrite
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The "All day" mode of the always-on display (`secure/aod_display_mode`: 0 tap to show, 1 scheduled,
 * 2 all day).
 *
 * On some phones Honor's AOD app hides the mode choice: the firmware sets bit 8 of
 * `msc.aod.aod_support_feature`. Only its settings screens and its boot receiver look at that bit;
 * the code that draws the AOD just reads the mode. So writing the key is enough to use it, but on
 * those phones the boot receiver puts "tap to show" back at every boot, which [init] makes up for.
 *
 * The related keys (`aod_display_type`, `aod_touch_time`...) are left alone: the AOD app corrects
 * them to match the mode by itself.
 */
object AodAllDay {

    private const val MODE_TAP = "0"
    private const val MODE_ALL_DAY = "2"
    private const val SWITCH_OFF = "0"

    private const val FEATURE_PROP = "msc.aod.aod_support_feature"
    private const val FEATURE_MODES_HIDDEN = 8

    /** Honor's boot receiver may run after Shizuku is ready, when Shizuku starts as root. */
    private const val BOOT_WINDOW_MS = 180_000L
    private const val BOOT_RECHECK_MS = 60_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    data class State(
        /** False when the phone has no always-on display. */
        val supported: Boolean,
        val aodOn: Boolean,
        val allDay: Boolean,
        /** Honor's settings do not offer the mode on this phone, and reset it at every boot. */
        val hiddenBySystem: Boolean,
    )

    suspend fun read(): State {
        // The AOD app creates the switch at the first boot of every phone it is installed on
        val aodSwitch = SystemSettings.get(KnownKeys.AOD_SWITCH)
        return State(
            supported = aodSwitch != null,
            aodOn = aodSwitch != null && aodSwitch != SWITCH_OFF,
            allDay = SystemSettings.get(KnownKeys.AOD_DISPLAY_MODE) == MODE_ALL_DAY,
            hiddenBySystem = isHiddenBySystem(),
        )
    }

    /** Turning it off goes back to the mode used before, or to "tap to show" when that is unknown. */
    suspend fun set(on: Boolean): VerifiedWrite {
        val value = if (on) MODE_ALL_DAY else journalEntry()?.original?.takeIf { it != MODE_ALL_DAY } ?: MODE_TAP
        return SystemSettings.putVerified(KnownKeys.AOD_DISPLAY_MODE, value)
    }

    /** Puts the mode back whenever Shizuku becomes ready, on phones that reset it at boot. */
    fun init() {
        scope.launch {
            ShizukuManager.status.collect { status ->
                if (!status.isReady || !isWanted() || !isHiddenBySystem()) return@collect
                restore()
                if (SystemClock.elapsedRealtime() < BOOT_WINDOW_MS) {
                    delay(BOOT_RECHECK_MS)
                    restore()
                }
            }
        }
    }

    private suspend fun restore() {
        if (isWanted() && SystemSettings.get(KnownKeys.AOD_DISPLAY_MODE) != MODE_ALL_DAY) {
            SystemSettings.putVerified(KnownKeys.AOD_DISPLAY_MODE, MODE_ALL_DAY)
        }
    }

    /** The change journal is the record of the choice, so undoing it there stops the restoring too. */
    private fun isWanted(): Boolean = journalEntry()?.target == MODE_ALL_DAY

    private fun journalEntry(): Change.Setting? =
        ChangeJournal.changes.value.firstOrNull { it.id == Change.idOf(KnownKeys.AOD_DISPLAY_MODE) } as? Change.Setting

    private suspend fun isHiddenBySystem(): Boolean {
        val features = Shell.run("getprop $FEATURE_PROP").stdout.trim().toIntOrNull() ?: 0
        return features and FEATURE_MODES_HIDDEN != 0
    }
}
