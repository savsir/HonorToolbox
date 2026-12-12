package com.savsir.honortoolbox.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.annotation.StringRes
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.Packages
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.Locale

enum class Risk(val id: String, @StringRes private val labelRes: Int) {
    SAFE("safe", R.string.risk_safe),
    MEDIUM("medium", R.string.risk_medium),
    RISKY("risky", R.string.risk_risky);

    val label: String get() = str(labelRes)

    companion object {
        fun of(id: String) = entries.firstOrNull { it.id == id } ?: RISKY
    }
}

data class DebloatEntry(
    val packageName: String,
    val name: String,
    val risk: Risk,
    /** Only found on China ROMs (or only useful there). */
    val china: Boolean,
    val description: String,
    /** What stops working when this package is off, e.g. Discover on the -1 screen without hiboard. */
    val breaks: List<String> = emptyList(),
)

data class DebloatItem(val entry: DebloatEntry, val state: Packages.State, val protected: Boolean)

object Debloat {

    /**
     * Packages the app never touches, whatever the list says: the system UI, the framework and its
     * Honor/Huawei extensions, telephony, the installer and permission controller, Shizuku itself.
     * Removing any of these can bootloop the phone or lock the user out.
     */
    private val CRITICAL = setOf(
        "android",
        "androidhnext",
        "androidhwext",
        "com.android.systemui",
        "com.android.settings",
        "com.android.phone",
        "com.android.shell",
        "com.android.server.telecom",
        "com.android.providers.settings",
        "com.android.providers.telephony",
        "com.android.providers.contacts",
        "com.android.providers.media",
        "com.android.providers.downloads",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.keychain",
        "com.android.networkstack",
        "com.android.bluetooth",
        "com.android.nfc",
        "com.android.se",
        "com.hihonor.android.launcher",
        "com.hihonor.android.internal.app",
        "com.hihonor.systemserver",
        "com.hihonor.systemmanager",
        "com.hihonor.securitymgr",
        "com.hihonor.trustspace",
        "com.hihonor.android.hnaps",
        "com.huawei.android.launcher",
        "com.huawei.systemmanager",
        "com.huawei.android.internal.app",
        ShizukuManager.PACKAGE,
    )

    /** CRITICAL plus the current launcher, keyboard and this app, which change from phone to phone. */
    fun protectedPackages(context: Context): Set<String> = buildSet {
        addAll(CRITICAL)
        add(context.packageName)
        runCatching {
            val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            context.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.packageName?.let(::add)
        }
        runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
                ?.substringBefore('/')?.let(::add)
        }
    }

    suspend fun load(context: Context): List<DebloatEntry> = withContext(Dispatchers.IO) {
        val text = context.assets.open("debloat.json").bufferedReader().use { it.readText() }
        val arr = JSONObject(text).getJSONArray("packages")
        // The list is written in Turkish with English twins (name_en, ...); the app's default language is English
        val english = Locale.getDefault().language != "tr"
        fun JSONObject.text(key: String): String =
            optString("${key}_en").takeIf { english && it.isNotBlank() } ?: optString(key)
        fun JSONObject.list(key: String): List<String> =
            ((if (english) optJSONArray("${key}_en") else null) ?: optJSONArray(key))
                ?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            DebloatEntry(
                packageName = o.getString("package"),
                name = o.text("name").ifBlank { o.getString("package") },
                risk = Risk.of(o.getString("risk")),
                china = o.optBoolean("china"),
                description = o.text("description"),
                breaks = o.list("breaks"),
            )
        }
    }

    /**
     * The list entries present on this phone, with their state. With [includeUnknown], every other
     * installed Honor/Huawei package is added as risky, since nothing is known about it.
     */
    suspend fun scan(context: Context, includeUnknown: Boolean = false): List<DebloatItem> = withContext(Dispatchers.IO) {
        val protected = protectedPackages(context)
        val known = load(context)
        val items = known.mapNotNull { e ->
            val state = Packages.state(context, e.packageName)
            if (state == Packages.State.MISSING) null
            else DebloatItem(e, state, e.packageName in protected)
        }
        if (!includeUnknown) return@withContext items
        val knownNames = known.map { it.packageName }.toSet()
        val pm = context.packageManager
        val unknown = pm.getInstalledApplications(PackageManager.MATCH_UNINSTALLED_PACKAGES or PackageManager.MATCH_DISABLED_COMPONENTS)
            .asSequence()
            .map { it.packageName }
            .filter { it.startsWith("com.hihonor.") || it.startsWith("com.huawei.") || it.startsWith("com.honor.") }
            .filter { it !in knownNames }
            .map { pkg ->
                DebloatItem(
                    DebloatEntry(pkg, Packages.label(context, pkg) ?: pkg, Risk.RISKY, false, str(R.string.debloat_unknown_desc)),
                    Packages.state(context, pkg),
                    pkg in protected,
                )
            }
            .sortedBy { it.entry.name.lowercase() }
            .toList()
        items + unknown
    }
}
