package model

import java.io.File

internal data class LocalFileEntry(
    val file: File,
    val item: FileItem
)

internal fun listLocalDirectoryEntries(
    directory: File,
    showHiddenFiles: Boolean,
    sortType: SortType,
    query: String = ""
): List<LocalFileEntry> {
    val normalizedQuery = query.trim()
    val raw = directory.listFiles().orEmpty()
    val filtered = raw.filter { file ->
        val visibleByHidden = showHiddenFiles || (!file.name.startsWith(".") && !file.isHidden)
        val matchesQuery = normalizedQuery.isEmpty() || file.name.contains(normalizedQuery, ignoreCase = true)
        visibleByHidden && matchesQuery
    }
    val itemPairs = filtered.map { LocalFileEntry(it, FileUtils.fromLocalFile(it)) }
    val byName = itemPairs.associateBy { it.item.fileName }
    val sortedItems = FileUtils.sortFiles(itemPairs.map { it.item }, sortType)
    return sortedItems.mapNotNull { byName[it.fileName] }
}

internal fun listLocalDirectoryItems(
    directory: File,
    showHiddenFiles: Boolean,
    sortType: SortType,
    query: String = ""
): List<File> = listLocalDirectoryEntries(directory, showHiddenFiles, sortType, query).map { it.file }
