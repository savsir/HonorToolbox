package com.savsir.honortoolbox.data

import com.savsir.honortoolbox.core.Packages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class DebloatPresetTest {

    private fun item(pkg: String, state: Packages.State, protected: Boolean = false) =
        DebloatItem(DebloatEntry(pkg, pkg, Risk.SAFE, china = false, description = ""), state, protected)

    @Test
    fun `only apps that are off or removed are saved`() {
        val preset = DebloatPreset.of(
            listOf(
                item("a.on", Packages.State.ENABLED),
                item("a.off", Packages.State.DISABLED),
                item("a.gone", Packages.State.UNINSTALLED),
            ),
            model = "BKQ-N49",
        )
        assertEquals(mapOf("a.off" to Packages.State.DISABLED, "a.gone" to Packages.State.UNINSTALLED), preset.packages)
    }

    @Test
    fun `round trip`() {
        val preset = DebloatPreset(mapOf("com.b.x" to Packages.State.DISABLED, "com.a.y" to Packages.State.UNINSTALLED), "BKQ-N49")
        assertEquals(preset, DebloatPreset.parse(preset.toJson()))
        assertNull(DebloatPreset.parse(DebloatPreset(preset.packages).toJson()).model)
    }

    @Test
    fun `other files are refused`() {
        assertThrows(IllegalArgumentException::class.java) { DebloatPreset.parse("not json") }
        assertThrows(IllegalArgumentException::class.java) { DebloatPreset.parse("""{"format":"honortoolbox-backup","version":1,"packages":[]}""") }
        assertThrows(IllegalArgumentException::class.java) { DebloatPreset.parse("""{"format":"honortoolbox-debloat","version":99,"packages":[]}""") }
    }

    @Test
    fun `bad package names and unknown states are ignored`() {
        val text = """
            {"format":"honortoolbox-debloat","version":1,"packages":[
              {"package":"com.ok.one","state":"disabled"},
              {"package":"com.ok.two","state":"enabled"},
              {"package":"rm -rf /; x","state":"disabled"},
              {"package":"nodots","state":"uninstalled"},
              "junk"
            ]}
        """
        assertEquals(mapOf("com.ok.one" to Packages.State.DISABLED), DebloatPreset.parse(text).packages)
    }

    @Test
    fun `changes skip missing, locked, already done and removed apps`() {
        val preset = DebloatPreset(
            mapOf(
                "a.change" to Packages.State.DISABLED,
                "a.remove" to Packages.State.UNINSTALLED,
                "a.locked" to Packages.State.DISABLED,
                "a.done" to Packages.State.DISABLED,
                "a.removed" to Packages.State.DISABLED,
                "a.missing" to Packages.State.DISABLED,
            )
        )
        val items = listOf(
            item("a.change", Packages.State.ENABLED),
            item("a.remove", Packages.State.DISABLED),
            item("a.locked", Packages.State.ENABLED, protected = true),
            item("a.done", Packages.State.DISABLED),
            item("a.removed", Packages.State.UNINSTALLED),
        )
        assertEquals(
            listOf("a.change" to Packages.State.DISABLED, "a.remove" to Packages.State.UNINSTALLED),
            preset.changesFor(items).map { (i, s) -> i.entry.packageName to s },
        )
    }
}
