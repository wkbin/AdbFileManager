package data.repository

import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals

class BookmarkRepositoryTest {

    @Test
    fun `deduplicates same path and scope, isolates device bookmarks, and persists atomically`() = runBlocking {
        val dir = createTempDirectory("afm-bookmarks-test").toFile()
        try {
            val file = File(dir, "bookmarks.json")
            val repo = BookmarkRepository(file)

            repo.addBookmark("Downloads", "/sdcard/Download", deviceId = null)
            repo.addBookmark("My Downloads", "/sdcard/Download", deviceId = null) // updates existing global entry
            repo.addBookmark("Pixel Downloads", "/sdcard/Download", deviceId = "pixel-8")

            assertEquals(2, repo.bookmarks.value.size)
            assertEquals("My Downloads", repo.bookmarks.value.first { it.deviceId == null }.name)
            assertEquals("Pixel Downloads", repo.bookmarks.value.first { it.deviceId == "pixel-8" }.name)

            // Reload from disk to verify atomic persistence
            val reloaded = BookmarkRepository(file)
            assertEquals(2, reloaded.bookmarks.value.size)

            // Scoped removal only removes matching deviceId
            reloaded.removeBookmarkByPath("/sdcard/Download", deviceId = "pixel-8")
            assertEquals(1, reloaded.bookmarks.value.size)
            assertEquals(null, reloaded.bookmarks.value.single().deviceId)
        } finally {
            dir.deleteRecursively()
        }
    }
}
