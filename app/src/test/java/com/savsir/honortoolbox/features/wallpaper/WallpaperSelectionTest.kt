package com.savsir.honortoolbox.features.wallpaper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WallpaperSelectionTest {

    @Test
    fun `appliedScreens marks both when bound to home and lock`() {
        val result = appliedScreens(component = "wp.a", home = "wp.a", lock = "wp.a")
        assertTrue(result.onHome)
        assertTrue(result.onLock)
        assertTrue(result.isApplied)
    }

    @Test
    fun `appliedScreens distinguishes home-only, lock-only, and neither`() {
        val homeOnly = appliedScreens(component = "wp.a", home = "wp.a", lock = "wp.b")
        assertTrue(homeOnly.onHome)
        assertFalse(homeOnly.onLock)
        assertTrue(homeOnly.isApplied)

        val lockOnly = appliedScreens(component = "wp.a", home = null, lock = "wp.a")
        assertFalse(lockOnly.onHome)
        assertTrue(lockOnly.onLock)
        assertTrue(lockOnly.isApplied)

        val neither = appliedScreens(component = "wp.a", home = "wp.b", lock = null)
        assertFalse(neither.onHome)
        assertFalse(neither.onLock)
        assertFalse(neither.isApplied)
    }

    @Test
    fun `resolveSelectedWallpaper prefers home when both home and lock are active`() {
        val selected = resolveSelectedWallpaper(
            currentSelection = null,
            available = listOf("wp.a", "wp.b"),
            home = "wp.a",
            lock = "wp.b",
        )
        assertEquals("wp.a", selected)
    }

    @Test
    fun `resolveSelectedWallpaper falls back to lock when home is static or unavailable`() {
        val whenHomeNull = resolveSelectedWallpaper(
            currentSelection = null,
            available = listOf("wp.a", "wp.b"),
            home = null,
            lock = "wp.b",
        )
        assertEquals("wp.b", whenHomeNull)

        val whenHomeMissing = resolveSelectedWallpaper(
            currentSelection = null,
            available = listOf("wp.b"),
            home = "wp.missing",
            lock = "wp.b",
        )
        assertEquals("wp.b", whenHomeMissing)
    }

    @Test
    fun `resolveSelectedWallpaper returns null when no active wallpaper is installed`() {
        val selected = resolveSelectedWallpaper(
            currentSelection = null,
            available = listOf("wp.a", "wp.b"),
            home = null,
            lock = "wp.other",
        )
        assertNull(selected)
    }

    @Test
    fun `resolveSelectedWallpaper preserves available selection and drops uninstalled selection`() {
        val kept = resolveSelectedWallpaper(
            currentSelection = "wp.b",
            available = listOf("wp.a", "wp.b"),
            home = "wp.a",
            lock = "wp.a",
        )
        assertEquals("wp.b", kept)

        val dropped = resolveSelectedWallpaper(
            currentSelection = "wp.removed",
            available = listOf("wp.a", "wp.b"),
            home = "wp.a",
            lock = "wp.b",
        )
        assertEquals("wp.a", dropped)
    }
}
