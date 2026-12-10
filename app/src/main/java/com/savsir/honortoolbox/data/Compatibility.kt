package com.savsir.honortoolbox.data

import android.content.Context
import com.savsir.honortoolbox.core.DeviceInfo
import com.savsir.honortoolbox.core.Packages
import com.savsir.honortoolbox.core.SettingRef
import com.savsir.honortoolbox.core.SystemSettings

/** Result of checking one tweak against this phone. */
data class TweakStatus(
    val tweak: Tweak,
    /** The key or package exists on this phone. */
    val present: Boolean,
    /** The entry's device filter matches this model and MagicOS version. */
    val matchesDevice: Boolean,
    /** Current value of a setting key, or package state name. */
    val current: String?,
) {
    /** Turned on, by the entry's own on/off values; null when the value matches neither. */
    val isOn: Boolean?
        get() = when (val t = tweak) {
            is Tweak.Setting -> when (current) {
                t.onValue -> true
                t.offValue -> false
                null -> null
                else -> null
            }
            is Tweak.Package -> when (current) {
                Packages.State.ENABLED.name -> true
                Packages.State.DISABLED.name, Packages.State.UNINSTALLED.name -> false
                else -> null
            }
        }
}

/**
 * Checks which database entries exist on this phone, so screens show only the features that are
 * really there. Setting keys are read from one snapshot of the three tables (three shell calls in
 * all, instead of one per key).
 */
object Compatibility {

    suspend fun scan(context: Context, tweaks: List<Tweak>, device: DeviceInfo): List<TweakStatus> {
        val snapshot: Map<SettingRef, String> = if (tweaks.any { it is Tweak.Setting }) SystemSettings.snapshot() else emptyMap()
        return tweaks.map { t ->
            when (t) {
                is Tweak.Setting -> {
                    val value = snapshot[t.ref]
                    TweakStatus(t, present = value != null, matchesDevice = t.appliesTo(device), current = value)
                }
                is Tweak.Package -> {
                    val state = Packages.state(context, t.packageName)
                    TweakStatus(
                        t,
                        present = state != Packages.State.MISSING,
                        matchesDevice = t.appliesTo(device),
                        current = state.name,
                    )
                }
            }
        }
    }
}
