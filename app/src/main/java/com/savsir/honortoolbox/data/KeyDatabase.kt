package com.savsir.honortoolbox.data

import android.content.Context
import androidx.annotation.StringRes
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.DeviceInfo
import com.savsir.honortoolbox.core.SafeFile
import com.savsir.honortoolbox.core.SettingRef
import com.savsir.honortoolbox.core.SettingsTable
import com.savsir.honortoolbox.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** How sure we are that a key does what its entry says. */
enum class Confidence(val id: String, @StringRes private val labelRes: Int) {
    /** Tested on a real device, for the devices the entry lists. */
    VERIFIED("verified", R.string.conf_verified),
    /** Reported by the community, not tested by this project. */
    COMMUNITY("community", R.string.conf_community),
    /** Known from Huawei/EMUI or guessed from naming; may not exist on MagicOS. */
    UNVERIFIED("unverified", R.string.conf_unverified),
    /** Found with the setting hunter on this phone. */
    USER("user", R.string.conf_user);

    val label: String get() = str(labelRes)

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id } ?: UNVERIFIED
    }
}

enum class KeyCategory(val id: String, @StringRes private val labelRes: Int) {
    ADS("ads", R.string.cat_ads),
    TELEMETRY("telemetry", R.string.cat_telemetry),
    DISPLAY("display", R.string.cat_display),
    PERFORMANCE("performance", R.string.cat_performance),
    NETWORK("network", R.string.home_network),
    CALL("call", R.string.cat_call),
    UI("ui", R.string.cat_ui),
    OTHER("other", R.string.cat_other);

    val label: String get() = str(labelRes)

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id } ?: OTHER
    }
}

/** Which phones an entry applies to. Empty fields match everything. */
data class DeviceMatch(
    /** Regex on Build.MODEL, e.g. "^(PGT|BVL)-". */
    val model: String? = null,
    val magicOsMin: Int? = null,
    val magicOsMax: Int? = null,
    val brand: String? = null,
) {
    fun matches(d: DeviceInfo): Boolean {
        if (brand != null && !d.brand.equals(brand, true)) return false
        val pattern = model
        if (pattern != null && runCatching { !Regex(pattern).containsMatchIn(d.model) }.getOrDefault(true)) return false
        val v = d.magicOsMajor
        if (magicOsMin != null && (v == null || v < magicOsMin)) return false
        if (magicOsMax != null && (v == null || v > magicOsMax)) return false
        return true
    }

    fun toJson() = JSONObject().apply {
        model?.let { put("model", it) }
        magicOsMin?.let { put("magicosMin", it) }
        magicOsMax?.let { put("magicosMax", it) }
        brand?.let { put("brand", it) }
    }

    companion object {
        fun fromJson(o: JSONObject) = DeviceMatch(
            model = o.optStringOrNull("model"),
            magicOsMin = if (o.has("magicosMin")) o.getInt("magicosMin") else null,
            magicOsMax = if (o.has("magicosMax")) o.getInt("magicosMax") else null,
            brand = o.optStringOrNull("brand"),
        )
    }
}

/**
 * One tweak: a settings key with the value that turns a feature on and the one that turns it off,
 * or a package that is disabled to turn the feature off.
 */
sealed interface Tweak {
    val id: String
    val title: String
    val description: String
    val category: KeyCategory
    val confidence: Confidence
    val devices: List<DeviceMatch>
    /** "off" when the recommended state is the feature turned off (ads, telemetry). */
    val recommended: String?

    fun appliesTo(d: DeviceInfo) = devices.isEmpty() || devices.any { it.matches(d) }

    data class Setting(
        override val id: String,
        override val title: String,
        override val description: String,
        override val category: KeyCategory,
        override val confidence: Confidence,
        override val devices: List<DeviceMatch>,
        override val recommended: String?,
        val ref: SettingRef,
        val onValue: String,
        val offValue: String,
    ) : Tweak

    data class Package(
        override val id: String,
        override val title: String,
        override val description: String,
        override val category: KeyCategory,
        override val confidence: Confidence,
        override val devices: List<DeviceMatch>,
        override val recommended: String?,
        val packageName: String,
    ) : Tweak
}

/**
 * The key database: entries bundled in assets/keys.json, the community file downloaded from
 * GitHub and the keys this user found with the setting hunter. Later sources win on equal ids.
 */
class KeyDatabase(private val context: Context) {

    private val communityFile get() = File(context.filesDir, "keys-community.json")
    private val userFile get() = File(context.filesDir, "keys-user.json")
    private val userLock = Any()

    suspend fun load(): List<Tweak> = withContext(Dispatchers.IO) {
        val merged = LinkedHashMap<String, Tweak>()
        val bundled = context.assets.open("keys.json").bufferedReader().use { it.readText() }
        parse(bundled).forEach { merged[it.id] = it }
        runCatching { SafeFile.read(communityFile)?.let { parse(it) }?.forEach { merged[it.id] = it } }
        userTweaks().forEach { merged[it.id] = it }
        merged.values.toList()
    }

    /** The user's own keys; empty when the file is missing or unreadable. */
    fun userTweaks(): List<Tweak> = runCatching { readUserTweaks() }.getOrDefault(emptyList())

    /** Throws when the file exists but cannot be read, so a write never replaces keys it could not see. */
    private fun readUserTweaks(): List<Tweak> = SafeFile.read(userFile)?.let { parse(it) }.orEmpty()

    /** Version and entry count of the downloaded community file, if any. */
    fun communityInfo(): Pair<Long, Int>? = runCatching {
        SafeFile.read(communityFile)?.let { communityFile.lastModified() to parse(it).size }
    }.getOrNull()

    /** Downloads the community database. Returns the number of entries, or throws. */
    suspend fun updateCommunity(): Int = withContext(Dispatchers.IO) {
        val conn = (URL(COMMUNITY_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/json")
        }
        try {
            if (conn.responseCode != 200) error("HTTP ${conn.responseCode}")
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            val entries = parse(text) // validate before replacing the cached copy
            SafeFile.write(communityFile, text)
            entries.size
        } finally {
            conn.disconnect()
        }
    }

    /** Adds or replaces [tweaks] among the user's keys. Throws if the file cannot be read or saved. */
    fun addUserTweaks(tweaks: List<Tweak>) {
        if (tweaks.isEmpty()) return
        val ids = tweaks.map { it.id }.toSet()
        synchronized(userLock) {
            SafeFile.write(userFile, serialize(readUserTweaks().filterNot { it.id in ids } + tweaks))
        }
    }

    fun addUserTweak(tweak: Tweak) = addUserTweaks(listOf(tweak))

    /** Throws if the file cannot be read or saved. */
    fun removeUserTweak(id: String) {
        synchronized(userLock) {
            SafeFile.write(userFile, serialize(readUserTweaks().filterNot { it.id == id }))
        }
    }

    /** The user's own keys as a database file to share or send upstream. */
    fun exportUserTweaks(): String = serialize(userTweaks())

    companion object {
        const val COMMUNITY_URL =
            "https://raw.githubusercontent.com/savsir/HonorToolbox/main/database/keys-community.json"

        fun parse(text: String): List<Tweak> {
            val root = JSONObject(text)
            val arr = root.getJSONArray("entries")
            return (0 until arr.length()).mapNotNull { i -> runCatching { parseEntry(arr.getJSONObject(i)) }.getOrNull() }
        }

        private fun parseEntry(o: JSONObject): Tweak {
            val devices = o.optJSONArray("devices")?.let { a ->
                (0 until a.length()).map { DeviceMatch.fromJson(a.getJSONObject(it)) }
            } ?: emptyList()
            val id = o.getString("id")
            val title = o.getString("title")
            val description = o.optString("description")
            val category = KeyCategory.of(o.optString("category"))
            val confidence = Confidence.of(o.optString("confidence"))
            val recommended = o.optStringOrNull("recommended")
            return when (o.optString("kind", "setting")) {
                "package" -> Tweak.Package(
                    id, title, description, category, confidence, devices, recommended,
                    packageName = o.getString("package"),
                )
                else -> Tweak.Setting(
                    id, title, description, category, confidence, devices, recommended,
                    ref = SettingRef(SettingsTable.of(o.getString("table")), o.getString("key")),
                    onValue = o.getString("on"),
                    offValue = o.getString("off"),
                )
            }
        }

        fun serialize(list: List<Tweak>): String {
            val arr = JSONArray()
            list.forEach { t ->
                arr.put(JSONObject().apply {
                    put("id", t.id)
                    put("title", t.title)
                    put("description", t.description)
                    put("category", t.category.id)
                    put("confidence", t.confidence.id)
                    t.recommended?.let { put("recommended", it) }
                    if (t.devices.isNotEmpty()) put("devices", JSONArray(t.devices.map { it.toJson() }))
                    when (t) {
                        is Tweak.Setting -> {
                            put("kind", "setting")
                            put("table", t.ref.table.id)
                            put("key", t.ref.key)
                            put("on", t.onValue)
                            put("off", t.offValue)
                        }
                        is Tweak.Package -> {
                            put("kind", "package")
                            put("package", t.packageName)
                        }
                    }
                })
            }
            return JSONObject().put("version", 1).put("entries", arr).toString(2)
        }
    }
}

internal fun JSONObject.optStringOrNull(name: String): String? =
    if (has(name) && !isNull(name)) getString(name).takeIf { it.isNotEmpty() } else null
