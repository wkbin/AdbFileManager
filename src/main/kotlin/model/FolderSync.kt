package model

import java.io.File

enum class FolderSyncMode {
    TWO_WAY,
    UPLOAD_ONLY,
    DOWNLOAD_ONLY
}

enum class FolderSyncAction {
    UPLOAD,
    DOWNLOAD,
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

    fun scanLocalFiles(localRoot: File, includeHidden: Boolean = AppSettings.showHiddenFiles): List<SyncFileEntry> {
        if (!localRoot.isDirectory) return emptyList()
        val result = mutableListOf<SyncFileEntry>()
        fun walk(dir: File, prefix: String) {
            val children = dir.listFiles().orEmpty()
            for (child in children) {
                if (!includeHidden && child.name.startsWith(".")) continue
                val rel = if (prefix.isEmpty()) child.name else "$prefix/${child.name}"
                if (child.isDirectory) {
                    walk(child, rel)
                } else if (child.isFile) {
                    result += SyncFileEntry(
                        relativePath = rel,
                        size = child.length(),
                        modifiedEpochSeconds = child.lastModified() / 1000L
                    )
                }
            }
        }
        walk(localRoot, "")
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
            return if (mode == FolderSyncMode.DOWNLOAD_ONLY) null else FolderSyncAction.UPLOAD
        }
        if (local == null && remote != null) {
            return if (mode == FolderSyncMode.UPLOAD_ONLY) null else FolderSyncAction.DOWNLOAD
        }
        if (local == null || remote == null) return null

        val timeDiff = local.modifiedEpochSeconds - remote.modifiedEpochSeconds
        val sizeEqual = local.size == remote.size
        if (sizeEqual && kotlin.math.abs(timeDiff) <= MTIME_TOLERANCE_SECONDS) {
            return FolderSyncAction.SAME
        }
        return when (mode) {
            FolderSyncMode.UPLOAD_ONLY -> FolderSyncAction.UPLOAD
            FolderSyncMode.DOWNLOAD_ONLY -> FolderSyncAction.DOWNLOAD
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
