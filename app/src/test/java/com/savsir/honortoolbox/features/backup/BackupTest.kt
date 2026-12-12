package com.savsir.honortoolbox.features.backup

import com.savsir.honortoolbox.core.Change
import com.savsir.honortoolbox.core.ChangeJournal
import com.savsir.honortoolbox.core.Packages
import com.savsir.honortoolbox.core.SettingRef
import com.savsir.honortoolbox.core.SettingsTable
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupTest {

    private val setting = Change.Setting(SettingRef(SettingsTable.GLOBAL, "x"), "1", "0", 30L)
    private val hiboard = Change.Package("com.hihonor.hiboard", Packages.State.ENABLED, Packages.State.DISABLED, 20L)
    private val systemUi = Change.Package("com.android.systemui", Packages.State.ENABLED, Packages.State.DISABLED, 10L)
    private val missing = Change.Package("com.example.gone", Packages.State.ENABLED, Packages.State.UNINSTALLED, 40L)

    @Test
    fun `protected and missing packages are skipped, settings never`() {
        val plan = Backup.plan(
            listOf(setting, hiboard, systemUi, missing),
            protected = setOf("com.android.systemui"),
            missing = { it == "com.example.gone" },
        )
        assertEquals(listOf(hiboard, setting), plan.toApply)
        assertEquals(2, plan.skipped)
    }

    @Test
    fun `changes are applied oldest first`() {
        val newer = setting.copy(target = "2", time = 50L)
        val plan = Backup.plan(listOf(newer, setting, hiboard), emptySet()) { false }
        assertEquals(listOf(20L, 30L, 50L), plan.toApply.map { it.time })
    }

    @Test
    fun `a backup file is parsed with its changes`() {
        val text = JSONObject()
            .put("format", "honortoolbox-backup")
            .put("version", 1)
            .put("created", 123L)
            .put("device", "Honor BKQ-N49")
            .put("changes", ChangeJournal.toJson(listOf(setting, hiboard)))
            .put("themes", JSONArray())
            .toString()
        val file = Backup.parse(text)
        assertEquals(123L, file.created)
        assertEquals("Honor BKQ-N49", file.device)
        assertEquals(listOf(setting, hiboard), file.changes)
        assertTrue(file.themes.isEmpty())
        assertTrue(file.userTweaks.isEmpty())
    }
}
