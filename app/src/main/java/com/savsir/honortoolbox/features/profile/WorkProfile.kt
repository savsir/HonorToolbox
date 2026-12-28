package com.savsir.honortoolbox.features.profile

import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.UserHandle
import androidx.core.graphics.drawable.toBitmap
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.Packages
import com.savsir.honortoolbox.core.Shell
import com.savsir.honortoolbox.core.ShellResult
import com.savsir.honortoolbox.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The managed (work) profile. [ready] is false while it is stopped or its setup was not finished. */
data class WorkProfile(val id: Int, val name: String, val ready: Boolean)

/** One user-installed app, in the personal side, the profile or both. */
data class ProfileApp(
    val packageName: String,
    val label: String,
    val inPersonal: Boolean,
    val inProfile: Boolean,
    val fromPlay: Boolean,
    /** A root, Shizuku or patching tool, or an app such a tool installed: other apps can detect it. */
    val sensitive: Boolean,
    /** The screen that opens the profile's copy; null when it is not there or has no launcher icon. */
    val launch: ComponentName? = null,
)

/**
 * Work profile operations through the shell. A profile made with `pm create-user --managed` has no
 * admin app; Android allows one per phone, so an existing one (Shelter, a company) is used as it is.
 */
object WorkProfiles {

    private const val NAME = "Container"
    private const val PLAY_STORE = "com.android.vending"
    private const val SHIZUKU_PERMISSION = "moe.shizuku.manager.permission.API_V23"

    /** UserHandle.PER_USER_RANGE */
    private const val UIDS_PER_USER = 100_000
    private const val ICON_PX = 128

    /** UserInfo.FLAG_MANAGED_PROFILE */
    private const val FLAG_MANAGED_PROFILE = 0x20

    private val userLine = Regex("""UserInfo\{(\d+):(.*):([0-9a-fA-F]+)\}(\s+running)?""")
    private val createdLine = Regex("""created user id (\d+)""")

    private val sensitiveTools = setOf(
        "me.weishu.kernelsu",
        "com.rifsxd.ksunext",
        "com.topjohnwu.magisk",
        "me.bmax.apatch",
        "dev.rikumi.multiroot",
        "org.frknkrc44.hma_oss",
        "org.lsposed.manager",
        "moe.shizuku.privileged.api",
        "io.github.muntashirakon.AppManager",
        "app.morphe.manager",
    )

    /** The managed profile in the output of `pm list users`, as (id, name, running). */
    internal fun parseProfile(output: String): Triple<Int, String, Boolean>? =
        userLine.findAll(output).firstNotNullOfOrNull { m ->
            val (id, name, flags, running) = m.destructured
            if (flags.toLong(16) and FLAG_MANAGED_PROFILE.toLong() == 0L) null
            else Triple(id.toInt(), name, running.isNotEmpty())
        }

    /** Package name to installer (null when unknown) from `pm list packages -i`. */
    internal fun parsePackages(output: String): Map<String, String?> =
        output.lineSequence().map { it.trim() }.filter { it.startsWith("package:") }.associate { line ->
            val pkg = line.removePrefix("package:").substringBefore(' ')
            val installer = line.substringAfter("installer=", "").trim()
            pkg to installer.takeIf { it.isNotEmpty() && it != "null" }
        }

    internal fun parseCreatedId(output: String): Int? = createdLine.find(output)?.groupValues?.get(1)?.toIntOrNull()

    private suspend fun output(command: String): String {
        val r = Shell.run(command)
        check(r.isSuccess) { r.output.ifBlank { str(R.string.common_exit_code, r.exitCode) } }
        return r.stdout
    }

    /** The phone's managed profile, or null when there is none. Throws when it cannot be read. */
    suspend fun find(): WorkProfile? {
        val (id, name, running) = parseProfile(output("pm list users")) ?: return null
        val setUp = Shell.run("settings --user $id get secure user_setup_complete").stdout.trim() == "1"
        return WorkProfile(id, name, running && setUp)
    }

    /** User-installed apps of both sides, by name. Throws when a list cannot be read. */
    suspend fun apps(context: Context, profile: WorkProfile): List<ProfileApp> {
        val personal = parsePackages(output("pm list packages -3 -i --user 0"))
        val inside = parsePackages(output("pm list packages -3 -i --user ${profile.id}"))
        return withContext(Dispatchers.IO) {
            (personal.keys + inside.keys).map { pkg ->
                val installer = personal[pkg] ?: inside[pkg]
                val launcher = if (pkg in inside) launcherActivity(context, profile.id, pkg) else null
                ProfileApp(
                    packageName = pkg,
                    label = Packages.label(context, pkg) ?: launcher?.label?.toString() ?: pkg,
                    inPersonal = pkg in personal,
                    inProfile = pkg in inside,
                    fromPlay = installer == PLAY_STORE,
                    sensitive = pkg == context.packageName || pkg in sensitiveTools ||
                        installer in sensitiveTools || usesShizuku(context, pkg),
                    launch = launcher?.componentName,
                )
            }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
        }
    }

    private fun handle(id: Int): UserHandle = UserHandle.getUserHandleForUid(id * UIDS_PER_USER)

    private fun launcherActivity(context: Context, id: Int, pkg: String): LauncherActivityInfo? = runCatching {
        context.getSystemService(LauncherApps::class.java).getActivityList(pkg, handle(id)).firstOrNull()
    }.getOrNull()

    suspend fun launchComponent(context: Context, id: Int, pkg: String): ComponentName? =
        withContext(Dispatchers.IO) { launcherActivity(context, id, pkg)?.componentName }

    /** Opens the profile's copy of an app; false when Android refuses, e.g. while the profile is stopped. */
    fun open(context: Context, id: Int, component: ComponentName): Boolean = runCatching {
        context.getSystemService(LauncherApps::class.java).startMainActivity(component, handle(id), null, null)
    }.isSuccess

    suspend fun icon(context: Context, id: Int, app: ProfileApp): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val drawable = if (app.inPersonal) context.packageManager.getApplicationIcon(app.packageName)
            else launcherActivity(context, id, app.packageName)?.getIcon(0)
            drawable?.toBitmap(ICON_PX, ICON_PX)
        }.getOrNull()
    }

    private fun usesShizuku(context: Context, pkg: String): Boolean = runCatching {
        context.packageManager.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS)
            .requestedPermissions?.contains(SHIZUKU_PERMISSION) == true
    }.getOrDefault(false)

    suspend fun create(): ShellResult {
        val created = Shell.run("pm create-user --profileOf 0 --managed $NAME")
        if (!created.isSuccess) return created
        val id = parseCreatedId(created.stdout) ?: return ShellResult.failure(created.output)
        return prepare(id)
    }

    /**
     * Marks setup as finished, then starts the profile. A profile made from the shell starts with
     * the flag off, and Android hides apps opened that way from recents.
     */
    suspend fun prepare(id: Int): ShellResult {
        val setUp = Shell.run("settings --user $id put secure user_setup_complete 1")
        return if (setUp.isSuccess) Shell.run("am start-user $id") else setUp
    }

    suspend fun delete(id: Int): ShellResult = Shell.run("pm remove-user $id")

    /** Installs the copy already on the phone, so there is no APK to download; app data is not copied. */
    suspend fun add(id: Int, pkg: String): ShellResult = Shell.run("pm install-existing --user $id ${Shell.quote(pkg)}")

    /** Removes the app and its data from the profile only. */
    suspend fun remove(id: Int, pkg: String): ShellResult = Shell.run("pm uninstall --user $id ${Shell.quote(pkg)}")
}
