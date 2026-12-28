package data.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import model.Bookmark
import utils.AppDirectories
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

class BookmarkRepository(
    private val bookmarksFile: File = AppDirectories.bookmarksFile
) {
    private val writeMutex = Mutex()

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
    }

    private val _bookmarks = MutableStateFlow<List<Bookmark>>(emptyList())
    val bookmarks: StateFlow<List<Bookmark>> = _bookmarks.asStateFlow()

    init {
        loadBookmarks()
    }

    private fun loadBookmarks() {
        if (bookmarksFile.exists()) {
            try {
                val content = bookmarksFile.readText()
                if (content.isNotBlank()) {
                    val list = json.decodeFromString<List<Bookmark>>(content)
                    _bookmarks.value = list.sortedByDescending { it.createdAt }
                }
            } catch (e: Exception) {
                println("Failed to load bookmarks: ${e.message}")
            }
        }
    }

    private fun saveBookmarksSnapshot(snapshot: List<Bookmark>) {
        try {
            val parent = bookmarksFile.parentFile
            if (parent != null && !parent.exists()) parent.mkdirs()
            val content = json.encodeToString(snapshot)
            val staging = Files.createTempFile(
                (parent ?: File(".")).toPath(),
                ".bookmarks-",
                ".tmp"
            )
            try {
                Files.writeString(staging, content)
                Files.move(staging, bookmarksFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
            } finally {
                Files.deleteIfExists(staging)
            }
        } catch (e: Exception) {
            println("Failed to save bookmarks: ${e.message}")
        }
    }

    suspend fun addBookmark(name: String, path: String, deviceId: String? = null): Bookmark = withContext(Dispatchers.IO) {
        writeMutex.withLock {
            val bookmark = Bookmark(name = name.trim(), path = path, deviceId = deviceId)
            val updated = listOf(bookmark) + _bookmarks.value.filterNot { it.path == path && it.deviceId == deviceId }
            _bookmarks.value = updated
            saveBookmarksSnapshot(updated)
            bookmark
        }
    }

    suspend fun removeBookmark(bookmark: Bookmark) = withContext(Dispatchers.IO) {
        writeMutex.withLock {
            val updated = _bookmarks.value.filterNot { it == bookmark }
            _bookmarks.value = updated
            saveBookmarksSnapshot(updated)
        }
    }

    suspend fun removeBookmarkByPath(path: String, deviceId: String? = null) = withContext(Dispatchers.IO) {
        writeMutex.withLock {
            val updated = _bookmarks.value.filterNot {
                it.path == path && (deviceId == null || it.deviceId == deviceId)
            }
            _bookmarks.value = updated
            saveBookmarksSnapshot(updated)
        }
    }

    suspend fun isBookmarked(path: String): Boolean {
        return _bookmarks.value.any { it.path == path }
    }

    fun getBookmarkByPath(path: String): Bookmark? {
        return _bookmarks.value.find { it.path == path }
    }
}
