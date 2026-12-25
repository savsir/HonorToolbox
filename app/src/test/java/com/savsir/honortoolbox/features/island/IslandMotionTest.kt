package com.savsir.honortoolbox.features.island

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandMotionTest {

    @Test
    fun `starts at the old and ends at the new size`() {
        for (motion in IslandMotion.entries) {
            for (at in listOf(motion::widthAt, motion::heightAt)) {
                assertEquals(0f, at(-1f), 0f)
                assertEquals(0f, at(0f), 0f)
                assertEquals(1f, at(motion.duration), 0f)
                assertEquals(1f, at(60f), 0f)
            }
        }
    }

    @Test
    fun `opening gets narrower first and is long before it is wide`() {
        assertTrue(IslandMotion.OPEN.widthAt(0.15f) < 0f)
        assertTrue(IslandMotion.OPEN.heightAt(0.15f) > 0.3f)
    }

    @Test
    fun `values between two steps are interpolated`() {
        assertEquals(0.1225f, IslandMotion.CLOSE.widthAt(0.0125f), 0.001f)
    }
}
