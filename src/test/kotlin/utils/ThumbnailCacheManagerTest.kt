package utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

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
}
