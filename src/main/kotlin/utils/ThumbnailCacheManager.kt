package utils

import java.io.File

data class ThumbnailCacheStats(
    val fileCount: Int,
    val totalBytes: Long
)

/**
 * Manages cached remote photo thumbnails stored on local disk.
 */
object ThumbnailCacheManager {
    const val DEFAULT_MAX_CACHE_BYTES: Long = 150L * 1024L * 1024L

    fun defaultCacheDir(): File =
        File(System.getProperty("user.home"), ".adbfilemanager/thumbnails")

    fun inspectStats(cacheDir: File = defaultCacheDir()): ThumbnailCacheStats {
        if (!cacheDir.isDirectory) return ThumbnailCacheStats(0, 0L)
        val files = cacheDir.listFiles()?.filter { it.isFile }.orEmpty()
        return ThumbnailCacheStats(
            fileCount = files.size,
            totalBytes = files.sumOf { it.length() }
        )
    }

    fun pruneIfNeeded(
        cacheDir: File = defaultCacheDir(),
        maxBytes: Long = DEFAULT_MAX_CACHE_BYTES
    ) {
        if (!cacheDir.isDirectory || maxBytes <= 0L) return
        val files = cacheDir.listFiles()?.filter { it.isFile }?.sortedBy { it.lastModified() }.orEmpty()
        var currentTotal = files.sumOf { it.length() }
        for (file in files) {
            if (currentTotal <= maxBytes) break
            val size = file.length()
            if (file.delete()) {
                currentTotal -= size
            }
        }
    }

    fun clearCache(cacheDir: File = defaultCacheDir()): Int {
        if (!cacheDir.isDirectory) return 0
        var removed = 0
        cacheDir.listFiles()?.forEach { file ->
            if (file.isFile && file.delete()) removed++
        }
        return removed
    }
}
