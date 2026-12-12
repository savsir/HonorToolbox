package com.savsir.honortoolbox.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandLogTest {

    private val entries = listOf(
        LoggedCommand("settings get global x", ShellResult(0, "1", ""), 2_000L),
        LoggedCommand("pm disable-user --user 0 'a.b'", ShellResult(1, "", "Error: \"quoted\"\nline 2"), 1_000L),
    )

    @Test
    fun `log survives the file round trip`() {
        assertEquals(entries, CommandLog.parse(CommandLog.toJson(entries)))
    }

    @Test
    fun `entries without a command are skipped`() {
        val text = """[{"command":"","exit":0},{"command":"id","exit":0,"stdout":"uid=2000","stderr":"","time":5},"junk"]"""
        assertEquals(listOf(LoggedCommand("id", ShellResult(0, "uid=2000", ""), 5L)), CommandLog.parse(text))
    }

    @Test
    fun `report lists the header, then commands oldest first`() {
        val text = CommandLog.report(listOf("Phone: Honor BKQ-N49"), entries)
        assertTrue(text.contains("Phone: Honor BKQ-N49\nCommands: 2\n"))
        val first = text.indexOf("$ pm disable-user")
        val second = text.indexOf("$ settings get global x")
        assertTrue(first in 0 until second)
        assertTrue(text.contains("exit 1\n$ pm disable-user --user 0 'a.b'\nError: \"quoted\"\nline 2\n"))
    }
}
