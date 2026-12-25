package com.savsir.honortoolbox.features.island

/** Reads the island's place from SystemUI's log lines and from `dumpsys window windows`. */
internal object IslandLog {

    data class Edges(val left: Int, val right: Int, val keyguard: Boolean) {
        /** Without an island both edges are the same. */
        val visible: Boolean get() = right > left
    }

    data class Region(val left: Int, val top: Int, val right: Int, val bottom: Int)

    private val AREA = Regex("""setCapsuleArea: .*\bl: (\d+), r: (\d+),(?:.*\bKg: (true|false))?""")
    private val POSITION = Regex("""makeCapsuleImage: position x: \d+, y: (\d+)""")
    private val SIZE = Regex("""makeCapsuleImage: width: [\d.]+, height: (\d+)""")
    private val REGION = Regex("""touchable region=SkRegion\(\((-?\d+),(-?\d+),(-?\d+),(-?\d+)\)""")

    /** The edges are logged one pixel to the right of where the island is drawn. */
    fun edges(line: String): Edges? = AREA.find(line)?.destructured?.let { (left, right, keyguard) ->
        Edges(left.toInt() - 1, right.toInt() - 1, keyguard == "true")
    }

    fun top(line: String): Int? = POSITION.find(line)?.groupValues?.get(1)?.toIntOrNull()

    fun height(line: String): Int? = SIZE.find(line)?.groupValues?.get(1)?.toIntOrNull()

    /** The touch region of the window called [window]; null while it has none. */
    fun touchRegion(dump: Sequence<String>, window: String): Region? {
        var inside = false
        var found: Region? = null
        // Reads to the end even after a hit, so that dumpsys can finish writing
        for (line in dump) {
            if ("Window #" in line) inside = window in line
            if (!inside || found != null) continue
            found = REGION.find(line)?.destructured?.let { (l, t, r, b) ->
                Region(l.toInt(), t.toInt(), r.toInt(), b.toInt())
            }
        }
        return found
    }
}

/** Lines the app writes with the shell's `log` command for [IslandLightMain]. */
internal object IslandCommands {
    const val TAG = "HtbIslandLight"

    /** The settings file changed. */
    const val RELOAD = "island-light:reload"

    /** Show the light once. */
    const val PREVIEW = "island-light:preview"
}

/** The settings file between the app and [IslandLightMain]. */
internal data class IslandLightConfig(
    /** Percent. */
    val strength: Int = 100,
    /** Take the colours from the cover while music plays. */
    val fromCover: Boolean = false,
    /** 0xFFRRGGBB */
    val colors: List<Long> = IslandPalette.RAINBOW,
) {
    fun format(): String =
        "strength=$strength\ncover=$fromCover\ncolors=${colors.joinToString(",") { it.toString(16) }}\n"

    companion object {
        fun parse(text: String): IslandLightConfig {
            val values = text.lines().filter { '=' in it }
                .associate { it.substringBefore('=').trim() to it.substringAfter('=').trim() }
            val default = IslandLightConfig()
            return IslandLightConfig(
                strength = values["strength"]?.toIntOrNull() ?: default.strength,
                fromCover = values["cover"].toBoolean(),
                colors = values["colors"]?.split(',')?.mapNotNull { it.toLongOrNull(16) }
                    ?.takeIf { it.isNotEmpty() } ?: default.colors,
            )
        }
    }
}
