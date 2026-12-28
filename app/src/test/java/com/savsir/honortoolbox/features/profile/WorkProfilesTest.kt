package com.savsir.honortoolbox.features.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WorkProfilesTest {

    @Test
    fun `finds the managed profile next to the owner`() {
        val out = "Users:\n\tUserInfo{0:Owner:4c13} running\n\tUserInfo{10:Container:1030} running"
        assertEquals(Triple(10, "Container", true), WorkProfiles.parseProfile(out))
    }

    @Test
    fun `reads a stopped profile whose name has a colon`() {
        assertEquals(Triple(11, "Work: A", false), WorkProfiles.parseProfile("\tUserInfo{11:Work: A:1030}"))
    }

    @Test
    fun `ignores full users`() {
        val out = "Users:\n\tUserInfo{0:Owner:4c13} running\n\tUserInfo{100:Parallel Space:410}"
        assertNull(WorkProfiles.parseProfile(out))
    }

    @Test
    fun `reads packages and their installers`() {
        val out = "package:com.a  installer=com.android.vending\npackage:com.b  installer=null"
        assertEquals(mapOf("com.a" to "com.android.vending", "com.b" to null), WorkProfiles.parsePackages(out))
    }

    @Test
    fun `reads the new user id`() {
        assertEquals(12, WorkProfiles.parseCreatedId("Success: created user id 12"))
        assertNull(WorkProfiles.parseCreatedId("Error: couldn't create User."))
    }
}
