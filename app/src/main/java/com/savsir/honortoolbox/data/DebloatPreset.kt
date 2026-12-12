package com.savsir.honortoolbox.data

import com.savsir.honortoolbox.core.Packages
import org.json.JSONArray
import org.json.JSONObject

/**
 * A shareable list of the apps turned off or removed with the debloat screen, so the same set can
 * be applied on another phone or after a reset. Only DISABLED and UNINSTALLED are stored: anything
 * else is the phone's normal state.
 */
data class DebloatPreset(
    /** Package name to the state it should be in. */
    val packages: Map<String, Packages.State>,
    /** Model of the phone it was saved on, for information only. */
    val model: String? = null,
) {
    companion object {
        const val FORMAT = "honortoolbox-debloat"
        const val VERSION = 1

        private val PACKAGE_NAME = Regex("""^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$""")

        /** The preset of [items]: those currently off or removed. */
        fun of(items: List<DebloatItem>, model: String?): DebloatPreset = DebloatPreset(
            items.filter { it.state == Packages.State.DISABLED || it.state == Packages.State.UNINSTALLED }
                .associate { it.entry.packageName to it.state },
            model,
        )

        /** Parses a preset file; throws IllegalArgumentException when it is not one. */
        fun parse(text: String): DebloatPreset {
            val o = runCatching { JSONObject(text) }.getOrElse { throw IllegalArgumentException("not JSON", it) }
            require(o.optString("format") == FORMAT) { "not a debloat list" }
            require(o.optInt("version", 0) in 1..VERSION) { "unsupported version ${o.optInt("version")}" }
            val arr = o.optJSONArray("packages") ?: throw IllegalArgumentException("no packages")
            val packages = linkedMapOf<String, Packages.State>()
            for (i in 0 until arr.length()) {
                val p = arr.optJSONObject(i) ?: continue
                val name = p.optString("package")
                val state = when (p.optString("state")) {
                    "disabled" -> Packages.State.DISABLED
                    "uninstalled" -> Packages.State.UNINSTALLED
                    else -> null
                }
                if (state != null && PACKAGE_NAME.matches(name)) packages[name] = state
            }
            return DebloatPreset(packages, o.optString("model").ifBlank { null })
        }
    }

    fun toJson(): String = JSONObject()
        .put("format", FORMAT)
        .put("version", VERSION)
        .apply { if (model != null) put("model", model) }
        .put("packages", JSONArray().apply {
            packages.toSortedMap().forEach { (name, state) ->
                put(JSONObject().put("package", name).put("state", if (state == Packages.State.UNINSTALLED) "uninstalled" else "disabled"))
            }
        })
        .toString(2)

    /**
     * What applying this preset to [items] would change: entries on this phone, not locked, and
     * not already in the wanted state. Packages this phone lacks or that the app protects are skipped.
     */
    fun changesFor(items: List<DebloatItem>): List<Pair<DebloatItem, Packages.State>> {
        val byName = items.associateBy { it.entry.packageName }
        return packages.mapNotNull { (name, wanted) ->
            val item = byName[name] ?: return@mapNotNull null
            if (item.protected || item.state == wanted) return@mapNotNull null
            // A removed app can't be "disabled" without restoring it first; leave it removed
            if (wanted == Packages.State.DISABLED && item.state == Packages.State.UNINSTALLED) return@mapNotNull null
            item to wanted
        }
    }
}
