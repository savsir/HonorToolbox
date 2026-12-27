package com.savsir.honortoolbox.features.china

import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.Shell
import com.savsir.honortoolbox.core.ShellResult
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.str
import kotlinx.coroutines.delay

/**
 * The HD / HD+ / VoLTE icon MagicOS shows next to the signal bars. SystemUI draws it from the SIM's
 * carrier config, not from a status bar slot, so `icon_blacklist` does not hide it.
 *
 * Each `*_hd_icon_flag` is eight binary digits, two for each place the icon can appear. The status
 * bar reads digits 3 and 4 (mask 0x30): 00 hides the icon. The other digits are left alone.
 *
 * Reading works as the shell; writing needs root, see [CarrierOverrideMain].
 */
object HdIcon {

    private const val VOLTE_FLAG = "carrier_volte_hd_icon_flag"
    /** Without its own flag, Wi-Fi calling and 5G calling follow [VOLTE_FLAG]. */
    private val FLAGS = listOf(VOLTE_FLAG, "carrier_vowifi_hd_icon_flag", "carrier_vonr_hd_icon_flag")

    /** Used by MagicOS when the carrier config has no [VOLTE_FLAG]. */
    private const val RULE_PROP = "msc.config.volte_icon_rule"

    private const val READ_COMMAND =
        "command -v su >/dev/null 2>&1 && echo 'su = yes'; " +
            "echo \"rule = \$(getprop $RULE_PROP)\"; " +
            "dumpsys isub | grep 'Logical SIM slot [0-9]*: subId='; " +
            "dumpsys carrier_config | grep -E '^Phone Id = |^ *m[A-Za-z]+ : |_hd_icon_flag = '"

    private const val VERIFY_TRIES = 6
    private const val VERIFY_DELAY_MS = 500L

    /** One SIM whose carrier shows the icon: the carrier's own flags and the ones in effect now. */
    data class Sim(val subId: Int, val original: Map<String, String>, val current: Map<String, String>) {
        val hidden: Boolean get() = current.values.none { showsIcon(it) }
    }

    /** [sims] is empty when no inserted SIM's carrier shows the icon. */
    data class State(val hasRoot: Boolean, val sims: List<Sim>) {
        val hidden: Boolean get() = sims.isNotEmpty() && sims.all { it.hidden }
    }

    suspend fun read(): State = parse(Shell.run(READ_COMMAND).stdout)

    /** Hides the icon on every SIM, or puts the carrier's own flags back; succeeds only once read back. */
    suspend fun setHidden(hidden: Boolean): ShellResult {
        val sims = read().sims
        if (sims.isEmpty()) return ShellResult.failure(str(R.string.net_hd_icon_none))
        for (sim in sims) {
            val values = if (hidden) sim.original.mapValues { hide(it.value) } else sim.original
            val helper = "CLASSPATH=${Shell.quote(ShizukuManager.apkPath)} /system/bin/app_process /system/bin " +
                "${CarrierOverrideMain::class.java.name} ${sim.subId} " +
                values.entries.joinToString(" ") { "${it.key}=${it.value}" }
            val r = Shell.run("su 1000 -c ${Shell.quote(helper)}")
            val lines = r.stdout.lines().map { it.trim() }
            if ("OK" !in lines) {
                val error = lines.firstOrNull { it.startsWith("ERR ") }?.removePrefix("ERR ")
                return ShellResult.failure(error ?: r.output.take(300).ifBlank { "su: exit ${r.exitCode}" })
            }
        }
        // The phone service applies the override on its own thread, shortly after the call returns
        repeat(VERIFY_TRIES) {
            delay(VERIFY_DELAY_MS)
            val now = read().sims
            if (now.isNotEmpty() && now.all { it.hidden == hidden }) return ShellResult(0, "", "")
        }
        return ShellResult.failure(str(R.string.net_hd_icon_not_applied))
    }

    /** Reads the output of [READ_COMMAND]. */
    internal fun parse(output: String): State {
        var hasRoot = false
        var rule: Int? = null
        val subIds = mutableMapOf<Int, Int>()
        // Per slot: the carrier's flags, and the overrides on top of them (persistent ones come first)
        val carrier = mutableMapOf<Int, MutableMap<String, String>>()
        val overrides = mutableMapOf<Int, MutableMap<String, String>>()
        var slot = -1
        var section = ""

        for (line in output.lineSequence().map { it.trim() }) {
            SIM_SLOT.matchEntire(line)?.let { m ->
                val subId = m.groupValues[2].toInt()
                if (subId >= 0) subIds[m.groupValues[1].toInt()] = subId
            }
            SECTION.matchEntire(line)?.let { section = it.groupValues[1] }
            val value = line.substringAfter(" = ", "")
            when (val key = line.substringBefore(" = ")) {
                "su" -> hasRoot = true
                "rule" -> rule = value.toIntOrNull()
                "Phone Id" -> { slot = value.toIntOrNull() ?: -1; section = "" }
                in FLAGS -> if (FLAG_VALUE.matches(value)) {
                    val target = when (section) {
                        "mConfigFromDefaultApp", "mConfigFromCarrierApp" -> carrier
                        "mPersistentOverrideConfigs", "mOverrideConfigs" -> overrides
                        else -> null
                    }
                    target?.getOrPut(slot) { mutableMapOf() }?.put(key, value)
                }
            }
        }

        val sims = subIds.mapNotNull { (simSlot, subId) ->
            val original = carrier[simSlot].orEmpty().toMutableMap()
            if (VOLTE_FLAG !in original) rule?.let { flagOf(it) }?.let { original[VOLTE_FLAG] = it }
            val current = original.mapValues { (key, value) -> overrides[simSlot]?.get(key) ?: value }
            Sim(subId, original, current).takeIf { original.values.any { showsIcon(it) } }
        }
        return State(hasRoot, sims)
    }

    internal fun showsIcon(flag: String): Boolean = flag.substring(2, 4) != "00"

    internal fun hide(flag: String): String = flag.replaceRange(2, 4, "00")

    /** The flag that means [rule] everywhere, which is how MagicOS treats a missing flag. */
    private fun flagOf(rule: Int): String? =
        rule.takeIf { it in 0..3 }?.toString(2)?.padStart(2, '0')?.repeat(4)

    private val FLAG_VALUE = Regex("[01]{8}")
    private val SIM_SLOT = Regex("Logical SIM slot (\\d+): subId=(-?\\d+)")
    private val SECTION = Regex("(m[A-Za-z]+) :.*")
}
