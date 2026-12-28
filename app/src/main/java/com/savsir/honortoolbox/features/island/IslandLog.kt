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

/**
 * Which islands there are and what colour Honor gives each, from SystemUI's log. An island is known
 * by the key of its notification, `user|package|id|tag|uid`; the media one is called [MEDIA].
 *
 * The lock screen has islands of its own and logs "add capsuleList" and "removeCapsule" for them just
 * as the status bar does, so those lines are of no use here.
 */
internal class IslandContents {

    private val shown = mutableListOf<String>()

    /**
     * 0xRRGGBB by key, the one told last at the end. Also of islands hidden for now; Honor doesn't
     * always log them again.
     */
    private val colors = object : LinkedHashMap<String, Long>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>): Boolean = size > 32
    }

    /** The island whose colour comes with the next line. */
    private var filling: String? = null

    /** How many islands there are with the next change; null when it wasn't told. */
    private var nextSize: Int? = null

    /** The islands shown, the frontmost first. Opened, their cards are in the same order. */
    val order: List<String> get() = shown

    /** Key of the island in front; null while none is known. */
    val front: String? get() = shown.firstOrNull()

    /** How many cards the opening island turns into; 0 when it wasn't told. */
    var cards = 0
        private set

    /** Honor's colour for the island [key]; null when it only has the grey one for all others. */
    fun color(key: String?): Long? = colors[key]?.takeIf(IslandPalette::isColored)

    /** The app the island [key] belongs to; null for the system itself, whose icon says nothing. */
    fun app(key: String?): String? =
        key?.split('|')?.getOrNull(1)?.takeIf { it.isNotEmpty() && it !in SYSTEM }

    /** [cards] belongs to one opening only. */
    fun takeCards(): Int = cards.also { cards = 0 }

    /** True when [line] told something about the islands. */
    fun read(line: String): Boolean {
        FILLED.find(line)?.let { filling = it.groupValues[1]; return true }
        COLOR.find(line)?.let {
            val key = filling ?: return true
            colors.remove(key)
            colors[key] = it.groupValues[1].toLong() and 0xFFFFFFL
            filling = null
            return true
        }
        FIRST.find(line)?.let {
            lead(it.groupValues[1], it.groupValues[2].toIntOrNull())
            return true
        }
        SIZE.find(line)?.let { nextSize = it.groupValues[1].toIntOrNull(); return true }
        CHANGED.find(line)?.let {
            lead(it.groupValues[1], nextSize)
            nextSize = null
            return true
        }
        REMOVED.find(line)?.let { shown -= it.groupValues[1]; return true }
        CARD.find(line)?.let { cards = it.groupValues[1].toInt() + 1; return true }
        if (EMPTY.any(line::startsWith)) {
            shown.clear()
            return true
        }
        return false
    }

    /** [key] is in front now, of [size] islands. Which others there are is not told, only how many. */
    private fun lead(key: String, size: Int?) {
        val before = front
        shown -= key
        shown.add(0, key)
        if (size == null) return
        // Mostly the one that was in front is gone, because its app was opened
        if (shown.size > size && before != key) shown -= before.orEmpty()
        while (shown.size > size.coerceAtLeast(1)) shown.removeAt(shown.lastIndex)
        // Islands from before the helper started, or hidden until now
        shown += colors.keys.filter { it !in shown }.asReversed().take(size - shown.size.coerceAtMost(size))
    }

    companion object {
        const val MEDIA = "MediaCard"

        private val SYSTEM = setOf("android", "com.android.systemui")

        // A tag inside the key may have spaces; the key is then cut at the same place everywhere
        private val FILLED = Regex("""^runInUI key: ([^\s,]+)""")
        private val COLOR = Regex("""^setBoundaryColor: (-?\d+)""")
        private val FIRST = Regex("""^newFirst key= ?([^\s,]+).*?,capsuleListSize=(\d+)""")
        private val SIZE = Regex("""^oldSize=\d+,capsuleListSize=(\d+)""")
        private val CHANGED = Regex("""^(?:setCapsuleList firstKey=|capsuleNoAnim ).*,newFirstKey=([^\s,]+)""")
        private val REMOVED = Regex("""^capsuleSets remove key = ([^\s,]+)""")
        private val CARD = Regex("""^createSingleCardShowAnim index:(\d+)""")
        private val EMPTY = listOf("capsuleList isEmpty", "capsuleNoAnim capsuleList is empty")
    }
}

/** The cards of several islands opened together, one below the other. */
internal object IslandCards {

    private val TOP_CARD = Regex("""^topCard vib \d+,alp [\d.]+,w \d+,h (\d+)""")

    /** Height of the first card, logged once the cards are open. */
    fun topHeight(line: String): Int? = TOP_CARD.find(line)?.groupValues?.get(1)?.toIntOrNull()

    /**
     * Shares out [total], the height of all cards with a [gap] between each two. [known] are their
     * heights as far as they are known; the others get equal parts of what is left.
     */
    fun heights(total: Float, gap: Float, known: List<Float?>): List<Float> {
        val room = total - gap * (known.size - 1)
        val even = room / known.size
        val left = room - known.sumOf { (it ?: 0f).toDouble() }.toFloat()
        val open = known.count { it == null }
        val heights = if (open > 0) {
            known.map { it ?: (left / open) }
        } else {
            // One has changed since. The first is the one that is told exactly in the end
            known.mapIndexed { i, height -> if (i == known.lastIndex) height!! + left else height!! }
        }
        return if (heights.any { it < even * 0.2f }) known.map { even } else heights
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
    /** Take the colours from the island itself: the cover of playing music, else Honor's colour or the app's icon. */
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
