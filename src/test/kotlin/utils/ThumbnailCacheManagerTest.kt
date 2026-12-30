package utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

class ThumbnailCacheManagerTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `inspects, prunes oldest files over cap, and clears thumbnail cache`() {
        val dir = tempFolder.newFolder("thumbs")
        val oldFile = File(dir, "old.jpg").apply {
            writeBytes(ByteArray(60))
            setLastModified(1000L)
        }
        val midFile = File(dir, "mid.jpg").apply {
            writeBytes(ByteArray(60))
            setLastModified(2000L)
        }
        val newFile = File(dir, "new.jpg").apply {
            writeBytes(ByteArray(60))
            setLastModified(3000L)
        }

        val initial = ThumbnailCacheManager.inspectStats(dir)
        assertEquals(3, initial.fileCount)
        assertEquals(180L, initial.totalBytes)

        ThumbnailCacheManager.pruneIfNeeded(dir, maxBytes = 120L)
        assertFalse(oldFile.exists())
        assertTrue(midFile.exists())
        assertTrue(newFile.exists())
        assertEquals(2, ThumbnailCacheManager.inspectStats(dir).fileCount)

        val cleared = ThumbnailCacheManager.clearCache(dir)
        assertEquals(2, cleared)
        assertEquals(0, ThumbnailCacheManager.inspectStats(dir).fileCount)
    }

    @Test
    fun `cacheKey produces deterministic 32-char sha256 prefix`() {
        val k1 = ThumbnailCacheManager.cacheKey("dev1", "DCIM", "IMG_001.jpg", 4096L, 1700000000L)
        val k2 = ThumbnailCacheManager.cacheKey("dev1", "DCIM", "IMG_001.jpg", 4096L, 1700000000L)
        val k3 = ThumbnailCacheManager.cacheKey("dev1", "DCIM", "IMG_001.jpg", 4097L, 1700000000L)
        assertEquals(32, k1.length)
        assertEquals(k1, k2)
        assertNotEquals(k1, k3)
    }

    @Test
    fun `downsamples high-resolution images for disk and memory LRU cache`() {
        ThumbnailCacheManager.clearMemoryCache()
        val dir = tempFolder.newFolder("scaled")
        val source = File(dir, "camera.png")
        val large = BufferedImage(1200, 800, BufferedImage.TYPE_INT_ARGB).apply {
            val g = createGraphics()
            g.color = Color(0x2E, 0x7D, 0x32)
            g.fillRect(0, 0, width, height)
            g.dispose()
        }
        ImageIO.write(large, "png", source)

        val cached = File(dir, "cached.thumb")
        assertTrue(ThumbnailCacheManager.writeScaledCacheFile(source, cached, maxDimensionPx = 256))
        assertTrue(cached.isFile && cached.length() > 0L)

        assertNull(ThumbnailCacheManager.peekMemoryBitmap(cached, maxDimensionPx = 256))
        val bitmap = ThumbnailCacheManager.loadThumbnailBitmap(cached, maxDimensionPx = 256)
        assertNotNull(bitmap)
        assertEquals(256, bitmap!!.width)
        assertEquals(171, bitmap.height)
        assertNotNull(ThumbnailCacheManager.peekMemoryBitmap(cached, maxDimensionPx = 256))

        ThumbnailCacheManager.clearMemoryCache()
        assertNull(ThumbnailCacheManager.peekMemoryBitmap(cached, maxDimensionPx = 256))
    }
}
