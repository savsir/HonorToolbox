package com.savsir.honortoolbox.features.theme

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PixelClockTest {

    private val assets = File("src/main/assets")
    private val spec = ActiveColor().withWallpaperSeed(0xFF904B3C.toInt()).toThemeSpec("Test")
    private val styles = ClockStyle.entries.filter { it.isPixel }

    private fun JSONArray.objects() = List(length()) { getJSONObject(it) }
    private fun JSONArray.strings() = List(length()) { getString(it) }

    private fun fill(clock: LockClock, tag: String = "1a2b3c4d") = JSONObject(
        HonorColorPack.fillClockJson(File(assets, clock.asset).readText(), HonorColorPack.clockTones(spec, clock.style), tag, 0, clock)
            .also { assertFalse("$clock", it.contains('@')) },
    )

    @Test
    fun `five styles take the shared layouts, metro its own`() {
        assertEquals(5, styles.size)
        assertFalse(ClockStyle.METRO.isPixel)
        styles.forEach {
            assertTrue(it.hasOptions)
            assertEquals(it, ClockStyle.of(it.id))
            assertEquals(if (it.layers == 2) 4 else 1, HonorColorPack.clockTones(spec, it).size)
        }
        // The minute swaps the hour's two colours
        styles.filter { it.layers == 2 }.forEach {
            val tones = HonorColorPack.clockTones(spec, it)
            assertEquals(tones.take(2).reversed(), tones.drop(2))
        }
        assertEquals(HonorColorPack.metroTones(spec), HonorColorPack.clockTones(spec, ClockStyle.METRO))
    }

    @Test
    fun `every option fills to a layout named after the style and its font`() {
        for (style in styles) for (layout in ClockLayout.entries) for (align in ClockAlign.entries) for (size in ClockSize.entries) {
            val clock = LockClock(style, layout, align, size)
            val top = fill(clock)
            val wide = if (layout == ClockLayout.HORIZONTAL) "_wide" else ""
            val name = "keyguard_clock_style_${style.id}${wide}1a2b3c4d"
            assertEquals(name, top.getString("selectStyleName"))
            assertEquals("/data/themes/0/lockscreen/clock/" + HonorColorPack.clockFontFile("1a2b3c4d", style), top.getString("path"))
            val info = JSONObject(top.getString("selectStyleInfo"))
            assertEquals(name, info.getString("styleName"))
            assertEquals(if (clock.isGrid42) "4,2" else "${clock.metrics.gridRows},4", info.getString("styleGridType"))
            assertEquals(if (clock.isGrid42) align.grid42X else 0, top.getInt("xCoordinate"))
            val ids = info.getJSONArray("widgetList").objects().flatMap { c ->
                listOf(c.getString("idStr")) + c.optJSONArray("widgetList")?.objects().orEmpty().map { it.getString("idStr") }
            }
            assertEquals(ids.size, ids.toSet().size)
        }
    }

    @Test
    fun `each row is a blank layer, then every colour layer three times`() {
        for (style in styles) for (layout in ClockLayout.entries) {
            val tones = HonorColorPack.clockTones(spec, style).map { "#%06X".format(it and 0xFFFFFF) }
            val info = JSONObject(fill(LockClock(style, layout)).getString("selectStyleInfo"))
            val ids = info.getJSONArray("clockWidgetIds").strings()
            val layers = info.getJSONArray("widgetList").objects().filter { it.getString("idStr") in ids }
            val perRow = 1 + 3 * style.layers
            assertEquals(perRow * if (layout == ClockLayout.VERTICAL) 2 else 1, layers.size)
            layers.forEachIndexed { i, composite ->
                val n = i % perRow
                val k = if (n == 0) -1 else (n - 1) / 3
                for (w in composite.getJSONArray("widgetList").objects()) {
                    assertEquals(if (k < 0) "ss04" else "ss0${k + 1}", w.getString("fontFeatureSetting"))
                    if (k < 0) continue
                    val minute = w.getString("widgetType") == "SIMPLE_MINUTE_WIDGET_TYPE"
                    val tone = tones[k + if (minute && style.layers == 2) 2 else 0]
                    assertEquals("$tone,$tone", w.getString("gradientColor"))
                }
            }
        }
    }

    @Test
    fun `no two styles share a tag or a font file`() {
        val font = byteArrayOf(1, 2, 3)
        val tones = HonorColorPack.metroTones(spec)
        val all = styles + ClockStyle.METRO
        assertEquals(all.size, all.map { HonorColorPack.clockTag(font, tones, LockClock(it)) }.toSet().size)
        assertEquals(all.size, all.map { HonorColorPack.clockFontFile("0", it) }.toSet().size)
        assertEquals("HonorToolboxMetro_0.ttf", HonorColorPack.clockFontFile("0"))
    }
}
