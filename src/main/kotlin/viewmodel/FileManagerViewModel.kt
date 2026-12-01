package viewmodel

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import model.AppInfo
import model.AppListFilter
import model.AppSettings
import model.Bookmark
import model.FileItem
import model.FileTransferBatch
import model.FileTransferItem
import model.FileTransferProgress
import model.FileTransferState
import model.FileUtils
import model.RemoteAccessMode
import model.RemoteFileTransfer
import model.SortType
import model.StringsManager
import model.TransferDirection
import model.TransferQueueManager
import model.TransferTask
import model.TransferConflict
import model.TransferConflictAction
import model.TransferConflictDecision
import model.TransferRoute
import model.LocalDestinationException
import model.LocalDestinationFailure
import model.copyDroppedFile
import model.stageLocalTransfer
import model.encodeTextLosslessly
import model.normalizeDetectedTextEncoding
import org.mozilla.universalchardet.UniversalDetector
import data.remote.adb.AdbDevicePoller
import data.remote.adb.AdbDevice
import data.remote.adb.AdbTransferProgress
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
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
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
    private val _transferConflict = MutableStateFlow<TransferConflict?>(null)
    val transferConflict: StateFlow<TransferConflict?> = _transferConflict.asStateFlow()
    private var conflictResponse: CompletableDeferred<TransferConflictDecision?>? = null

    @Volatile
    private var fileDevice: AdbDevice? = null
    private var deviceScope = newDeviceScope()
    private var loadFilesJob: Job? = null

    private data class QueuedTransfer(
        val taskId: String,
        val block: suspend CoroutineScope.(String) -> Unit
    )
    private val transferChannel = Channel<QueuedTransfer>(Channel.UNLIMITED)
    private val transferConcurrency = MutableStateFlow(AppSettings.transferConcurrency)
    private val runningTransfers = MutableStateFlow(emptyList<TransferTask>())
    private val transferConflictMutex = Mutex()
    private val _preparedDragFiles = MutableStateFlow<Map<RemoteFileTransfer, File>>(emptyMap())
    val preparedDragFiles = _preparedDragFiles.asStateFlow()

    private var transferJob: Job? = null
    private var screenMirrorJob: Job? = null
    private var screenRecordJob: Job? = null
    private var clipboardReadJob: Job? = null
    private var stopScreenRecording: CompletableDeferred<Unit>? = null
    private val appLabelSemaphore = Semaphore(2)
    private val appIconSemaphore = Semaphore(2)
    private val appDetailsRequested = Collections.synchronizedSet(mutableSetOf<String>())
    private val appInfoCache = ConcurrentHashMap<String, AppInfo>()
    private val backHistory = ArrayDeque<String>()
    private val forwardHistory = ArrayDeque<String>()

    private val directoryPath get() = _directoryList.joinToString("/")
    private val strings get() = StringsManager.strings.value
    val currentDirectoryPath get() = if (directoryPath.isEmpty()) "/" else "/$directoryPath"

    init {
        startTransferQueueWorker()
        observeBookmarks()
    }

    private fun startTransferQueueWorker() {
        viewModelScope.launch(Dispatchers.IO) {
            for (queued in transferChannel) {
                val currentTask = transferQueue.tasks.value.firstOrNull { it.id == queued.taskId }
                if (currentTask == null || currentTask.isTerminal) continue
                combine(transferConcurrency, runningTransfers, transferQueue.tasks) { limit, running, tasks ->
                    tasks.none { it.id == queued.taskId && !it.isTerminal } ||
                        (running.size < limit && running.none { sharesTransferPath(it, currentTask) })
                }.first { it }
                if (transferQueue.tasks.value.none { it.id == queued.taskId && !it.isTerminal }) continue
                runningTransfers.update { it + currentTask }
                val job = launch(start = CoroutineStart.LAZY) {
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
                job.invokeOnCompletion { runningTransfers.update { it - currentTask } }
                transferQueue.attachJob(queued.taskId, job)
                job.start()
            }
        }
    }

    fun reloadTransferConcurrency() {
        transferConcurrency.value = AppSettings.transferConcurrency
    }

    private fun sharesTransferPath(first: TransferTask, second: TransferTask): Boolean {
        fun paths(task: TransferTask) = task.routes.flatMap { listOf(it.source, it.destination) }
            .filter { it.startsWith('/') || (it.length > 2 && it[1] == ':') }
            .map { it.replace('\\', '/').trimEnd('/') }
        val firstPaths = paths(first)
        return paths(second).any { path ->
            firstPaths.any { it.equals(path, ignoreCase = true) ||
                it.startsWith("$path/", ignoreCase = true) || path.startsWith("$it/", ignoreCase = true) }
        }
    }

    private fun enqueueTransfer(
        title: String,
        direction: TransferDirection,
        totalBytes: Long = 0L,
        totalItems: Int = 1,
        device: AdbDevice? = null,
        routes: List<TransferRoute> = emptyList(),
        retryPayload: (() -> Unit)? = null,
        block: suspend CoroutineScope.(String) -> Unit
    ) {
        val task = transferQueue.enqueue(
            title = title,
            direction = direction,
            totalBytes = totalBytes,
            totalItems = totalItems,
            deviceId = device?.deviceId,
            routes = routes,
            retryPayload = retryPayload
        )
        transferChannel.trySend(QueuedTransfer(task.id, block))
    }

    fun resolveTransferConflict(decision: TransferConflictDecision?) {
        conflictResponse?.complete(decision)
    }

    private suspend fun askTransferConflict(conflict: TransferConflict): TransferConflictDecision =
        transferConflictMutex.withLock {
            withContext(Dispatchers.Main) {
                val response = CompletableDeferred<TransferConflictDecision?>()
                conflictResponse = response
                _transferConflict.value = conflict
                try {
                    response.await() ?: throw CancellationException()
                } finally {
                    conflictResponse = null
                    _transferConflict.value = null
                }
            }
        }

    fun showFileDevice(device: AdbDevice?) {
        if (fileDevice?.deviceId == device?.deviceId) return
        deviceScope.cancel()
        deviceScope = newDeviceScope()
        fileDevice = device
        stopScreenRecording?.complete(Unit)
        stopScreenRecording = null
        backHistory.clear()
        forwardHistory.clear()
        appInfoCache.clear()
        appDetailsRequested.clear()
        _state.value = FileManagerState()
        _directoryList.clear()
        refreshVisibleBookmarks()
        if (device != null) {
            val initial = AppSettings.remoteDirectory(device.deviceId).trim().ifEmpty { "storage/emulated/0" }
            applyDirectoryPath(initial, recordHistory = false)
        }
    }

    private fun newDeviceScope(): CoroutineScope =
        CoroutineScope(viewModelScope.coroutineContext + SupervisorJob(viewModelScope.coroutineContext[Job]))

    private fun transferDevice(): AdbDevice? =
        fileDevice?.takeIf { it.deviceId == adbDevicePoller.currentDevice.value?.deviceId }

    private fun observeBookmarks() {
        bookmarkRepository.bookmarks.onEach { refreshVisibleBookmarks() }.launchIn(viewModelScope)
    }

    private fun refreshVisibleBookmarks() {
        val deviceId = fileDevice?.deviceId
        val visible = bookmarkRepository.bookmarks.value.filter { it.deviceId == null || it.deviceId == deviceId }
        _state.update { it.copy(bookmarks = visible, currentPathBookmarked = visible.any { bookmark ->
            bookmark.path == currentDirectoryPath
        }) }
    }

    private fun rememberRemoteDirectory() {
        fileDevice?.let { AppSettings.saveRemoteDirectory(it.deviceId, currentDirectoryPath) }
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
            is FileManagerIntent.AddBookmark -> addBookmark(intent.name, intent.deviceOnly)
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
            FileManagerIntent.DismissClipboardDialog -> {
                clipboardReadJob?.cancel()
                _state.update { it.copy(showClipboardDialog = false, isReadingClipboard = false, clipboardReadText = null) }
            }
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
            is FileManagerIntent.PreviewSqlite -> previewSqlite(intent.fileName)
            FileManagerIntent.DismissSqlitePreview -> dismissSqlitePreview()
            is FileManagerIntent.PreviewHex -> previewHex(intent.fileName)
            FileManagerIntent.DismissHexPreview -> _state.update {
                it.copy(
                    showHexPreviewDialog = false,
                    hexPreviewName = "",
                    hexPreviewPayload = null,
                    hexPreviewError = null,
                    isHexPreviewLoading = false
                )
            }
            FileManagerIntent.ToggleGridViewMode -> _state.update {
                val next = !it.gridViewMode
                AppSettings.gridViewMode = next
                it.copy(gridViewMode = next)
            }
            FileManagerIntent.ShowFolderSync -> _state.update { it.copy(showFolderSyncDialog = true) }
            FileManagerIntent.DismissFolderSync -> _state.update { it.copy(showFolderSyncDialog = false) }
        }
    }

    fun reloadPreferences() {
        _state.update { it.copy(sortType = AppSettings.defaultSortType) }
        loadFiles()
    }

    suspend fun suggestDirectories(input: String): List<String> {
        val device = transferDevice() ?: return emptyList()
        val state = _state.value
        val absolute = "/" + input.trim().trimStart('/')
        val parent = absolute.substringBeforeLast('/', "")
        val prefix = absolute.substringAfterLast('/')
        val suggestions = withContext(Dispatchers.IO) {
            adbDevicePoller.filesFor(device).suggestDirectories(parent, prefix, state.accessMode, state.runAsPackage)
        }
        return suggestions.takeIf { transferDevice() == device }.orEmpty()
    }

    fun logcatFlow(): kotlinx.coroutines.flow.Flow<String> = adbDevicePoller.logcatFlow()

    suspend fun logcatProcesses() = adbDevicePoller.logcatProcesses()

    suspend fun clearLogcat() = adbDevicePoller.clearLogcat()

    private fun changePermissions(fileName: String, permissions: String) {
        val stateSnap = _state.value
        _state.update { it.copy(operationInProgress = true, showChangePermissionsDialog = false) }
        deviceScope.launch(Dispatchers.IO) {
            try {
                adbDevicePoller.changePermissions(directoryPath, fileName, permissions, stateSnap.accessMode, stateSnap.runAsPackage)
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

    private fun addBookmark(name: String, deviceOnly: Boolean) {
        val deviceId = if (deviceOnly) transferDevice()?.deviceId ?: return else null
        deviceScope.launch {
            try {
                bookmarkRepository.addBookmark(name, currentDirectoryPath, deviceId)
                _state.update { it.copy(showAddBookmarkDialog = false) }
                _effect.emit(FileManagerEffect.ShowSuccessTips(StringsManager.strings.value.bookmarkAddedSuccess))
            } catch (e: Exception) {
                _effect.emit(FileManagerEffect.ShowErrorTips(StringsManager.strings.value.bookmarkAddedFailed(e.message ?: "")))
            }
        }
    }

    private fun removeBookmark(bookmark: Bookmark) {
        deviceScope.launch {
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
        rememberRemoteDirectory()
        loadFiles()
        refreshVisibleBookmarks()
    }

    private fun resetDirectory(directoryPath: String) {
        val device = transferDevice() ?: return
        val previous = currentDirectoryPath
        deviceScope.launch {
            try {
                val newPath = directoryPath.trim()
                if (newPath.isNotEmpty() || newPath == "/") {
                    val stateSnap = _state.value
                    val hasPermission = withContext(Dispatchers.IO) {
                        adbDevicePoller.filesFor(device).checkPermission(newPath, stateSnap.accessMode, stateSnap.runAsPackage)
                    }
                    if (transferDevice()?.deviceId != device.deviceId) return@launch
                    if (!hasPermission) {
                        _effect.emit(FileManagerEffect.ShowErrorTips(StringsManager.strings.value.pathInvalid(newPath)))
                        return@launch
                    }
                    recordHistoryBeforeChange(previous)
                    val pathSegments = newPath.split("/").filter { it.isNotEmpty() }
                    _directoryList.clear()
                    _directoryList.addAll(pathSegments)
                    rememberRemoteDirectory()
                    loadFiles()
                    refreshVisibleBookmarks()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (transferDevice()?.deviceId != device.deviceId) return@launch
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
        val device = transferDevice() ?: return
        val operations = adbDevicePoller.filesFor(device)
        _state.update { it.copy(operationInProgress = true) }
        deviceScope.launch(Dispatchers.IO) {
            val tempFile = File.createTempFile("pull_", ".tmp")
            try {
                if (truncateBytes != null) {
                    tempFile.writeBytes(operations.readFilePrefix(filePath, truncateBytes, stateSnap.accessMode, stateSnap.runAsPackage))
                } else {
                    operations.pull(filePath, tempFile.absolutePath, stateSnap.accessMode, stateSnap.runAsPackage)
                }
                val encoding = if (useDetectedEncoding) {
                    detectEncoding(tempFile)
                } else {
                    _state.value.fileEncoding
                }
                val content = tempFile.readText(Charset.forName(encoding))
                if (fileDevice != device) return@launch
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
        val item = (_state.value.files as? LoadState.Success)?.data?.find { it.fileName == fileName } ?: return
        val source = captureRemoteFile(item) ?: return
        val operations = adbDevicePoller.filesFor(source.device)
        enqueueTransfer(
            title = fileName,
            direction = TransferDirection.DOWNLOAD,
            totalBytes = source.sizeBytes,
            device = source.device
        ) { taskId ->
            validateLocalFileName(fileName)
            val localTarget = File(Files.createTempDirectory("afm-preview-").toFile(), fileName)
            operations.pullTransfer(source.path, localTarget, source.isDirectory, source.accessMode, source.runAsPackage) { percent ->
                transferQueue.updateProgress(taskId, source.sizeBytes * percent / 100)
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

    private fun enqueueFileBatch(
        device: AdbDevice?,
        direction: TransferDirection,
        batch: FileTransferBatch,
        defaultConflictAction: TransferConflictAction? = null,
        onUpdated: suspend () -> Unit = {}
    ) {
        val remaining = batch.remaining
        if (remaining.isEmpty()) return
        val title = if (remaining.size == 1) remaining.first().label
        else "${remaining.first().label} (+${remaining.size - 1})"
        val total = if (remaining.all { it.bytes > 0 }) remaining.sumOf { it.bytes } else 0
        enqueueTransfer(
            title = title,
            direction = direction,
            totalBytes = total,
            totalItems = remaining.size,
            device = device,
            routes = remaining.map { it.route },
            retryPayload = { enqueueFileBatch(device, direction, batch, defaultConflictAction, onUpdated) }
        ) { taskId ->
            val sizes = remaining.map { item ->
                try {
                    item.measureBytes()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
            }
            val offsets = sizes.runningFold(0L) { bytes, item -> bytes + (item ?: 0L) }
            val measuredTotal = offsets.last().takeIf { sizes.none { it == null } } ?: 0L
            transferQueue.updateProgress(taskId, 0L, totalBytes = measuredTotal)
            val failures = try {
                batch.run(
                    ask = { conflict ->
                        if (defaultConflictAction != null) {
                            TransferConflictDecision(defaultConflictAction, applyToRemaining = true)
                        } else {
                            askTransferConflict(conflict.copy(deviceId = device?.deviceId))
                        }
                    },
                    progress = { index, item, percent ->
                        transferQueue.updateProgress(
                            taskId,
                            bytesTransferred = offsets[index] + (sizes[index] ?: 0L) * percent / 100,
                            completedItems = index + if (percent == 100) 1 else 0,
                            currentItemLabel = item.label,
                            currentItemPercent = percent.takeIf { it in 1..99 }
                        )
                    },
                    onSkipped = { transferQueue.recordSkipped(taskId) }
                )
            } finally {
                withContext(NonCancellable) { onUpdated() }
            }
            if (failures.isNotEmpty()) {
                val details = failures.joinToString("\n") { (item, error) -> "${item.label}: ${exportErrorMessage(error)}" }
                throw IllegalStateException(details)
            }
        }
    }

    private fun importFiles(files: List<File>) {
        if (files.isEmpty()) return
        val device = transferDevice() ?: return
        val directory = currentDirectoryPath
        val operations = adbDevicePoller.filesFor(device)
        val stateSnap = _state.value
        val items = files.map { input ->
            val source = input.absoluteFile
            val target = "${directory.trimEnd('/')}/${source.name}"
            FileTransferItem(
                TransferRoute(source.absolutePath, target), source.name, source.takeIf { it.isFile }?.length() ?: 0,
                measureBytes = { source.walkTopDown().onFail { _, error -> throw error }.filter { it.isFile }.sumOf { it.length() } }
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
        enqueueFileBatch(device, TransferDirection.UPLOAD, FileTransferBatch(items)) {
            refreshTransferredDirectory(device, directory)
        }
    }

    fun captureRemoteFile(file: FileItem): RemoteFileTransfer? {
        val device = transferDevice() ?: return null
        val state = _state.value
        return RemoteFileTransfer(
            device, "${currentDirectoryPath.trimEnd('/')}/${file.fileName}", file.fileName,
            file.isDir, if (file.isDir) 0L else file.sizeBytes, state.accessMode, state.runAsPackage
        )
    }

    private fun exportFile(fileName: String, destinationPath: String, deleteRemoteAfterExport: Boolean = false) {
        val item = (_state.value.files as? LoadState.Success)?.data?.find { it.fileName == fileName } ?: return
        val source = captureRemoteFile(item) ?: return
        enqueueRemoteExports(listOf(source to File(destinationPath).absoluteFile), deleteRemoteAfterExport)
    }

    fun dropRemoteFile(source: RemoteFileTransfer, destination: File) {
        enqueueRemoteExports(listOf(source to File(destination, source.fileName).absoluteFile))
    }

    fun copyDroppedLocalFiles(files: List<File>, destination: File) {
        if (files.isEmpty()) return
        val items = files.map { input ->
            val source = input.absoluteFile
            val target = File(destination, source.name).absoluteFile
            FileTransferItem(
                TransferRoute(source.absolutePath, target.absolutePath), source.name, source.takeIf { it.isFile }?.length() ?: 0
            ) { onConflict, _ ->
                copyDroppedFile(source, target) { onConflict(it.absolutePath) } != null
            }
        }
        enqueueFileBatch(null, TransferDirection.LOCAL_COPY, FileTransferBatch(items)) {
            _effect.emit(FileManagerEffect.LocalFilesChanged)
        }
    }

    private fun enqueueRemoteExports(
        files: List<Pair<RemoteFileTransfer, File>>,
        deleteRemoteAfterExport: Boolean = false,
        defaultConflictAction: TransferConflictAction? = null
    ) {
        if (files.isEmpty()) return
        val source = files.first().first
        val items = files.map { (remote, target) -> remoteExportItem(remote, target, deleteRemoteAfterExport) }
        enqueueFileBatch(source.device, TransferDirection.DOWNLOAD, FileTransferBatch(items), defaultConflictAction) {
            _effect.emit(FileManagerEffect.LocalFilesChanged)
            if (deleteRemoteAfterExport) refreshTransferredDirectory(source.device, source.path.substringBeforeLast('/').ifEmpty { "/" })
        }
    }

    private fun remoteExportItem(source: RemoteFileTransfer, target: File, move: Boolean): FileTransferItem {
        val operations = adbDevicePoller.filesFor(source.device)
        var committed: File? = null
        return FileTransferItem(
            TransferRoute(source.path, target.absolutePath), source.fileName, source.sizeBytes,
            measureBytes = {
                if (source.isDirectory) operations.measureDirectory(source.path, source.accessMode, source.runAsPackage)
                else source.sizeBytes
            }
        ) { onConflict, progress ->
            validateLocalFileName(source.fileName)
            val published = committed?.takeIf { Files.exists(it.toPath(), NOFOLLOW_LINKS) }
                ?: stageLocalTransfer(target, source.isDirectory, { onConflict(it.absolutePath) }) { staged ->
                    operations.pullTransfer(
                        source.path, staged, source.isDirectory, source.accessMode, source.runAsPackage,
                        AdbTransferProgress(progress)
                    )
                }
            if (published == null) {
                false
            } else {
                committed = published
                if (move) {
                    currentCoroutineContext().ensureActive()
                    operations.delete(source.path, source.accessMode, source.runAsPackage)
                }
                true
            }
        }
    }

    private fun validateLocalFileName(name: String) {
        require(name.isNotEmpty() && name != "." && name != ".." && File(name).name == name && !File(name).isAbsolute) {
            "Invalid local file name: $name"
        }
    }

    fun prepareExternalDrag(file: FileItem) {
        captureRemoteFile(file)?.let(::prepareExternalDrag)
    }

    private fun prepareExternalDrag(source: RemoteFileTransfer) {
        val operations = adbDevicePoller.filesFor(source.device)
        val preparationLabel = StringsManager.strings.value.prepareExternalDrag
        val title = "$preparationLabel · ${source.fileName}"
        if (transferTasks.value.any { it.title == title && it.deviceId == source.device.deviceId && !it.isTerminal }) return
        enqueueTransfer(
            title = title,
            direction = TransferDirection.DOWNLOAD,
            totalBytes = source.sizeBytes,
            device = source.device,
            routes = listOf(TransferRoute(source.path, preparationLabel)),
            retryPayload = { prepareExternalDrag(source) }
        ) { taskId ->
            validateLocalFileName(source.fileName)
            val directory = Files.createTempDirectory("afm-drag-")
            val destination = File(directory.toFile(), source.fileName)
            var ready = false
            try {
                operations.pullTransfer(
                    source.path, destination, source.isDirectory, source.accessMode, source.runAsPackage
                ) { percent -> transferQueue.updateProgress(taskId, source.sizeBytes * percent / 100) }
                _preparedDragFiles.update { it + (source to destination) }
                ready = true
                viewModelScope.launch(Dispatchers.IO) {
                    try {
                        kotlinx.coroutines.delay(15 * 60_000L)
                    } finally {
                        _preparedDragFiles.update { files -> if (files[source] == destination) files - source else files }
                        runCatching { model.deleteLocalTransferTree(directory) }
                    }
                }
                _effect.emit(FileManagerEffect.ShowSuccessTips(StringsManager.strings.value.externalDragReady))
            } finally {
                if (!ready) runCatching { model.deleteLocalTransferTree(directory) }
            }
        }
    }

    private fun launchTransfer(block: suspend CoroutineScope.() -> Unit) {
        transferJob?.cancel()
        val job = deviceScope.launch(Dispatchers.IO, block = block)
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

    private suspend fun refreshTransferredDirectory(device: AdbDevice, directory: String) {
        withContext(Dispatchers.Main) {
            if (fileDevice?.deviceId == device.deviceId && currentDirectoryPath == directory) loadFiles()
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
        deviceScope.launch(Dispatchers.IO) {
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

        rememberRemoteDirectory()
        loadFiles()
        refreshVisibleBookmarks()
    }

    private fun navigateToPathIndex(index: Int) {
        if (index < -1 || index >= _directoryList.size) {
            deviceScope.launch {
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
        rememberRemoteDirectory()
        loadFiles()
        refreshVisibleBookmarks()
    }

    private fun navigateUp() {
        val previous = currentDirectoryPath
        if (removeLastDirectory()) {
            recordHistoryBeforeChange(previous)
            rememberRemoteDirectory()
            loadFiles()
            refreshVisibleBookmarks()
        } else {
            deviceScope.launch(Dispatchers.IO) {
                _effect.emit(FileManagerEffect.ShowErrorTips(StringsManager.strings.value.pathAlreadyRoot))
            }
        }
    }

    private fun changeFileEncoding(encoding: String) {
        if (!Charset.isSupported(encoding)) {
            deviceScope.launch {
                _effect.emit(FileManagerEffect.ShowErrorTips(StringsManager.strings.value.editorUnsupportedEncoding(encoding)))
            }
            return
        }
        val currentFileName = _state.value.fileName ?: return
        _state.update { it.copy(fileEncoding = encoding, operationInProgress = true) }
        val tempFile = File.createTempFile("redecode_", ".tmp")
        deviceScope.launch(Dispatchers.IO) {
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
        deviceScope.launch {
            val device = transferDevice() ?: return@launch
            val path = currentDirectoryPath
            val stateSnap = _state.value
            loadFilesJob?.cancel()
            loadFilesJob = coroutineContext[Job]
            _state.update { it.copy(files = LoadState.Loading) }
            try {
                val list = withContext(Dispatchers.IO) {
                    val result = adbDevicePoller.filesFor(device).loadFiles(
                        directoryPath = path,
                        showHiddenFiles = AppSettings.showHiddenFiles,
                        accessMode = stateSnap.accessMode,
                        runAsPackage = stateSnap.runAsPackage
                    )
                    FileUtils.parseStatOutput(result)
                }
                if (transferDevice()?.deviceId == device.deviceId && currentDirectoryPath == path) {
                    _state.update { state ->
                        state.copy(files = if (list.isEmpty()) LoadState.Empty
                        else LoadState.Success(FileUtils.sortFiles(list, state.sortType)))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (transferDevice()?.deviceId == device.deviceId && currentDirectoryPath == path) {
                    _state.update { it.copy(files = LoadState.Error(e)) }
                }
            }
        }
    }

    private fun saveFile(newContent: String) {
        val stateSnap = _state.value
        val currentFileName = stateSnap.fileName ?: return
        _state.update { it.copy(operationInProgress = true) }
        deviceScope.launch(Dispatchers.IO) {
            try {
                val tempFile = File.createTempFile("save_", ".tmp")
                try {
                    val originalEncoding = _state.value.fileEncoding
                    val encoded = encodeTextLosslessly(newContent, originalEncoding)
                    tempFile.writeBytes(encoded.bytes)
                    adbDevicePoller.push(
                        tempFile.absolutePath,
                        "${directoryPath}/${currentFileName}",
                        stateSnap.accessMode,
                        stateSnap.runAsPackage
                    )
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
        deviceScope.launch(Dispatchers.IO) {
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
        val stateSnap = _state.value
        _state.update { it.copy(operationInProgress = true, showCreateFileDialog = false) }
        deviceScope.launch(Dispatchers.IO) {
            try {
                adbDevicePoller.createFile(directoryPath, fileName, content, stateSnap.accessMode, stateSnap.runAsPackage)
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
        deviceScope.launch(Dispatchers.IO) {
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
        deviceScope.launch(Dispatchers.IO) {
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
        val stateSnap = _state.value
        _state.update { it.copy(operationInProgress = true, showCopyMoveDialog = false) }
        deviceScope.launch(Dispatchers.IO) {
            try {
                adbDevicePoller.copyFile("${directoryPath}/$fileName", destPath, stateSnap.accessMode, stateSnap.runAsPackage)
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
        val stateSnap = _state.value
        _state.update { it.copy(operationInProgress = true, showCopyMoveDialog = false) }
        deviceScope.launch(Dispatchers.IO) {
            try {
                adbDevicePoller.moveFile("${directoryPath}/$fileName", destPath, stateSnap.accessMode, stateSnap.runAsPackage)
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
        deviceScope.launch(Dispatchers.IO) {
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
                    _effect.emit(FileManagerEffect.ShowSuccessTips("${strings.deletedItems} · ${files.size}"))
                } else {
                    _state.update { it.copy(selectedFiles = failures.toSet()) }
                    _effect.emit(FileManagerEffect.ShowErrorTips(
                        "${strings.deletedItems} · ${files.size - failures.size}. ${strings.failedItems} · ${failures.joinToString()}"
                    ))
                }
            } finally {
                _state.update { it.copy(operationInProgress = false) }
            }
        }
    }

    private fun batchExportFiles(destinationPath: String, deleteRemoteAfterExport: Boolean = false) {
        val state = _state.value
        if (state.selectedFiles.isEmpty() || destinationPath.isBlank()) return
        val directory = File(destinationPath).absoluteFile
        val items = (state.files as? LoadState.Success)?.data.orEmpty().mapNotNull { file ->
            if (file.fileName !in state.selectedFiles) return@mapNotNull null
            captureRemoteFile(file)?.let { it to File(directory, it.fileName) }
        }
        if (items.isEmpty()) return
        _state.update { it.copy(selectedFiles = emptySet(), selectionMode = false) }
        enqueueRemoteExports(items, deleteRemoteAfterExport)
    }

    private fun batchCopyMoveTo(destinationPath: String, move: Boolean) {
        val files = _state.value.selectedFiles.toList()
        if (files.isEmpty() || destinationPath.isBlank()) return
        _state.update { it.copy(operationInProgress = true) }
        deviceScope.launch(Dispatchers.IO) {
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
                            "${if (move) strings.movedItems else strings.copiedItems} · $completed"
                        )
                    )
                } else {
                    _state.update { it.copy(selectedFiles = failures.toSet()) }
                    _effect.emit(
                        FileManagerEffect.ShowErrorTips(
                            "${if (move) strings.movedItems else strings.copiedItems} · $completed. ${strings.failedItems} · ${failures.joinToString()}"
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
        deviceScope.launch(Dispatchers.IO) {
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
        deviceScope.launch(Dispatchers.IO) {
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
                    installSource = appInfo.installSource ?: cached.installSource,
                    requestedPermissions = appInfo.requestedPermissions ?: cached.requestedPermissions,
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
                                apkPath = appInfo.apkPath.ifEmpty { current.apkPath },
                                installSource = appInfo.installSource ?: current.installSource,
                                requestedPermissions = appInfo.requestedPermissions ?: current.requestedPermissions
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
        deviceScope.launch(Dispatchers.IO) {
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
        deviceScope.launch(Dispatchers.IO) {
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
                _effect.emit(FileManagerEffect.ShowSuccessTips("${strings.appUninstalled} · ${succeeded.size}"))
            } else {
                _effect.emit(FileManagerEffect.ShowErrorTips("${strings.appUninstallFailed}: ${failures.joinToString()}"))
            }
        }
    }

    private fun setAppEnabled(packageName: String, enabled: Boolean) {
        if (packageName.isBlank()) return
        _state.update { it.copy(operationInProgress = true) }
        deviceScope.launch(Dispatchers.IO) {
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
                _effect.emit(FileManagerEffect.ShowSuccessTips("${if (enabled) strings.appEnabled else strings.appDisabled}: $packageName"))
            } catch (e: Exception) {
                _effect.emit(FileManagerEffect.ShowErrorTips(e.message ?: strings.actionFailed))
            } finally {
                _state.update { it.copy(operationInProgress = false) }
            }
        }
    }

    private fun backupApk(packageName: String, destinationPath: String) {
        if (packageName.isBlank() || destinationPath.isBlank()) return
        enqueueApkBackups(listOf(packageName to File(destinationPath).absoluteFile))
    }

    private fun batchBackupApks(packageNames: List<String>, destinationDirectory: String) {
        if (packageNames.isEmpty() || destinationDirectory.isBlank()) return
        val directory = File(destinationDirectory).absoluteFile
        enqueueApkBackups(packageNames.map { it to File(directory, "$it.apk") })
    }

    private fun enqueueApkBackups(backups: List<Pair<String, File>>) {
        val device = transferDevice() ?: return
        val operations = adbDevicePoller.filesFor(device)
        val apps = _state.value.appList.associateBy { it.packageName }
        val items = backups.map { (packageName, target) ->
            val app = apps[packageName]
            var path = app?.apkPath?.takeIf { it.isNotBlank() }
            FileTransferItem(
                TransferRoute(path ?: packageName, target.absolutePath), "$packageName.apk", app?.apkSizeBytes ?: 0
            ) { onConflict, progress ->
                stageLocalTransfer(target, false, { onConflict(it.absolutePath) }) { staged ->
                    val sourcePath = path ?: operations.getAppApkPath(packageName)
                        ?: error("APK path not found for $packageName")
                    path = sourcePath
                    operations.pullTransfer(sourcePath, staged, false, RemoteAccessMode.STANDARD, "", AdbTransferProgress(progress))
                } != null
            }
        }
        enqueueFileBatch(device, TransferDirection.BACKUP_APK, FileTransferBatch(items)) {
            _effect.emit(FileManagerEffect.LocalFilesChanged)
        }
    }

    private fun inspectLocalApk(file: File) {
        val device = transferDevice() ?: return
        _state.update { it.copy(operationInProgress = true) }
        deviceScope.launch(Dispatchers.IO) {
            try {
                val preview = inspectApkForDevice(file, device)
                _state.update { it.copy(pendingApkPreview = preview) }
            } catch (e: Exception) {
                _effect.emit(FileManagerEffect.ShowErrorTips("${StringsManager.strings.value.apkInspectFailed}: ${e.message.orEmpty()}"))
            } finally {
                _state.update { it.copy(operationInProgress = false) }
            }
        }
    }

    private fun inspectRemoteApk(fileName: String) {
        val device = transferDevice() ?: return
        val state = _state.value
        val remotePath = "${directoryPath}/$fileName"
        _state.update { it.copy(operationInProgress = true) }
        deviceScope.launch(Dispatchers.IO) {
            val tempDir = Files.createTempDirectory("afm-apk-inspect-").toFile().apply { deleteOnExit() }
            val tempApk = File(tempDir, fileName).apply { deleteOnExit() }
            try {
                adbDevicePoller.filesFor(device).pull(remotePath, tempApk.absolutePath, state.accessMode, state.runAsPackage)
                val preview = inspectApkForDevice(tempApk, device)
                _state.update { it.copy(pendingApkPreview = preview) }
            } catch (e: Exception) {
                _effect.emit(FileManagerEffect.ShowErrorTips("${StringsManager.strings.value.apkInspectFailed}: ${e.message.orEmpty()}"))
            } finally {
                _state.update { it.copy(operationInProgress = false) }
            }
        }
    }

    private suspend fun inspectApkForDevice(file: File, device: AdbDevice): model.ApkPreviewInfo {
        val preview = ApkInspector.inspectLocalPackage(file)
        val permissions = if (preview.packageName.isNotBlank()) {
            _state.value.appList.firstOrNull { it.packageName == preview.packageName }?.requestedPermissions
                ?: adbDevicePoller.filesFor(device).getAppInfo(preview.packageName, includeIcon = false).requestedPermissions
        } else null
        return preview.copy(installedPermissions = permissions)
    }

    private fun installLocalApk(file: File) {
        val device = transferDevice() ?: return
        val operations = adbDevicePoller.filesFor(device)
        _state.update { it.copy(pendingApkPreview = null) }
        enqueueTransfer(
            title = file.name,
            direction = TransferDirection.UPLOAD,
            totalBytes = file.length(),
            device = device
        ) { taskId ->
            operations.installLocalPackage(file) { pct ->
                transferQueue.updateProgress(
                    taskId = taskId,
                    bytesTransferred = file.length() * pct / 100L,
                    totalBytes = file.length(),
                    currentItemLabel = if (pct >= 99) "pm install..." else file.name
                )
            }
            _effect.emit(FileManagerEffect.ShowSuccessTips(StringsManager.strings.value.apkInstallSuccess))
            if (fileDevice?.deviceId == device.deviceId && _state.value.showAppManager) {
                appInfoCache.clear()
                loadInstalledApps(_state.value.appListFilter, openDialog = false)
            }
        }
    }

    private fun launchApp(packageName: String) {
        deviceScope.launch(Dispatchers.IO) {
            try {
                adbDevicePoller.launchApp(packageName)
                _effect.emit(FileManagerEffect.ShowSuccessTips("${strings.appLaunchSent}: $packageName"))
            } catch (e: Exception) {
                _effect.emit(FileManagerEffect.ShowErrorTips("${strings.appLaunchFailed}: ${e.message.orEmpty()}"))
            }
        }
    }

    private fun forceStopApp(packageName: String) {
        deviceScope.launch(Dispatchers.IO) {
            try {
                adbDevicePoller.forceStopApp(packageName)
                _effect.emit(FileManagerEffect.ShowSuccessTips("${strings.appStopped}: $packageName"))
            } catch (e: Exception) {
                _effect.emit(FileManagerEffect.ShowErrorTips("${strings.appStopFailed}: ${e.message.orEmpty()}"))
            }
        }
    }

    private fun clearAppData(packageName: String) {
        deviceScope.launch(Dispatchers.IO) {
            try {
                adbDevicePoller.clearAppData(packageName)
                _effect.emit(FileManagerEffect.ShowSuccessTips("${strings.appDataCleared}: $packageName"))
            } catch (e: Exception) {
                _effect.emit(FileManagerEffect.ShowErrorTips("${strings.appClearFailed}: ${e.message.orEmpty()}"))
            }
        }
    }

    private fun loadDeviceInfo() {
        _state.update { it.copy(isDeviceInfoLoading = true) }
        deviceScope.launch(Dispatchers.IO) {
            try {
                val info = adbDevicePoller.getDeviceDetailedInfo()
                _state.update { it.copy(detailedDeviceInfo = info, isDeviceInfoLoading = false) }
            } catch (e: Exception) {
                _state.update { it.copy(isDeviceInfoLoading = false) }
                _effect.emit(FileManagerEffect.ShowErrorTips("${strings.loadDeviceInfoFailed}: ${e.message.orEmpty()}"))
            }
        }
    }

    private fun rebootDevice(mode: model.RebootMode) {
        deviceScope.launch(Dispatchers.IO) {
            try {
                adbDevicePoller.rebootDevice(mode)
                _effect.emit(FileManagerEffect.ShowSuccessTips(strings.rebootRequested))
            } catch (e: Exception) {
                _effect.emit(FileManagerEffect.ShowErrorTips("${strings.rebootFailed}: ${e.message.orEmpty()}"))
            }
        }
    }

    // ── Screenshot & Screen Record ──────────────────────────────────

    private fun takeScreenshot() {
        _state.update { it.copy(operationInProgress = true) }
        deviceScope.launch(Dispatchers.IO) {
            try {
                val sdf = java.text.SimpleDateFormat("yyyyMMdd_HHmmss")
                val timestamp = sdf.format(java.util.Date())
                val exportDir = AppSettings.getExportDirectory()
                val destFile = java.io.File(exportDir, "screenshot_$timestamp.png")
                adbDevicePoller.takeScreenshot(destFile.absolutePath)
                _effect.emit(FileManagerEffect.LocalFilesChanged)
                _effect.emit(FileManagerEffect.ShowSuccessTips("${strings.screenshotSaved}: ${destFile.name}"))
            } catch (e: Exception) {
                _effect.emit(FileManagerEffect.ShowErrorTips(e.message ?: strings.screenshotFailed))
            } finally {
                _state.update { it.copy(operationInProgress = false) }
            }
        }
    }

    private fun toggleScreenRecord() {
        val device = transferDevice() ?: return
        stopScreenRecording?.let {
            it.complete(Unit)
            return
        }
        val operations = adbDevicePoller.filesFor(device)
        val stop = CompletableDeferred<Unit>()
        stopScreenRecording = stop
        _state.update { it.copy(isRecordingScreen = true) }
        val remotePath = "/data/local/tmp/afm_record_${java.util.UUID.randomUUID()}.mp4"
        screenRecordJob = viewModelScope.launch(Dispatchers.IO) {
            val strings = StringsManager.strings.value
            var pid: Int? = null
            try {
                pid = operations.startScreenRecord(remotePath)
                kotlinx.coroutines.delay(300)
                var stopSent = false
                while (operations.isScreenRecorderRunning(pid, remotePath)) {
                    if (stop.isCompleted && !stopSent) {
                        operations.requestScreenRecordStop(pid, remotePath)
                        stopSent = true
                    }
                    kotlinx.coroutines.delay(350)
                }
                val timestamp = java.text.SimpleDateFormat("yyyyMMdd_HHmmss_SSS").format(java.util.Date())
                val destination = File(AppSettings.getExportDirectory(), "screenrecord_$timestamp.mp4")
                val saved = stageLocalTransfer(destination, false, { TransferConflictAction.KEEP_BOTH }) { staged ->
                    operations.pull(remotePath, staged.absolutePath)
                    check(staged.length() > 0L) { strings.screenRecordFailed }
                }
                if (saved != null) {
                    _effect.emit(FileManagerEffect.LocalFilesChanged)
                    _effect.emit(FileManagerEffect.ShowSuccessTips(strings.screenRecordSaved(saved.name)))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _effect.emit(FileManagerEffect.ShowErrorTips("${strings.screenRecordFailed}: ${error.message.orEmpty()}"))
            } finally {
                withContext(NonCancellable) {
                    pid?.let { runCatching { operations.requestScreenRecordStop(it, remotePath) } }
                    runCatching { operations.delete(remotePath) }
                    withContext(Dispatchers.Main) {
                        if (stopScreenRecording === stop) {
                            stopScreenRecording = null
                            screenRecordJob = null
                            _state.update { it.copy(isRecordingScreen = false) }
                        }
                    }
                }
            }
        }
    }

    // ── Clipboard ───────────────────────────────────────────────────

    private fun pushClipboard(text: String) {
        if (text.isBlank()) return
        clipboardReadJob?.cancel()
        _state.update { it.copy(operationInProgress = true, showClipboardDialog = false, isReadingClipboard = false, clipboardReadText = null) }
        deviceScope.launch(Dispatchers.IO) {
            try {
                adbDevicePoller.pushClipboard(text)
                _effect.emit(FileManagerEffect.ShowSuccessTips(strings.clipboardSent))
            } catch (e: Exception) {
                _effect.emit(FileManagerEffect.ShowErrorTips("${strings.clipboardSendFailed}: ${e.message.orEmpty()}"))
            } finally {
                _state.update { it.copy(operationInProgress = false) }
            }
        }
    }

    private fun readClipboard() {
        val device = transferDevice() ?: return
        if (clipboardReadJob?.isActive == true) return
        val operations = adbDevicePoller.filesFor(device)
        _state.update { it.copy(isReadingClipboard = true, clipboardReadText = null) }
        clipboardReadJob = deviceScope.launch(Dispatchers.IO) {
            try {
                val content = operations.readClipboardAttempt()
                _state.update { it.copy(isReadingClipboard = false, clipboardReadText = content) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _state.update { it.copy(isReadingClipboard = false) }
                _effect.emit(FileManagerEffect.ShowErrorTips(error.message ?: StringsManager.strings.value.clipboardReadUnavailable))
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

    private fun dismissArchivePreview() {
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

    private fun previewSqlite(fileName: String) {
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

    private fun dismissSqlitePreview() {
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

    private fun previewHex(fileName: String) {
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
                    maxBytes = HEX_PREVIEW_MAX_BYTES + 1,
                    accessMode = stateSnap.accessMode,
                    runAsPackage = stateSnap.runAsPackage
                )
                val truncated = raw.size > HEX_PREVIEW_MAX_BYTES
                val slice = if (truncated) raw.copyOf(HEX_PREVIEW_MAX_BYTES) else raw
                _state.update {
                    it.copy(
                        hexPreviewPayload = view.components.HexPreviewPayload(slice, truncated),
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

    suspend fun fetchThumbnailFile(file: FileItem): File? {
        val device = transferDevice() ?: return null
        if (file.isDir || file.sizeBytes > THUMBNAIL_MAX_BYTES) return null
        val cacheDir = utils.ThumbnailCacheManager.defaultCacheDir()
        val ext = file.fileName.substringAfterLast('.', "img").lowercase().ifBlank { "img" }
        val key = "${device.deviceId}_${directoryPath}_${file.fileName}_${file.sizeBytes}_${file.modifiedEpochSeconds}"
            .hashCode().toUInt().toString(16)
        val cached = File(cacheDir, "$key.$ext")
        if (cached.isFile && cached.length() > 0L) return cached

        return withContext(Dispatchers.IO) {
            cacheDir.mkdirs()
            val staging = Files.createTempFile(cacheDir.toPath(), "thumb-", ".$ext").toFile()
            try {
                val stateSnap = _state.value
                val fullPath = if (directoryPath.isEmpty()) file.fileName else "$directoryPath/${file.fileName}"
                adbDevicePoller.pull(fullPath, staging.absolutePath, stateSnap.accessMode, stateSnap.runAsPackage)
                if (staging.isFile && staging.length() > 0L) {
                    Files.move(
                        staging.toPath(),
                        cached.toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING
                    )
                    utils.ThumbnailCacheManager.pruneIfNeeded(cacheDir)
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

    suspend fun scanRemoteSyncEntries(maxDepth: Int = 5): List<model.SyncFileEntry> {
        val stateSnap = _state.value
        return adbDevicePoller.listFilesForSync(
            directoryPath = directoryPath,
            maxDepth = maxDepth,
            accessMode = stateSnap.accessMode,
            runAsPackage = stateSnap.runAsPackage
        )
    }

    fun executeFolderSync(localDir: File, diffItems: List<model.FolderSyncDiffItem>) {
        if (diffItems.isEmpty()) return
        val device = transferDevice() ?: return
        val directory = currentDirectoryPath
        val operations = adbDevicePoller.filesFor(device)
        val stateSnap = _state.value

        val uploads = diffItems.filter { it.action == model.FolderSyncAction.UPLOAD }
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

        val downloads = diffItems.filter { it.action == model.FolderSyncAction.DOWNLOAD }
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

        val remoteDeletes = diffItems.filter { it.action == model.FolderSyncAction.DELETE_REMOTE }
        val localDeletes = diffItems.filter { it.action == model.FolderSyncAction.DELETE_LOCAL }
        if (remoteDeletes.isNotEmpty() || localDeletes.isNotEmpty()) {
            deviceScope.launch(Dispatchers.IO) {
                remoteDeletes.forEach { entry ->
                    val target = "${directory.trimEnd('/')}/${entry.relativePath}"
                    runCatching { operations.delete(target, stateSnap.accessMode, stateSnap.runAsPackage) }
                }
                localDeletes.forEach { entry ->
                    val localTarget = File(localDir, entry.relativePath)
                    if (localTarget.exists()) runCatching { utils.LocalTrashUtils.deleteSafely(localTarget) }
                }
                if (remoteDeletes.isNotEmpty()) refreshTransferredDirectory(device, directory)
                if (localDeletes.isNotEmpty()) _effect.emit(FileManagerEffect.LocalFilesChanged)
            }
        }

        deviceScope.launch {
            _effect.emit(FileManagerEffect.ShowSuccessTips(strings.folderSyncQueued(diffItems.size)))
        }
    }

    private fun extractArchiveEntry(entryName: String) {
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

    // ── Recursive Search ────────────────────────────────────────────

    private fun searchRecursive(query: String) {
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
            deviceScope.launch {
                _effect.emit(view.effect.FileManagerEffect.ShowErrorTips(strings.deviceNotConnected))
            }
            return
        }

        // 先检查是否手动指定了路径
        val customPath = model.AppSettings.scrcpyCustomPath.trim()
        if (customPath.isNotEmpty()) {
            if (!java.io.File(customPath).isFile) {
                deviceScope.launch {
                    _effect.emit(view.effect.FileManagerEffect.ShowErrorTips(strings.mirrorCustomPathInvalid))
                }
                return
            }
            try {
                model.ScrcpyManager.launch(customPath, deviceId)
            } catch (e: Exception) {
                deviceScope.launch {
                    _effect.emit(view.effect.FileManagerEffect.ShowErrorTips("${strings.mirrorLaunchFailed}: ${e.message.orEmpty()}"))
                }
            }
            return
        }

        // 已安装时离线直接启动；强制更新由设置页执行。
        model.ScrcpyManager.findCachedExecutable()?.let { cachedPath ->
            try {
                model.ScrcpyManager.launch(cachedPath, deviceId)
            } catch (e: Exception) {
                deviceScope.launch {
                    _effect.emit(view.effect.FileManagerEffect.ShowErrorTips("${strings.mirrorLaunchFailed}: ${e.message.orEmpty()}"))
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
                scrcpyStatusText = strings.scrcpyChecking,
                scrcpyError = null,
                scrcpyVersion = ""
            )
        }

        screenMirrorJob = deviceScope.launch(Dispatchers.IO) {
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
                            scrcpyStatusText = "${strings.scrcpyDownloading} v${status.version}…"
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
                                    scrcpyPhase = if (text == strings.scrcpyExtracting) {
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
                        scrcpyError = e.message ?: strings.actionFailed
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
        private const val THUMBNAIL_MAX_BYTES = 8L * 1024L * 1024L
        private const val HEX_PREVIEW_MAX_BYTES = 64 * 1024
    }
}
