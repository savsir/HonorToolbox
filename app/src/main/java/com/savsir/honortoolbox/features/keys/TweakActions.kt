package com.savsir.honortoolbox.features.keys

import android.content.Context
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.Packages
import com.savsir.honortoolbox.core.ShellResult
import com.savsir.honortoolbox.core.SystemSettings
import com.savsir.honortoolbox.data.Compatibility
import com.savsir.honortoolbox.data.Tweak
import com.savsir.honortoolbox.data.TweakStatus
import com.savsir.honortoolbox.str

/** Turns a tweak on or off and reports whether the phone really took the change. */
object TweakActions {

    data class Outcome(val ok: Boolean, val message: String)

    suspend fun set(tweak: Tweak, on: Boolean): Outcome = when (tweak) {
        is Tweak.Setting -> {
            val w = SystemSettings.putVerified(tweak.ref, if (on) tweak.onValue else tweak.offValue)
            Outcome(
                w.verified,
                if (w.verified) "${tweak.title}: ${w.before ?: "—"} → ${w.after}"
                else str(R.string.tweak_not_verified, tweak.title, w.after ?: "—", w.write.output.take(100)),
            )
        }
        is Tweak.Package -> {
            val r: ShellResult = if (on) Packages.enable(tweak.packageName) else Packages.disable(tweak.packageName)
            Outcome(r.isSuccess, if (r.isSuccess) str(if (on) R.string.tweak_on else R.string.tweak_off, tweak.title) else str(R.string.common_error, r.output.take(120)))
        }
    }

    /** Re-reads the state of one tweak after a change. */
    suspend fun refresh(context: Context, status: TweakStatus): TweakStatus = when (val t = status.tweak) {
        is Tweak.Setting -> status.copy(current = SystemSettings.get(t.ref))
        is Tweak.Package -> status.copy(current = Packages.state(context, t.packageName).name)
    }

    suspend fun scan(context: Context, tweaks: List<Tweak>, device: com.savsir.honortoolbox.core.DeviceInfo) =
        Compatibility.scan(context, tweaks, device)
}
