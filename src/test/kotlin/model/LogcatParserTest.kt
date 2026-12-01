package model

import kotlin.test.Test
import kotlin.test.assertEquals

class LogcatParserTest {
    @Test
    fun `parses threadtime logcat line`() {
        val line = "12-01 11:30:45.123  1234  5678 E ActivityManager: Crash detected in app"
        val entry = LogcatParser.parseLine(1L, line)

        assertEquals("12-01 11:30:45.123", entry.timestamp)
        assertEquals("1234", entry.pid)
        assertEquals("5678", entry.tid)
        assertEquals(LogLevel.ERROR, entry.level)
        assertEquals("ActivityManager", entry.tag)
        assertEquals("Crash detected in app", entry.message)
    }

    @Test
    fun `falls back cleanly for header line`() {
        val header = "--------- beginning of main"
        val entry = LogcatParser.parseLine(2L, header)

        assertEquals(LogLevel.INFO, entry.level)
        assertEquals(header, entry.message)
        assertEquals("", entry.tag)
    }
}
