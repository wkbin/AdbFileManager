package utils

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ArchiveUtilsTest {
    @Test
    fun `lists and extracts zip entries safely`() {
        val root = createTempDirectory("afm-archive-test").toFile()
        try {
            val zipFile = File(root, "sample.zip")
            ZipOutputStream(zipFile.outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry("docs/"))
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("docs/readme.txt"))
                zip.write("hello archive".toByteArray())
                zip.closeEntry()
            }

            assertTrue(ArchiveUtils.isPreviewableArchive("sample.zip"))
            assertTrue(ArchiveUtils.isPreviewableArchive("demo.apk"))

            val entries = ArchiveUtils.listZipEntries(zipFile)
            assertEquals(listOf("docs/", "docs/readme.txt"), entries.map { it.name })

            val outDir = File(root, "out")
            val extracted = ArchiveUtils.extractEntry(zipFile, "docs/readme.txt", outDir)
            assertEquals("readme.txt", extracted.name)
            assertEquals("hello archive", extracted.readText())
        } finally {
            root.deleteRecursively()
        }
    }
}
