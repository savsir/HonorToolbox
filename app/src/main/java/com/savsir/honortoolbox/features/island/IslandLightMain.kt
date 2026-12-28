package com.savsir.honortoolbox.features.island

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.hardware.display.DisplayManager
import android.media.MediaMetadata
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.Display
import androidx.annotation.RequiresApi
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

/**
 * Command-line entry point run with the shell identity through Shizuku:
 *
 *     CLASSPATH=<this apk> app_process /system/bin com.savsir.honortoolbox.features.island.IslandLightMain \
 *         <settings file> <log file>
 *
 * Lights up Honor's live island when it appears and when it opens. SystemUI writes both moments
 * and the island's edges to the system log, and also which island it is and its colour; only the
 * tags needed for that are read ([LOG_FILTER]). The opened card's size comes from the touch region
 * of its window, the colours of the media island from the cover of the playing or paused session.
 * Neither the screen nor any notification's text is used.
 *
 * All of this was measured on MagicOS 11. If an update changes the log lines, the island just
 * stays without light. Runs on its own, also after MagicOS ended the app to free memory. The app
 * stops it with a signal; it ends itself when its settings file is gone or its log reader ends. Kept by name in proguard-rules.pro.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
object IslandLightMain {

    private val PLACE_FILTER = arrayOf("IconAvoid:I", "BaseCapsuleStatusBH:I")
    private val CONTENT_FILTER = arrayOf(
        "CapsuleViewFactory:I", "HnDynamicCapsuleSetLyt:I", "LivelyCapsuleStatusBH:I",
        "DynamicCardClusterAnimator:I", "DynamicCardClusterHp:I",
    )
    private val LOG_FILTER = arrayOf(*PLACE_FILTER, *CONTENT_FILTER, "FluencyDetector:D", "${IslandCommands.TAG}:I")

    private const val APPEARS = "Begin fluency detect: HOLE_TO_CAPSULE_ANIM"
    private const val OPENS = "Begin fluency detect: CAPSULE_TO_DYNAMIC_CARD_ANIM"
    private const val CLOSES = "Begin fluency detect: DYNAMIC_CARD_TO_CAPSULE_ANIM"

    /** Notifications or quick settings are pulled down, or go up again. */
    private val PANELS = listOf(
        "Begin fluency detect: APP_NOTIFICATION_PANEL",
        "Begin fluency detect: APP_CONTROL_CENTER_PANEL",
    )
    private const val CARD_WINDOW = "HeadsupCardListWindow"

    private lateinit var configFile: File
    private lateinit var logFile: File
    private lateinit var context: Context
    private lateinit var renderer: IslandLightRenderer
    private val main by lazy { Handler(Looper.getMainLooper()) }

    // Only used by the log reader's thread from here on
    private var config = IslandLightConfig()
    private val contents = IslandContents()

    /** The colours read from covers and icons, by island. */
    private val foundColors = HashMap<String, List<Long>>()

    /** The lights that are on, one for each open card, and until when (uptime). */
    private var lights = 1
    private var litUntil = 0L

    /** The small island's place in px; null while it isn't known yet. */
    private var edges: IslandLog.Edges? = null
    private var top: Int? = null
    private var height: Int? = null

    /** The last island that was no circle; Honor opens the card out of it, also from the circle. */
    private var lastPill: RectF? = null

    /** The light posted last, which may still wait for its delay. */
    private var waiting: Runnable? = null

    /** Heights in px of the cards seen so far, by island. */
    private val cardHeights = HashMap<String, Float>()

    /** The place of all open cards together, until the first one's height is logged. */
    private var openCards: RectF? = null

    /**
     * The island appeared but its place wasn't logged yet; wait for it until then. Two processes
     * write these lines a millisecond apart, so either may come first.
     */
    private var appearsUntil = 0L

    /** When its light was dealt with; lines logged meanwhile are only read after that. */
    private var appearedAt = 0L

    @JvmStatic
    fun main(args: Array<String>) {
        try {
            configFile = File(args[0])
            logFile = File(args[1])
            Looper.prepareMainLooper()
            context = createContext()
            renderer = IslandLightRenderer(onError = { trace("drawing failed: $it") })
            config = readConfig()
            endOldLogReaders()
            thread(name = "island-log", isDaemon = true) {
                try {
                    follow()
                    trace("log reader ended, helper ends")
                } catch (t: Throwable) {
                    trace("helper failed: $t @ ${t.stackTrace.take(4).joinToString(" < ")}")
                }
                Process.killProcess(Process.myPid())
            }
            trace("helper started")
            Looper.loop()
        } catch (t: Throwable) {
            if (::logFile.isInitialized) trace("helper failed: $t @ ${t.stackTrace.take(4).joinToString(" < ")}")
        }
    }

    /** What an app's start does and a bare app_process lacks, then a context as the shell's package. */
    @SuppressLint("PrivateApi", "BlockedPrivateApi", "DiscouragedPrivateApi")
    private fun createContext(): Context {
        // Newer Android versions only; without it system services can't be reached there
        runCatching {
            val memory = Class.forName("com.android.internal.os.ApplicationSharedMemory")
            memory.getMethod("setInstance", memory).invoke(null, memory.getMethod("create").invoke(null))
        }
        val activityThread = Class.forName("android.app.ActivityThread")
        val instance = activityThread.getMethod("systemMain").invoke(null)
        runCatching {
            activityThread.getDeclaredMethod("initializeMainlineModules").apply { isAccessible = true }.invoke(null)
        }
        val system = activityThread.getMethod("getSystemContext").invoke(instance) as Context
        return system.createPackageContext("com.android.shell", 0)
    }

    /** An ended helper leaves its log reader behind; the bracket keeps pkill from matching itself. */
    private fun endOldLogReaders() {
        runCatching { ProcessBuilder("pkill", "-f", "${IslandCommands.TAG}[:]I").start().waitFor() }
    }

    private fun follow() {
        // An island that is already there: its place may still be in the log
        logcat("-d", "-s", *PLACE_FILTER, *CONTENT_FILTER) { if (!contents.read(it)) readPlace(it, live = false) }
        contents.takeCards()
        // logcat starts with the last line from before, which may be an old event
        val from = SystemClock.uptimeMillis() + 400
        logcat("-T", "1", "-s", *LOG_FILTER) { line ->
            val live = SystemClock.uptimeMillis() >= from
            if (!readContents(line) && !readPlace(line, live) && live) onEvent(line)
        }
    }

    /** Another island may come to the front just after its light was turned on. */
    private fun readContents(line: String): Boolean {
        val front = contents.front
        val color = contents.color(front)
        if (!contents.read(line)) return false
        val changed = contents.front != front || contents.color(front) != color
        if (changed && contents.front != null && SystemClock.uptimeMillis() < litUntil) useIslandColors()
        return true
    }

    private inline fun logcat(vararg options: String, onLine: (String) -> Unit) {
        val process = ProcessBuilder("logcat", "-v", "raw", *options).redirectErrorStream(true).start()
        process.inputStream.bufferedReader().useLines { lines -> for (line in lines) onLine(line) }
    }

    /** True when [line] told something about the island's place; one that isn't [live] is history. */
    private fun readPlace(line: String, live: Boolean): Boolean {
        IslandLog.edges(line)?.let {
            val before = edges
            edges = it
            if (!it.visible) endLight(HIDE_SECONDS)
            if (!isCircle(it)) small()?.let { pill -> lastPill = pill }
            if (live && before != null && before.visible && !isCircle(before) && isCircle(it)) shrink()
            if (it.visible && SystemClock.uptimeMillis() < appearsUntil) appear()
            return true
        }
        IslandLog.top(line)?.let { top = it; return true }
        IslandLog.height(line)?.let { height = it; return true }
        return false
    }

    private fun endLight(seconds: Float) {
        waiting?.let(main::removeCallbacks)
        main.post { renderer.fadeOut(seconds) }
    }

    /** Five minutes untouched, the island turns into a circle. No animation line tells of it. */
    private fun shrink() {
        val circle = small() ?: return
        // Colours first, as the light itself comes later here
        lights = 1
        useIslandColors()
        light(from = circle, to = circle, jump = true, delayMs = SHRINK_MS)
    }

    /** Does nothing while the place is unknown; [readPlace] then calls it again. */
    private fun appear() {
        val island = small() ?: return
        appearsUntil = 0
        light(from = island.hole(), to = island)
        useIslandColors()
        appearedAt = SystemClock.uptimeMillis()
    }

    /** The file can be out of sight for a moment through the shared storage layer. */
    private fun settingsGone(): Boolean {
        repeat(6) {
            if (configFile.exists()) return false
            Thread.sleep(500)
        }
        return true
    }

    private fun onEvent(line: String) {
        // Read at once: the island moves from this moment on
        val now = SystemClock.uptimeMillis()
        if (settingsGone()) {
            // Turned off while Shizuku was away, or the app was removed
            trace("no settings file, helper ends")
            Process.killProcess(Process.myPid())
        }
        when {
            // The island goes away at once below a panel. A closing panel is logged a few
            // milliseconds after the island that appears again, whose light has to stay
            PANELS.any { it in line } -> if (now - appearedAt > PANEL_CLOSES_MS) endLight(PANEL_SECONDS)
            APPEARS in line -> {
                appearsUntil = now + PLACE_WAIT_MS
                appear()
                appearedAt = SystemClock.uptimeMillis()
            }
            // The place is unknown when the helper started after the island appeared
            OPENS in line -> if (edges?.keyguard != true) onOpen(openingFrom() ?: placeholder(), now)
            CLOSES in line -> {
                openCards = null
                small()?.let { main.post { renderer.move(IslandMotion.CLOSE, listOf(it), now) } }
            }
            line.startsWith(IslandCommands.RELOAD) -> config = readConfig()
            line.startsWith(IslandCommands.PREVIEW) -> {
                config = readConfig()
                (small() ?: placeholder()).let { light(from = it.hole(), to = it) }
                useIslandColors()
            }
            else -> IslandCards.topHeight(line)?.let { placeCards(it.toFloat()) }
        }
    }

    /** The island [from] opens since [since] (uptime), into one card for each island there is. */
    private fun onOpen(from: RectF, since: Long) {
        val cards = contents.takeCards().coerceAtLeast(1)
        openCards = null
        light(from, to = from, cards = cards, opening = true, jump = edges?.let(::isCircle) == true)
        // The cards' size is only known a moment later, when the island hardly moved yet
        val expected = expectedCards(from, cards)
        main.post { renderer.move(IslandMotion.OPEN, expected, since) }
        val all = openedCards(from)
        if (all == null) {
            main.post { renderer.fadeOut() }
        } else {
            // With more islands, a single card may also be that of another one
            if (cards == 1 && contents.order.size == 1) cardHeights[islandKey(0)] = all.height()
            val places = split(all, cards)
            main.post { renderer.correctTargets(places) }
            if (cards > 1) openCards = all
        }
        useIslandColors()
    }

    /** The cards have opened and the first one's height is known now. */
    private fun placeCards(first: Float) {
        val all = openCards ?: return
        openCards = null
        cardHeights[islandKey(0)] = first
        // Of two, the second one is known by that as well
        if (lights == 2) cardHeights.remove(islandKey(1))
        val places = split(all, lights)
        if (lights == 2) cardHeights[islandKey(1)] = places[1].height()
        main.post { renderer.correctTargets(places) }
    }

    /** Key of the island at [index], counted from the front. No island known: then it's mostly music. */
    private fun islandKey(index: Int): String =
        contents.order.getOrNull(index) ?: if (index == 0) IslandContents.MEDIA else ""

    /** From the circle, Honor first jumps to the full island and opens the card from there. */
    private fun openingFrom(): RectF? = if (edges?.let(::isCircle) == true) lastPill else small()

    private fun isCircle(e: IslandLog.Edges): Boolean =
        e.visible && e.right - e.left < CIRCLE_MAX_WIDTH * metrics(display()).density

    private fun light(
        from: RectF, to: RectF, cards: Int = 1, opening: Boolean = false, jump: Boolean = false, delayMs: Long = 0,
    ) {
        lights = cards
        litUntil = SystemClock.uptimeMillis() + delayMs + LIGHT_MS
        val display = display()
        val metrics = metrics(display)
        // Honor only shows the island like this in portrait
        if (display.state != Display.STATE_ON || metrics.widthPixels > metrics.heightPixels) return
        val colors = List(cards) { quickColors(islandKey(it)) ?: config.colors }
        val strength = config.strength / 100f
        val room = when {
            !opening -> to.bottom
            cards == 1 -> to.top + CARD_ROOM * metrics.density
            else -> metrics.heightPixels.toFloat()
        }
        val show = Runnable {
            renderer.burst(
                from, to, room, jump, metrics.widthPixels, metrics.heightPixels, metrics.density, colors, strength,
            )
        }
        // A light still to come is out of date now
        waiting?.let(main::removeCallbacks)
        waiting = show
        main.postDelayed(show, delayMs)
    }

    /** What is known at once of the colours of the island [key]. */
    private fun quickColors(key: String): List<Long>? = when {
        !config.fromCover -> null
        key == IslandContents.MEDIA -> foundColors[key]
        else -> contents.color(key)?.let(IslandPalette::fromBrand) ?: foundColors[key]
    }

    /** Reading a cover or an icon takes a moment; the light is already on by then and changes over. */
    private fun useIslandColors() {
        if (!config.fromCover) return
        val colors = List(lights) { index ->
            val key = islandKey(index)
            // An icon stays the same, a cover doesn't
            if (key == IslandContents.MEDIA || quickColors(key) == null) {
                val found = runCatching { if (key == IslandContents.MEDIA) readCoverColors() else readIconColors(key) }
                    .onFailure { trace("island colours: $it") }.getOrNull()
                if (found != null) foundColors[key] = found else foundColors.remove(key)
            }
            quickColors(key) ?: config.colors
        }
        main.post { renderer.setColors(colors) }
    }

    private fun small(): RectF? {
        val e = edges?.takeIf { it.visible && !it.keyguard } ?: return null
        val density = metrics(display()).density
        val y = (top ?: (DEFAULT_TOP * density).toInt()).toFloat()
        val h = (height ?: (DEFAULT_HEIGHT * density).toInt()).toFloat()
        if (isCircle(e)) {
            // Its logged edges include a margin, and it is lower than the full island
            val radius = CIRCLE_SIZE * density / 2f
            val x = (e.left + e.right) / 2f + 1f
            return RectF(x - radius, y + h / 2f - radius, x + radius, y + h / 2f + radius)
        }
        return RectF(e.left.toFloat(), y, e.right.toFloat(), y + h)
    }

    /** Where the island would be, to try the settings while there is none. */
    private fun placeholder(): RectF {
        val metrics = metrics(display())
        val halfWidth = 93.6f * metrics.density
        val center = metrics.widthPixels / 2f
        val y = DEFAULT_TOP * metrics.density
        return RectF(center - halfWidth, y, center + halfWidth, y + DEFAULT_HEIGHT * metrics.density)
    }

    /** The island grows out of the camera hole. */
    private fun RectF.hole(): RectF = RectF(this).apply { inset(width() * 0.3f, height() * 0.1f) }

    private fun cardHeight(key: String): Float? =
        cardHeights[key] ?: if (key == IslandContents.MEDIA) USUAL_CARD_HEIGHT * metrics(display()).density else null

    /** Where the cards will be, as far as it can be told before they are there. */
    private fun expectedCards(small: RectF, cards: Int): List<RectF> {
        val metrics = metrics(display())
        val margin = small.top
        val gap = CARD_GAP * metrics.density
        var top = small.top
        return List(cards) { index ->
            val height = cardHeight(islandKey(index)) ?: (USUAL_CARD_HEIGHT * metrics.density)
            RectF(margin, top, metrics.widthPixels - margin, top + height).also { top = it.bottom + gap }
        }
    }

    /** The places of the single [cards] that take up [all] together. */
    private fun split(all: RectF, cards: Int): List<RectF> {
        val gap = CARD_GAP * metrics(display()).density
        var top = all.top
        return IslandCards.heights(all.height(), gap, List(cards) { cardHeight(islandKey(it)) }).map { height ->
            RectF(all.left, top, all.right, top + height).also { top = it.bottom + gap }
        }
    }

    /**
     * The place of all cards together. Their window gets its touch region with its first layout, a
     * moment after the log line.
     */
    private fun openedCards(small: RectF): RectF? {
        val inset = CARD_GAP * metrics(display()).density
        repeat(8) {
            val dump = ProcessBuilder("dumpsys", "window", "windows").redirectErrorStream(true).start()
            val region = dump.inputStream.bufferedReader().useLines { IslandLog.touchRegion(it, CARD_WINDOW) }
            if (region != null) {
                val card = RectF(region.left.toFloat(), small.top, region.right.toFloat(), region.bottom - inset)
                if (card.height() > small.height()) return card
            }
            Thread.sleep(25)
        }
        trace("the opened card has no touch region")
        return null
    }

    private fun readCoverColors(): List<Long>? {
        val sessions = context.getSystemService(MediaSessionManager::class.java).getActiveSessions(null)
        // Paused music keeps its island. The session used last comes first
        val session = sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: sessions.firstOrNull { it.metadata != null && it.playbackState?.state !in ENDED }
            ?: return foundColors[IslandContents.MEDIA]
        val metadata = session.metadata ?: return null
        val cover = metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: return null
        val readable = if (cover.config == Bitmap.Config.HARDWARE) cover.copy(Bitmap.Config.ARGB_8888, false) else cover
        val little = Bitmap.createScaledBitmap(readable, 64, 64, true)
        val pixels = IntArray(64 * 64)
        little.getPixels(pixels, 0, 64, 0, 0, 64, 64)
        return IslandPalette.fromPixels(pixels)
    }

    /** From the icon of the app the island belongs to; null when that has no colour either. */
    private fun readIconColors(key: String): List<Long>? {
        val icon = context.packageManager.getApplicationIcon(contents.app(key) ?: return null)
        val little = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        icon.setBounds(0, 0, 64, 64)
        icon.draw(Canvas(little))
        val pixels = IntArray(64 * 64)
        little.getPixels(pixels, 0, 64, 0, 0, 64, 64)
        return IslandPalette.strongest(pixels)
    }

    private fun display(): Display =
        context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)

    @Suppress("DEPRECATION")
    private fun metrics(display: Display) = DisplayMetrics().also(display::getRealMetrics)

    private fun readConfig(): IslandLightConfig =
        runCatching { IslandLightConfig.parse(configFile.readText()) }
            .onFailure { trace("settings: $it") }
            .getOrDefault(config)

    private fun trace(message: String) {
        runCatching {
            if (logFile.length() > 64 * 1024) logFile.delete()
            logFile.appendText("${SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT).format(Date())} $message\n")
        }
    }

    private val ENDED = setOf(null, PlaybackState.STATE_NONE, PlaybackState.STATE_STOPPED, PlaybackState.STATE_ERROR)

    private const val PLACE_WAIT_MS = 400L

    /** How long a light is on at most. */
    private const val LIGHT_MS = 2800L
    private const val PANEL_CLOSES_MS = 150L

    /** How fast the light goes out when the island is hidden, and when a panel covers it. */
    private const val HIDE_SECONDS = 0.3f
    private const val PANEL_SECONDS = 0.12f

    /** From the log line until the full island is gone (260 ms) and the circle grows. */
    private const val SHRINK_MS = 350L

    /** dp; the log only tells the island's top and height once it has been opened. */
    private const val DEFAULT_TOP = 7.4f
    private const val DEFAULT_HEIGHT = 38.3f

    /** dp below each card, also below the last one, where the touch region still includes it. */
    private const val CARD_GAP = 9.4f

    /** dp; the circle's logged width is 36, that of a full island 187 and more. */
    private const val CIRCLE_MAX_WIDTH = 60f
    private const val CIRCLE_SIZE = 26.2f

    /** dp; that of the media card. */
    private const val USUAL_CARD_HEIGHT = 201f

    /** dp kept free for an opened card. */
    private const val CARD_ROOM = 420f
}
