package viewmodel

import data.remote.adb.AdbTransferProgress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import model.AppSettings
import model.FileItem
import model.FileTransferBatch
import model.FileTransferItem
import model.FileUtils
import model.FolderSyncAction
import model.FolderSyncDiffItem
import model.RemoteFileTransfer
import model.StringsManager
import model.SyncFileEntry
import model.TransferConflictAction
import model.TransferDirection
import model.TransferRoute
import utils.ArchiveUtils
import utils.LocalTrashUtils
import utils.ThumbnailCacheManager
import view.LoadState
import view.components.HexPreviewPayload
import view.effect.FileManagerEffect
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

internal fun FileManagerViewModel.previewImage(fileName: String) {
    val fileSize = (_state.value.files as? LoadState.Success)?.data
        ?.find { it.fileName == fileName }?.size ?: ""
    val stateSnap = _state.value
    _state.update {
        it.copy(
            showImagePreviewDialog = true,
            previewImageName = fileName,
            previewImageSize = fileSize,
            previewImageFile = null,
            isPreviewImageLoading = true
        )
    }
    deviceScope.launch(Dispatchers.IO) {
        val tempFile = File.createTempFile("preview_", ".tmp")
        try {
            val fullPath = if (directoryPath.isEmpty()) fileName else "$directoryPath/$fileName"
            adbDevicePoller.pull(fullPath, tempFile.absolutePath, stateSnap.accessMode, stateSnap.runAsPackage)
            _state.update {
                it.copy(
                    previewImageFile = tempFile,
                    isPreviewImageLoading = false
                )
            }
        } catch (e: Exception) {
            tempFile.delete()
            _state.update { it.copy(isPreviewImageLoading = false) }
            _effect.emit(FileManagerEffect.ShowErrorTips("${strings.imagePreviewFailed}: ${e.message.orEmpty()}"))
        }
    }
}

internal fun FileManagerViewModel.dismissImagePreview() {
    _state.value.previewImageFile?.delete()
    _state.update {
        it.copy(
            showImagePreviewDialog = false,
            previewImageFile = null,
            previewImageName = null,
            isPreviewImageLoading = false
        )
    }
}

internal fun FileManagerViewModel.previewArchive(fileName: String) {
    val stateSnap = _state.value
    _state.update {
        it.copy(
            showArchivePreviewDialog = true,
            archivePreviewName = fileName,
            archiveEntries = emptyList(),
            archivePreviewFile = null,
            isArchivePreviewLoading = true
        )
    }
    deviceScope.launch(Dispatchers.IO) {
        val tempFile = File.createTempFile("archive_", ".zip")
        try {
            val fullPath = if (directoryPath.isEmpty()) fileName else "$directoryPath/$fileName"
            adbDevicePoller.pull(fullPath, tempFile.absolutePath, stateSnap.accessMode, stateSnap.runAsPackage)
            val entries = ArchiveUtils.listZipEntries(tempFile)
            _state.update {
                it.copy(
                    archivePreviewFile = tempFile,
                    archiveEntries = entries,
                    isArchivePreviewLoading = false
                )
            }
        } catch (e: Exception) {
            tempFile.delete()
            _state.update { it.copy(isArchivePreviewLoading = false) }
            _effect.emit(FileManagerEffect.ShowErrorTips("${strings.archiveReadFailed}: ${e.message.orEmpty()}"))
        }
    }
}

internal fun FileManagerViewModel.dismissArchivePreview() {
    _state.value.archivePreviewFile?.delete()
    _state.update {
        it.copy(
            showArchivePreviewDialog = false,
            archivePreviewFile = null,
            archivePreviewName = null,
            archiveEntries = emptyList(),
            isArchivePreviewLoading = false
        )
    }
}

internal fun FileManagerViewModel.previewSqlite(fileName: String) {
    val stateSnap = _state.value
    _state.value.sqlitePreviewFile?.delete()
    _state.update {
        it.copy(
            showSqlitePreviewDialog = true,
            sqlitePreviewName = fileName,
            sqlitePreviewFile = null,
            sqlitePreviewError = null,
            isSqlitePreviewLoading = true
        )
    }
    deviceScope.launch(Dispatchers.IO) {
        val tempFile = File.createTempFile("sqlite_", ".db")
        try {
            val fullPath = if (directoryPath.isEmpty()) fileName else "$directoryPath/$fileName"
            adbDevicePoller.pull(fullPath, tempFile.absolutePath, stateSnap.accessMode, stateSnap.runAsPackage)
            _state.update {
                it.copy(
                    sqlitePreviewFile = tempFile,
                    isSqlitePreviewLoading = false
                )
            }
        } catch (cancelled: CancellationException) {
            tempFile.delete()
            throw cancelled
        } catch (e: Exception) {
            tempFile.delete()
            _state.update {
                it.copy(
                    isSqlitePreviewLoading = false,
                    sqlitePreviewError = e.message ?: StringsManager.strings.value.sqliteReadFailed
                )
            }
        }
    }
}

internal fun FileManagerViewModel.dismissSqlitePreview() {
    _state.value.sqlitePreviewFile?.delete()
    _state.update {
        it.copy(
            showSqlitePreviewDialog = false,
            sqlitePreviewFile = null,
            sqlitePreviewName = "",
            sqlitePreviewError = null,
            isSqlitePreviewLoading = false
        )
    }
}

internal fun FileManagerViewModel.previewHex(fileName: String) {
    val device = transferDevice() ?: return
    val stateSnap = _state.value
    _state.update {
        it.copy(
            showHexPreviewDialog = true,
            hexPreviewName = fileName,
            hexPreviewPayload = null,
            hexPreviewError = null,
            isHexPreviewLoading = true
        )
    }
    deviceScope.launch(Dispatchers.IO) {
        try {
            val fullPath = if (directoryPath.isEmpty()) fileName else "$directoryPath/$fileName"
            val raw = adbDevicePoller.filesFor(device).readFilePrefix(
                path = fullPath,
                maxBytes = FileManagerViewModel.HEX_PREVIEW_MAX_BYTES + 1,
                accessMode = stateSnap.accessMode,
                runAsPackage = stateSnap.runAsPackage
            )
            val truncated = raw.size > FileManagerViewModel.HEX_PREVIEW_MAX_BYTES
            val slice = if (truncated) raw.copyOf(FileManagerViewModel.HEX_PREVIEW_MAX_BYTES) else raw
            _state.update {
                it.copy(
                    hexPreviewPayload = HexPreviewPayload(slice, truncated),
                    isHexPreviewLoading = false
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    isHexPreviewLoading = false,
                    hexPreviewError = e.message ?: strings.actionFailed
                )
            }
        }
    }
}

internal fun FileManagerViewModel.peekThumbnailBitmapImpl(file: FileItem): androidx.compose.ui.graphics.ImageBitmap? {
    val device = transferDevice() ?: return null
    if (file.isDir || file.sizeBytes > FileManagerViewModel.THUMBNAIL_MAX_BYTES) return null
    val cacheDir = ThumbnailCacheManager.defaultCacheDir()
    val key = ThumbnailCacheManager.cacheKey(
        device.deviceId,
        directoryPath,
        file.fileName,
        file.sizeBytes,
        file.modifiedEpochSeconds
    )
    val cached = File(cacheDir, "$key.thumb")
    return ThumbnailCacheManager.peekMemoryBitmap(cached)
}

internal suspend fun FileManagerViewModel.fetchThumbnailFileImpl(file: FileItem): File? {
    val device = transferDevice() ?: return null
    if (file.isDir || file.sizeBytes > FileManagerViewModel.THUMBNAIL_MAX_BYTES) return null
    val cacheDir = ThumbnailCacheManager.defaultCacheDir()
    val key = ThumbnailCacheManager.cacheKey(
        device.deviceId,
        directoryPath,
        file.fileName,
        file.sizeBytes,
        file.modifiedEpochSeconds
    )
    val cached = File(cacheDir, "$key.thumb")
    if (cached.isFile && cached.length() > 0L) return cached

    return withContext(Dispatchers.IO) {
        thumbnailPullSemaphore.withPermit {
            if (cached.isFile && cached.length() > 0L) return@withPermit cached
            cacheDir.mkdirs()
            val ext = file.fileName.substringAfterLast('.', "img").lowercase().ifBlank { "img" }
            val staging = Files.createTempFile(cacheDir.toPath(), "thumb-", ".$ext").toFile()
            try {
                val stateSnap = _state.value
                val fullPath = if (directoryPath.isEmpty()) file.fileName else "$directoryPath/${file.fileName}"
                adbDevicePoller.pull(fullPath, staging.absolutePath, stateSnap.accessMode, stateSnap.runAsPackage)
                if (ThumbnailCacheManager.writeScaledCacheFile(staging, cached)) {
                    ThumbnailCacheManager.pruneIfNeededThrottled(cacheDir)
                    cached
                } else null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            } finally {
                staging.delete()
            }
        }
    }
}

internal suspend fun FileManagerViewModel.scanRemoteSyncEntriesImpl(maxDepth: Int): List<SyncFileEntry> {
    val stateSnap = _state.value
    return adbDevicePoller.listFilesForSync(
        directoryPath = directoryPath,
        maxDepth = maxDepth,
        accessMode = stateSnap.accessMode,
        runAsPackage = stateSnap.runAsPackage
    )
}

internal fun FileManagerViewModel.executeFolderSyncImpl(localDir: File, diffItems: List<FolderSyncDiffItem>) {
    if (diffItems.isEmpty()) return
    val device = transferDevice() ?: return
    val directory = currentDirectoryPath
    val operations = adbDevicePoller.filesFor(device)
    val stateSnap = _state.value

    val uploads = diffItems.filter { it.action == FolderSyncAction.UPLOAD }
    if (uploads.isNotEmpty()) {
        val uploadItems = uploads.mapNotNull { entry ->
            val source = File(localDir, entry.relativePath).absoluteFile
            if (!source.isFile) return@mapNotNull null
            val target = "${directory.trimEnd('/')}/${entry.relativePath}"
            FileTransferItem(
                TransferRoute(source.absolutePath, target),
                entry.relativePath,
                source.length()
            ) { onConflict, progress ->
                operations.pushTransfer(
                    source,
                    target,
                    onConflict,
                    stateSnap.accessMode,
                    stateSnap.runAsPackage,
                    AdbTransferProgress(progress)
                ) != null
            }
        }
        if (uploadItems.isNotEmpty()) {
            enqueueFileBatch(
                device = device,
                direction = TransferDirection.UPLOAD,
                batch = FileTransferBatch(uploadItems),
                defaultConflictAction = TransferConflictAction.REPLACE
            ) {
                refreshTransferredDirectory(device, directory)
            }
        }
    }

    val downloads = diffItems.filter { it.action == FolderSyncAction.DOWNLOAD }
    if (downloads.isNotEmpty()) {
        val downloadPairs = downloads.map { entry ->
            val remotePath = "${directory.trimEnd('/')}/${entry.relativePath}"
            val transfer = RemoteFileTransfer(
                device = device,
                path = remotePath,
                fileName = File(entry.relativePath).name,
                isDirectory = false,
                sizeBytes = entry.remoteEntry?.size ?: 0L,
                accessMode = stateSnap.accessMode,
                runAsPackage = stateSnap.runAsPackage
            )
            val localTarget = File(localDir, entry.relativePath).absoluteFile.apply { parentFile?.mkdirs() }
            transfer to localTarget
        }
        enqueueRemoteExports(downloadPairs, defaultConflictAction = TransferConflictAction.REPLACE)
    }

    val remoteDeletes = diffItems.filter { it.action == FolderSyncAction.DELETE_REMOTE }
    val localDeletes = diffItems.filter { it.action == FolderSyncAction.DELETE_LOCAL }
    if (remoteDeletes.isNotEmpty() || localDeletes.isNotEmpty()) {
        deviceScope.launch(Dispatchers.IO) {
            remoteDeletes.forEach { entry ->
                val target = "${directory.trimEnd('/')}/${entry.relativePath}"
                runCatching { operations.delete(target, stateSnap.accessMode, stateSnap.runAsPackage) }
            }
            localDeletes.forEach { entry ->
                val localTarget = File(localDir, entry.relativePath)
                if (localTarget.exists()) runCatching { LocalTrashUtils.deleteSafely(localTarget) }
            }
            if (remoteDeletes.isNotEmpty()) refreshTransferredDirectory(device, directory)
            if (localDeletes.isNotEmpty()) _effect.emit(FileManagerEffect.LocalFilesChanged)
        }
    }

    deviceScope.launch {
        _effect.emit(FileManagerEffect.ShowSuccessTips(strings.folderSyncQueued(diffItems.size)))
    }
}

internal fun FileManagerViewModel.extractArchiveEntry(entryName: String) {
    val archiveFile = _state.value.archivePreviewFile ?: return
    deviceScope.launch(Dispatchers.IO) {
        try {
            val extracted = ArchiveUtils.extractEntry(archiveFile, entryName, AppSettings.getExportDirectory())
            _effect.emit(FileManagerEffect.LocalFilesChanged)
            _effect.emit(FileManagerEffect.ShowSuccessTips("${strings.archiveExtracted}: ${extracted.name}"))
        } catch (e: Exception) {
            _effect.emit(FileManagerEffect.ShowErrorTips("${strings.archiveExtractFailed}: ${e.message.orEmpty()}"))
        }
    }
}

internal fun FileManagerViewModel.searchRecursive(query: String) {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) {
        _state.update { it.copy(recursiveSearchResults = emptyList(), isRecursiveSearching = false) }
        return
    }
    val stateSnap = _state.value
    _state.update { it.copy(isRecursiveSearching = true) }
    deviceScope.launch(Dispatchers.IO) {
        try {
            val raw = adbDevicePoller.searchFiles(
                directoryPath = directoryPath,
                query = trimmed,
                accessMode = stateSnap.accessMode,
                runAsPackage = stateSnap.runAsPackage
            )
            val parsed = FileUtils.parseStatOutput(raw)
            _state.update {
                it.copy(
                    recursiveSearchResults = parsed,
                    isRecursiveSearching = false
                )
            }
        } catch (e: Exception) {
            _state.update { it.copy(isRecursiveSearching = false) }
            _effect.emit(FileManagerEffect.ShowErrorTips("${strings.searchFailed}: ${e.message.orEmpty()}"))
        }
    }
}

internal fun FileManagerViewModel.navigateToFileLocation(fullPath: String) {
    val cleanPath = fullPath.trim().removePrefix("/")
    val isDirectory = _state.value.recursiveSearchResults
        .find { it.fileName == fullPath || it.fileName == cleanPath }?.isDir == true
    _state.update { it.copy(showSearchDialog = false, recursiveSearchResults = emptyList()) }
    if (cleanPath.isEmpty()) {
        resetDirectory("")
        return
    }
    if (isDirectory) {
        resetDirectory(cleanPath)
    } else {
        val parentDir = if (cleanPath.contains('/')) cleanPath.substringBeforeLast('/') else ""
        val targetFileName = cleanPath.substringAfterLast('/')
        _state.update { it.copy(highlightedFileName = targetFileName) }
        resetDirectory(parentDir)
    }
}
