package utils

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import java.io.StringReader
import java.io.StringWriter
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult
import org.xml.sax.InputSource
import org.w3c.dom.Element
import org.w3c.dom.Node

object CodeFormatter {
    @OptIn(ExperimentalSerializationApi::class)
    private val prettyJson = Json {
        prettyPrint = true
        prettyPrintIndent = "  "
    }

    fun canFormat(fileName: String): Boolean {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return ext in setOf("json", "xml", "svg", "xhtml", "plist")
    }

    fun format(content: String, fileName: String, compact: Boolean = false): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "json" -> {
                val element = Json.parseToJsonElement(content)
                val encoder = if (compact) Json else prettyJson
                encoder.encodeToString(kotlinx.serialization.json.JsonElement.serializer(), element)
            }
            "xml", "svg", "xhtml", "plist" -> formatXml(content, compact)
            else -> content
        }
    }

    private fun formatXml(xml: String, compact: Boolean): String {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            isIgnoringElementContentWhitespace = true
        }
        val document = factory.newDocumentBuilder().parse(InputSource(StringReader(xml)))
        document.documentElement?.normalize()
        if (compact) document.documentElement?.let { removeIndentation(it, preserve = false) }

        val transformer = TransformerFactory.newInstance().apply {
            setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "")
            setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET, "")
        }.newTransformer().apply {
            setOutputProperty(OutputKeys.INDENT, if (compact) "no" else "yes")
            setOutputProperty("{http://xml.apache.org/xslt}indent-amount", "2")
            setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, if (xml.trimStart().startsWith("<?xml")) "no" else "yes")
        }
        val writer = StringWriter()
        transformer.transform(DOMSource(document), StreamResult(writer))
        val normalized = writer.toString().trimEnd().replace("\r\n", "\n")
        return if ("\r\n" in xml) normalized.replace("\n", "\r\n") else normalized
    }

    private fun removeIndentation(element: Element, preserve: Boolean) {
        val preserveSpace = when (element.getAttributeNS(XMLConstants.XML_NS_URI, "space")) {
            "preserve" -> true
            "default" -> false
            else -> preserve
        }
        val children = (0 until element.childNodes.length).map { element.childNodes.item(it) }
        val mixedContent = children.any {
            it.nodeType == Node.CDATA_SECTION_NODE || (it.nodeType == Node.TEXT_NODE && it.nodeValue.isNotBlank())
        }
        if (!preserveSpace && !mixedContent && children.any { it is Element }) {
            children.filter { it.nodeType == Node.TEXT_NODE && it.nodeValue.isBlank() && '\n' in it.nodeValue }
                .forEach { element.removeChild(it) }
        }
        children.filterIsInstance<Element>().forEach { removeIndentation(it, preserveSpace) }
    }
}
