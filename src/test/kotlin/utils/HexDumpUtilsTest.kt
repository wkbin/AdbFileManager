package utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HexDumpUtilsTest {
    @Test
    fun `formats 16-byte rows with offset, padded hex, and printable ascii`() {
        val sample = byteArrayOf(
            0x7F, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte(), 0x00, 0x01, 0x02, 0x03,
            'A'.code.toByte(), 'D'.code.toByte(), 'B'.code.toByte(), '\n'.code.toByte(), 0x7E
        )
        val lines = HexDumpUtils.formatLines(sample)
        assertEquals(1, lines.size)
        val line = lines.single()
        assertEquals("00000000", line.offsetHex)
        assertEquals("7F 45 4C 46 00 01 02 03  41 44 42 0A 7E", line.hexBytes)
        assertEquals(".ELF....ADB.~", line.asciiText)

        val plain = HexDumpUtils.formatPlainText(sample)
        assertTrue(plain.contains("00000000"))
        assertTrue(plain.contains("|.ELF....ADB.~|"))
    }

    @Test
    fun `splits multi-line byte array cleanly`() {
        val bytes = ByteArray(20) { it.toByte() }
        val lines = HexDumpUtils.formatLines(bytes)
        assertEquals(2, lines.size)
        assertEquals("00000000", lines[0].offsetHex)
        assertEquals("00000010", lines[1].offsetHex)
    }
}
