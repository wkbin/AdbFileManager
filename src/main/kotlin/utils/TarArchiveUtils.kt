package utils

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.GZIPOutputStream

/**
 * Pure-Kotlin streaming POSIX ustar + GNU LongName `.tar.gz` writer for fast directory uploads.
 * Android's built-in `toybox tar -xzf` supports both ustar and GNU `././@LongLink` headers natively.
 */
object TarArchiveUtils {
    private const val BLOCK_SIZE = 512
    private const val MODE_DIR = "0000755"
    private const val MODE_FILE = "0000644"

    data class ArchiveResult(
        val archiveFile: File,
        val fileCount: Int,
        val totalBytes: Long
    )

    fun createTarGz(
        sourceDir: File,
        outputTarGz: File,
        includeHidden: Boolean = true,
        onProgress: (processedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): ArchiveResult {
        require(sourceDir.exists() && sourceDir.isDirectory) {
            "Source must be an existing directory: ${sourceDir.absolutePath}"
        }
        val entries = collectEntries(sourceDir, includeHidden)
        val totalBytes = entries.filter { it.file.isFile }.sumOf { it.file.length() }.coerceAtLeast(1L)
        var processedBytes = 0L
        var fileCount = 0

        GZIPOutputStream(BufferedOutputStream(FileOutputStream(outputTarGz), 64 * 1024)).use { tarOut ->
            val buffer = ByteArray(64 * 1024)
            for (entry in entries) {
                val relPath = entry.relativePath
                if (entry.file.isDirectory) {
                    val dirPath = if (relPath.endsWith('/')) relPath else "$relPath/"
                    writeHeaderWithLongName(tarOut, dirPath, isDirectory = true, size = 0L, mtimeSeconds = entry.file.lastModified() / 1000L)
                } else {
                    val fileSize = entry.file.length()
                    writeHeaderWithLongName(tarOut, relPath, isDirectory = false, size = fileSize, mtimeSeconds = entry.file.lastModified() / 1000L)
                    FileInputStream(entry.file).use { input ->
                        var remaining = fileSize
                        while (remaining > 0L) {
                            val toRead = minOf(remaining, buffer.size.toLong()).toInt()
                            val read = input.read(buffer, 0, toRead)
                            if (read <= 0) break
                            tarOut.write(buffer, 0, read)
                            remaining -= read
                            processedBytes += read
                            onProgress(processedBytes, totalBytes)
                        }
                    }
                    val padding = ((BLOCK_SIZE - (fileSize % BLOCK_SIZE)) % BLOCK_SIZE).toInt()
                    if (padding > 0) {
                        tarOut.write(ByteArray(padding))
                    }
                    fileCount++
                }
            }
            // Two zero 512-byte EOF blocks per POSIX tar specification
            tarOut.write(ByteArray(BLOCK_SIZE * 2))
        }

        return ArchiveResult(archiveFile = outputTarGz, fileCount = fileCount, totalBytes = totalBytes)
    }

    private data class TarSourceEntry(
        val file: File,
        val relativePath: String
    )

    private fun collectEntries(sourceDir: File, includeHidden: Boolean): List<TarSourceEntry> {
        val result = mutableListOf<TarSourceEntry>()
        fun walk(dir: File, prefix: String) {
            val children = dir.listFiles()?.sortedWith(
                compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() }
            ).orEmpty()
            for (child in children) {
                if (!includeHidden && child.name.startsWith(".")) continue
                val rel = if (prefix.isEmpty()) child.name else "$prefix/${child.name}"
                result.add(TarSourceEntry(child, rel))
                if (child.isDirectory) {
                    walk(child, rel)
                }
            }
        }
        walk(sourceDir, "")
        return result
    }

    private fun writeHeaderWithLongName(
        out: OutputStream,
        entryName: String,
        isDirectory: Boolean,
        size: Long,
        mtimeSeconds: Long
    ) {
        val nameBytes = entryName.toByteArray(StandardCharsets.UTF_8)
        if (nameBytes.size > 100) {
            // Emit GNU `././@LongLink` extension header so UTF-8 / deep nested paths >100 bytes extract intact
            val longLinkData = nameBytes + byteArrayOf(0)
            val longHeader = buildHeaderBytes(
                nameBytes = "././@LongLink".toByteArray(StandardCharsets.US_ASCII),
                mode = "0000000",
                size = longLinkData.size.toLong(),
                mtimeSeconds = 0L,
                typeFlag = 'L'.code.toByte()
            )
            out.write(longHeader)
            out.write(longLinkData)
            val pad = (BLOCK_SIZE - (longLinkData.size % BLOCK_SIZE)) % BLOCK_SIZE
            if (pad > 0) out.write(ByteArray(pad))
        }

        val headerName = if (nameBytes.size <= 100) nameBytes else nameBytes.copyOf(100)
        val header = buildHeaderBytes(
            nameBytes = headerName,
            mode = if (isDirectory) MODE_DIR else MODE_FILE,
            size = if (isDirectory) 0L else size,
            mtimeSeconds = mtimeSeconds.coerceAtLeast(0L),
            typeFlag = if (isDirectory) '5'.code.toByte() else '0'.code.toByte()
        )
        out.write(header)
    }

    private fun buildHeaderBytes(
        nameBytes: ByteArray,
        mode: String,
        size: Long,
        mtimeSeconds: Long,
        typeFlag: Byte
    ): ByteArray {
        val header = ByteArray(BLOCK_SIZE)
        nameBytes.copyInto(header, destinationOffset = 0, startIndex = 0, endIndex = minOf(nameBytes.size, 100))
        writeAscii(header, 100, 8, "$mode\u0000")
        writeAscii(header, 108, 8, "0000000\u0000") // uid
        writeAscii(header, 116, 8, "0000000\u0000") // gid
        writeAscii(header, 124, 12, size.toString(8).padStart(11, '0') + "\u0000")
        writeAscii(header, 136, 12, mtimeSeconds.toString(8).padStart(11, '0') + "\u0000")
        // Checksum field (148..155) filled with spaces while computing checksum
        for (i in 148 until 156) header[i] = ' '.code.toByte()
        header[156] = typeFlag
        writeAscii(header, 257, 6, "ustar\u0000")
        writeAscii(header, 263, 2, "00")

        var checksum = 0
        for (b in header) {
            checksum += (b.toInt() and 0xFF)
        }
        val checksumStr = checksum.toString(8).padStart(6, '0') + "\u0000 "
        writeAscii(header, 148, 8, checksumStr)
        return header
    }

    private fun writeAscii(buffer: ByteArray, offset: Int, maxLen: Int, value: String) {
        val bytes = value.toByteArray(StandardCharsets.US_ASCII)
        val count = minOf(bytes.size, maxLen)
        bytes.copyInto(buffer, destinationOffset = offset, startIndex = 0, endIndex = count)
    }
}
