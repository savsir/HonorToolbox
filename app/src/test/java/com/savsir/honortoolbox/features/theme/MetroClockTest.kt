package com.savsir.honortoolbox.features.theme

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MetroClockTest {

    private val assets = File("src/main/assets")
    private val spec = ActiveColor().withWallpaperSeed(0xFF904B3C.toInt()).toThemeSpec("Test")

    @Test
    fun `metro tones run from light to dark`() {
        val tones = HonorColorPack.metroTones(spec)
        assertEquals(3, tones.size)
        val lum = tones.map { HonorColorPack.luminance(it) }
        assertTrue(lum[0] > lum[1] && lum[1] > lum[2])
        tones.forEach { assertEquals(0xFF000000L, it and 0xFF000000L) }
    }

    @Test
    fun `filled metro json has no placeholders and points at the theme font`() {
        val clock = LockClock(ClockStyle.METRO)
        val raw = File(assets, clock.asset).readText()
        val tones = HonorColorPack.metroTones(spec)
        val json = HonorColorPack.fillClockJson(raw, tones, tag = "1a2b3c4d", userId = 10, clock = clock)
        assertFalse(json.contains('@'))

        val top = JSONObject(json)
        assertEquals("product_fonts", top.getString("pathFlag"))
        assertEquals("HonorToolboxMetro_1a2b3c4d.ttf", top.getString("font"))
        assertEquals("/data/themes/10/lockscreen/clock/HonorToolboxMetro_1a2b3c4d.ttf", top.getString("path"))
        assertEquals("keyguard_clock_style_metro1a2b3c4d", top.getString("selectStyleName"))
        assertFalse(top.getBoolean("isSupportBlur"))
        assertEquals("CENTER", top.getString("alignment"))
        assertEquals(-1, top.getInt("xCoordinate"))

        // Per row a blank lead layer (ss04: SystemUI paints a row's first layer as white glass),
        // then ss01..ss03, each tone three times (SystemUI caps the clock's alpha at 0.75) with
        // its tone as a flat gradient
        val info = JSONObject(top.getString("selectStyleInfo"))
        assertEquals("keyguard_clock_style_metro1a2b3c4d", info.getString("styleName"))
        assertEquals("4,2", info.getString("styleGridType"))
        assertEquals("5.648,2", info.getString("wholeGridType"))
        assertEquals(0.75, info.getDouble("aodScaleRatio"), 0.001)
        assertEquals(31, info.getInt("batteryTopMargin"))
        val ids = info.getJSONArray("clockWidgetIds").let { a -> List(a.length()) { a.getString(it) } }
        val widgets = info.getJSONArray("widgetList").let { a -> List(a.length()) { a.getJSONObject(it) } }
        val allIds = widgets.flatMap { c ->
            listOf(c.getString("idStr")) + c.optJSONArray("widgetList")?.let { l -> List(l.length()) { l.getJSONObject(it).getString("idStr") } }.orEmpty()
        }
        assertEquals(allIds.size, allIds.toSet().size)
        assertTrue(widgets.none { it.getString("idStr") == "4" })
        val layers = widgets.filter { it.getString("idStr") in ids }
        assertEquals(20, layers.size)
        layers.forEachIndexed { i, composite ->
            val list = composite.getJSONArray("widgetList")
            assertEquals(1, list.length())
            val w = list.getJSONObject(0)
            val n = i % 10
            val k = if (n == 0) -1 else (n - 1) / 3
            assertEquals(if (n == 0) "0,0,0,0" else "0,-140,0,0", composite.getString("layoutGravityMargin"))
            assertEquals("CENTER", composite.getString("layoutGravity"))
            assertEquals(if (k < 0) "ss04" else "ss0${k + 1}", w.getString("fontFeatureSetting"))
            assertEquals("HonorToolboxMetro_1a2b3c4d.ttf", w.getString("font"))
            if (k >= 0) {
                val tone = "#%06X".format(tones[k] and 0xFFFFFF)
                assertEquals("$tone,$tone", w.getString("gradientColor"))
            }
            assertTrue(w.getBoolean("isSupportEditChange"))
            assertEquals(if (i < 10) "SIMPLE_HOUR_WIDGET_TYPE" else "SIMPLE_MINUTE_WIDGET_TYPE", w.getString("widgetType"))
        }
    }

    @Test
    fun `wide metro json puts hour and minute side by side in every layer`() {
        val clock = LockClock(ClockStyle.METRO, ClockLayout.HORIZONTAL)
        val raw = File(assets, clock.asset).readText()
        val tones = HonorColorPack.metroTones(spec)
        val json = HonorColorPack.fillClockJson(raw, tones, tag = "1a2b3c4d", userId = 10, clock = clock)
        assertFalse(json.contains('@'))

        val top = JSONObject(json)
        assertEquals("HonorToolboxMetro_1a2b3c4d.ttf", top.getString("font"))
        assertEquals("keyguard_clock_style_metro_wide1a2b3c4d", top.getString("selectStyleName"))
        val info = JSONObject(top.getString("selectStyleInfo"))
        assertEquals("keyguard_clock_style_metro_wide1a2b3c4d", info.getString("styleName"))
        assertEquals("2,4", info.getString("styleGridType"))
        assertEquals("3.648,4", info.getString("wholeGridType"))
        assertEquals(0.95, info.getDouble("aodScaleRatio"), 0.001)
        assertEquals(-8, info.getInt("batteryTopMargin"))

        // One stack: a blank lead layer, then each tone three times, each layer hour then minute
        val ids = info.getJSONArray("clockWidgetIds").let { a -> List(a.length()) { a.getString(it) } }
        val widgets = info.getJSONArray("widgetList").let { a -> List(a.length()) { a.getJSONObject(it) } }
        assertTrue(widgets.any { it.getString("idStr") == "4" })
        val layers = widgets.filter { it.getString("idStr") in ids }
        assertEquals(10, layers.size)
        layers.forEachIndexed { n, composite ->
            val k = if (n == 0) -1 else (n - 1) / 3
            assertEquals(if (n == 0) "0,0,0,0" else "0,-88,0,0", composite.getString("layoutGravityMargin"))
            val list = composite.getJSONArray("widgetList")
            assertEquals(2, list.length())
            val hour = list.getJSONObject(0)
            val minute = list.getJSONObject(1)
            assertEquals("SIMPLE_HOUR_WIDGET_TYPE", hour.getString("widgetType"))
            assertEquals("SIMPLE_MINUTE_WIDGET_TYPE", minute.getString("widgetType"))
            assertEquals(hour.getString("idStr"), minute.getJSONObject("position").getString("startToEnd"))
            for (w in listOf(hour, minute)) {
                assertEquals(if (k < 0) "ss04" else "ss0${k + 1}", w.getString("fontFeatureSetting"))
                assertTrue(w.getBoolean("isSupportEditChange"))
                if (k >= 0) {
                    val tone = "#%06X".format(tones[k] and 0xFFFFFF)
                    assertEquals("$tone,$tone", w.getString("gradientColor"))
                }
            }
        }
    }

    @Test
    fun `side aligned metro json moves the clock and the date off the edge`() {
        for (layout in ClockLayout.entries) {
            val raw = File(assets, LockClock(ClockStyle.METRO, layout).asset).readText()
            for (align in listOf(ClockAlign.START, ClockAlign.END)) {
                val clock = LockClock(ClockStyle.METRO, layout, align)
                val json = HonorColorPack.fillClockJson(raw, HonorColorPack.metroTones(spec), tag = "0", userId = 0, clock = clock)
                assertFalse(json.contains('@'))
                val top = JSONObject(json)
                val info = JSONObject(top.getString("selectStyleInfo"))
                val isGrid42 = layout == ClockLayout.VERTICAL
                assertEquals(if (isGrid42) align.grid42X else 0, top.getInt("xCoordinate"))
                if (isGrid42) assertEquals(align.gravity, top.getString("alignment"))
                val expectedMarginX = if (isGrid42) "0" else "16"
                val ids = info.getJSONArray("clockWidgetIds").let { a -> List(a.length()) { a.getString(it) } }
                val widgets = info.getJSONArray("widgetList").let { a -> List(a.length()) { a.getJSONObject(it) } }
                val placed = widgets.filter { it.getString("idStr") in ids || it.getString("idStr") == "2" }
                assertEquals(ids.size + 1, placed.size)
                placed.forEach { composite ->
                    assertEquals(align.gravity, composite.getString("layoutGravity"))
                    assertEquals(align.gravity, composite.getString("constraintLayoutGravity"))
                    val margin = composite.getString("layoutGravityMargin").split(',')
                    assertEquals(expectedMarginX, margin[0])
                    assertEquals(expectedMarginX, margin[2])
                }
            }
        }
    }

    @Test
    fun `metro size scales the digits, the layer rows and the grid`() {
        for (layout in ClockLayout.entries) {
            val raw = File(assets, LockClock(ClockStyle.METRO, layout).asset).readText()
            var lastFont = 0.0
            var lastGrid = 0
            for (size in ClockSize.entries) {
                val clock = LockClock(ClockStyle.METRO, layout, size = size)
                val m = clock.metrics
                val json = HonorColorPack.fillClockJson(raw, HonorColorPack.metroTones(spec), tag = "0", userId = 0, clock = clock)
                assertFalse(json.contains('@'))
                val info = JSONObject(JSONObject(json).getString("selectStyleInfo"))
                if (layout == ClockLayout.VERTICAL) {
                    assertEquals(4, m.gridRows)
                    assertEquals("4,2", info.getString("styleGridType"))
                } else {
                    assertEquals("${m.gridRows},4", info.getString("styleGridType"))
                }
                assertEquals(m.batteryTopDp, info.getInt("batteryTopMargin"))
                val ids = info.getJSONArray("clockWidgetIds").let { a -> List(a.length()) { a.getString(it) } }
                val widgets = info.getJSONArray("widgetList").let { a -> List(a.length()) { a.getJSONObject(it) } }
                widgets.filter { it.getString("idStr") in ids }.forEachIndexed { i, composite ->
                    val top = composite.getString("layoutGravityMargin").split(',')[1]
                    assertEquals(if (i % 10 == 0) "0" else "-${m.rowDp}", top)
                    val w = composite.getJSONArray("widgetList").getJSONObject(0)
                    assertEquals(m.fontSp.toDouble(), w.getDouble("fontSize"), 0.01)
                    assertEquals(m.rowDp.toDouble(), w.getDouble("widgetHeight"), 0.01)
                }
                val app = widgets.first { it.getString("idStr") == "3" }
                assertEquals("0.0,${m.gridRows}.0", app.getString("gridPosition"))
                assertTrue(m.fontSp > lastFont && m.gridRows >= lastGrid)
                lastFont = m.fontSp.toDouble()
                lastGrid = m.gridRows
            }
        }
        // Medium keeps the sizes the layouts were tuned at
        assertEquals(ClockMetrics(190f, 140, 4, 31), LockClock(ClockStyle.METRO).metrics)
        assertEquals(-11, LockClock(ClockStyle.METRO, size = ClockSize.SMALL).metrics.batteryTopDp)
        assertEquals(73, LockClock(ClockStyle.METRO, size = ClockSize.LARGE).metrics.batteryTopDp)
        assertEquals(ClockMetrics(120f, 88, 2), LockClock(ClockStyle.METRO, ClockLayout.HORIZONTAL).metrics)
    }

    @Test
    fun `old wide clock id reads as metro`() {
        assertEquals(ClockStyle.METRO, ClockStyle.of(ClockStyle.LEGACY_METRO_WIDE))
        assertEquals(ClockStyle.LARGE, ClockStyle.of(null))
    }

    @Test
    fun `clock styles without placeholders pass through unchanged`() {
        for (style in listOf(ClockStyle.LARGE, ClockStyle.COMPACT)) {
            val raw = File(assets, LockClock(style).asset).readText()
            assertEquals(raw, HonorColorPack.fillClockJson(raw, HonorColorPack.metroTones(spec), tag = "0", userId = 0, clock = LockClock(style)))
        }
    }

    @Test
    fun `clock tag changes with the tones and the font`() {
        val font = byteArrayOf(1, 2, 3)
        val tones = HonorColorPack.metroTones(spec)
        val other = HonorColorPack.metroTones(ActiveColor().withWallpaperSeed(0xFF3C6E90.toInt()).toThemeSpec("Blue"))
        val tag = HonorColorPack.clockTag(font, tones)
        assertEquals(tag, HonorColorPack.clockTag(font, tones))
        assertTrue(tag != HonorColorPack.clockTag(font, other))
        assertTrue(tag != HonorColorPack.clockTag(byteArrayOf(1, 2, 4), tones))
        val metro = LockClock(ClockStyle.METRO)
        val metroTag = HonorColorPack.clockTag(font, tones, metro)
        assertTrue(tag != metroTag)
        val start = HonorColorPack.clockTag(font, tones, metro.copy(align = ClockAlign.START))
        assertTrue(metroTag != start)
        assertTrue(start != HonorColorPack.clockTag(font, tones, metro.copy(align = ClockAlign.END)))
        val small = HonorColorPack.clockTag(font, tones, metro.copy(size = ClockSize.SMALL))
        assertTrue(metroTag != small)
        assertTrue(small != HonorColorPack.clockTag(font, tones, metro.copy(size = ClockSize.LARGE)))
        // Horizontal metro keeps the shared tag without "grid:4,2"
        assertEquals(tag, HonorColorPack.clockTag(font, tones, LockClock(ClockStyle.METRO, ClockLayout.HORIZONTAL)))
        // A style without options ignores them
        assertEquals(tag, HonorColorPack.clockTag(font, tones, LockClock(ClockStyle.LARGE, size = ClockSize.SMALL, align = ClockAlign.END)))
    }

    @Test
    fun `every clock font is an asset`() {
        ClockStyle.entries.mapNotNull { it.font }.forEach { assertTrue(it, File(assets, it).isFile) }
    }
}
