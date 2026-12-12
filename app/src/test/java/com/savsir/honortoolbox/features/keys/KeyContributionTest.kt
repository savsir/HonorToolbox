package com.savsir.honortoolbox.features.keys

import com.savsir.honortoolbox.core.SettingRef
import com.savsir.honortoolbox.core.SettingsTable
import com.savsir.honortoolbox.data.Confidence
import com.savsir.honortoolbox.data.KeyCategory
import com.savsir.honortoolbox.data.Tweak
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URLDecoder

class KeyContributionTest {

    private fun tweak(n: Int, description: String = "") = Tweak.Setting(
        id = "user.secure.key_$n", title = "Key $n & more", description = description,
        category = KeyCategory.OTHER, confidence = Confidence.USER, devices = emptyList(), recommended = null,
        ref = SettingRef(SettingsTable.SECURE, "key_$n"), onValue = "1", offValue = "0",
    )

    private fun query(url: String): Map<String, String> =
        url.substringAfter('?').split('&').associate {
            val (k, v) = it.split('=', limit = 2)
            k to URLDecoder.decode(v, "UTF-8")
        }

    @Test
    fun `one key gives an issue with its JSON and the phone`() {
        val link = KeyContribution.issueLink("savsir/HonorToolbox", listOf(tweak(1)), listOf("Phone: Honor BKQ-N49"), "1.2.0")
        assertTrue(link.includesData)
        assertTrue(link.url.startsWith("https://github.com/savsir/HonorToolbox/issues/new?"))
        // Spaces are %20 and & inside the title is escaped, so the query stays two parameters
        assertFalse(link.url.contains('+'))
        val q = query(link.url)
        assertEquals(setOf("title", "body"), q.keys)
        assertEquals("New key: Key 1 & more", q["title"])
        val body = q.getValue("body")
        assertTrue(body.contains("- Phone: Honor BKQ-N49"))
        assertTrue(body.contains("Honor Toolbox 1.2.0"))
        assertTrue(body.contains("\"key_1\""))
    }

    @Test
    fun `several keys are counted in the title`() {
        val q = query(KeyContribution.issueLink("o/r", listOf(tweak(1), tweak(2)), emptyList(), "1").url)
        assertEquals("New keys: 2 settings", q["title"])
    }

    @Test
    fun `too many keys fall back to asking for the file`() {
        val many = (1..200).map { tweak(it, description = "x".repeat(50)) }
        val link = KeyContribution.issueLink("o/r", many, emptyList(), "1")
        assertFalse(link.includesData)
        assertTrue(link.url.length < 8_000)
        assertTrue(query(link.url).getValue("body").contains("attach the file"))
    }
}
