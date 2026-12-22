package com.savsir.honortoolbox.ui

import androidx.compose.runtime.mutableStateListOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigatorTest {

    private fun newNavigator(): Navigator =
        Navigator(mutableStateListOf(Route(Screen.HOME, id = 0L)), initialNextId = 1L)

    @Test
    fun `go assigns unique incrementing ids and back restores exact parent route`() {
        val nav = newNavigator()
        assertEquals(Route(Screen.HOME, null, 0L), nav.current)
        assertFalse(nav.canGoBack)

        nav.go(Screen.THEMES, "renk")
        val firstThemes = nav.current
        assertEquals(Screen.THEMES, firstThemes.screen)
        assertEquals("renk", firstThemes.arg)
        assertEquals(1L, firstThemes.id)
        assertTrue(nav.forward)
        assertTrue(nav.canGoBack)

        nav.go(Screen.THEMES, "renk")
        val secondThemes = nav.current
        assertEquals(2L, secondThemes.id)
        assertNotEquals(firstThemes.id, secondThemes.id)

        nav.back()
        assertFalse(nav.forward)
        assertEquals(firstThemes, nav.current)

        nav.back()
        assertEquals(Route(Screen.HOME, null, 0L), nav.current)
        assertFalse(nav.canGoBack)

        // Re-entering a previously popped screen gets a fresh id
        nav.go(Screen.THEMES, "renk")
        assertEquals(3L, nav.current.id)
        assertNotEquals(firstThemes.id, nav.current.id)
    }

    @Test
    fun `replace assigns a new id at the same stack depth`() {
        val nav = newNavigator()
        nav.go(Screen.THEME_EDITOR)
        val before = nav.current
        val depthBefore = nav.depth

        nav.replace(Screen.THEME_EDITOR, "MyTheme")
        val after = nav.current

        assertEquals(depthBefore, nav.depth)
        assertEquals(Screen.THEME_EDITOR, after.screen)
        assertEquals("MyTheme", after.arg)
        assertNotEquals(before.id, after.id)
        assertEquals(Route(Screen.HOME, null, 0L), nav.entries.first())
    }

    @Test
    fun `save and restore round-trip preserves entries, pipe args, ids, and nextId`() {
        val nav = newNavigator()
        nav.go(Screen.THEMES, "ikon")
        nav.go(Screen.THEME_EDITOR, "a|b|c")
        nav.back()
        // nextId should now be 3L even though stack size is 2
        val saved = saveNavigatorState(nav)
        val restored = restoreNavigatorState(saved)

        assertEquals(nav.entries, restored.entries)
        assertEquals(3L, restored.nextId)

        // Check pipe arg round-trip explicitly
        nav.go(Screen.THEME_EDITOR, "x|y")
        val restoredWithPipe = restoreNavigatorState(saveNavigatorState(nav))
        assertEquals("x|y", restoredWithPipe.current.arg)
        assertEquals(nav.entries, restoredWithPipe.entries)
        assertEquals(4L, restoredWithPipe.nextId)

        // Next navigation on restored keeps incrementing monotonically
        restoredWithPipe.go(Screen.QUICK_TILES)
        assertEquals(4L, restoredWithPipe.current.id)
        assertNull(restoredWithPipe.current.arg)
    }

    @Test
    fun `restoreNavigatorState falls back to HOME on empty or corrupted input`() {
        val emptyRestored = restoreNavigatorState(emptyList())
        assertEquals(listOf(Route(Screen.HOME, null, 0L)), emptyRestored.entries)
        assertEquals(1L, emptyRestored.nextId)

        val corruptedRestored = restoreNavigatorState(listOf("not-a-number", "bad", "abc|HOME|", "99|NO_SUCH_SCREEN|"))
        assertEquals(listOf(Route(Screen.HOME, null, 0L)), corruptedRestored.entries)
        assertEquals(1L, corruptedRestored.nextId)

        // Even if savedNextId is smaller than max route id, safeNextId advances past max id
        val staleNextIdRestored = restoreNavigatorState(listOf("2", "0|HOME|", "10|WALLPAPER|"))
        assertEquals(2, staleNextIdRestored.entries.size)
        assertEquals(11L, staleNextIdRestored.nextId)
    }
}
