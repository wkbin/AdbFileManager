package model

import java.io.File

internal fun listLocalDirectoryItems(
    directory: File,
    showHiddenFiles: Boolean,
    sortType: SortType,
    query: String = ""
): List<File> {
    val normalizedQuery = query.trim()
    val raw = directory.listFiles().orEmpty()
    val filtered = raw.filter { file ->
        val visibleByHidden = showHiddenFiles || (!file.name.startsWith(".") && !file.isHidden)
        val matchesQuery = normalizedQuery.isEmpty() || file.name.contains(normalizedQuery, ignoreCase = true)
        visibleByHidden && matchesQuery
    }
    val itemPairs = filtered.map { it to FileUtils.fromLocalFile(it) }
    val sortedItems = FileUtils.sortFiles(itemPairs.map { it.second }, sortType)
    val byName = itemPairs.associate { it.second.fileName to it.first }
    return sortedItems.mapNotNull { byName[it.fileName] }
}
