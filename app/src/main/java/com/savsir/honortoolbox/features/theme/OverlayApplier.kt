package com.savsir.honortoolbox.features.theme

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.Shell
import com.savsir.honortoolbox.core.ShellResult
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.str

/**
 * Applies theme colours as fabricated runtime overlays (Android 12+). Fabricated overlays are
 * owned by the shell, live until removed and survive reboots; no APK is installed. Each overlay
 * carries one resource, so a theme becomes one overlay per target.
 *
 * They are created through the overlay service ([OverlayBinder]), which accepts Shizuku's shell
 * identity; `cmd overlay fabricate` is only the fallback, because it demands root.
 */
object OverlayApplier {

    /** Prefix of every overlay this app creates, so they can be found and removed again. */
    const val PREFIX = "htb_"

    /** Type id of TYPE_INT_COLOR_ARGB8 in android.util.TypedValue. */
    private const val TYPE_COLOR_ARGB8 = "0x1c"

    val isSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    /** Night-config overlays (`--config night`) need Android 14. */
    private val supportsConfig: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE

    data class Step(val label: String, val command: String, val result: ShellResult)

    fun overlayName(t: OverlayTarget, index: Int): String =
        "$PREFIX${t.role.id}_${t.variant.id}_$index".lowercase()

    /**
     * Fabricates and enables an overlay for every target in [roles]. Below Android 14 only the
     * variant matching the current light/dark mode can be applied, since there is no night config.
     */
    suspend fun apply(context: Context, theme: ThemeSpec, roles: Set<ThemeRole>): List<Step> {
        val night = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

        class Planned(val target: OverlayTarget, val label: String, val op: OverlayBinder.Op.Fabricate)

        val planned = theme.targets.mapIndexedNotNull { index, t ->
            if (t.role !in roles) return@mapIndexedNotNull null
            val config = when {
                supportsConfig -> if (t.variant == Variant.DARK) "night" else null
                (t.variant == Variant.DARK) != night -> return@mapIndexedNotNull null
                else -> null
            }
            val color = (theme.color(t.role, t.variant) and 0xFFFFFFFF).toInt()
            Planned(
                target = t,
                label = str(R.string.overlay_step_role, t.role.label, str(if (t.variant == Variant.DARK) R.string.variant_dark else R.string.variant_light), t.resource),
                op = OverlayBinder.Op.Fabricate(t.targetPackage, overlayName(t, index), t.resource, color, config),
            )
        }
        if (planned.isEmpty()) return emptyList()

        // No root needed: one helper process with the shell identity applies every colour.
        val results = OverlayBinder.run(planned.map { it.op })
        val steps = mutableListOf<Step>()
        val rooted = ShizukuManager.serviceUid() == 0
        for (p in planned) {
            val viaHelper = results.getValue(p.op.key)
            if (viaHelper.isSuccess || !rooted) {
                steps += Step(p.label, "OverlayMain fabricate ${p.op.name}", viaHelper)
                continue
            }
            // With root, `cmd overlay fabricate` is a second chance when the helper failed.
            val argb = "0x%08x".format(p.op.argb)
            val fabricate = buildString {
                append("cmd overlay fabricate --user 0 --target ${Shell.quote(p.op.target)} --name ${p.op.name}")
                if (p.op.config != null) append(" --config ${p.op.config}")
                append(" ${Shell.quote(p.op.resource)} $TYPE_COLOR_ARGB8 $argb")
            }
            val r = Shell.run(fabricate)
            if (!r.isSuccess) {
                steps += Step(p.label, fabricate, ShellResult.failure(str(R.string.overlay_helper_and_command, viaHelper.output, r.output)))
                continue
            }
            steps += Step(p.label, fabricate, r)
            val owner = ownerOf(p.op.target, p.op.name) ?: OverlayBinder.OWNER
            val enable = "cmd overlay enable --user 0 $owner:${p.op.name}"
            steps += Step(str(R.string.overlay_step_enable, p.op.name), enable, Shell.run(enable))
        }
        return steps
    }

    /** Fabricated overlays are named `<owner>:<name>`; the owner is the shell (or root) package. */
    private suspend fun ownerOf(target: String, name: String): String? {
        val list = Shell.run("cmd overlay list --user 0 ${Shell.quote(target)}")
        return list.stdout.lineSequence()
            .map { it.trim().removePrefix("[x]").removePrefix("[ ]").removePrefix("---").trim() }
            .firstOrNull { it.endsWith(":$name") }
            ?.substringBefore(':')
    }

    /** All overlays this app created, as `owner:name` with their enabled state. */
    suspend fun installed(): List<Pair<String, Boolean>> {
        val r = Shell.run("cmd overlay list --user 0")
        return r.stdout.lineSequence()
            .map { it.trim() }
            .filter { it.contains(":$PREFIX") }
            .map { line ->
                val enabled = line.startsWith("[x]")
                line.removePrefix("[x]").removePrefix("[ ]").removePrefix("---").trim() to enabled
            }
            .toList()
    }

    /** Removes (or, failing that, disables) every overlay this app created, restoring the original colours. */
    suspend fun removeAll(): List<Step> {
        val ids = installed().map { it.first }
        if (ids.isEmpty()) return emptyList()
        val results = OverlayBinder.run(ids.map { OverlayBinder.Op.Remove(it) })
        return ids.map { id ->
            val viaHelper = results.getValue(id)
            if (viaHelper.isSuccess) return@map Step(str(R.string.overlay_step_remove, id), "OverlayMain remove $id", viaHelper)
            val cmd = "cmd overlay disable --user 0 $id"
            Step(str(R.string.overlay_step_disable, id), cmd, Shell.run(cmd))
        }
    }

    /**
     * Checks that [resource] exists in [targetPackage] and returns its current value, so a mapping
     * can be verified before it is applied.
     */
    suspend fun lookup(targetPackage: String, resource: String): ShellResult =
        Shell.run("cmd overlay lookup --user 0 ${Shell.quote(targetPackage)} ${Shell.quote(resource)}")
}
