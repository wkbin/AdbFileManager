package utils

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CodeFormatterTest {
    @Test
    fun `formats json and xml cleanly`() {
        assertTrue(CodeFormatter.canFormat("config.json"))
        assertTrue(CodeFormatter.canFormat("AndroidManifest.xml"))
        assertFalse(CodeFormatter.canFormat("notes.txt"))

        val formattedJson = CodeFormatter.format("""{"a":1,"b":[2,3]}""", "data.json")
        assertTrue(formattedJson.contains("\n"))
        assertTrue(formattedJson.contains("  \"a\": 1"))

        val formattedXml = CodeFormatter.format("<root><child id=\"1\">ok</child></root>", "layout.xml")
        assertTrue(formattedXml.contains("<root>"))
        assertTrue(formattedXml.contains("  <child"))
    }

    @Test
    fun `minifies indentation without changing mixed or preserved XML text`() {
        assertEquals("""{"b":[2,3]}""", CodeFormatter.format("""{ "b": [2, 3] }""", "data.json", compact = true))
        val formatted = CodeFormatter.format("<root>\n  <child>hello <b>world</b> !</child>\n</root>", "data.xml", compact = true)
        assertEquals("<root><child>hello <b>world</b> !</child></root>", formatted)
        val preserved = "<p xml:space=\"preserve\">\n  <b>text</b>\n</p>"
        assertEquals(preserved, CodeFormatter.format(preserved, "data.xml", compact = true))
    }

    @Test
    fun `throws on malformed json`() {
        assertFailsWith<Exception> {
            CodeFormatter.format("{invalid", "broken.json")
        }
    }
}
