package model

import java.io.File

enum class FolderSyncMode {
    TWO_WAY,
    UPLOAD_ONLY,
    DOWNLOAD_ONLY,
    MIRROR_UPLOAD,
    MIRROR_DOWNLOAD
}

enum class FolderSyncAction {
    UPLOAD,
    DOWNLOAD,
    DELETE_REMOTE,
    DELETE_LOCAL,
    SAME
}

data class SyncFileEntry(
    val relativePath: String,
    val size: Long,
    val modifiedEpochSeconds: Long
)

data class FolderSyncDiffItem(
    val relativePath: String,
    val action: FolderSyncAction,
    val localEntry: SyncFileEntry?,
    val remoteEntry: SyncFileEntry?
)

/**
 * Computes two-way or one-way file sync plans between a local folder and a remote Android directory.
 */
object FolderSyncPlanner {
    private const val MTIME_TOLERANCE_SECONDS = 2L

    fun scanLocalFiles(
        localRoot: File,
        includeHidden: Boolean = AppSettings.showHiddenFiles,
        maxDepth: Int = 5
    ): List<SyncFileEntry> {
        if (!localRoot.isDirectory || maxDepth < 1) return emptyList()
        val result = mutableListOf<SyncFileEntry>()
        fun walk(dir: File, prefix: String, depth: Int) {
            if (depth > maxDepth) return
            val children = dir.listFiles().orEmpty()
            for (child in children) {
                if (!includeHidden && child.name.startsWith(".")) continue
                val rel = if (prefix.isEmpty()) child.name else "$prefix/${child.name}"
                if (child.isDirectory) {
                    if (depth < maxDepth) walk(child, rel, depth + 1)
                } else if (child.isFile) {
                    result += SyncFileEntry(
                        relativePath = rel,
                        size = child.length(),
                        modifiedEpochSeconds = child.lastModified() / 1000L
                    )
                }
            }
        }
        walk(localRoot, "", 1)
        return result.sortedBy { it.relativePath.lowercase() }
    }

    fun computePlan(
        localFiles: List<SyncFileEntry>,
        remoteFiles: List<SyncFileEntry>,
        mode: FolderSyncMode = FolderSyncMode.TWO_WAY
    ): List<FolderSyncDiffItem> {
        val localByPath = localFiles.associateBy { it.relativePath }
        val remoteByPath = remoteFiles.associateBy { it.relativePath }
        val allPaths = (localByPath.keys + remoteByPath.keys).sorted()

        return allPaths.mapNotNull { path ->
            val local = localByPath[path]
            val remote = remoteByPath[path]
            val action = resolveAction(local, remote, mode) ?: return@mapNotNull null
            FolderSyncDiffItem(
                relativePath = path,
                action = action,
                localEntry = local,
                remoteEntry = remote
            )
        }
    }

    private fun resolveAction(
        local: SyncFileEntry?,
        remote: SyncFileEntry?,
        mode: FolderSyncMode
    ): FolderSyncAction? {
        if (local != null && remote == null) {
            return when (mode) {
                FolderSyncMode.DOWNLOAD_ONLY -> null
                FolderSyncMode.MIRROR_DOWNLOAD -> FolderSyncAction.DELETE_LOCAL
                else -> FolderSyncAction.UPLOAD
            }
        }
        if (local == null && remote != null) {
            return when (mode) {
                FolderSyncMode.UPLOAD_ONLY -> null
                FolderSyncMode.MIRROR_UPLOAD -> FolderSyncAction.DELETE_REMOTE
                else -> FolderSyncAction.DOWNLOAD
            }
        }
        if (local == null || remote == null) return null

        val timeDiff = local.modifiedEpochSeconds - remote.modifiedEpochSeconds
        val sizeEqual = local.size == remote.size
        if (sizeEqual && kotlin.math.abs(timeDiff) <= MTIME_TOLERANCE_SECONDS) {
            return FolderSyncAction.SAME
        }
        return when (mode) {
            FolderSyncMode.UPLOAD_ONLY, FolderSyncMode.MIRROR_UPLOAD -> FolderSyncAction.UPLOAD
            FolderSyncMode.DOWNLOAD_ONLY, FolderSyncMode.MIRROR_DOWNLOAD -> FolderSyncAction.DOWNLOAD
            FolderSyncMode.TWO_WAY -> {
                when {
                    timeDiff > MTIME_TOLERANCE_SECONDS -> FolderSyncAction.UPLOAD
                    timeDiff < -MTIME_TOLERANCE_SECONDS -> FolderSyncAction.DOWNLOAD
                    else -> FolderSyncAction.UPLOAD // Same timestamp within tolerance but different size -> prefer local
                }
            }
        }
    }
}
