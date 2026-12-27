package com.savsir.honortoolbox.features.china

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HdIconTest {

    private val volte = "carrier_volte_hd_icon_flag"
    private val vowifi = "carrier_vowifi_hd_icon_flag"

    /** As printed by a BKQ-N49 with one SIM (Türk Telekom). */
    private fun dump(overrides: String, su: String = "su = yes\n", rule: String = "0", flags: Boolean = true) = su + """
        rule = $rule
          Logical SIM slot 0: subId=1
        Phone Id = 0
            mConfigFromDefaultApp : 
        ${if (flags) "            $volte = 00100001\n                    $vowifi = 00100001" else ""}
            mConfigFromCarrierApp : null 
        $overrides
        Phone Id = 1
            mConfigFromDefaultApp : null 
            mPersistentOverrideConfigs : null 
            mOverrideConfigs : null 
    """.trimIndent()

    private val hiddenOverride = "mPersistentOverrideConfigs : \n$volte = 00000001\n$vowifi = 00000001\nmOverrideConfigs : null "

    @Test
    fun `reads the carrier's flags`() {
        val state = HdIcon.parse(dump("mOverrideConfigs : null "))
        assertTrue(state.hasRoot)
        assertEquals(1, state.sims.single().subId)
        assertEquals(mapOf(volte to "00100001", vowifi to "00100001"), state.sims.single().original)
        assertFalse(state.hidden)
    }

    @Test
    fun `an override hides the icon and keeps the original`() {
        val state = HdIcon.parse(dump(hiddenOverride, su = ""))
        assertFalse(state.hasRoot)
        assertTrue(state.hidden)
        assertEquals("00100001", state.sims.single().original[volte])
    }

    @Test
    fun `without flags the system rule decides`() {
        assertTrue(HdIcon.parse(dump("", rule = "0", flags = false)).sims.isEmpty())
        assertEquals(
            mapOf(volte to "10101010"),
            HdIcon.parse(dump("", rule = "2", flags = false)).sims.single().original,
        )
    }

    @Test
    fun `hiding changes only the status bar digits`() {
        assertEquals("11001111", HdIcon.hide("11111111"))
        assertFalse(HdIcon.showsIcon(HdIcon.hide("00100001")))
    }
}
