package view.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString

internal class TerminalOutputRenderer(
    private val textColor: Color,
    private val darkTheme: Boolean
) {
    private data class Line(val start: Long, val end: Long, val styled: AnnotatedString)

    private val lines = ArrayDeque<Line>()
    private var parser = AnsiTextParser.Stream(textColor, darkTheme)
    private var parsedThrough = 0L
    private var previousOffset = 0L
    private var previousGeneration = -1L

    fun render(output: String, offset: Long, generation: Long): AnnotatedString {
        while (lines.firstOrNull()?.let { it.end <= offset } == true) lines.removeFirst()
        if (offset < previousOffset || offset > parsedThrough || parsedThrough > offset + output.length ||
            lines.firstOrNull()?.let { it.start < offset } == true || previousGeneration != generation
        ) {
            lines.clear()
            parser = AnsiTextParser.Stream(textColor, darkTheme)
            parsedThrough = offset
        }
        previousOffset = offset
        previousGeneration = generation

        var index = (parsedThrough - offset).toInt()
        while (index < output.length) {
            val newline = output.indexOf('\n', index)
            if (newline < 0) break
            val end = newline + 1
            lines.addLast(Line(offset + index, offset + end, parser.parse(output.substring(index, end))))
            index = end
        }
        parsedThrough = offset + index
        return buildAnnotatedString {
            for (line in lines) append(line.styled)
            if (index < output.length) append(parser.preview(output.substring(index)))
        }
    }
}
