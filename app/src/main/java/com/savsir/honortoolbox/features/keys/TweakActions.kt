package com.savsir.honortoolbox.features.keys

import android.content.Context
import com.savsir.honortoolbox.core.Packages
import com.savsir.honortoolbox.core.ShellResult
import com.savsir.honortoolbox.core.SystemSettings
import com.savsir.honortoolbox.data.Compatibility
import com.savsir.honortoolbox.data.Tweak
import com.savsir.honortoolbox.data.TweakStatus

/** Turns a tweak on or off and reports whether the phone really took the change. */
object TweakActions {

    data class Outcome(val ok: Boolean, val message: String)

    suspend fun set(tweak: Tweak, on: Boolean): Outcome = when (tweak) {
        is Tweak.Setting -> {
            val w = SystemSettings.putVerified(tweak.ref, if (on) tweak.onValue else tweak.offValue)
            Outcome(
                w.verified,
                if (w.verified) "${tweak.title}: ${w.before ?: "—"} → ${w.after}"
                else "${tweak.title} doğrulanamadı (okunan: ${w.after ?: "—"}) ${w.write.output.take(100)}",
            )
        }
        is Tweak.Package -> {
            val r: ShellResult = if (on) Packages.enable(tweak.packageName) else Packages.disable(tweak.packageName)
            Outcome(r.isSuccess, if (r.isSuccess) "${tweak.title} ${if (on) "açıldı" else "kapatıldı"}" else "Hata: ${r.output.take(120)}")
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
