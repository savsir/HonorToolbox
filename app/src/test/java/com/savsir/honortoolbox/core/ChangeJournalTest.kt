package com.savsir.honortoolbox.core

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChangeJournalTest {

    private val brightness = SettingRef(SettingsTable.SYSTEM, "screen_brightness_mode")
    private val ads = SettingRef(SettingsTable.SECURE, "ad_switch")

    @Test
    fun `setting and package changes survive a JSON round trip`() {
        val changes = listOf(
            Change.Setting(brightness, "1", "0", 10L),
            Change.Setting(ads, null, "0", 20L),
            Change.Setting(ads, "1", null, 30L),
            Change.Package("com.hihonor.hiboard", Packages.State.ENABLED, Packages.State.DISABLED, 40L),
            Change.Package("com.hihonor.search", Packages.State.ENABLED, Packages.State.UNINSTALLED, 50L),
        )
        val text = ChangeJournal.toJson(changes).toString()
        assertEquals(changes, ChangeJournal.fromJson(JSONArray(text)))
    }

    @Test
    fun `a null value is written as JSON null, not the string null`() {
        val o = Change.Setting(ads, null, "0", 1L).toJson()
        assertTrue(o.isNull("original"))
        assertNull(Change.fromJson(o).let { (it as Change.Setting).original })
    }

    @Test
    fun `broken entries are dropped and the rest is kept`() {
        val array = JSONArray()
            .put(Change.Setting(brightness, "1", "0", 1L).toJson())
            .put(JSONObject().put("type", "package").put("package", "x.y").put("original", "NOPE").put("target", "DISABLED"))
            .put(JSONObject().put("type", "unknown"))
            .put("not an object")
            .put(Change.Package("a.b", Packages.State.ENABLED, Packages.State.DISABLED, 2L).toJson())
        val parsed = ChangeJournal.fromJson(array)
        assertEquals(listOf("setting:system/screen_brightness_mode", "package:a.b"), parsed.map { it.id })
    }

    @Test
    fun `first change keeps the value from before as original`() {
        val list = ChangeJournal.mergeSetting(emptyList(), brightness, "1", "0", 5L)
        assertEquals(listOf(Change.Setting(brightness, "1", "0", 5L)), list)
    }

    @Test
    fun `later changes keep the first original`() {
        var list = ChangeJournal.mergeSetting(emptyList(), brightness, "1", "0", 5L)
        // "before" of a later change is whatever the phone held then; it must not replace the original
        list = ChangeJournal.mergeSetting(list, brightness, "0", "2", 6L)
        assertEquals(listOf(Change.Setting(brightness, "1", "2", 6L)), list)
    }

    @Test
    fun `a key that did not exist keeps null as original`() {
        var list = ChangeJournal.mergeSetting(emptyList(), ads, null, "0", 5L)
        list = ChangeJournal.mergeSetting(list, ads, "0", "1", 6L)
        assertEquals(Change.Setting(ads, null, "1", 6L), list.single())
        // Deleting it again is the original state: the entry goes away
        assertEquals(emptyList<Change>(), ChangeJournal.mergeSetting(list, ads, "1", null, 7L))
    }

    @Test
    fun `changing back to the original removes the entry`() {
        var list = ChangeJournal.mergeSetting(emptyList(), brightness, "1", "0", 5L)
        list = ChangeJournal.mergeSetting(list, brightness, "0", "1", 6L)
        assertTrue(list.isEmpty())
    }

    @Test
    fun `the newest change moves to the front and others are untouched`() {
        var list = ChangeJournal.mergeSetting(emptyList(), brightness, "1", "0", 1L)
        list = ChangeJournal.mergePackage(list, "a.b", Packages.State.ENABLED, Packages.State.DISABLED, 2L)
        list = ChangeJournal.mergeSetting(list, brightness, "0", "2", 3L)
        assertEquals(listOf("setting:system/screen_brightness_mode", "package:a.b"), list.map { it.id })
        assertEquals(Change.Package("a.b", Packages.State.ENABLED, Packages.State.DISABLED, 2L), list[1])
    }

    @Test
    fun `package changes keep the first state and vanish when restored`() {
        var list = ChangeJournal.mergePackage(emptyList(), "a.b", Packages.State.ENABLED, Packages.State.DISABLED, 1L)
        list = ChangeJournal.mergePackage(list, "a.b", Packages.State.DISABLED, Packages.State.UNINSTALLED, 2L)
        assertEquals(Change.Package("a.b", Packages.State.ENABLED, Packages.State.UNINSTALLED, 2L), list.single())
        list = ChangeJournal.mergePackage(list, "a.b", Packages.State.UNINSTALLED, Packages.State.ENABLED, 3L)
        assertTrue(list.isEmpty())
    }
}
