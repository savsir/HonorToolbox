package com.savsir.honortoolbox.features.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdaterShaTest {

    private val hash = "3f786850e387550fdab836ed7e6dc881de23001b0f3a0a2a0d9a1f3c2e4b5a6c"

    @Test
    fun `asset digest gives the sha256 only`() {
        assertEquals(hash, Updater.shaFromDigest("sha256:$hash"))
        assertEquals(hash, Updater.shaFromDigest("SHA256:${hash.uppercase()}"))
        assertNull(Updater.shaFromDigest("sha512:$hash"))
        assertNull(Updater.shaFromDigest("sha256:1234"))
        assertNull(Updater.shaFromDigest(""))
        assertNull(Updater.shaFromDigest(null))
    }

    @Test
    fun `sha256 file in sha256sum format or bare`() {
        assertEquals(hash, Updater.shaFromFile("$hash  HonorToolbox-1.2.0.apk\n"))
        assertEquals(hash, Updater.shaFromFile(hash.uppercase()))
        // A longer hex run is not a SHA-256
        assertNull(Updater.shaFromFile(hash + "ab"))
        assertNull(Updater.shaFromFile("nothing here"))
    }

    @Test
    fun `release notes line`() {
        assertEquals(hash, Updater.shaFromNotes("Fixes.\n\nSHA-256: `$hash`"))
        assertEquals(hash, Updater.shaFromNotes("sha256 $hash"))
        assertNull(Updater.shaFromNotes("md5: $hash"))
    }

    @Test
    fun `version comparison`() {
        assertTrue(Updater.isNewer("v1.2.0", "1.1.9"))
        assertTrue(Updater.isNewer("1.10.0", "1.9.0"))
        assertTrue(Updater.isNewer("1.2.1", "1.2"))
        assertFalse(Updater.isNewer("1.2.0", "1.2.0"))
        assertFalse(Updater.isNewer("v1.2", "1.2.0"))
        assertFalse(Updater.isNewer("1.1.0", "1.2.0"))
    }
}
