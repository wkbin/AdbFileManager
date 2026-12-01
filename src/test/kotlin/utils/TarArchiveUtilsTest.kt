package utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.zip.GZIPInputStream

class TarArchiveUtilsTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `creates valid ustar tar gz with nested directories and utf8 names`() {
        val srcDir = tempFolder.newFolder("payload")
        File(srcDir, "hello.txt").writeText("Hello Android!", StandardCharsets.UTF_8)
        val sub = File(srcDir, "子目录/nested").apply { mkdirs() }
        File(sub, "测试文件.json").writeText("""{"ok":true}""", StandardCharsets.UTF_8)

        val outFile = File(tempFolder.root, "bundle.tar.gz")
        val result = TarArchiveUtils.createTarGz(srcDir, outFile)

        assertEquals(2, result.fileCount)
        assertTrue(outFile.length() > 0L)

        // Read back the raw tar stream inside gzip and verify entries + contents
        val tarBytes = GZIPInputStream(outFile.inputStream().buffered()).use { it.readBytes() }
        assertTrue(tarBytes.size % 512 == 0)

        val entries = parseTarHeaders(tarBytes)
        val names = entries.map { it.first }
        assertTrue("Expected hello.txt in $names", "hello.txt" in names)
        assertTrue("Expected nested UTF-8 file in $names", "子目录/nested/测试文件.json" in names)

        val contents = entries.toMap()
        assertEquals("Hello Android!", String(contents.getValue("hello.txt"), StandardCharsets.UTF_8))
        assertEquals("""{"ok":true}""", String(contents.getValue("子目录/nested/测试文件.json"), StandardCharsets.UTF_8))
    }

    @Test
    fun `writes GNU LongLink extension when path exceeds 100 bytes`() {
        val srcDir = tempFolder.newFolder("long-payload")
        val deepDir = File(srcDir, "a".repeat(60) + "/" + "b".repeat(60)).apply { mkdirs() }
        File(deepDir, "long-filename-entry.txt").writeText("long-path-content", StandardCharsets.UTF_8)

        val outFile = File(tempFolder.root, "long.tar.gz")
        TarArchiveUtils.createTarGz(srcDir, outFile)

        val tarBytes = GZIPInputStream(outFile.inputStream().buffered()).use { it.readBytes() }
        val entries = parseTarHeaders(tarBytes).toMap()
        val expectedKey = "${"a".repeat(60)}/${"b".repeat(60)}/long-filename-entry.txt"
        assertTrue("Expected long path entry in ${entries.keys}", expectedKey in entries)
        assertEquals("long-path-content", String(entries.getValue(expectedKey), StandardCharsets.UTF_8))
    }

    private fun parseTarHeaders(tarBytes: ByteArray): List<Pair<String, ByteArray>> {
        val result = mutableListOf<Pair<String, ByteArray>>()
        var offset = 0
        var pendingLongName: String? = null
        while (offset + 512 <= tarBytes.size) {
            val header = tarBytes.copyOfRange(offset, offset + 512)
            offset += 512
            if (header.all { it == 0.toByte() }) break

            val rawName = header.copyOfRange(0, 100).takeWhile { it != 0.toByte() }.toByteArray()
                .toString(StandardCharsets.UTF_8)
            val sizeStr = header.copyOfRange(124, 136).takeWhile { it != 0.toByte() && it != ' '.code.toByte() }
                .toByteArray().toString(StandardCharsets.US_ASCII).trim()
            val size = if (sizeStr.isEmpty()) 0 else sizeStr.toInt(8)
            val typeFlag = header[156].toInt().toChar()

            val data = if (size > 0) tarBytes.copyOfRange(offset, offset + size) else ByteArray(0)
            val paddedBlocks = (size + 511) / 512
            offset += paddedBlocks * 512

            if (typeFlag == 'L') {
                pendingLongName = String(data, StandardCharsets.UTF_8).trimEnd('\u0000')
            } else {
                val effectiveName = pendingLongName ?: rawName
                pendingLongName = null
                result += effectiveName to data
            }
        }
        return result
    }
}
