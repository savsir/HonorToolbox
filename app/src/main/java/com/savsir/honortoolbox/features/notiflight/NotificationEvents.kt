package com.savsir.honortoolbox.features.notiflight

import java.net.URLDecoder
import java.net.URLEncoder

/** A notification an app has just posted or updated, from Android's event log. It holds no text. */
internal data class PostedNotification(
    val packageName: String,
    /** The notification's key up to and without the uid, which may be another app's here. */
    val keyPrefix: String,
    val isUpdate: Boolean,
    val flags: Set<Flag>,
    /** The colour the app gave it, 0xRRGGBB; 0 for none. */
    val color: Long,
) {
    enum class Flag(val bit: Int) { ONGOING_EVENT(0x2), ONLY_ALERT_ONCE(0x8), FOREGROUND_SERVICE(0x40), GROUP_SUMMARY(0x200) }

    /** Progress and playback update themselves all the time; a new message in a chat is an update, too. */
    val isNews: Boolean get() = !isUpdate || flags.isEmpty()

    companion object {
        const val EVENT = "notification_enqueue"

        // [uid,pid,package,id,tag,user,Notification(… flags=A|B …) …,status,app_provided]
        private val LINE = Regex("""^\[-?\d+,-?\d+,([^,]+),(-?\d+),(.*?),(-?\d+),Notification\(""", RegexOption.DOT_MATCHES_ALL)
        private val FLAGS = Regex("""\bflags=(\S+)""")

        private val COLOR = Regex("""\bcolor=0x([0-9a-fA-F]+)""")

        /** Older versions of Android end the line with the status. */
        private val STATUS = Regex(""",(\d+)(?:,\d+)?\]\s*$""")

        private val START = Regex("""^\[-?\d+,-?\d+,[^,]+,-?\d+,""")

        fun starts(line: String): Boolean = START.containsMatchIn(line)

        fun ends(line: String): Boolean = STATUS.containsMatchIn(line)

        /** [line] is as `logcat -v raw` prints the event; null when it is something else. */
        fun parse(line: String): PostedNotification? {
            val match = LINE.find(line) ?: return null
            val (packageName, id, tag, user) = match.destructured
            // 0 is a new one, 1 an update, anything else is not shown
            val status = STATUS.find(line)?.groupValues?.get(1)?.toInt() ?: return null
            if (status > 1) return null
            val written = FLAGS.find(line, match.range.last)?.groupValues?.get(1)?.trimEnd(')').orEmpty()
            val bits = if (written.startsWith("0x")) written.drop(2).toLongOrNull(16) ?: 0L else null
            val names = written.split('|')
            return PostedNotification(
                packageName = packageName,
                keyPrefix = "$user|$packageName|$id|${if (tag == "NULL") "null" else tag}|",
                isUpdate = status == 1,
                flags = Flag.entries.filterTo(mutableSetOf()) {
                    if (bits != null) bits and it.bit.toLong() != 0L else it.name in names
                },
                color = (COLOR.find(line, match.range.last)?.groupValues?.get(1)?.toLongOrNull(16) ?: 0L) and 0xFFFFFFL,
            )
        }
    }
}

/**
 * Puts events back together that logcat prints on several lines, because a tag may have line breaks:
 * WhatsApp's tags of single chats end with one.
 */
internal class EventLines {

    private val parts = mutableListOf<String>()

    /** The whole event once [line] ends it, any other line as it is, or null while more is to come. */
    fun add(line: String): String? {
        when {
            PostedNotification.starts(line) -> parts.clear()
            parts.isEmpty() -> return line
            // The rest of an event that was cut off never comes
            line.startsWith(NotificationLightCommands.PREFIX) || parts.size == MAX_LINES -> {
                parts.clear()
                return line
            }
        }
        parts += line
        if (!PostedNotification.ends(line)) return null
        return parts.joinToString("\n").also { parts.clear() }
    }

    private companion object {
        const val MAX_LINES = 8
    }
}

/**
 * The notification's category and importance, from `dumpsys notification --proto`. MagicOS hides the
 * category in the event log and in the readable dump, but not there. Field numbers are those of
 * AOSP's NotificationServiceDumpProto and NotificationRecordProto.
 */
internal data class NotificationRecord(val key: String, val channelId: String, val importance: Int) {

    companion object {
        /** The record of [keyPrefix]; one still waiting to be shown goes before its older version. */
        fun find(dump: ByteArray, keyPrefix: String): NotificationRecord? {
            var found: NotificationRecord? = null
            ProtoReader(dump).forEachField { field, _, record ->
                if (field != 1 || record == null) return@forEachField
                var key = ""
                var state = 0L
                var channel = ""
                var importance = 0L
                record.forEachField { inner, number, bytes ->
                    when (inner) {
                        1 -> key = bytes?.text().orEmpty()
                        2 -> state = number
                        4 -> channel = bytes?.text().orEmpty()
                        // sint32
                        10 -> importance = (number ushr 1) xor -(number and 1)
                    }
                }
                if (key.startsWith(keyPrefix) && (found == null || state == 0L)) {
                    found = NotificationRecord(key, channel, importance.toInt())
                }
            }
            return found
        }
    }
}

/** Just enough of protobuf's wire format to walk through a message. */
internal class ProtoReader(private val data: ByteArray, private var at: Int = 0, private val end: Int = data.size) {

    fun text(): String = String(data, at, end - at, Charsets.UTF_8)

    /** Calls [onField] with the field's number and either its value or, with a length, its content. */
    fun forEachField(onField: (field: Int, number: Long, content: ProtoReader?) -> Unit) {
        while (at < end) {
            val tag = varint()
            val field = (tag ushr 3).toInt()
            when (val type = (tag and 7).toInt()) {
                0 -> onField(field, varint(), null)
                1 -> skip(8)
                2 -> {
                    val length = varint()
                    require(length in 0..(end - at).toLong()) { "field $field is cut off" }
                    val from = at
                    at += length.toInt()
                    onField(field, 0, ProtoReader(data, from, at))
                }
                5 -> skip(4)
                else -> error("wire type $type")
            }
        }
    }

    private fun skip(bytes: Int) {
        require(end - at >= bytes) { "message is cut off" }
        at += bytes
    }

    private fun varint(): Long {
        var value = 0L
        var shift = 0
        while (true) {
            require(at < end && shift < 64) { "bad number" }
            val byte = data[at++].toInt()
            value = value or ((byte and 0x7F).toLong() shl shift)
            if (byte and 0x80 == 0) return value
            shift += 7
        }
    }
}

/**
 * The apps and categories to light up for: channel ids by package. No ids mean every category that
 * makes a sound ([SOUNDING] and up), also ones the app adds later.
 */
internal object LightApps {

    /** NotificationManager.IMPORTANCE_DEFAULT */
    const val SOUNDING = 3

    fun wants(channels: Set<String>, record: NotificationRecord): Boolean = when {
        record.importance <= 0 -> false
        channels.isEmpty() -> record.importance >= SOUNDING
        else -> record.channelId in channels
    }

    fun format(apps: Map<String, Set<String>>): String = apps.entries.joinToString("") { (pkg, channels) ->
        "$PREFIX$pkg=${channels.joinToString(",") { URLEncoder.encode(it, "UTF-8") }}\n"
    }

    fun parse(text: String): Map<String, Set<String>> = text.lines().filter { it.startsWith(PREFIX) && '=' in it }
        .associate { line ->
            line.substringBefore('=').removePrefix(PREFIX) to line.substringAfter('=').trim().split(',')
                .filter { it.isNotEmpty() }.mapTo(linkedSetOf()) { URLDecoder.decode(it, "UTF-8") }
        }

    private const val PREFIX = "app."
}

/** Lines the app writes with the shell's `log` command for [NotificationLightMain]. */
internal object NotificationLightCommands {
    const val TAG = "HtbNotifLight"
    const val PREFIX = "notification-light:"

    /** The settings file changed. */
    const val RELOAD = "${PREFIX}reload"

    /** Show the light once. */
    const val PREVIEW = "${PREFIX}preview"
}

/** The settings file between the app and [NotificationLightMain]. */
internal data class NotificationLightConfig(
    /** Around the front camera; otherwise along the screen's edges. */
    val camera: Boolean = true,
    val cameraEffect: CameraEffect = CameraEffect.WAVE,
    /** Also for [camera] while the screen is turned. */
    val edgeEffect: EdgeEffect = EdgeEffect.FLOW,
    /** Null to take what the phone says. */
    val corners: CornerRadii? = null,
    /** Percent. */
    val strength: Int = 100,
    /** From the first glimpse until it is out again. */
    val seconds: Float = 4f,
    /** Stay dark while do not disturb is on. */
    val quiet: Boolean = true,
    /** Also on the always-on display. */
    val aod: Boolean = false,
    /** Also while the screen is fully off. */
    val screenOff: Boolean = false,
    /** Take the colour the app is known by. */
    val fromApp: Boolean = true,
    /** 0xFFRRGGBB; also for apps without a colour. */
    val colors: List<Long> = listOf(0xFF4C8DFFL),
    val apps: Map<String, Set<String>> = emptyMap(),
) {
    fun format(): String = "camera=$camera\ncamera_effect=${cameraEffect.name}\nedge_effect=${edgeEffect.name}\n" +
        corners?.let { "corner_top=${it.top}\ncorner_bottom=${it.bottom}\n" }.orEmpty() +
        "strength=$strength\nseconds=$seconds\nquiet=$quiet\naod=$aod\nscreen_off=$screenOff\napp_color=$fromApp\n" +
        "colors=${colors.joinToString(",") { it.toString(16) }}\n" + LightApps.format(apps)

    companion object {
        fun parse(text: String): NotificationLightConfig {
            val values = text.lines().filter { '=' in it }
                .associate { it.substringBefore('=').trim() to it.substringAfter('=').trim() }
            val default = NotificationLightConfig()
            return NotificationLightConfig(
                camera = values["camera"]?.toBoolean() ?: default.camera,
                cameraEffect = CameraEffect.of(values["camera_effect"]),
                edgeEffect = EdgeEffect.of(values["edge_effect"]),
                corners = values["corner_top"]?.toIntOrNull()?.let { top ->
                    values["corner_bottom"]?.toIntOrNull()?.let { bottom -> CornerRadii(top, bottom) }
                },
                strength = values["strength"]?.toIntOrNull() ?: default.strength,
                seconds = values["seconds"]?.toFloatOrNull() ?: default.seconds,
                quiet = values["quiet"]?.toBoolean() ?: default.quiet,
                aod = values["aod"]?.toBoolean() ?: default.aod,
                screenOff = values["screen_off"]?.toBoolean() ?: default.screenOff,
                fromApp = values["app_color"]?.toBoolean() ?: default.fromApp,
                colors = values["colors"]?.split(',')?.mapNotNull { it.toLongOrNull(16) }
                    ?.takeIf { it.isNotEmpty() } ?: default.colors,
                apps = LightApps.parse(text),
            )
        }
    }
}
