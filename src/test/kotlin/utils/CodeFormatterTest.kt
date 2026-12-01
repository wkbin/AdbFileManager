package utils

import kotlin.test.Test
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
    fun `throws on malformed json`() {
        assertFailsWith<Exception> {
            CodeFormatter.format("{invalid", "broken.json")
        }
    }
}
