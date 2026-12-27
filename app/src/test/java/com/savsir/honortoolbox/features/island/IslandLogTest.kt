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

    @Test
    fun `the island in front gives the colour`() {
        val contents = IslandContents()
        assertNull(contents.front)
        assertTrue(contents.read("runInUI key: $timer"))
        assertTrue(contents.read("setBoundaryColor: 1301236537"))
        // Not on the screen yet, its app may be open
        assertNull(contents.color)
        contents.read("add capsuleList size=1 key=$timer ")
        assertEquals(0x8F4B39L, contents.color)
        assertEquals("com.hihonor.deskclock", contents.app)

        contents.read("add capsuleList size=2 key=${IslandContents.MEDIA} ")
        assertEquals(IslandContents.MEDIA, contents.front)
        assertNull(contents.color)
        assertNull(contents.app)
        contents.read("removeCapsule: key=${IslandContents.MEDIA},isShowAnim=true,capsuleSize=1")
        assertEquals(timer, contents.front)
        contents.read("removeCapsule: key=$timer,isShowAnim=true,capsuleSize=0")
        assertNull(contents.front)
    }

    @Test
    fun `Honor's grey for islands without a colour doesn't count`() {
        val contents = IslandContents()
        contents.read("runInUI key: 0|com.example|1|null|10001")
        contents.read("setBoundaryColor: ${0x4D9E9FA2}")
        contents.read("add capsuleList size=1 key=0|com.example|1|null|10001 ")
        assertNull(contents.color)
        assertEquals("com.example", contents.app)
        assertFalse(contents.read("content: runInUI key: 0|com.other|1|null|10001, textColor: -1"))
    }
}
