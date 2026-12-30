package utils

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image as SkiaImage
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Surface
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max
import kotlin.math.roundToInt

data class ThumbnailCacheStats(
    val fileCount: Int,
    val totalBytes: Long
)

/**
 * Manages cached photo thumbnails on disk (downsampled PNGs) and an in-memory LRU bitmap cache.
 */
object ThumbnailCacheManager {
    const val DEFAULT_MAX_CACHE_BYTES: Long = 150L * 1024L * 1024L
    const val MAX_THUMBNAIL_DIMENSION_PX: Int = 256
    private const val MAX_MEMORY_CACHE_ENTRIES: Int = 160
    private const val PRUNE_WRITE_INTERVAL: Int = 16
    private const val PRUNE_MIN_INTERVAL_MS: Long = 30_000L

    private val writesSincePrune = AtomicInteger(0)
    private val lastPruneEpochMs = AtomicLong(0L)

    private val memoryCache = object : LinkedHashMap<String, ImageBitmap>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?): Boolean =
            size > MAX_MEMORY_CACHE_ENTRIES
    }

    fun defaultCacheDir(): File = AppDirectories.thumbnailsDir

    /**
     * Collision-resistant 128-bit SHA-256 hex cache key for remote or local file metadata.
     */
    fun cacheKey(vararg parts: Any?): String {
        val raw = parts.joinToString("|") { it?.toString().orEmpty() }
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return buildString(32) {
            for (i in 0 until 16) {
                append("%02x".format(digest[i]))
            }
        }
    }

    private fun memoryKeyFor(file: File, maxDimensionPx: Int): String =
        "${file.absolutePath}:${file.length()}:${file.lastModified()}:$maxDimensionPx"

    fun peekMemoryBitmap(file: File, maxDimensionPx: Int = MAX_THUMBNAIL_DIMENSION_PX): ImageBitmap? {
        if (!file.isFile) return null
        val key = memoryKeyFor(file, maxDimensionPx)
        return synchronized(memoryCache) { memoryCache[key] }
    }

    /**
     * Decodes an image file into a downsampled [ImageBitmap] (<= [maxDimensionPx] on longest edge)
     * and caches it in the bounded in-memory LRU cache.
     */
    fun loadThumbnailBitmap(
        file: File,
        maxDimensionPx: Int = MAX_THUMBNAIL_DIMENSION_PX
    ): ImageBitmap? {
        if (!file.isFile || file.length() <= 0L) return null
        val key = memoryKeyFor(file, maxDimensionPx)
        synchronized(memoryCache) { memoryCache[key] }?.let { return it }

        val decoded = runCatching {
            decodeDownsampledBitmap(file.readBytes(), maxDimensionPx)
        }.getOrNull() ?: return null

        synchronized(memoryCache) {
            memoryCache[key] = decoded
        }
        return decoded
    }

    internal fun decodeDownsampledBitmap(
        encodedBytes: ByteArray,
        maxDimensionPx: Int = MAX_THUMBNAIL_DIMENSION_PX
    ): ImageBitmap? {
        if (encodedBytes.isEmpty() || maxDimensionPx < 1) return null
        return SkiaImage.makeFromEncoded(encodedBytes).use { src ->
            val srcW = src.width
            val srcH = src.height
            if (srcW <= 0 || srcH <= 0) return null
            if (srcW <= maxDimensionPx && srcH <= maxDimensionPx) {
                return src.toComposeImageBitmap()
            }
            val scale = maxDimensionPx.toFloat() / max(srcW, srcH).toFloat()
            val dstW = (srcW * scale).roundToInt().coerceAtLeast(1)
            val dstH = (srcH * scale).roundToInt().coerceAtLeast(1)
            Surface.makeRasterN32Premul(dstW, dstH).use { surface ->
                surface.canvas.drawImageRect(
                    src,
                    Rect.makeWH(srcW.toFloat(), srcH.toFloat()),
                    Rect.makeWH(dstW.toFloat(), dstH.toFloat()),
                    SamplingMode.LINEAR,
                    null,
                    true
                )
                surface.makeImageSnapshot().use { snapshot ->
                    snapshot.toComposeImageBitmap()
                }
            }
        }
    }

    /**
     * Downsamples [sourceFile] into a compact PNG at [targetCacheFile] so disk cache stores
     * small thumbnails instead of multi-megabyte original camera photos.
     * Falls back to moving [sourceFile] if re-encoding fails.
     */
    fun writeScaledCacheFile(
        sourceFile: File,
        targetCacheFile: File,
        maxDimensionPx: Int = MAX_THUMBNAIL_DIMENSION_PX
    ): Boolean {
        if (!sourceFile.isFile || sourceFile.length() <= 0L) return false
        targetCacheFile.parentFile?.mkdirs()
        val scaledPngBytes = runCatching {
            val raw = sourceFile.readBytes()
            SkiaImage.makeFromEncoded(raw).use { src ->
                val srcW = src.width
                val srcH = src.height
                if (srcW <= 0 || srcH <= 0) null
                else if (srcW <= maxDimensionPx && srcH <= maxDimensionPx) {
                    null // Keep original compact file directly
                } else {
                    val scale = maxDimensionPx.toFloat() / max(srcW, srcH).toFloat()
                    val dstW = (srcW * scale).roundToInt().coerceAtLeast(1)
                    val dstH = (srcH * scale).roundToInt().coerceAtLeast(1)
                    Surface.makeRasterN32Premul(dstW, dstH).use { surface ->
                        surface.canvas.drawImageRect(
                            src,
                            Rect.makeWH(srcW.toFloat(), srcH.toFloat()),
                            Rect.makeWH(dstW.toFloat(), dstH.toFloat()),
                            SamplingMode.LINEAR,
                            null,
                            true
                        )
                        surface.makeImageSnapshot().use { snapshot ->
                            snapshot.encodeToData(EncodedImageFormat.PNG)?.bytes
                        }
                    }
                }
            }
        }.getOrNull()

        return runCatching {
            if (scaledPngBytes != null && scaledPngBytes.isNotEmpty()) {
                val tmp = Files.createTempFile(targetCacheFile.parentFile.toPath(), "thumb-enc-", ".tmp")
                try {
                    Files.write(tmp, scaledPngBytes)
                    Files.move(tmp, targetCacheFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
                } finally {
                    Files.deleteIfExists(tmp)
                }
            } else {
                Files.move(sourceFile.toPath(), targetCacheFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            targetCacheFile.isFile && targetCacheFile.length() > 0L
        }.getOrDefault(false)
    }

    fun inspectStats(cacheDir: File = defaultCacheDir()): ThumbnailCacheStats {
        if (!cacheDir.isDirectory) return ThumbnailCacheStats(0, 0L)
        val files = cacheDir.listFiles()?.filter { it.isFile }.orEmpty()
        return ThumbnailCacheStats(
            fileCount = files.size,
            totalBytes = files.sumOf { it.length() }
        )
    }

    fun pruneIfNeededThrottled(
        cacheDir: File = defaultCacheDir(),
        maxBytes: Long = DEFAULT_MAX_CACHE_BYTES
    ) {
        val writes = writesSincePrune.incrementAndGet()
        val now = System.currentTimeMillis()
        val elapsed = now - lastPruneEpochMs.get()
        if (writes >= PRUNE_WRITE_INTERVAL || elapsed >= PRUNE_MIN_INTERVAL_MS) {
            writesSincePrune.set(0)
            lastPruneEpochMs.set(now)
            pruneIfNeeded(cacheDir, maxBytes)
        }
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

    fun clearMemoryCache() {
        synchronized(memoryCache) {
            memoryCache.clear()
        }
    }

    fun clearCache(cacheDir: File = defaultCacheDir()): Int {
        clearMemoryCache()
        if (!cacheDir.isDirectory) return 0
        var removed = 0
        cacheDir.listFiles()?.forEach { file ->
            if (file.isFile && file.delete()) removed++
        }
        return removed
    }
}
