package com.savsir.honortoolbox.features.notiflight

import com.savsir.honortoolbox.features.notiflight.PostedNotification.Flag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

/** The event and dump lines have the form a BKQ-N49 with MagicOS 11 writes. */
class NotificationEventsTest {

    private fun event(tag: String = "NULL", flags: String = "AUTO_CANCEL", end: String = "N = 3,0,1]") =
        "[10345,30156,com.example.chat,21,$tag,0,Notification(channel=*** shortcut=null contentView=null vibrate=null " +
            "sound=null tick defaults=0 flags=$flags color=0xff121212 vis=PUBLIC) contentViewSize = 0 bigContentViewSize = 0 $end"

    @Test
    fun `a new notification`() {
        val posted = PostedNotification.parse(event())!!
        assertEquals("com.example.chat", posted.packageName)
        assertEquals("0|com.example.chat|21|null|", posted.keyPrefix)
        assertFalse(posted.isUpdate)
        assertTrue(posted.isNews)
        assertEquals(0x121212L, posted.color)
    }

    @Test
    fun `a tag may have commas`() {
        assertEquals("0|com.example.chat|21|a,1,b|", PostedNotification.parse(event(tag = "a,1,b"))!!.keyPrefix)
    }

    @Test
    fun `an event broken up by its tag, as WhatsApp's are`() {
        val lines = EventLines()
        assertNull(lines.add("[10279,17955,com.whatsapp,1,1g7051tR/wzQ="))
        val whole = lines.add(
            ",0,Notification(channel=*** shortcut=1@lid defaults=0 flags=0 color=0xff21c063 groupKey=group_key_messages " +
                "vis=PRIVATE publicVersion=Notification(channel=*** defaults=0 flags=0 color=0xff21c063 vis=PRIVATE)) " +
                "contentViewSize = 0 bigContentViewSize = 0 N = 6,1,1]",
        )!!
        val posted = PostedNotification.parse(whole)!!
        assertEquals("0|com.whatsapp|1|1g7051tR/wzQ=\n|", posted.keyPrefix)
        assertEquals(0x21c063L, posted.color)
        assertTrue(posted.isUpdate)
        assertTrue(posted.isNews)
    }

    @Test
    fun `whole events and other lines pass through`() {
        val lines = EventLines()
        assertEquals(event(), lines.add(event()))
        assertEquals("other", lines.add("other"))
        // Cut off, and never continued
        assertNull(lines.add("[10279,17955,com.whatsapp,1,abc"))
        assertEquals(NotificationLightCommands.RELOAD, lines.add(NotificationLightCommands.RELOAD))
        assertNull(lines.add("[10279,17955,com.whatsapp,1,abc"))
        assertEquals(event(), lines.add(event()))
    }

    @Test
    fun `an update is news unless it only shows progress`() {
        assertTrue(PostedNotification.parse(event(end = "N = 3,1,1]"))!!.isNews)
        val playing = PostedNotification.parse(event(flags = "ONLY_ALERT_ONCE|NO_CLEAR|FOREGROUND_SERVICE", end = "N = 3,1,1]"))!!
        assertEquals(setOf(Flag.ONLY_ALERT_ONCE, Flag.FOREGROUND_SERVICE), playing.flags)
        assertFalse(playing.isNews)
    }

    @Test
    fun `the event of older Android versions`() {
        val posted = PostedNotification.parse(
            "[10345,30156,com.example.chat,21,NULL,0,Notification(channel=chat flags=0x208 color=0x00000000 vis=PRIVATE),1]",
        )!!
        assertTrue(posted.isUpdate)
        assertEquals(setOf(Flag.ONLY_ALERT_ONCE, Flag.GROUP_SUMMARY), posted.flags)
    }

    @Test
    fun `ignored notifications and other lines`() {
        assertNull(PostedNotification.parse(event(end = "N = 3,2,1]")))
        assertNull(PostedNotification.parse(NotificationLightCommands.RELOAD))
    }

    @Test
    fun `the category comes from the record that is being posted`() {
        val dump = message {
            bytes(1, record("0|com.example.chat|21|null|10345", state = 1, channel = "old", importance = 4))
            bytes(1, record("0|com.example.chat|212|null|10345", state = 0, channel = "other", importance = 4))
            bytes(1, record("0|com.example.chat|21|null|10345", state = 0, channel = "message", importance = 3))
            bytes(8, byteArrayOf(1, 2, 3))
        }
        assertEquals(
            NotificationRecord("0|com.example.chat|21|null|10345", "message", 3),
            NotificationRecord.find(dump, "0|com.example.chat|21|null|"),
        )
        assertNull(NotificationRecord.find(dump, "0|com.example.chat|2|null|"))
    }

    @Test
    fun `chosen categories`() {
        fun record(channel: String, importance: Int) = NotificationRecord("", channel, importance)
        assertTrue(LightApps.wants(emptySet(), record("a", 3)))
        assertFalse(LightApps.wants(emptySet(), record("a", 2)))
        assertTrue(LightApps.wants(setOf("a"), record("a", 2)))
        assertFalse(LightApps.wants(setOf("a"), record("b", 4)))
        assertFalse(LightApps.wants(setOf("a"), record("a", 0)))
    }

    @Test
    fun `settings survive the file`() {
        val config = NotificationLightConfig(
            camera = false, cameraEffect = CameraEffect.ORBIT, edgeEffect = EdgeEffect.ECHO,
            corners = CornerRadii(top = 144, bottom = 149), strength = 80, seconds = 0.5f, quiet = false,
            aod = true, screenOff = true,
            fromApp = false,
            colors = listOf(0xFF112233L, 0xFF445566L),
            apps = mapOf("com.example.all" to emptySet(), "com.example.chat" to setOf("a,b=c", "ışık 1@x\n")),
        )
        assertEquals(config, NotificationLightConfig.parse(config.format()))
    }

    @Test
    fun `categories from the dump`() {
        val rest = "mBypassDnd=false, mSound=null, mDeleted"
        val apps = NotificationChannels.parse(
            sequenceOf(
                "      effectiveNotificationChannel=NotificationChannel{mId='***', mDescription=, mImportance=2, $rest=false,",
                "      AppSettings: com.example.chat (10279) importance=DEFAULT userSet=true",
                "        NotificationChannel{mId='chat', mName=Mesaj, özel, mDescription=, mImportance=4, $rest=false, mGroup='***'}",
                "        NotificationChannel{mId='gone', mName=Eski, mDescription=, mImportance=4, $rest=true, mGroup='***'}",
                "        NotificationChannel{mId='lines', mName=Yedek, mDescription=one",
                "two, mImportance=0, $rest=false, mGroup='***'}",
                "      AppSettings: com.example.none (10280)",
                "      AppSettings: com.example.chat (1010279)",
                "        NotificationChannel{mId='chat', mName=Mesaj, mDescription=, mImportance=2, $rest=false, mGroup='***'}",
            ),
        )
        assertEquals(
            mapOf("com.example.chat" to listOf(AppChannel("chat", "Mesaj, özel", 4), AppChannel("lines", "Yedek", 0))),
            apps,
        )
    }

    private class Message {
        val out = ByteArrayOutputStream()
        fun varint(value: Long) {
            var left = value
            while (left >= 0x80) {
                out.write((left and 0x7F or 0x80).toInt())
                left = left ushr 7
            }
            out.write(left.toInt())
        }
        fun number(field: Int, value: Long) { varint(field * 8L); varint(value) }
        fun bytes(field: Int, value: ByteArray) { varint(field * 8L + 2); varint(value.size.toLong()); out.write(value, 0, value.size) }
    }

    private fun message(fill: Message.() -> Unit): ByteArray = Message().apply(fill).out.toByteArray()

    /** Android leaves out a state of 0; the importance is a sint32. */
    private fun record(key: String, state: Long, channel: String, importance: Long) = message {
        bytes(1, key.toByteArray())
        if (state != 0L) number(2, state)
        bytes(4, channel.toByteArray())
        number(10, importance * 2)
    }
}
