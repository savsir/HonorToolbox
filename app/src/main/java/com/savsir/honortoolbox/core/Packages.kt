package com.savsir.honortoolbox.core

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager

/** Package operations through the `pm` shell command, always for the current user only. */
object Packages {

    enum class State { ENABLED, DISABLED, UNINSTALLED, MISSING }

    fun state(context: Context, pkg: String): State {
        val pm = context.packageManager
        val info = runCatching {
            pm.getApplicationInfo(pkg, PackageManager.MATCH_UNINSTALLED_PACKAGES or PackageManager.MATCH_DISABLED_COMPONENTS)
        }.getOrNull() ?: return State.MISSING
        if (info.flags and ApplicationInfo.FLAG_INSTALLED == 0) return State.UNINSTALLED
        val setting = runCatching { pm.getApplicationEnabledSetting(pkg) }
            .getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
        val disabled = setting == PackageManager.COMPONENT_ENABLED_STATE_DISABLED ||
            setting == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER ||
            (setting == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && !info.enabled)
        return if (disabled) State.DISABLED else State.ENABLED
    }

    fun exists(context: Context, pkg: String): Boolean = state(context, pkg) != State.MISSING

    fun label(context: Context, pkg: String): String? = runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, PackageManager.MATCH_UNINSTALLED_PACKAGES)).toString()
    }.getOrNull()

    suspend fun disable(pkg: String) = tracked(pkg, State.DISABLED, "pm disable-user --user 0 ${Shell.quote(pkg)}")
    suspend fun enable(pkg: String) = tracked(pkg, State.ENABLED, "pm enable --user 0 ${Shell.quote(pkg)}")

    /** Removes the package for user 0 only; the system image keeps the APK, so it can come back. */
    suspend fun uninstallForUser(pkg: String) = tracked(pkg, State.UNINSTALLED, "pm uninstall -k --user 0 ${Shell.quote(pkg)}")
    suspend fun restore(pkg: String) = tracked(pkg, State.ENABLED, "cmd package install-existing --user 0 ${Shell.quote(pkg)}")

    /** Runs [command] and records the new state of [pkg] in [ChangeJournal] when it succeeds. */
    private suspend fun tracked(pkg: String, target: State, command: String): ShellResult {
        val before = ChangeJournal.packageBefore(pkg)
        val r = Shell.run(command)
        if (r.isSuccess) ChangeJournal.recordPackage(pkg, before, target)
        return r
    }

    suspend fun forceStop(pkg: String) = Shell.run("am force-stop ${Shell.quote(pkg)}")
}
