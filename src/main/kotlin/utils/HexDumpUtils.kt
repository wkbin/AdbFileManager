package utils

data class HexDumpLine(
    val offsetHex: String,
    val hexBytes: String,
    val asciiText: String
)

/**
 * Formats byte buffers into standard 16-byte-per-row hexadecimal + ASCII inspection lines.
 */
object HexDumpUtils {
    private const val BYTES_PER_LINE = 16

    fun formatLines(bytes: ByteArray, baseOffset: Long = 0L): List<HexDumpLine> {
        if (bytes.isEmpty()) return emptyList()
        val lines = ArrayList<HexDumpLine>((bytes.size + BYTES_PER_LINE - 1) / BYTES_PER_LINE)
        var index = 0
        while (index < bytes.size) {
            val end = minOf(index + BYTES_PER_LINE, bytes.size)
            val offsetHex = "%08X".format(baseOffset + index)
            val hexBuilder = StringBuilder(BYTES_PER_LINE * 3 + 1)
            val asciiBuilder = StringBuilder(BYTES_PER_LINE)
            for (pos in index until index + BYTES_PER_LINE) {
                if (pos == index + 8) hexBuilder.append(' ')
                if (pos < end) {
                    val b = bytes[pos].toInt() and 0xFF
                    hexBuilder.append("%02X ".format(b))
                    asciiBuilder.append(if (b in 0x20..0x7E) b.toChar() else '.')
                } else {
                    hexBuilder.append("   ")
                }
            }
            lines += HexDumpLine(
                offsetHex = offsetHex,
                hexBytes = hexBuilder.toString().trimEnd(),
                asciiText = asciiBuilder.toString()
            )
            index += BYTES_PER_LINE
        }
        return lines
    }

    fun formatPlainText(bytes: ByteArray, baseOffset: Long = 0L): String =
        formatLines(bytes, baseOffset).joinToString("\n") { line ->
            "${line.offsetHex}  ${line.hexBytes.padEnd(49, ' ')}  |${line.asciiText}|"
        }
}
