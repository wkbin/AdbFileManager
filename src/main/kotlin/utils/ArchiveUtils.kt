package utils

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.ZipFile

data class ArchiveEntryInfo(
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val compressedSizeBytes: Long
)

object ArchiveUtils {
    private val SUPPORTED_ARCHIVE_EXTENSIONS = setOf("zip", "apk", "jar", "apks", "xapk", "aar")

    fun isPreviewableArchive(fileName: String): Boolean {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return ext in SUPPORTED_ARCHIVE_EXTENSIONS
    }

    fun listZipEntries(archiveFile: File): List<ArchiveEntryInfo> {
        require(archiveFile.isFile) { "Archive does not exist: ${archiveFile.absolutePath}" }
        ZipFile(archiveFile).use { zip ->
            return zip.entries().asSequence()
                .map { entry ->
                    ArchiveEntryInfo(
                        name = entry.name,
                        isDirectory = entry.isDirectory,
                        sizeBytes = entry.size.coerceAtLeast(0L),
                        compressedSizeBytes = entry.compressedSize.coerceAtLeast(0L)
                    )
                }
                .sortedWith(compareByDescending<ArchiveEntryInfo> { it.isDirectory }.thenBy { it.name.lowercase() })
                .toList()
        }
    }

    fun extractEntry(archiveFile: File, entryName: String, destinationDirectory: File): File {
        require(destinationDirectory.isDirectory || destinationDirectory.mkdirs()) {
            "Cannot create destination directory: ${destinationDirectory.absolutePath}"
        }
        val destCanonical = destinationDirectory.canonicalFile
        val cleanName = entryName.trimStart('/', '\\')
        val leafName = cleanName.replace('\\', '/').substringAfterLast('/')
        require(leafName.isNotEmpty() && leafName != "." && leafName != "..") {
            "Invalid archive entry path: $entryName"
        }
        val outputFile = resolveUniqueExtractTarget(destCanonical, leafName)
        require(outputFile.toPath().startsWith(destCanonical.toPath())) {
            "Invalid archive entry path: $entryName"
        }
        ZipFile(archiveFile).use { zip ->
            val entry = zip.getEntry(entryName)
                ?: throw IllegalArgumentException("Entry not found in archive: $entryName")
            require(!entry.isDirectory) { "Cannot extract directory entry directly: $entryName" }
            outputFile.parentFile?.mkdirs()
            val staging = Files.createTempFile(destCanonical.toPath(), ".afm-extract-", ".part").toFile()
            try {
                zip.getInputStream(entry).use { input ->
                    staging.outputStream().use { output -> input.copyTo(output) }
                }
                Files.move(staging.toPath(), outputFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
            } finally {
                staging.delete()
            }
        }
        return outputFile
    }

    private fun resolveUniqueExtractTarget(destCanonical: File, leafName: String): File {
        val initial = File(destCanonical, leafName).canonicalFile
        if (!initial.exists()) return initial
        val dot = leafName.lastIndexOf('.')
        val stem = if (dot > 0) leafName.substring(0, dot) else leafName
        val ext = if (dot > 0) leafName.substring(dot) else ""
        for (index in 2..10_000) {
            val candidate = File(destCanonical, "$stem ($index)$ext").canonicalFile
            if (!candidate.exists()) return candidate
        }
        error("Unable to allocate unique extraction filename for $leafName")
    }
}
