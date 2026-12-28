package com.savsir.honortoolbox.features.island

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The lines are from a BKQ-N49 with MagicOS 11. */
class IslandLogTest {

    @Test
    fun `edges of a shown and of a hidden island`() {
        val shown = IslandLog.edges(
            "setCapsuleArea: a=false, w=false,  s=false, l: 350, r: 907, op: 0, bat: 0, duration: true, Kg: false",
        )!!
        assertEquals(IslandLog.Edges(349, 906, keyguard = false), shown)
        assertTrue(shown.visible)
        val hidden = IslandLog.edges(
            "setCapsuleArea: a=false, w=false,  s=false, l: 466, r: 466, op: 0, bat: 0, duration: true, Kg: false",
        )!!
        assertFalse(hidden.visible)
        assertNull(IslandLog.edges("setShowCap: true, mShowCap: false, overlay: false, keyguard: false"))
    }

    @Test
    fun `edges of the island turned into a circle`() {
        val circle = IslandLog.edges(
            "setCapsuleArea: a=false, w=false,  s=false, l: 360, r: 466, op: 0, bat: 0, duration: true, Kg: false",
        )
        assertEquals(IslandLog.Edges(359, 465, keyguard = false), circle)
    }

    @Test
    fun `top and height of the island`() {
        assertEquals(22, IslandLog.top("makeCapsuleImage: position x: 349, y: 22"))
        assertEquals(114, IslandLog.height("makeCapsuleImage: width: 557.0, height: 114.0"))
        assertNull(IslandLog.top("makeCapsuleImage: width: 557.0, height: 114.0"))
    }

    @Test
    fun `touch region comes from the card's window only`() {
        fun dump(card: String) = sequenceOf(
            "  Window #7 Window{1c17fa u0 HeadsupCardListWindow}:",
            "    touchable region=SkRegion($card)",
            "  Window #9 Window{adb7058 u0 StatusBar}:",
            "    touchable region=SkRegion((0,0,1256,136))",
        )
        assertEquals(
            IslandLog.Region(22, 56, 1234, 648),
            IslandLog.touchRegion(dump("(22,56,1234,648)"), "HeadsupCardListWindow"),
        )
        assertNull(IslandLog.touchRegion(dump(""), "HeadsupCardListWindow"))
    }

    @Test
    fun `settings survive the file`() {
        val config = IslandLightConfig(strength = 130, fromCover = true, colors = IslandPalette.around(0xFF20C060L))
        assertEquals(config, IslandLightConfig.parse(config.format()))
        assertEquals(IslandLightConfig(), IslandLightConfig.parse(""))
    }

    private val timer = "0|com.hihonor.deskclock|2147483645|null|10038"

    private val media = IslandContents.MEDIA

    /** What SystemUI logs when the islands change, by its code; [size] of them, [key] in front. */
    private fun IslandContents.change(key: String, size: Int) {
        assertTrue(read("oldSize=1,capsuleListSize=$size,capsuleInfo:visibleCapsuleKey=x,vis=0,alpha=1.0 CapsuleSet vis=0"))
        assertTrue(read("setCapsuleList firstKey=x,newFirstKey=$key,displayState=0"))
    }

    @Test
    fun `the island in front gives the colour`() {
        val contents = IslandContents()
        assertNull(contents.front)
        assertTrue(contents.read("runInUI key: $timer"))
        assertTrue(contents.read("setBoundaryColor: 1301236537"))
        // Not on the screen yet, its app may be open
        assertNull(contents.front)
        contents.read("newFirst key= $timer,capsuleListSize=1 CapsuleSet vis=0,alpha=1.0")
        assertEquals(timer, contents.front)
        assertEquals(0x8F4B39L, contents.color(timer))
        assertEquals("com.hihonor.deskclock", contents.app(timer))

        contents.change(media, size = 2)
        assertEquals(listOf(media, timer), contents.order)
        assertNull(contents.color(media))
        assertNull(contents.app(media))
        // Swiped to the other one
        contents.change(timer, size = 2)
        assertEquals(listOf(timer, media), contents.order)
        contents.read("capsuleSets remove key = $timer")
        assertEquals(listOf(media), contents.order)
        contents.read("capsuleList isEmpty; mCapsuleListSize=1 CapsuleSet vis=0,alpha=1.0")
        assertNull(contents.front)
    }

    @Test
    fun `an island shown again keeps its colour`() {
        val contents = IslandContents()
        contents.read("runInUI key: $timer")
        contents.read("setBoundaryColor: 1301236537")
        contents.read("newFirst key= $timer,capsuleListSize=1 CapsuleSet vis=0,alpha=1.0")
        // The lock screen's own island goes, the one in the status bar stays
        contents.read("removeCapsule: key=$timer,isShowAnim=true,capsuleSize=0")
        assertEquals(timer, contents.front)
        contents.read("capsuleNoAnim capsuleList is empty.")
        contents.read("capsuleNoAnim visibleCapsuleKey=null,newFirstKey=$timer,CapsuleSet vis=0,alpha=1.0")
        assertEquals(0x8F4B39L, contents.color(contents.front))
    }

    @Test
    fun `the number of islands corrects the list`() {
        val contents = IslandContents()
        contents.read("runInUI key: $timer")
        contents.read("setBoundaryColor: 1301236537")
        // Known by its colour only so far
        contents.change(media, size = 2)
        assertEquals(listOf(media, timer), contents.order)
        // The music app was opened
        contents.change(timer, size = 1)
        assertEquals(listOf(timer), contents.order)
    }

    @Test
    fun `cards are counted for one opening`() {
        val contents = IslandContents()
        contents.read("createSingleCardShowAnim index:0")
        contents.read("createSingleCardShowAnim index:1")
        assertEquals(2, contents.takeCards())
        assertEquals(0, contents.takeCards())
        contents.read("createSingleCardShowAnim index:0")
        assertEquals(1, contents.takeCards())
    }

    @Test
    fun `heights of cards below each other`() {
        assertEquals(594, IslandCards.topHeight("topCard vib 0,alp 1.0,w 1212,h 594"))
        assertNull(IslandCards.topHeight("win vib 0,cardSet vib 0,cardSet alp 1.0"))
        fun heights(vararg known: Float?) = IslandCards.heights(878f, 28f, known.toList())
        assertEquals(listOf(878f), heights(null))
        assertEquals(listOf(594f, 256f), heights(594f, null))
        assertEquals(listOf(425f, 425f), heights(null, null))
        assertEquals(listOf(594f, 256f), heights(594f, 200f))
        // What was known can't be right any more
        assertEquals(listOf(425f, 425f), heights(900f, null))
    }

    @Test
    fun `Honor's grey for islands without a colour doesn't count`() {
        val contents = IslandContents()
        val key = "0|com.example|1|null|10001"
        contents.read("runInUI key: $key")
        contents.read("setBoundaryColor: ${0x4D9E9FA2}")
        assertNull(contents.color(key))
        assertEquals("com.example", contents.app(key))
        assertFalse(contents.read("content: runInUI key: 0|com.other|1|null|10001, textColor: -1"))
    }
}
