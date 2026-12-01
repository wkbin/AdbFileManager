package viewmodel

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import model.AppInfo
import model.AppListFilter
import model.AppSettings
import model.Bookmark
import model.FileItem
import model.FileTransferProgress
import model.FileTransferState
import model.FileUtils
import model.RemoteAccessMode
import model.SortType
import model.StringsManager
import model.TransferDirection
import model.TransferQueueManager
import model.TransferTask
import model.LocalDestinationException
import model.LocalDestinationFailure
import model.validateLocalDestinationDirectory
import model.encodeTextLosslessly
import model.normalizeDetectedTextEncoding
import org.mozilla.universalchardet.UniversalDetector
import data.remote.adb.AdbDevicePoller
import data.repository.BookmarkRepository
import utils.ApkInspector
import utils.ArchiveUtils
import view.LoadState
import view.effect.FileManagerEffect
import view.intent.FileManagerIntent
import view.state.FileManagerState
import java.awt.Desktop
import java.io.File
import java.nio.charset.Charset
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

class FileManagerViewModel(
    private val adbDevicePoller: AdbDevicePoller,
    private val bookmarkRepository: BookmarkRepository
) : ViewModel() {

    private val _state = MutableStateFlow(FileManagerState())
    val state: StateFlow<FileManagerState> = _state.asStateFlow()

    private val _effect = MutableSharedFlow<FileManagerEffect>(replay = 0, extraBufferCapacity = 64)
    val effect: SharedFlow<FileManagerEffect> = _effect.asSharedFlow()

    private val _directoryList = mutableStateListOf<String>()
    val directoryList: SnapshotStateList<String> = _directoryList

    private val _transferProgress = FileTransferProgress()
    val transferProgress: StateFlow<FileTransferState> = _transferProgress.state
    val transferQueue = TransferQueueManager()
    val transferTasks: StateFlow<List<TransferTask>> = transferQueue.tasks
    val transferQueueExpanded: StateFlow<Boolean> = transferQueue.expanded

    private data class QueuedTransfer(
        val taskId: String,
        val block: suspend CoroutineScope.(String) -> Unit
    )
    private val transferChannel = Channel<QueuedTransfer>(Channel.UNLIMITED)

    private var transferJob: Job? = null
    private var screenMirrorJob: Job? = null
    private var screenRecordJob: Job? = null
    private var activeScreenRecordRemotePath: String? = null
    private val appLabelSemaphore = Semaphore(2)
    private val appIconSemaphore = Semaphore(2)
    private val appDetailsRequested = Collections.synchronizedSet(mutableSetOf<String>())
    private val appInfoCache = ConcurrentHashMap<String, AppInfo>()
    private val backHistory = ArrayDeque<String>()
    private val forwardHistory = ArrayDeque<String>()

    private val directoryPath get() = _directoryList.joinToString("/")
    val currentDirectoryPath get() = if (directoryPath.isEmpty()) "/" else "/$directoryPath"

    init {
        startTransferQueueWorker()
        loadFiles()
        observeBookmarks()
    }

    private fun startTransferQueueWorker() {
        viewModelScope.launch(Dispatchers.IO) {
            for (queued in transferChannel) {
                val currentTask = transferQueue.tasks.value.firstOrNull { it.id == queued.taskId }
                if (currentTask == null || currentTask.isTerminal) continue
                val job = launch(Dispatchers.IO) {
                    try {
                        transferQueue.markRunning(queued.taskId)
                        queued.block(this, queued.taskId)
                        transferQueue.complete(queued.taskId)
                    } catch (cancelled: CancellationException) {
                        transferQueue.cancel(queued.taskId)
                    } catch (e: Exception) {
                        transferQueue.fail(queued.taskId, e.message ?: "Transfer failed")
                        _effect.emit(FileManagerEffect.ShowErrorTips(e.message ?: "Transfer failed"))
                    }
                }
                transferQueue.attachJob(queued.taskId, job)
                job.join()
            }
        }
    }

    private fun enqueueTransfer(
        title: String,
        direction: TransferDirection,
        totalBytes: Long = 0L,
        totalItems: Int = 1,
        retryPayload: (() -> Unit)? = null,
        block: suspend CoroutineScope.(String) -> Unit
    ) {
        val task = transferQueue.enqueue(
            title = title,
            direction = direction,
            totalBytes = totalBytes,
            totalItems = totalItems,
            retryPayload = retryPayload
        )
        transferChannel.trySend(QueuedTransfer(task.id, block))
    }

    private fun observeBookmarks() {
        bookmarkRepository.bookmarks.onEach { bookmarks ->
            _state.update {
                it.copy(
                    bookmarks = bookmarks,
                    currentPathBookmarked = bookmarkRepository.isBookmarked("/$directoryPath")
                )
            }
        }.launchIn(viewModelScope)
    }

    private fun checkCurrentPathBookmarked() {
        viewModelScope.launch {
            val isBookmarked = bookmarkRepository.isBookmarked("/$directoryPath")
            _state.update { it.copy(currentPathBookmarked = isBookmarked) }
        }
    }

    fun dispatch(intent: FileManagerIntent) {
        when (intent) {
            is FileManagerIntent.ResetDirectory -> resetDirectory(intent.path)
            FileManagerIntent.NavigateUp -> navigateUp()
            FileManagerIntent.NavigateBackHistory -> navigateBackHistory()
            FileManagerIntent.NavigateForwardHistory -> navigateForwardHistory()
            is FileManagerIntent.NavigateToPathIndex -> navigateToPathIndex(intent.index)
            is FileManagerIntent.SetAccessMode -> setAccessMode(intent.mode, intent.runAsPackage)
            FileManagerIntent.LoadFiles -> loadFiles()
            is FileManagerIntent.ImportFiles -> importFiles(intent.files)
            is FileManagerIntent.DeleteFile -> deleteFile(intent.fileName)
            is FileManagerIntent.RequestDeleteConfirmation -> {
                _state.update { it.copy(pendingDeleteFile = intent.fileName) }
            }

            FileManagerIntent.CancelDeleteConfirmation -> {
                _state.update { it.copy(pendingDeleteFile = null) }
            }

            is FileManagerIntent.NavigateTo -> navigateTo(intent.directoryName)
            is FileManagerIntent.ResetSortType -> setSortType(intent.type)
            is FileManagerIntent.ExportFile -> exportFile(
                intent.fileName,
                intent.destinationPath,
                intent.deleteRemoteAfterExport
            )
            is FileManagerIntent.LoadFileContent -> loadFileContent(
                intent.fileName,
                intent.useDetectedEncoding
            )
            is FileManagerIntent.OpenTruncatedLargeFile -> openTruncatedLargeFile(intent.fileName)
            FileManagerIntent.DismissLargeFilePrompt -> _state.update {
                it.copy(pendingLargeFileName = null, pendingLargeFileSize = "")
            }
            is FileManagerIntent.OpenWithSystemApp -> openWithSystemApp(intent.fileName)

            is FileManagerIntent.ChangeEncoding -> changeFileEncoding(intent.encoding)
            FileManagerIntent.CloseEditor -> _state.update { it.copy(fileContent = null, fileName = null, editorReadOnly = false) }
            is FileManagerIntent.SaveFile -> saveFile(intent.newContent)
            is FileManagerIntent.RequestRename -> {
                _state.update { it.copy(pendingRenameFile = intent.file) }
            }
            FileManagerIntent.DismissRenameDialog -> {
                _state.update { it.copy(pendingRenameFile = null) }
            }
            is FileManagerIntent.RenameFile -> renameFile(intent.oldName, intent.newName)
            FileManagerIntent.ShowCreateDirectoryDialog -> {
                _state.update { it.copy(showCreateDirectoryDialog = true) }
            }
            FileManagerIntent.ShowCreateFileDialog -> {
                _state.update { it.copy(showCreateFileDialog = true) }
            }
            FileManagerIntent.DismissCreateDialogs -> {
                _state.update { it.copy(showCreateDirectoryDialog = false, showCreateFileDialog = false) }
            }
            is FileManagerIntent.CreateDirectory -> createDirectory(intent.dirName)
            is FileManagerIntent.CreateFile -> createFile(intent.fileName, intent.content)
            FileManagerIntent.RequestBookmarkMenu -> {
                _state.update { it.copy(showBookmarkMenu = true) }
            }
            FileManagerIntent.DismissBookmarkMenu -> {
                _state.update { it.copy(showBookmarkMenu = false) }
            }
            FileManagerIntent.RequestAddBookmarkDialog -> {
                _state.update { it.copy(showAddBookmarkDialog = true) }
            }
            FileManagerIntent.DismissAddBookmarkDialog -> {
                _state.update { it.copy(showAddBookmarkDialog = false) }
            }
            is FileManagerIntent.AddBookmark -> addBookmark(intent.name)
            is FileManagerIntent.RemoveBookmark -> removeBookmark(intent.bookmark)
            is FileManagerIntent.NavigateToBookmark -> navigateToBookmark(intent.bookmark)
            is FileManagerIntent.RequestChangePermissions -> {
                _state.update { it.copy(pendingChangePermissionsFile = intent.file, showChangePermissionsDialog = true) }
            }
            FileManagerIntent.DismissChangePermissionsDialog -> {
                _state.update { it.copy(pendingChangePermissionsFile = null, showChangePermissionsDialog = false) }
            }
            is FileManagerIntent.ChangePermissions -> changePermissions(intent.fileName, intent.permissions)
            is FileManagerIntent.StartTransfer -> {
                _state.update { it.copy(isTransferring = true, transferringFileName = intent.fileName, showTransferDialog = true) }
            }
            FileManagerIntent.EndTransfer -> {
                cancelActiveTransfer()
            }
            is FileManagerIntent.InstallApk -> installApk(intent.fileName)
            is FileManagerIntent.RequestCopy -> {
                _state.update { it.copy(pendingCopyMoveFile = intent.file, isCopyOperation = true, showCopyMoveDialog = true) }
            }
            is FileManagerIntent.RequestMove -> {
                _state.update { it.copy(pendingCopyMoveFile = intent.file, isCopyOperation = false, showCopyMoveDialog = true) }
            }
            FileManagerIntent.DismissCopyMoveDialog -> {
                _state.update { it.copy(pendingCopyMoveFile = null, showCopyMoveDialog = false) }
            }
            is FileManagerIntent.CopyFile -> copyFile(intent.fileName, intent.destPath)
            is FileManagerIntent.MoveFile -> moveFile(intent.fileName, intent.destPath)
            FileManagerIntent.ToggleSelectionMode -> toggleSelectionMode()
            is FileManagerIntent.ToggleFileSelection -> toggleFileSelection(intent.fileName)
            FileManagerIntent.SelectAllFiles -> selectAllFiles()
            FileManagerIntent.ClearFileSelection -> clearFileSelection()
            FileManagerIntent.RequestBatchDeleteConfirmation -> requestBatchDeleteConfirmation()
            FileManagerIntent.CancelBatchDeleteConfirmation -> _state.update {
                it.copy(pendingBatchDeleteFiles = emptySet())
            }
            FileManagerIntent.BatchDeleteFiles -> batchDeleteFiles()
            is FileManagerIntent.BatchExportFiles -> batchExportFiles(intent.destinationPath)
            is FileManagerIntent.BatchMoveToLocal -> batchExportFiles(intent.destinationPath, deleteRemoteAfterExport = true)
            is FileManagerIntent.BatchCopyTo -> batchCopyMoveTo(intent.destinationPath, move = false)
            is FileManagerIntent.BatchMoveTo -> batchCopyMoveTo(intent.destinationPath, move = true)
            FileManagerIntent.ShowAppManager -> showAppManager()
            FileManagerIntent.DismissAppManager -> _state.update { it.copy(showAppManager = false) }
            is FileManagerIntent.ChangeAppListFilter -> changeAppListFilter(intent.filter)
            is FileManagerIntent.LoadAppDetails -> loadAppDetails(intent.packageName)
            is FileManagerIntent.UninstallApp -> uninstallApp(intent.packageName)
            is FileManagerIntent.BatchUninstallApps -> batchUninstallApps(intent.packageNames)
            is FileManagerIntent.BackupApk -> backupApk(intent.packageName, intent.destinationPath)
            is FileManagerIntent.BatchBackupApks -> batchBackupApks(intent.packageNames, intent.destinationDirectory)
            is FileManagerIntent.LaunchApp -> launchApp(intent.packageName)
            is FileManagerIntent.ForceStopApp -> forceStopApp(intent.packageName)
            is FileManagerIntent.ClearAppData -> clearAppData(intent.packageName)
            is FileManagerIntent.SetAppEnabled -> setAppEnabled(intent.packageName, intent.enabled)
            is FileManagerIntent.InspectLocalApk -> inspectLocalApk(intent.file)
            is FileManagerIntent.InspectRemoteApk -> inspectRemoteApk(intent.fileName)
            FileManagerIntent.DismissApkPreview -> _state.update { it.copy(pendingApkPreview = null) }
            is FileManagerIntent.InstallLocalApk -> installLocalApk(intent.file)
            FileManagerIntent.ShowDeviceInfo -> {
                _state.update { it.copy(showDeviceInfoDialog = true) }
                loadDeviceInfo()
            }
            FileManagerIntent.DismissDeviceInfo -> _state.update { it.copy(showDeviceInfoDialog = false) }
            FileManagerIntent.RefreshDeviceInfo -> loadDeviceInfo()
            is FileManagerIntent.RebootDevice -> rebootDevice(intent.mode)
            FileManagerIntent.TakeScreenshot -> takeScreenshot()
            FileManagerIntent.ToggleScreenRecord -> toggleScreenRecord()
            FileManagerIntent.ShowLogcat -> _state.update { it.copy(showLogcatDialog = true) }
            FileManagerIntent.DismissLogcat -> _state.update { it.copy(showLogcatDialog = false) }
            FileManagerIntent.ShowClipboardDialog -> _state.update { it.copy(showClipboardDialog = true) }
            FileManagerIntent.DismissClipboardDialog -> _state.update { it.copy(showClipboardDialog = false) }
            is FileManagerIntent.PushClipboard -> pushClipboard(intent.text)
            FileManagerIntent.ReadClipboard -> readClipboard()
            FileManagerIntent.ClearHighlightedFile -> _state.update { it.copy(highlightedFileName = null) }
            is FileManagerIntent.PreviewImage -> previewImage(intent.fileName)
            FileManagerIntent.DismissImagePreview -> dismissImagePreview()
            is FileManagerIntent.PreviewArchive -> previewArchive(intent.fileName)
            FileManagerIntent.DismissArchivePreview -> dismissArchivePreview()
            is FileManagerIntent.ExtractArchiveEntry -> extractArchiveEntry(intent.entryName)
            is FileManagerIntent.CancelTransferTask -> transferQueue.cancel(intent.taskId)
            is FileManagerIntent.RetryTransferTask -> transferQueue.retry(intent.taskId)
            FileManagerIntent.ClearFinishedTransfers -> transferQueue.clearFinished()
            FileManagerIntent.ToggleTransferQueueExpanded -> transferQueue.toggleExpanded()
            FileManagerIntent.ShowSearchDialog -> _state.update { it.copy(showSearchDialog = true) }
            FileManagerIntent.DismissSearchDialog -> _state.update { it.copy(showSearchDialog = false, recursiveSearchResults = emptyList(), isRecursiveSearching = false) }
            is FileManagerIntent.SearchRecursive -> searchRecursive(intent.query)
            is FileManagerIntent.NavigateToFileLocation -> navigateToFileLocation(intent.fullPath)
            // Scrcpy
            FileManagerIntent.StartScreenMirror -> startScreenMirror()
            FileManagerIntent.DismissScrcpyDialog -> {
                screenMirrorJob?.cancel()
                screenMirrorJob = null
                _state.update {
                    it.copy(showScrcpyDialog = false, scrcpyError = null, scrcpyPhase = view.state.ScrcpyPhase.IDLE)
                }
            }
            FileManagerIntent.RetryScrcpy -> startScreenMirror()
        }
    }

    fun reloadPreferences() {
        _state.update { it.copy(sortType = AppSettings.defaultSortType) }
        loadFiles()
    }

    fun logcatFlow(): kotlinx.coroutines.flow.Flow<String> = adbDevicePoller.logcatFlow()

    suspend fun clearLogcat() = adbDevicePoller.clearLogcat()

    private fun changePermissions(fileName: String, permissions: String) {
        _state.update { it.copy(operationInProgress = true, showChangePermissionsDialog = false) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                adbDevicePoller.changePermissions(directoryPath, fileName, permissions)
                // 添加延迟，确保权限修改生效
                kotlinx.coroutines.delay(500)
                loadFiles()
                _effect.emit(FileManagerEffect.ShowSuccessTips(StringsManager.strings.value.permissionChangeSuccess))
            } catch (e: Exception) {
                _effect.emit(FileManagerEffect.ShowErrorTips(StringsManager.strings.value.permissionChangeFailed(e.message ?: "")))
            } finally {
                _state.update { it.copy(operationInProgress = false) }
            }
        }
    }

    private fun addBookmark(name: String) {
        viewModelScope.launch {
            try {
                bookmarkRepository.addBookmark(name, "/$directoryPath")
                _state.update { it.copy(showAddBookmarkDialog = false) }
                _effect.emit(FileManagerEffect.ShowSuccessTips(StringsManager.strings.value.bookmarkAddedSuccess))
            } catch (e: Exception) {
                _effect.emit(FileManagerEffect.ShowErrorTips(StringsManager.strings.value.bookmarkAddedFailed(e.message ?: "")))
            }
        }
    }

    private fun removeBookmark(bookmark: Bookmark) {
        viewModelScope.launch {
            try {
                bookmarkRepository.removeBookmark(bookmark)
                _effect.emit(FileManagerEffect.ShowSuccessTips(StringsManager.strings.value.bookmarkRemovedSuccess))
            } catch (e: Exception) {
                _effect.emit(FileManagerEffect.ShowErrorTips(StringsManager.strings.value.bookmarkRemovedFailed(e.message ?: "")))
            }
        }
    }

    private fun navigateToBookmark(bookmark: Bookmark) {
        _state.update { it.copy(showBookmarkMenu = false) }
        resetDirectory(bookmark.path.removePrefix("/"))
    }

    private fun setSortType(type: SortType) {
        _state.update { it.copy(sortType = type) }
        loadFiles()
    }


    private fun setAccessMode(mode: RemoteAccessMode, runAsPackage: String) {
        _state.update { it.copy(accessMode = mode, runAsPackage = runAsPackage.trim()) }
        loadFiles()
    }

    private fun recordHistoryBeforeChange(previousPath: String) {
        if (backHistory.lastOrNull() != previousPath) {
            backHistory.addLast(previousPath)
            if (backHistory.size > 50) backHistory.removeFirst()
        }
        forwardHistory.clear()
        updateHistoryFlags()
    }

    private fun updateHistoryFlags() {
        _state.update {
            it.copy(
                canNavigateBack = backHistory.isNotEmpty(),
                canNavigateForward = forwardHistory.isNotEmpty()
            )
        }
    }

    private fun navigateBackHistory() {
        val target = backHistory.removeLastOrNull() ?: return
        forwardHistory.addLast(currentDirectoryPath)
        applyDirectoryPath(target, recordHistory = false)
        updateHistoryFlags()
    }

    private fun navigateForwardHistory() {
        val target = forwardHistory.removeLastOrNull() ?: return
        backHistory.addLast(currentDirectoryPath)
        applyDirectoryPath(target, recordHistory = false)
        updateHistoryFlags()
    }

    private fun applyDirectoryPath(path: String, recordHistory: Boolean = true) {
        if (recordHistory) recordHistoryBeforeChange(currentDirectoryPath)
        val pathSegments = path.trim().split("/").filter { it.isNotEmpty() }
        _directoryList.clear()
        _directoryList.addAll(pathSegments)
        AppSettings.lastRemoteDir = currentDirectoryPath
        loadFiles()
        checkCurrentPathBookmarked()
    }

    private fun resetDirectory(directoryPath: String) {
        val previous = currentDirectoryPath
        viewModelScope.launch {
            try {
                val newPath = directoryPath.trim()
                if (newPath.isNotEmpty() || newPath == "/") {
                    val stateSnap = _state.value
                    val hasPermission = withContext(Dispatchers.IO) {
                        adbDevicePoller.checkPermission(newPath, stateSnap.accessMode, stateSnap.runAsPackage)
                    }
                    if (!hasPermission) {
                        _effect.emit(FileManagerEffect.ShowErrorTips(StringsManager.strings.value.pathInvalid(newPath)))
                        return@launch
                    }
                    recordHistoryBeforeChange(previous)
                    val pathSegments = newPath.split("/").filter { it.isNotEmpty() }
                    _directoryList.clear()
                    _directoryList.addAll(pathSegments)
                    AppSettings.lastRemoteDir = currentDirectoryPath
                    loadFiles()
                    checkCurrentPathBookmarked()
                }
            } catch (e: Exception) {
                _effect.emit(FileManagerEffect.ShowErrorTips(StringsManager.strings.value.pathInvalid(e.message ?: "")))
            }
        }
    }

    fun loadFileContent(
        fileName: String,
        useDetectedEncoding: Boolean
    ) {
        val fileItem = (_state.value.files as? LoadState.Success)?.data
            ?.find { it.fileName == fileName }
        val fileSize = fileItem?.sizeBytes ?: 0L
        if (fileSize > LARGE_EDITOR_THRESHOLD_BYTES) {
            _state.update {
                it.copy(
                    pendingLargeFileName = fileName,
                    pendingLargeFileSize = fileItem?.size ?: model.formatBytes(fileSize)
                )
            }
            return
        }
        pullAndOpenInEditor(fileName, useDetectedEncoding, truncateBytes = null)
    }

    private fun openTruncatedLargeFile(fileName: String) {
        _state.update { it.copy(pendingLargeFileName = null, pendingLargeFileSize = "") }
        pullAndOpenInEditor(fileName, useDetectedEncoding = true, truncateBytes = TRUNCATED_PREVIEW_BYTES)
    }

    private fun pullAndOpenInEditor(
        fileName: String,
        useDetectedEncoding: Boolean,
        truncateBytes: Int?
    ) {
        val fileSize = (_state.value.files as? LoadState.Success)?.data
            ?.find { it.fileName == fileName }?.sizeBytes ?: 0L
        val stateSnap = _state.value
        val filePath = "${directoryPath}/${fileName}"
        _state.update { it.copy(operationInProgress = true) }
        viewModelScope.launch(Dispatchers.IO) {
            val tempFile = File.createTempFile("pull_", ".tmp")
            try {
                if (stateSnap.accessMode == RemoteAccessMode.STANDARD) {
                    adbDevicePoller.pullWithProgress(
                        filePath,
                        tempFile.absolutePath,
                        data.remote.adb.AdbTransferProgress { }
                    ).collect { }
                } else {
                    adbDevicePoller.pull(filePath, tempFile.absolutePath, stateSnap.accessMode, stateSnap.runAsPackage)
                }
                val bytesToDecode = if (truncateBytes != null && tempFile.length() > truncateBytes) {
                    tempFile.inputStream().use { input ->
                        ByteArray(truncateBytes).also { buf ->
                            var read = 0
                            while (read < truncateBytes) {
                                val r = input.read(buf, read, truncateBytes - read)
                                if (r <= 0) break
                                read += r
                            }
                            if (read < truncateBytes) return@use buf.copyOf(read)
                        }
                    }
                } else {
                    null
                }
                val encoding = if (useDetectedEncoding) {
                    detectEncoding(tempFile)
                } else {
                    _state.value.fileEncoding
                }
                val content = if (bytesToDecode != null) {
                    String(bytesToDecode, Charset.forName(encoding))
                } else {
                    tempFile.readText(Charset.forName(encoding))
                }
                _state.update {
                    it.copy(
                        fileName = fileName,
                        fileEncoding = encoding,
                        fileContent = content,
                        editorReadOnly = truncateBytes != null || fileSize > LARGE_EDITOR_THRESHOLD_BYTES
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _effect.emit(FileManagerEffect.ShowErrorTips(e.message.toString()))
            } finally {
                _state.update { it.copy(operationInProgress = false) }
                tempFile.delete()
            }
        }
    }

    private fun openWithSystemApp(fileName: String) {
        val stateSnap = _state.value
        val remotePath = "${directoryPath}/$fileName"
        val previewDir = File(System.getProperty("java.io.tmpdir"), "afm_preview").apply { mkdirs() }
        val localTarget = File(previewDir, fileName)
        enqueueTransfer(
            title = fileName,
            direction = TransferDirection.DOWNLOAD,
            totalBytes = ((_state.value.files as? LoadState.Success)?.data?.find { it.fileName == fileName }?.sizeBytes ?: 0L)
        ) { taskId ->
            if (stateSnap.accessMode == RemoteAccessMode.STANDARD) {
                val total = ((_state.value.files as? LoadState.Success)?.data?.find { it.fileName == fileName }?.sizeBytes ?: 0L)
                adbDevicePoller.pullWithProgress(remotePath, localTarget.absolutePath) { pct ->
                    transferQueue.updateProgress(taskId, (pct / 100f * total).toLong(), totalBytes = total)
                }.collect { }
            } else {
                adbDevicePoller.pull(remotePath, localTarget.absolutePath, stateSnap.accessMode, stateSnap.runAsPackage)
            }
            withContext(Dispatchers.IO) {
                if (Desktop.isDesktopSupported()) {
                    Desktop.getDesktop().open(localTarget)
                } else {
                    _effect.emit(FileManagerEffect.ShowErrorTips("Desktop open is not supported on this platform"))
                }
            }
        }
    }

    private fun detectEncoding(file: File): String {
        val detector = UniversalDetector(null)
        file.inputStream().use { input ->
            val buffer = ByteArray(4096)
            var nread: Int
            while (input.read(buffer).also { nread = it } > 0) {
                detector.handleData(buffer, 0, nread)
            }
        }
        detector.dataEnd()
        return normalizeDetectedTextEncoding(detector.detectedCharset)
    }

    private fun importFiles(files: List<File>) {
        if (files.isEmpty()) return
        val targetRemoteBase = directoryPath
        val totalSize = files.sumOf { f ->
            if (f.isDirectory) f.walkTopDown().filter { it.isFile }.sumOf { it.length() } else f.length()
        }
        val title = if (files.size == 1) files.first().name else "${files.first().name} (+${files.size - 1})"
        enqueueTransfer(
            title = title,
            direction = TransferDirection.UPLOAD,
            totalBytes = totalSize,
            totalItems = files.size,
            retryPayload = { importFiles(files) }
        ) { taskId ->
            var completedRootBytes = 0L
            for ((index, file) in files.withIndex()) {
                val destPath = "$targetRemoteBase/${file.name}"
                if (file.isFile) {
                    val fileSize = file.length()
                    transferQueue.updateProgress(
                        taskId = taskId,
                        bytesTransferred = completedRootBytes,
                        totalBytes = totalSize,
                        completedItems = index,
                        totalItems = files.size,
                        currentItemLabel = file.name
                    )
                    adbDevicePoller.pushWithProgress(file.canonicalPath, destPath) { percent ->
                        val currentBytes = completedRootBytes + (fileSize * percent / 100L)
                        transferQueue.updateProgress(
                            taskId = taskId,
                            bytesTransferred = currentBytes,
                            totalBytes = totalSize,
                            completedItems = index,
                            totalItems = files.size,
                            currentItemLabel = file.name
                        )
                    }.collect { }
                    completedRootBytes += fileSize
                } else if (file.isDirectory) {
                    adbDevicePoller.pushDirectoryWithProgress(file, destPath) { curName, doneBytes, _, doneFiles, totalDirFiles ->
                        transferQueue.updateProgress(
                            taskId = taskId,
                            bytesTransferred = completedRootBytes + doneBytes,
                            totalBytes = totalSize,
                            completedItems = index,
                            totalItems = files.size,
                            currentItemLabel = "$curName ($doneFiles/$totalDirFiles)"
                        )
                    }
                    completedRootBytes += file.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                }
            }
            val firstImportedFileName = files.firstOrNull()?.name
            if (firstImportedFileName != null && targetRemoteBase == directoryPath) {
                _state.update { it.copy(highlightedFileName = firstImportedFileName) }
            }
            if (targetRemoteBase == directoryPath) loadFiles()
            _effect.emit(FileManagerEffect.ShowSuccessTips(StringsManager.strings.value.fileImportSuccess))
        }
    }

    private fun exportFile(
        fileName: String,
        destinationPath: String,
        deleteRemoteAfterExport: Boolean = false
    ) {
        val fileItem = (_state.value.files as? LoadState.Success)?.data
            ?.find { it.fileName == fileName }
        val fileSize = fileItem?.sizeBytes ?: 0L
        val isDir = fileItem?.isDir == true
        val srcRemoteDir = directoryPath
        val srcRemotePath = "$srcRemoteDir/$fileName"
        val accessMode = _state.value.accessMode
        val runAsPackage = _state.value.runAsPackage
        val destination = File(destinationPath).absoluteFile
        val destinationExistedBefore = destination.exists()

        enqueueTransfer(
            title = fileName,
            direction = TransferDirection.DOWNLOAD,
            totalBytes = fileSize,
            retryPayload = { exportFile(fileName, destinationPath, deleteRemoteAfterExport) }
        ) { taskId ->
            try {
                val destinationDirectory = destination.parentFile
                    ?: throw LocalDestinationException(LocalDestinationFailure.NOT_DIRECTORY, destination)
                validateLocalDestinationDirectory(destinationDirectory)
                if (isDir) {
                    if (accessMode == RemoteAccessMode.STANDARD) {
                        adbDevicePoller.pullDirectoryWithProgress(srcRemotePath, destination) { curName, doneBytes, totalDirBytes, doneFiles, totalDirFiles ->
                            transferQueue.updateProgress(
                                taskId = taskId,
                                bytesTransferred = doneBytes,
                                totalBytes = totalDirBytes,
                                completedItems = doneFiles,
                                totalItems = totalDirFiles,
                                currentItemLabel = "$curName ($doneFiles/$totalDirFiles)"
                            )
                        }
                    } else {
                        adbDevicePoller.pull(srcRemotePath, destinationPath, accessMode, runAsPackage)
                    }
                } else {
                    if (accessMode == RemoteAccessMode.STANDARD) {
                        adbDevicePoller.pullWithProgress(srcRemotePath, destinationPath) { percent ->
                            transferQueue.updateProgress(
                                taskId = taskId,
                                bytesTransferred = (percent / 100f * fileSize).toLong(),
                                totalBytes = fileSize
                            )
                        }.collect { }
                    } else {
                        adbDevicePoller.pull(srcRemotePath, destinationPath, accessMode, runAsPackage)
                    }
                }
                if (deleteRemoteAfterExport) {
                    adbDevicePoller.delete(srcRemotePath, accessMode, runAsPackage)
                    if (srcRemoteDir == directoryPath) loadFiles()
                }
                _effect.emit(FileManagerEffect.LocalFilesChanged)
            } catch (e: CancellationException) {
                if (!destinationExistedBefore) destination.deleteRecursively()
                throw e
            } catch (e: Exception) {
                val msg = StringsManager.strings.value.fileExportFailed(exportErrorMessage(e))
                throw IllegalStateException(msg, e)
            }
        }
    }

    /**
     * Synchronous version of exportFile for DND (Drag and Drop).
     * Called from PlaceholderTransferable.getTransferData() via runBlocking,
     * running on the AWT DnD thread (not Compose main thread).
     */
    suspend fun exportFileSync(fileName: String, destinationPath: String) {
        val fileSize = (_state.value.files as? LoadState.Success)?.data
            ?.find { it.fileName == fileName }?.sizeBytes ?: 0L
        val task = transferQueue.enqueue(title = fileName, direction = TransferDirection.DOWNLOAD, totalBytes = fileSize)
        transferQueue.markRunning(task.id, totalBytes = fileSize)
        try {
            File(destinationPath).absoluteFile.parentFile?.let(::validateLocalDestinationDirectory)
            val stateSnap = _state.value
            adbDevicePoller.pull("${directoryPath}/${fileName}", destinationPath, stateSnap.accessMode, stateSnap.runAsPackage)
            transferQueue.complete(task.id)
        } catch (e: Exception) {
            transferQueue.fail(task.id, e.message ?: "Export failed")
            throw e
        }
    }

    private fun launchTransfer(block: suspend CoroutineScope.() -> Unit) {
        transferJob?.cancel()
        val job = viewModelScope.launch(Dispatchers.IO, block = block)
        transferJob = job
        job.invokeOnCompletion {
            if (transferJob === job) transferJob = null
        }
    }

    private fun cancelActiveTransfer() {
        transferJob?.cancel(CancellationException("Transfer cancelled by user"))
        _transferProgress.reset()
        _state.update {
            it.copy(
                operationInProgress = false,
                isTransferring = false,
                transferringFileName = null,
                showTransferDialog = false
            )
        }
    }

    private fun exportErrorMessage(error: Exception): String {
        if (error !is LocalDestinationException) return error.message.orEmpty()
        val path = error.directory.absolutePath
        return when (error.failure) {
            LocalDestinationFailure.NOT_FOUND -> StringsManager.strings.value.localDirectoryNotFound(path)
            LocalDestinationFailure.NOT_DIRECTORY -> StringsManager.strings.value.localDestinationNotDirectory(path)
            LocalDestinationFailure.NOT_WRITABLE -> StringsManager.strings.value.localDirectoryNotWritable(path)
        }
    }

    private fun deleteFile(fileName: String) {
        val stateSnap = _state.value
        _state.update { it.copy(operationInProgress = true, pendingDeleteFile = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                adbDevicePoller.delete("${directoryPath}/${fileName}", stateSnap.accessMode, stateSnap.runAsPackage)
                loadFiles()
                _effect.emit(FileManagerEffect.ShowSuccessTips(StringsManager.strings.value.fileDeleteSuccess))
            } catch (e: Exception) {
                _effect.emit(FileManagerEffect.ShowErrorTips(StringsManager.strings.value.fileDeleteFailed(e.message ?: "")))
            } finally {
                _state.update { it.copy(operationInProgress = false) }
            }
        }
    }

    private fun navigateTo(directoryName: String) {
        recordHistoryBeforeChange(currentDirectoryPath)
        val isSymlink = directoryName.contains("/") || directoryName.contains("\\")

        if (isSymlink) {
            if (directoryName.startsWith("/")) {
                _directoryList.clear()
                val pathComponents =
                    directoryName.substring(1).split("/").filter { it.isNotEmpty() }
                _directoryList.addAll(pathComponents)
            } else {
                val pathComponents = directoryName.split("/").filter { it.isNotEmpty() }

                for (component in pathComponents) {
                    when (component) {
                        "." -> continue
                        ".." -> {
                            removeLastDirectory()
                        }

                        else -> _directoryList.add(component)
                    }
                }
            }
        } else {
            _directoryList.add(directoryName)
        }

        AppSettings.lastRemoteDir = currentDirectoryPath
        loadFiles()
        checkCurrentPathBookmarked()
    }

    private fun navigateToPathIndex(index: Int) {
        if (index < -1 || index >= _directoryList.size) {
            viewModelScope.launch {
                _effect.emit(FileManagerEffect.ShowErrorTips(StringsManager.strings.value.pathInvalidIndex))
            }
            return
        }
        recordHistoryBeforeChange(currentDirectoryPath)
        if (index == -1) {
            _directoryList.clear()
        } else {
            while (_directoryList.size > index + 1) {
                if (!removeLastDirectory()) break
            }
        }
        AppSettings.lastRemoteDir = currentDirectoryPath
        loadFiles()
        checkCurrentPathBookmarked()
    }

    private fun navigateUp() {
        val previous = currentDirectoryPath
        if (removeLastDirectory()) {
            recordHistoryBeforeChange(previous)
            AppSettings.lastRemoteDir = currentDirectoryPath
            loadFiles()
            checkCurrentPathBookmarked()
        } else {
            viewModelScope.launch(Dispatchers.IO) {
                _effect.emit(FileManagerEffect.ShowErrorTips(StringsManager.strings.value.pathAlreadyRoot))
            }
        }
    }

    private fun changeFileEncoding(encoding: String) {
        if (!Charset.isSupported(encoding)) {
            viewModelScope.launch {
                _effect.emit(FileManagerEffect.ShowErrorTips(StringsManager.strings.value.editorUnsupportedEncoding(encoding)))
            }
            return
        }
        val currentFileName = _state.value.fileName ?: return
        _state.update { it.copy(fileEncoding = encoding, operationInProgress = true) }
        val tempFile = File.createTempFile("redecode_", ".tmp")
        viewModelScope.launch(Dispatchers.IO) {
            try {
                adbDevicePoller.pull("${directoryPath}/${currentFileName}", tempFile.absolutePath)
                val content = tempFile.readText(Charset.forName(encoding))
                _state.update { it.copy(fileContent = content) }
            } catch (e: Exception) {
                _effect.emit(
                    FileManagerEffect.ShowErrorTips(
                        StringsManager.strings.value.editorReloadEncodingFailed(encoding, e.message.orEmpty())
                    )
                )
            } finally {
                tempFile.delete()
                _state.update { it.copy(operationInProgress = false) }
            }
        }
    }

    private fun removeLastDirectory(): Boolean {
        val lastIndex = _directoryList.lastIndex
        if (lastIndex < 0) return false
        _directoryList.removeAt(lastIndex)
        return true
    }

    private fun loadFiles() {
        val stateSnap = _state.value
        viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(files = LoadState.Loading) }
            try {
                val result = adbDevicePoller.loadFiles(
                    directoryPath = directoryPath,
                    showHiddenFiles = AppSettings.showHiddenFiles,
                    accessMode = stateSnap.accessMode,
                    runAsPackage = stateSnap.runAsPackage
                )
                val list = FileUtils.parseStatOutput(result)
                if (list.isEmpty()) {
                    _state.update { it.copy(files = LoadState.Empty) }
                } else {
                    _state.update { state ->
                        state.copy(files = LoadState.Success(FileUtils.sortFiles(list, state.sortType)))
                    }
                }
            } catch (e: Exception) {
                _state.update { it.copy(files = LoadState.Error(e)) }
            }
        }
    }

    private fun saveFile(newContent: String) {
        val currentFileName = _state.value.fileName ?: return
        _state.update { it.copy(operationInProgress = true) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val tempFile = File.createTempFile("save_", ".tmp")
                try {
                    val originalEncoding = _state.value.fileEncoding
                    val encoded = encodeTextLosslessly(newContent, originalEncoding)
                    tempFile.writeBytes(encoded.bytes)
                    adbDevicePoller.push(tempFile.absolutePath, "${directoryPath}/${currentFileName}")
                    _state.update {
                        it.copy(fileContent = newContent, fileEncoding = encoded.encoding)
                    }
                    val message = if (encoded.upgradedToUtf8) {
                        StringsManager.strings.value.editorSavedAsUtf8(originalEncoding)
                    } else {
                        StringsManager.strings.value.fileSaveSuccess
                    }
                    _effect.emit(FileManagerEffect.ShowSuccessTips(message))
                } finally {
                    tempFile.delete()
                }
            } catch (e: Exception) {
                _effect.emit(FileManagerEffect.ShowErrorTips(StringsManager.strings.value.fileSaveFailed(e.message ?: "")))
            } finally {
                _state.update { it.copy(operationInProgress = false) }
            }
        }
    }

    private fun createDirectory(dirName: String) {
        val stateSnap = _state.value
        _state.update { it.copy(operationInProgress = true, showCreateDirectoryDialog = false) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                adbDevicePoller.createDirectory(directoryPath, dirName, stateSnap.accessMode, stateSnap.runAsPackage)
                _state.update { it.copy(highlightedFileName = dirName) }
                loadFiles()
                _effect.emit(FileManagerEffect.ShowSuccessTips(StringsManager.strings.value.folderCreatedSuccess))
            } catch (e: Exception) {
                _effect.emit(FileManagerEffect.ShowErrorTips(StringsManager.strings.value.folderCreatedFailed(e.message ?: "")))
            } finally {
                _state.update { it.copy(operationInProgress = false) }
            }
        }
    }

    private fun createFile(fileName: String, content: String) {
        _state.update { it.copy(operationInProgress = true, showCreateFileDialog = false) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                adbDevicePoller.createFile(directoryPath, fileName, content)
                _state.update { it.copy(highlightedFileName = fileName) }
                loadFiles()
                _effect.emit(FileManagerEffect.ShowSuccessTips(StringsManager.strings.value.fileCreatedSuccess))
            } catch (e: Exception) {
                _effect.emit(FileManagerEffect.ShowErrorTips(StringsManager.strings.value.fileCreatedFailed(e.message ?: "")))
            } finally {
                _state.update { it.copy(operationInProgress = false) }
            }
        }
    }

    private fun renameFile(oldName: String, newName: String) {
        val stateSnap = _state.value
        _state.update { it.copy(operationInProgress = true, pendingRenameFile = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                adbDevicePoller.renameFile(directoryPath, oldName, newName, stateSnap.accessMode, stateSnap.runAsPackage)
                _state.update { it.copy(highlightedFileName = newName) }
                loadFiles()
                _effect.emit(FileManagerEffect.ShowSuccessTips(StringsManager.strings.value.renameSuccess))
            } catch (e: Exception) {
                _effect.emit(FileManagerEffect.ShowErrorTips(StringsManager.strings.value.renameFailed(e.message ?: "")))
            } finally {
                _state.update { it.copy(operationInProgress = false) }
            }
        }
    }

    private fun installApk(fileName: String) {
        _state.update { it.copy(operationInProgress = true) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val filePath = "${directoryPath}/$fileName"
                val result = adbDevicePoller.installApk(filePath)
                _effect.emit(FileManagerEffect.ShowSuccessTips(
                    StringsManager.strings.value.apkInstallSuccess
                ))
                println("APK install result: $result")
            } catch (e: Exception) {
                _effect.emit(FileManagerEffect.ShowErrorTips(
                    StringsManager.strings.value.apkInstallFailed(e.message ?: "")
                ))
            } finally {
                _state.update { it.copy(operationInProgress = false) }
            }
        }
    }

    private fun copyFile(fileName: String, destPath: String) {
        _state.update { it.copy(operationInProgress = true, showCopyMoveDialog = false) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                adbDevicePoller.copyFile("${directoryPath}/$fileName", destPath)
                loadFiles()
                _effect.emit(FileManagerEffect.ShowSuccessTips(StringsManager.strings.value.copySuccess))
            } catch (e: Exception) {
                _effect.emit(FileManagerEffect.ShowErrorTips(StringsManager.strings.value.copyFailed(e.message ?: "")))
            } finally {
                _state.update { it.copy(operationInProgress = false, pendingCopyMoveFile = null) }
            }
        }
    }

    private fun moveFile(fileName: String, destPath: String) {
        _state.update { it.copy(operationInProgress = true, showCopyMoveDialog = false) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                adbDevicePoller.moveFile("${directoryPath}/$fileName", destPath)
                loadFiles()
                _effect.emit(FileManagerEffect.ShowSuccessTips(StringsManager.strings.value.moveSuccess))
            } catch (e: Exception) {
                _effect.emit(FileManagerEffect.ShowErrorTips(StringsManager.strings.value.moveFailed(e.message ?: "")))
            } finally {
                _state.update { it.copy(operationInProgress = false, pendingCopyMoveFile = null) }
            }
        }
    }

    private fun toggleSelectionMode() {
        _state.update {
            val enabled = !it.selectionMode
            it.copy(
                selectionMode = enabled,
                selectedFiles = if (enabled) it.selectedFiles else emptySet(),
                pendingBatchDeleteFiles = emptySet()
            )
        }
    }

    private fun toggleFileSelection(fileName: String) {
        _state.update { state ->
            val newSelected = if (fileName in state.selectedFiles) {
                state.selectedFiles - fileName
            } else {
                state.selectedFiles + fileName
            }
            state.copy(selectedFiles = newSelected)
        }
    }

    private fun selectAllFiles() {
        val files = _state.value.files
        if (files is LoadState.Success) {
            val allNames = files.data.map { it.fileName }.toSet()
            _state.update { it.copy(selectedFiles = allNames) }
        }
    }

    private fun clearFileSelection() {
        _state.update { it.copy(selectedFiles = emptySet()) }
    }

    private fun requestBatchDeleteConfirmation() {
        val selected = _state.value.selectedFiles
        if (selected.isNotEmpty()) {
            _state.update { it.copy(pendingBatchDeleteFiles = selected) }
        }
    }

    private fun batchDeleteFiles() {
        val files = _state.value.pendingBatchDeleteFiles.toList()
        if (files.isEmpty()) return
        val stateSnap = _state.value
        _state.update {
            it.copy(operationInProgress = true, pendingDeleteFile = null, pendingBatchDeleteFiles = emptySet())
        }
        viewModelScope.launch(Dispatchers.IO) {
            val failures = mutableListOf<String>()
            for (fileName in files) {
                try {
                    adbDevicePoller.delete("${directoryPath}/$fileName", stateSnap.accessMode, stateSnap.runAsPackage)
                } catch (_: Exception) {
                    failures += fileName
                }
            }
            try {
                loadFiles()
                if (failures.isEmpty()) {
                    _state.update { it.copy(selectedFiles = emptySet(), selectionMode = false) }
                    _effect.emit(FileManagerEffect.ShowSuccessTips("已删除 ${files.size} 个项目"))
                } else {
                    _state.update { it.copy(selectedFiles = failures.toSet()) }
                    _effect.emit(FileManagerEffect.ShowErrorTips(
                        "已删除 ${files.size - failures.size} 个项目，${failures.size} 个失败：${failures.joinToString()}"
                    ))
                }
            } finally {
                _state.update { it.copy(operationInProgress = false) }
            }
        }
    }

    private fun batchExportFiles(destinationPath: String, deleteRemoteAfterExport: Boolean = false) {
        val files = _state.value.selectedFiles.toList()
        if (files.isEmpty() || destinationPath.isBlank()) return
        val fileMetadata = (_state.value.files as? LoadState.Success)?.data
            ?.associateBy { it.fileName }
            .orEmpty()
        val srcRemoteDir = directoryPath
        val accessMode = _state.value.accessMode
        val runAsPackage = _state.value.runAsPackage
        val totalSize = files.sumOf { fileMetadata[it]?.sizeBytes ?: 0L }
        val title = if (files.size == 1) files.first() else "${files.first()} (+${files.size - 1})"
        _state.update { it.copy(selectedFiles = emptySet(), selectionMode = false) }

        enqueueTransfer(
            title = title,
            direction = TransferDirection.DOWNLOAD,
            totalBytes = totalSize,
            totalItems = files.size,
            retryPayload = {
                _state.update { it.copy(selectedFiles = files.toSet()) }
                batchExportFiles(destinationPath, deleteRemoteAfterExport)
            }
        ) { taskId ->
            val destinationDirectory = File(destinationPath).absoluteFile
            try {
                validateLocalDestinationDirectory(destinationDirectory)
            } catch (error: LocalDestinationException) {
                throw IllegalStateException(
                    StringsManager.strings.value.fileExportFailed(exportErrorMessage(error)),
                    error
                )
            }
            val failures = mutableListOf<String>()
            var completedRootBytes = 0L
            for ((index, fileName) in files.withIndex()) {
                val sizeBytes = fileMetadata[fileName]?.sizeBytes ?: 0L
                val destFile = File(destinationDirectory, fileName)
                val destinationExistedBefore = destFile.exists()
                try {
                    val srcPath = "$srcRemoteDir/$fileName"
                    if (fileMetadata[fileName]?.isDir == true) {
                        if (accessMode == RemoteAccessMode.STANDARD) {
                            adbDevicePoller.pullDirectoryWithProgress(srcPath, destFile) { curName, doneBytes, _, doneFiles, totalDirFiles ->
                                transferQueue.updateProgress(
                                    taskId = taskId,
                                    bytesTransferred = completedRootBytes + doneBytes,
                                    totalBytes = totalSize,
                                    completedItems = index,
                                    totalItems = files.size,
                                    currentItemLabel = "$curName ($doneFiles/$totalDirFiles)"
                                )
                            }
                        } else {
                            adbDevicePoller.pull(srcPath, destFile.absolutePath, accessMode, runAsPackage)
                        }
                    } else {
                        if (accessMode == RemoteAccessMode.STANDARD) {
                            adbDevicePoller.pullWithProgress(srcPath, destFile.absolutePath) { percent ->
                                transferQueue.updateProgress(
                                    taskId = taskId,
                                    bytesTransferred = completedRootBytes + (sizeBytes * percent / 100L),
                                    totalBytes = totalSize,
                                    completedItems = index,
                                    totalItems = files.size,
                                    currentItemLabel = fileName
                                )
                            }.collect { }
                        } else {
                            adbDevicePoller.pull(srcPath, destFile.absolutePath, accessMode, runAsPackage)
                        }
                    }
                    completedRootBytes += sizeBytes
                    if (deleteRemoteAfterExport) {
                        adbDevicePoller.delete(srcPath, accessMode, runAsPackage)
                    }
                } catch (e: CancellationException) {
                    if (!destinationExistedBefore) destFile.deleteRecursively()
                    throw e
                } catch (_: Exception) {
                    failures += fileName
                }
            }
            if (failures.size < files.size) {
                if (deleteRemoteAfterExport && srcRemoteDir == directoryPath) loadFiles()
                _effect.emit(FileManagerEffect.LocalFilesChanged)
            }
            if (failures.isEmpty()) {
                _effect.emit(FileManagerEffect.ShowSuccessTips("已导出 ${files.size} 个项目"))
            } else {
                throw IllegalStateException("已导出 ${files.size - failures.size} 个项目，${failures.size} 个失败：${failures.joinToString()}")
            }
        }
    }

    private fun batchCopyMoveTo(destinationPath: String, move: Boolean) {
        val files = _state.value.selectedFiles.toList()
        if (files.isEmpty() || destinationPath.isBlank()) return
        _state.update { it.copy(operationInProgress = true) }
        viewModelScope.launch(Dispatchers.IO) {
            val failures = mutableListOf<String>()
            for (fileName in files) {
                try {
                    val sourcePath = "${directoryPath}/$fileName"
                    if (move) {
                        adbDevicePoller.moveFile(sourcePath, destinationPath)
                    } else {
                        adbDevicePoller.copyFile(sourcePath, destinationPath)
                    }
                } catch (_: Exception) {
                    failures += fileName
                }
            }
            try {
                loadFiles()
                val completed = files.size - failures.size
                if (failures.isEmpty()) {
                    _state.update { it.copy(selectedFiles = emptySet(), selectionMode = false) }
                    _effect.emit(
                        FileManagerEffect.ShowSuccessTips(
                            if (move) "已移动 $completed 个项目" else "已复制 $completed 个项目"
                        )
                    )
                } else {
                    _state.update { it.copy(selectedFiles = failures.toSet()) }
                    _effect.emit(
                        FileManagerEffect.ShowErrorTips(
                            "已${if (move) "移动" else "复制"} $completed 个项目，${failures.size} 个失败：${failures.joinToString()}"
                        )
                    )
                }
            } finally {
                _state.update { it.copy(operationInProgress = false) }
            }
        }
    }

    // ── App management ──────────────────────────────────────────────

    private fun showAppManager() {
        loadInstalledApps(_state.value.appListFilter, openDialog = true)
    }

    private fun changeAppListFilter(filter: AppListFilter) {
        _state.update { it.copy(appListFilter = filter) }
        loadInstalledApps(filter, openDialog = false)
    }

    private fun loadInstalledApps(filter: AppListFilter, openDialog: Boolean) {
        appDetailsRequested.clear()
        _state.update {
            it.copy(
                showAppManager = if (openDialog) true else it.showAppManager,
                appListLoading = true,
                appList = emptyList()
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val packages = adbDevicePoller.getInstalledPackages(filter).sorted()
                val (systemSet, disabledSet) = adbDevicePoller.getPackageFlags()
                _state.update {
                    it.copy(
                        appList = packages.map { packageName ->
                            val isSys = packageName in systemSet
                            val isEn = packageName !in disabledSet
                            (appInfoCache[packageName] ?: AppInfo(packageName)).copy(
                                isSystemApp = isSys,
                                isEnabled = isEn
                            )
                        },
                        appListLoading = false
                    )
                }
                packages.filterNot { appInfoCache.containsKey(it) }
                    .forEach { loadAppDetails(it, includeIcon = false) }
            } catch (e: Exception) {
                _state.update { it.copy(appListLoading = false) }
                _effect.emit(FileManagerEffect.ShowErrorTips(e.message ?: "Failed to load apps"))
            }
        }
    }

    private fun loadAppDetails(packageName: String, includeIcon: Boolean = true) {
        val requestKey = "${if (includeIcon) "icon" else "label"}:$packageName"
        if (packageName.isBlank() || !appDetailsRequested.add(requestKey)) return
        val existing = _state.value.appList.firstOrNull { it.packageName == packageName }
        viewModelScope.launch(Dispatchers.IO) {
            val appInfo = try {
                val semaphore = if (includeIcon) appIconSemaphore else appLabelSemaphore
                semaphore.withPermit {
                    adbDevicePoller.getAppInfo(
                        packageName = packageName,
                        includeIcon = includeIcon,
                        isSystemApp = existing?.isSystemApp ?: false,
                        isEnabled = existing?.isEnabled ?: true
                    )
                }
            } catch (_: Exception) {
                AppInfo(
                    packageName = packageName,
                    detailsLoaded = includeIcon,
                    isSystemApp = existing?.isSystemApp ?: false,
                    isEnabled = existing?.isEnabled ?: true
                )
            }
            appInfoCache.compute(packageName) { _, cached ->
                cached?.copy(
                    label = appInfo.label.takeUnless { it == packageName } ?: cached.label,
                    iconData = appInfo.iconData ?: cached.iconData,
                    detailsLoaded = cached.detailsLoaded || appInfo.detailsLoaded,
                    versionName = appInfo.versionName.ifEmpty { cached.versionName },
                    versionCode = if (appInfo.versionCode > 0L) appInfo.versionCode else cached.versionCode,
                    apkSizeBytes = if (appInfo.apkSizeBytes > 0L) appInfo.apkSizeBytes else cached.apkSizeBytes,
                    apkPath = appInfo.apkPath.ifEmpty { cached.apkPath },
                    isSystemApp = existing?.isSystemApp ?: appInfo.isSystemApp,
                    isEnabled = existing?.isEnabled ?: appInfo.isEnabled
                ) ?: appInfo
            }
            _state.update { state ->
                state.copy(
                    appList = state.appList.map { current ->
                        if (current.packageName == packageName) {
                            current.copy(
                                label = appInfo.label.takeUnless { it == packageName } ?: current.label,
                                iconData = appInfo.iconData ?: current.iconData,
                                detailsLoaded = current.detailsLoaded || appInfo.detailsLoaded,
                                versionName = appInfo.versionName.ifEmpty { current.versionName },
                                versionCode = if (appInfo.versionCode > 0L) appInfo.versionCode else current.versionCode,
                                apkSizeBytes = if (appInfo.apkSizeBytes > 0L) appInfo.apkSizeBytes else current.apkSizeBytes,
                                apkPath = appInfo.apkPath.ifEmpty { current.apkPath }
                            )
                        } else current
                    }
                )
            }
        }
    }

    private fun uninstallApp(packageName: String) {
        if (packageName.isBlank()) return
        _state.update { it.copy(operationInProgress = true) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                adbDevicePoller.uninstallApp(packageName)
                appInfoCache.remove(packageName)
                _state.update { it.copy(appList = it.appList.filter { a -> a.packageName != packageName }) }
                _effect.emit(FileManagerEffect.ShowSuccessTips("Uninstalled $packageName"))
            } catch (e: Exception) {
                _effect.emit(FileManagerEffect.ShowErrorTips(e.message ?: "Uninstall failed"))
            } finally {
                _state.update { it.copy(operationInProgress = false) }
            }
        }
    }

    private fun batchUninstallApps(packageNames: List<String>) {
        if (packageNames.isEmpty()) return
        _state.update { it.copy(operationInProgress = true) }
        viewModelScope.launch(Dispatchers.IO) {
            val failures = mutableListOf<String>()
            packageNames.forEach { pkg ->
                try {
                    adbDevicePoller.uninstallApp(pkg)
                    appInfoCache.remove(pkg)
                } catch (_: Exception) {
                    failures += pkg
                }
            }
            val succeeded = packageNames.filterNot { it in failures }.toSet()
            _state.update { state ->
                state.copy(
                    appList = state.appList.filterNot { it.packageName in succeeded },
                    operationInProgress = false
                )
            }
            if (failures.isEmpty()) {
                _effect.emit(FileManagerEffect.ShowSuccessTips("已卸载 ${succeeded.size} 个应用"))
            } else {
                _effect.emit(FileManagerEffect.ShowErrorTips("部分卸载失败: ${failures.joinToString()}"))
            }
        }
    }

    private fun setAppEnabled(packageName: String, enabled: Boolean) {
        if (packageName.isBlank()) return
        _state.update { it.copy(operationInProgress = true) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                adbDevicePoller.setAppEnabled(packageName, enabled)
                appInfoCache[packageName]?.let { cached ->
                    appInfoCache[packageName] = cached.copy(isEnabled = enabled)
                }
                _state.update { state ->
                    state.copy(
                        appList = state.appList.map { app ->
                            if (app.packageName == packageName) app.copy(isEnabled = enabled) else app
                        }
                    )
                }
                _effect.emit(FileManagerEffect.ShowSuccessTips(if (enabled) "已启用 $packageName" else "已停用 $packageName"))
            } catch (e: Exception) {
                _effect.emit(FileManagerEffect.ShowErrorTips(e.message ?: "操作失败"))
            } finally {
                _state.update { it.copy(operationInProgress = false) }
            }
        }
    }

    private fun backupApk(packageName: String, destinationPath: String) {
        if (packageName.isBlank() || destinationPath.isBlank()) return
        val apkSize = _state.value.appList.firstOrNull { it.packageName == packageName }?.apkSizeBytes ?: 0L
        val destinationExistedBefore = File(destinationPath).exists()
        enqueueTransfer(
            title = "$packageName.apk",
            direction = TransferDirection.BACKUP_APK,
            totalBytes = apkSize,
            retryPayload = { backupApk(packageName, destinationPath) }
        ) { taskId ->
            try {
                adbDevicePoller.backupApk(packageName, destinationPath) { pct ->
                    transferQueue.updateProgress(taskId, (pct / 100f * apkSize).toLong(), totalBytes = apkSize)
                }
                _effect.emit(FileManagerEffect.ShowSuccessTips("Backup saved"))
            } catch (e: CancellationException) {
                if (!destinationExistedBefore) File(destinationPath).deleteRecursively()
                throw e
            }
        }
    }

    private fun batchBackupApks(packageNames: List<String>, destinationDirectory: String) {
        if (packageNames.isEmpty() || destinationDirectory.isBlank()) return
        val destDir = File(destinationDirectory)
        val totalSize = packageNames.sumOf { pkg ->
            _state.value.appList.firstOrNull { it.packageName == pkg }?.apkSizeBytes ?: 0L
        }
        enqueueTransfer(
            title = "${packageNames.first()}.apk (+${packageNames.size - 1})",
            direction = TransferDirection.BACKUP_APK,
            totalBytes = totalSize,
            totalItems = packageNames.size
        ) { taskId ->
            validateLocalDestinationDirectory(destDir)
            var doneBytes = 0L
            packageNames.forEachIndexed { idx, pkg ->
                val appSize = _state.value.appList.firstOrNull { it.packageName == pkg }?.apkSizeBytes ?: 0L
                val destFile = File(destDir, "$pkg.apk")
                adbDevicePoller.backupApk(pkg, destFile.absolutePath) { pct ->
                    transferQueue.updateProgress(
                        taskId = taskId,
                        bytesTransferred = doneBytes + (appSize * pct / 100L),
                        totalBytes = totalSize,
                        completedItems = idx,
                        totalItems = packageNames.size,
                        currentItemLabel = "$pkg.apk"
                    )
                }
                doneBytes += appSize
            }
            _effect.emit(FileManagerEffect.LocalFilesChanged)
            _effect.emit(FileManagerEffect.ShowSuccessTips("已备份 ${packageNames.size} 个 APK"))
        }
    }

    private fun inspectLocalApk(file: File) {
        _state.update { it.copy(operationInProgress = true) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val preview = ApkInspector.inspectLocalPackage(file)
                _state.update { it.copy(pendingApkPreview = preview) }
            } catch (e: Exception) {
                _effect.emit(FileManagerEffect.ShowErrorTips("解析 APK 失败: ${e.message ?: ""}"))
            } finally {
                _state.update { it.copy(operationInProgress = false) }
            }
        }
    }

    private fun inspectRemoteApk(fileName: String) {
        val remotePath = "${directoryPath}/$fileName"
        _state.update { it.copy(operationInProgress = true) }
        viewModelScope.launch(Dispatchers.IO) {
            val tempDir = File(System.getProperty("java.io.tmpdir"), "afm_apk_inspect").apply { mkdirs() }
            val tempApk = File(tempDir, fileName)
            try {
                adbDevicePoller.pull(remotePath, tempApk.absolutePath)
                val preview = ApkInspector.inspectLocalPackage(tempApk)
                _state.update { it.copy(pendingApkPreview = preview) }
            } catch (e: Exception) {
                _effect.emit(FileManagerEffect.ShowErrorTips("解析 APK 失败: ${e.message ?: ""}"))
            } finally {
                _state.update { it.copy(operationInProgress = false) }
            }
        }
    }

    private fun installLocalApk(file: File) {
        _state.update { it.copy(pendingApkPreview = null) }
        enqueueTransfer(
            title = file.name,
            direction = TransferDirection.UPLOAD,
            totalBytes = file.length()
        ) { taskId ->
            adbDevicePoller.installLocalPackage(file) { pct ->
                transferQueue.updateProgress(
                    taskId = taskId,
                    bytesTransferred = file.length() * pct / 100L,
                    totalBytes = file.length(),
                    currentItemLabel = if (pct >= 99) "pm install..." else file.name
                )
            }
            _effect.emit(FileManagerEffect.ShowSuccessTips(StringsManager.strings.value.apkInstallSuccess))
            if (_state.value.showAppManager) {
                loadInstalledApps(_state.value.appListFilter, openDialog = false)
            }
        }
    }

    private fun launchApp(packageName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                adbDevicePoller.launchApp(packageName)
                _effect.emit(FileManagerEffect.ShowSuccessTips("已发送启动指令: $packageName"))
            } catch (e: Exception) {
                _effect.emit(FileManagerEffect.ShowErrorTips("启动失败: ${e.message}"))
            }
        }
    }

    private fun forceStopApp(packageName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                adbDevicePoller.forceStopApp(packageName)
                _effect.emit(FileManagerEffect.ShowSuccessTips("已强制停止: $packageName"))
            } catch (e: Exception) {
                _effect.emit(FileManagerEffect.ShowErrorTips("停止失败: ${e.message}"))
            }
        }
    }

    private fun clearAppData(packageName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                adbDevicePoller.clearAppData(packageName)
                _effect.emit(FileManagerEffect.ShowSuccessTips("已清除数据与缓存: $packageName"))
            } catch (e: Exception) {
                _effect.emit(FileManagerEffect.ShowErrorTips("清除数据失败: ${e.message}"))
            }
        }
    }

    private fun loadDeviceInfo() {
        _state.update { it.copy(isDeviceInfoLoading = true) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val info = adbDevicePoller.getDeviceDetailedInfo()
                _state.update { it.copy(detailedDeviceInfo = info, isDeviceInfoLoading = false) }
            } catch (e: Exception) {
                _state.update { it.copy(isDeviceInfoLoading = false) }
                _effect.emit(FileManagerEffect.ShowErrorTips("获取设备信息失败: ${e.message}"))
            }
        }
    }

    private fun rebootDevice(mode: model.RebootMode) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                adbDevicePoller.rebootDevice(mode)
                _effect.emit(FileManagerEffect.ShowSuccessTips("已执行${mode.displayName}"))
            } catch (e: Exception) {
                _effect.emit(FileManagerEffect.ShowErrorTips("重启失败: ${e.message}"))
            }
        }
    }

    // ── Screenshot & Screen Record ──────────────────────────────────

    private fun takeScreenshot() {
        _state.update { it.copy(operationInProgress = true) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val sdf = java.text.SimpleDateFormat("yyyyMMdd_HHmmss")
                val timestamp = sdf.format(java.util.Date())
                val exportDir = AppSettings.getExportDirectory()
                val destFile = java.io.File(exportDir, "screenshot_$timestamp.png")
                adbDevicePoller.takeScreenshot(destFile.absolutePath)
                _effect.emit(FileManagerEffect.LocalFilesChanged)
                _effect.emit(FileManagerEffect.ShowSuccessTips("Screenshot saved: ${destFile.name}"))
            } catch (e: Exception) {
                _effect.emit(FileManagerEffect.ShowErrorTips(e.message ?: "Screenshot failed"))
            } finally {
                _state.update { it.copy(operationInProgress = false) }
            }
        }
    }

    private fun toggleScreenRecord() {
        if (_state.value.isRecordingScreen) {
            val remotePath = activeScreenRecordRemotePath ?: return
            _state.update { it.copy(isRecordingScreen = false, operationInProgress = true) }
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    val timestamp = java.text.SimpleDateFormat("yyyyMMdd_HHmmss").format(java.util.Date())
                    val destFile = File(AppSettings.getExportDirectory(), "screenrecord_$timestamp.mp4")
                    adbDevicePoller.stopScreenRecordAndPull(remotePath, destFile.absolutePath)
                    _effect.emit(FileManagerEffect.LocalFilesChanged)
                    _effect.emit(FileManagerEffect.ShowSuccessTips(StringsManager.strings.value.screenRecordSaved(destFile.name)))
                } catch (e: Exception) {
                    _effect.emit(FileManagerEffect.ShowErrorTips("录屏保存失败: ${e.message ?: ""}"))
                } finally {
                    activeScreenRecordRemotePath = null
                    screenRecordJob = null
                    _state.update { it.copy(operationInProgress = false) }
                }
            }
            return
        }

        val remotePath = "/data/local/tmp/afm_rec_${System.currentTimeMillis()}.mp4"
        activeScreenRecordRemotePath = remotePath
        _state.update { it.copy(isRecordingScreen = true) }
        screenRecordJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                adbDevicePoller.startScreenRecord(remotePath)
            } catch (_: CancellationException) {
                // Stopped by user
            } catch (e: Exception) {
                _state.update { it.copy(isRecordingScreen = false) }
                activeScreenRecordRemotePath = null
                _effect.emit(FileManagerEffect.ShowErrorTips("录屏失败: ${e.message ?: ""}"))
            }
        }
    }

    // ── Clipboard ───────────────────────────────────────────────────

    private fun pushClipboard(text: String) {
        if (text.isBlank()) return
        _state.update { it.copy(operationInProgress = true, showClipboardDialog = false) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                adbDevicePoller.pushClipboard(text)
                _effect.emit(FileManagerEffect.ShowSuccessTips("已写入设备剪贴板"))
            } catch (e: Exception) {
                _effect.emit(FileManagerEffect.ShowErrorTips("写入设备剪贴板失败：${e.message ?: "未知错误"}"))
            } finally {
                _state.update { it.copy(operationInProgress = false) }
            }
        }
    }

    private fun readClipboard() {
        _state.update { it.copy(isReadingClipboard = true) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val content = adbDevicePoller.readClipboardAttempt()
                _state.update { it.copy(isReadingClipboard = false, clipboardReadText = content) }
                if (content == null) {
                    _effect.emit(FileManagerEffect.ShowErrorTips(StringsManager.strings.value.clipboardReadUnavailable))
                }
            } catch (e: Exception) {
                _state.update { it.copy(isReadingClipboard = false) }
                _effect.emit(FileManagerEffect.ShowErrorTips(StringsManager.strings.value.clipboardReadUnavailable))
            }
        }
    }

    // ── Image & Archive Preview ─────────────────────────────────────

    private fun previewImage(fileName: String) {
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
        viewModelScope.launch(Dispatchers.IO) {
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
                _effect.emit(FileManagerEffect.ShowErrorTips("无法预览图片: ${e.message ?: ""}"))
            }
        }
    }

    private fun dismissImagePreview() {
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

    private fun previewArchive(fileName: String) {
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
        viewModelScope.launch(Dispatchers.IO) {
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
                _effect.emit(FileManagerEffect.ShowErrorTips("无法解析压缩包: ${e.message ?: ""}"))
            }
        }
    }

    private fun dismissArchivePreview() {
        _state.value.archivePreviewFile?.delete()
        _state.update {
            it.copy(
                showArchivePreviewDialog = false,
                archivePreviewName = null,
                archivePreviewFile = null,
                archiveEntries = emptyList(),
                isArchivePreviewLoading = false
            )
        }
    }

    private fun extractArchiveEntry(entryName: String) {
        val archiveFile = _state.value.archivePreviewFile ?: return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val extracted = ArchiveUtils.extractEntry(archiveFile, entryName, AppSettings.getExportDirectory())
                _effect.emit(FileManagerEffect.LocalFilesChanged)
                _effect.emit(FileManagerEffect.ShowSuccessTips("已解压: ${extracted.name}"))
            } catch (e: Exception) {
                _effect.emit(FileManagerEffect.ShowErrorTips("解压失败: ${e.message ?: ""}"))
            }
        }
    }

    // ── Recursive Search ────────────────────────────────────────────

    private fun searchRecursive(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            _state.update { it.copy(recursiveSearchResults = emptyList(), isRecursiveSearching = false) }
            return
        }
        val stateSnap = _state.value
        _state.update { it.copy(isRecursiveSearching = true) }
        viewModelScope.launch(Dispatchers.IO) {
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
                _effect.emit(FileManagerEffect.ShowErrorTips("搜索失败: ${e.message ?: ""}"))
            }
        }
    }

    private fun navigateToFileLocation(fullPath: String) {
        _state.update { it.copy(showSearchDialog = false, recursiveSearchResults = emptyList()) }
        val cleanPath = fullPath.trim().removePrefix("/")
        if (cleanPath.isEmpty()) {
            resetDirectory("")
            return
        }
        val isDirectory = (_state.value.recursiveSearchResults.find { it.fileName == fullPath || it.fileName == cleanPath }?.isDir) == true
        if (isDirectory) {
            resetDirectory(cleanPath)
        } else {
            val parentDir = if (cleanPath.contains('/')) cleanPath.substringBeforeLast('/') else ""
            val targetFileName = cleanPath.substringAfterLast('/')
            _state.update { it.copy(highlightedFileName = targetFileName) }
            resetDirectory(parentDir)
        }
    }

    // ── Scrcpy 投屏 ─────────────────────────────────────────────────

    private fun startScreenMirror() {
        val deviceId = adbDevicePoller.currentDevice.value?.deviceId ?: run {
            viewModelScope.launch {
                _effect.emit(view.effect.FileManagerEffect.ShowErrorTips("未找到已连接的设备，请先连接 Android 设备"))
            }
            return
        }

        // 先检查是否手动指定了路径
        val customPath = model.AppSettings.scrcpyCustomPath.trim()
        if (customPath.isNotEmpty()) {
            if (!java.io.File(customPath).isFile) {
                viewModelScope.launch {
                    _effect.emit(view.effect.FileManagerEffect.ShowErrorTips("自定义 scrcpy 路径无效，请在设置中重新选择"))
                }
                return
            }
            try {
                model.ScrcpyManager.launch(customPath, deviceId)
            } catch (e: Exception) {
                viewModelScope.launch {
                    _effect.emit(view.effect.FileManagerEffect.ShowErrorTips("启动投屏失败：${e.message}"))
                }
            }
            return
        }

        // 已安装时离线直接启动；强制更新由设置页执行。
        model.ScrcpyManager.findCachedExecutable()?.let { cachedPath ->
            try {
                model.ScrcpyManager.launch(cachedPath, deviceId)
            } catch (e: Exception) {
                viewModelScope.launch {
                    _effect.emit(view.effect.FileManagerEffect.ShowErrorTips("启动投屏失败：${e.message}"))
                }
            }
            return
        }

        if (screenMirrorJob?.isActive == true) return

        // 显示对话框并开始检查/下载
        _state.update {
            it.copy(
                showScrcpyDialog = true,
                scrcpyPhase = view.state.ScrcpyPhase.CHECKING,
                scrcpyDownloadProgress = 0f,
                scrcpyDownloadedBytes = 0L,
                scrcpyTotalBytes = 0L,
                scrcpyStatusText = "正在检查 scrcpy 最新版本…",
                scrcpyError = null,
                scrcpyVersion = ""
            )
        }

        screenMirrorJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val status = model.ScrcpyManager.checkStatus()
                _state.update { it.copy(scrcpyVersion = status.version) }

                if (status.executablePath != null) {
                    // 已缓存，直接启动
                    _state.update { it.copy(showScrcpyDialog = false) }
                    model.ScrcpyManager.launch(status.executablePath, deviceId)
                } else {
                    // 需要下载
                    _state.update {
                        it.copy(
                            scrcpyPhase = view.state.ScrcpyPhase.DOWNLOADING,
                            scrcpyStatusText = "正在下载 scrcpy v${status.version}…"
                        )
                    }
                    val executablePath = model.ScrcpyManager.downloadAndExtract(
                        status = status,
                        onProgress = { progress ->
                            _state.update {
                                it.copy(
                                    scrcpyDownloadProgress = progress.fraction,
                                    scrcpyDownloadedBytes = progress.downloadedBytes,
                                    scrcpyTotalBytes = progress.totalBytes
                                )
                            }
                        },
                        onStatusText = { text ->
                            _state.update {
                                it.copy(
                                    scrcpyStatusText = text,
                                    scrcpyPhase = if (text.contains("解压")) {
                                        view.state.ScrcpyPhase.EXTRACTING
                                    } else it.scrcpyPhase
                                )
                            }
                        }
                    )
                    // 下载完成，启动
                    _state.update { it.copy(showScrcpyDialog = false) }
                    model.ScrcpyManager.launch(executablePath, deviceId)
                }
            } catch (_: CancellationException) {
                // User closed the checking dialog.
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        scrcpyPhase = view.state.ScrcpyPhase.ERROR,
                        scrcpyError = e.message ?: "未知错误"
                    )
                }
            } finally {
                screenMirrorJob = null
            }
        }
    }

    override fun onCleared() {
        transferChannel.close()
        transferQueue.cancelAll()
        screenMirrorJob?.cancel()
        screenRecordJob?.cancel()
        super.onCleared()
    }

    companion object {
        private const val LARGE_EDITOR_THRESHOLD_BYTES = 2L * 1024L * 1024L
        private const val TRUNCATED_PREVIEW_BYTES = 512 * 1024
    }
}
