package model

enum class LogLevel(val tagChar: Char, val label: String, val priority: Int) {
    VERBOSE('V', "V", 0),
    DEBUG('D', "D", 1),
    INFO('I', "I", 2),
    WARN('W', "W", 3),
    ERROR('E', "E", 4),
    ASSERT('F', "F", 5);

    companion object {
        fun fromChar(ch: Char): LogLevel = when (ch.uppercaseChar()) {
            'V' -> VERBOSE
            'D' -> DEBUG
            'I' -> INFO
            'W' -> WARN
            'E' -> ERROR
            'F', 'A' -> ASSERT
            else -> INFO
        }
    }
}

data class LogcatEntry(
    val id: Long,
    val timestamp: String,
    val pid: String,
    val tid: String,
    val level: LogLevel,
    val tag: String,
    val message: String,
    val rawLine: String
)

object LogcatParser {
    // Format: MM-DD HH:MM:SS.mmm  PID  TID L Tag: Message
    private val THREADTIME_REGEX =
        Regex("""^(\d{2}-\d{2}\s+\d{2}:\d{2}:\d{2}\.\d{3})\s+(\d+)\s+(\d+)\s+([VDIWEFA])\s+(.*?):\s?(.*)$""")

    fun parseLine(id: Long, rawLine: String): LogcatEntry {
        val match = THREADTIME_REGEX.matchEntire(rawLine)
        return if (match != null) {
            LogcatEntry(
                id = id,
                timestamp = match.groupValues[1],
                pid = match.groupValues[2],
                tid = match.groupValues[3],
                level = LogLevel.fromChar(match.groupValues[4].firstOrNull() ?: 'I'),
                tag = match.groupValues[5].trim(),
                message = match.groupValues[6],
                rawLine = rawLine
            )
        } else {
            LogcatEntry(
                id = id,
                timestamp = "",
                pid = "",
                tid = "",
                level = LogLevel.INFO,
                tag = "",
                message = rawLine,
                rawLine = rawLine
            )
        }
    }
}
