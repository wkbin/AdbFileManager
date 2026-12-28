package view

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.composefluent.FluentTheme
import io.github.composefluent.component.Icon
import io.github.composefluent.component.Text
import io.github.composefluent.icons.Icons
import io.github.composefluent.icons.regular.Delete
import model.FileItem
import model.StringsManager
import view.components.ApkPreviewDialog
import view.components.AppManagerDialog
import view.components.ArchivePreviewDialog
import view.components.ChangePermissionsDialog
import view.components.ClipboardDialog
import view.components.CodeEditorDialog
import view.components.CreateDirectoryDialog
import view.components.CreateFileDialog
import view.components.DeviceInfoDialog
import view.components.FolderSyncDialog
import view.components.HexPreviewDialog
import view.components.ImagePreviewDialog
import view.components.LogcatDialog
import view.components.RenameDialog
import view.components.ScrcpyDialog
import view.components.SearchDialog
import view.components.SqlitePreviewDialog
import view.fluent.AlertDialog
import view.fluent.Button
import view.fluent.ButtonDefaults
import view.fluent.OutlinedTextField
import view.fluent.TextButton
import view.intent.FileManagerIntent
import viewmodel.FileManagerViewModel
import java.io.File

@Composable
internal fun FileManagerDialogs(
    viewModel: FileManagerViewModel,
    allFiles: List<FileItem>,
    localDirectory: File,
    showSearch: Boolean,
    onDismissSearch: () -> Unit,
    onLocalFilesChanged: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val state by viewModel.state.collectAsState()
    val strings by StringsManager.strings.collectAsState()

    state.pendingDeleteFile?.let { fileName ->
        AlertDialog(
            onDismissRequest = {
                viewModel.dispatch(FileManagerIntent.CancelDeleteConfirmation)
            },
            icon = {
                Icon(
                    imageVector = Icons.Regular.Delete,
                    contentDescription = null,
                    tint = FluentTheme.colors.system.critical
                )
            },
            title = {
                Text(
                    text = strings.fileDeleteConfirm,
                    style = FluentTheme.typography.subtitle
                )
            },
            text = {
                Text(
                    text = strings.fileDeleteMessage(fileName),
                    style = FluentTheme.typography.body
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.dispatch(FileManagerIntent.DeleteFile(fileName))
                    }
                ) {
                    Text(
                        text = strings.fileDelete,
                        color = FluentTheme.colors.system.critical
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        viewModel.dispatch(FileManagerIntent.CancelDeleteConfirmation)
                    }
                ) {
                    Text(strings.fileCancel)
                }
            },
            shape = FluentTheme.shapes.overlay,
            containerColor = FluentTheme.colors.background.solid.base,
            titleContentColor = FluentTheme.colors.text.text.primary,
            textContentColor = FluentTheme.colors.text.text.secondary
        )
    }

    if (state.pendingBatchDeleteFiles.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = {
                viewModel.dispatch(FileManagerIntent.CancelBatchDeleteConfirmation)
            },
            icon = {
                Icon(
                    imageVector = Icons.Regular.Delete,
                    contentDescription = null,
                    tint = FluentTheme.colors.system.critical
                )
            },
            title = { Text(strings.batchDeleteTitle) },
            text = { Text(strings.batchDeleteMessage(state.pendingBatchDeleteFiles.size)) },
            confirmButton = {
                Button(
                    onClick = { viewModel.dispatch(FileManagerIntent.BatchDeleteFiles) },
                    colors = ButtonDefaults.buttonColors(containerColor = FluentTheme.colors.system.critical)
                ) { Text(strings.fileDelete) }
            },
            dismissButton = {
                TextButton(onClick = {
                    viewModel.dispatch(FileManagerIntent.CancelBatchDeleteConfirmation)
                }) { Text(strings.fileCancel) }
            }
        )
    }

    val editorContent = state.fileContent
    val editorFileName = state.fileName
    if (editorContent != null && editorFileName != null) {
        CodeEditorDialog(
            visible = true,
            fileName = editorFileName,
            initialContent = editorContent,
            fileEncoding = state.fileEncoding,
            readOnly = state.editorReadOnly,
            onEncodingChange = { encoding ->
                viewModel.dispatch(FileManagerIntent.ChangeEncoding(encoding))
            },
            onSave = { content ->
                viewModel.dispatch(FileManagerIntent.SaveFile(content))
            },
            onDismiss = {
                viewModel.dispatch(FileManagerIntent.CloseEditor)
            }
        )
    }

    state.pendingLargeFileName?.let { largeName ->
        AlertDialog(
            onDismissRequest = { viewModel.dispatch(FileManagerIntent.DismissLargeFilePrompt) },
            title = { Text(strings.editorLargeFileTitle) },
            text = { Text(strings.editorLargeFileMessage(state.pendingLargeFileSize)) },
            confirmButton = {
                Button(onClick = { viewModel.dispatch(FileManagerIntent.OpenTruncatedLargeFile(largeName)) }) {
                    Text(strings.editorOpenTruncated)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dispatch(FileManagerIntent.DismissLargeFilePrompt) }) {
                    Text(strings.fileCancel)
                }
            }
        )
    }

    CreateDirectoryDialog(
        visible = state.showCreateDirectoryDialog,
        onDismiss = { viewModel.dispatch(FileManagerIntent.DismissCreateDialogs) },
        onConfirm = { dirName -> viewModel.dispatch(FileManagerIntent.CreateDirectory(dirName)) }
    )

    CreateFileDialog(
        visible = state.showCreateFileDialog,
        onDismiss = { viewModel.dispatch(FileManagerIntent.DismissCreateDialogs) },
        onConfirm = { fileName, content -> viewModel.dispatch(FileManagerIntent.CreateFile(fileName, content)) }
    )

    AddBookmarkDialog(
        visible = state.showAddBookmarkDialog,
        currentPath = "/${viewModel.directoryList.joinToString("/")}",
        onDismiss = { viewModel.dispatch(FileManagerIntent.DismissAddBookmarkDialog) },
        onConfirm = { name, deviceOnly -> viewModel.dispatch(FileManagerIntent.AddBookmark(name, deviceOnly)) }
    )

    ChangePermissionsDialog(
        visible = state.showChangePermissionsDialog,
        file = state.pendingChangePermissionsFile,
        onDismiss = { viewModel.dispatch(FileManagerIntent.DismissChangePermissionsDialog) },
        onConfirm = { fileName, permissions ->
            viewModel.dispatch(FileManagerIntent.ChangePermissions(fileName, permissions))
        }
    )

    state.pendingRenameFile?.let { file ->
        RenameDialog(
            visible = true,
            file = file,
            onDismiss = { viewModel.dispatch(FileManagerIntent.DismissRenameDialog) },
            onConfirm = { newName -> viewModel.dispatch(FileManagerIntent.RenameFile(file.fileName, newName)) }
        )
    }

    if (state.showCopyMoveDialog && state.pendingCopyMoveFile != null) {
        var destPath by remember(state.pendingCopyMoveFile) { mutableStateOf(viewModel.currentDirectoryPath) }
        val isCopy = state.isCopyOperation

        AlertDialog(
            onDismissRequest = { viewModel.dispatch(FileManagerIntent.DismissCopyMoveDialog) },
            title = {
                Text(
                    text = if (isCopy) strings.fileCopyTo else strings.fileMoveTo,
                    style = FluentTheme.typography.subtitle
                )
            },
            text = {
                Column {
                    Text(
                        text = "${strings.fileName}: ${state.pendingCopyMoveFile!!.fileName}",
                        style = FluentTheme.typography.body,
                        color = FluentTheme.colors.text.text.secondary
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = destPath,
                        onValueChange = { destPath = it },
                        label = { Text(strings.destinationPath) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val intent = if (isCopy)
                            FileManagerIntent.CopyFile(state.pendingCopyMoveFile!!.fileName, destPath)
                        else
                            FileManagerIntent.MoveFile(state.pendingCopyMoveFile!!.fileName, destPath)
                        viewModel.dispatch(intent)
                    },
                    enabled = destPath.isNotEmpty()
                ) {
                    Text(if (isCopy) strings.fileCopy else strings.fileMove)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dispatch(FileManagerIntent.DismissCopyMoveDialog) }) {
                    Text(strings.fileCancel)
                }
            }
        )
    }

    SearchDialog(
        visible = showSearch,
        onDismiss = onDismissSearch,
        allFiles = allFiles,
        viewModel = viewModel
    )

    AppManagerDialog(
        visible = state.showAppManager,
        appList = state.appList,
        isLoading = state.appListLoading,
        currentFilter = state.appListFilter,
        onFilterChange = { viewModel.dispatch(FileManagerIntent.ChangeAppListFilter(it)) },
        onRequestDetails = { viewModel.dispatch(FileManagerIntent.LoadAppDetails(it)) },
        onDismiss = { viewModel.dispatch(FileManagerIntent.DismissAppManager) },
        onUninstall = { viewModel.dispatch(FileManagerIntent.UninstallApp(it)) },
        onBatchUninstall = { viewModel.dispatch(FileManagerIntent.BatchUninstallApps(it)) },
        onBackup = { pkg, dest -> viewModel.dispatch(FileManagerIntent.BackupApk(pkg, dest)) },
        onBatchBackup = { pkgs, dir -> viewModel.dispatch(FileManagerIntent.BatchBackupApks(pkgs, dir)) },
        onLaunch = { viewModel.dispatch(FileManagerIntent.LaunchApp(it)) },
        onForceStop = { viewModel.dispatch(FileManagerIntent.ForceStopApp(it)) },
        onClearData = { viewModel.dispatch(FileManagerIntent.ClearAppData(it)) },
        onSetEnabled = { pkg, enabled -> viewModel.dispatch(FileManagerIntent.SetAppEnabled(pkg, enabled)) },
        onInspectLocalApk = { file -> viewModel.dispatch(FileManagerIntent.InspectLocalApk(file)) }
    )

    ApkPreviewDialog(
        apkInfo = state.pendingApkPreview,
        onDismiss = { viewModel.dispatch(FileManagerIntent.DismissApkPreview) },
        onInstall = { info -> viewModel.dispatch(FileManagerIntent.InstallLocalApk(info.localFile)) }
    )

    ArchivePreviewDialog(
        visible = state.showArchivePreviewDialog,
        archiveName = state.archivePreviewName ?: "",
        entries = state.archiveEntries,
        isLoading = state.isArchivePreviewLoading,
        onDismiss = { viewModel.dispatch(FileManagerIntent.DismissArchivePreview) },
        onExtractEntry = { entryName -> viewModel.dispatch(FileManagerIntent.ExtractArchiveEntry(entryName)) }
    )

    LogcatDialog(
        visible = state.showLogcatDialog,
        logcatFlowProvider = { viewModel.logcatFlow() },
        loadProcesses = viewModel::logcatProcesses,
        onClearDeviceLogcat = { viewModel.clearLogcat() },
        onExportSuccess = { onLocalFilesChanged() },
        onDismiss = { viewModel.dispatch(FileManagerIntent.DismissLogcat) }
    )

    DeviceInfoDialog(
        visible = state.showDeviceInfoDialog,
        deviceInfo = state.detailedDeviceInfo,
        isLoading = state.isDeviceInfoLoading,
        onRefresh = { viewModel.dispatch(FileManagerIntent.RefreshDeviceInfo) },
        onReboot = { viewModel.dispatch(FileManagerIntent.RebootDevice(it)) },
        onDismiss = { viewModel.dispatch(FileManagerIntent.DismissDeviceInfo) }
    )

    ClipboardDialog(
        visible = state.showClipboardDialog,
        readClipboardText = state.clipboardReadText,
        isReading = state.isReadingClipboard,
        onReadClipboard = { viewModel.dispatch(FileManagerIntent.ReadClipboard) },
        onDismiss = { viewModel.dispatch(FileManagerIntent.DismissClipboardDialog) },
        onPush = { viewModel.dispatch(FileManagerIntent.PushClipboard(it)) }
    )

    ImagePreviewDialog(
        visible = state.showImagePreviewDialog,
        imageFile = state.previewImageFile,
        fileName = state.previewImageName ?: "",
        fileSize = state.previewImageSize,
        isLoading = state.isPreviewImageLoading,
        onDismiss = { viewModel.dispatch(FileManagerIntent.DismissImagePreview) },
        onExport = { dest ->
            val target = state.previewImageName
            if (target != null) {
                viewModel.dispatch(FileManagerIntent.ExportFile(target, dest))
            }
        }
    )

    SqlitePreviewDialog(
        visible = state.showSqlitePreviewDialog,
        dbName = state.sqlitePreviewName,
        dbFile = state.sqlitePreviewFile,
        isLoading = state.isSqlitePreviewLoading,
        error = state.sqlitePreviewError,
        onExportSuccess = onLocalFilesChanged,
        onDismiss = { viewModel.dispatch(FileManagerIntent.DismissSqlitePreview) }
    )

    HexPreviewDialog(
        visible = state.showHexPreviewDialog,
        fileName = state.hexPreviewName,
        payload = state.hexPreviewPayload,
        isLoading = state.isHexPreviewLoading,
        error = state.hexPreviewError,
        onDismiss = { viewModel.dispatch(FileManagerIntent.DismissHexPreview) }
    )

    FolderSyncDialog(
        visible = state.showFolderSyncDialog,
        localDir = localDirectory,
        remoteDir = viewModel.currentDirectoryPath,
        scanRemoteEntries = { maxDepth -> viewModel.scanRemoteSyncEntries(maxDepth) },
        onExecuteSync = { items -> viewModel.executeFolderSync(localDirectory, items) },
        onDismiss = { viewModel.dispatch(FileManagerIntent.DismissFolderSync) }
    )

    ScrcpyDialog(
        visible = state.showScrcpyDialog,
        phase = state.scrcpyPhase,
        downloadProgress = state.scrcpyDownloadProgress,
        downloadedBytes = state.scrcpyDownloadedBytes,
        totalBytes = state.scrcpyTotalBytes,
        statusText = state.scrcpyStatusText,
        version = state.scrcpyVersion,
        error = state.scrcpyError,
        onDismiss = { viewModel.dispatch(FileManagerIntent.DismissScrcpyDialog) },
        onRetry = { viewModel.dispatch(FileManagerIntent.RetryScrcpy) },
        onOpenSettings = {
            viewModel.dispatch(FileManagerIntent.DismissScrcpyDialog)
            onOpenSettings()
        }
    )
}

@Composable
private fun AddBookmarkDialog(
    visible: Boolean,
    currentPath: String,
    onDismiss: () -> Unit,
    onConfirm: (name: String, deviceOnly: Boolean) -> Unit
) {
    if (!visible) return
    val strings by StringsManager.strings.collectAsState()
    var deviceOnly by remember { mutableStateOf(false) }
    var bookmarkName by remember {
        mutableStateOf(
            if (currentPath == "/") strings.navRoot
            else currentPath.split("/").lastOrNull() ?: strings.bookmark
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = strings.addBookmark,
                style = FluentTheme.typography.subtitle
            )
        },
        text = {
            Column {
                Text(
                    text = strings.bookmarkPath(currentPath),
                    style = FluentTheme.typography.caption,
                    color = FluentTheme.colors.text.text.secondary
                )
                Spacer(modifier = Modifier.height(16.dp))
                OutlinedTextField(
                    value = bookmarkName,
                    onValueChange = { bookmarkName = it },
                    label = { Text(strings.bookmarkNameLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(onClick = { deviceOnly = !deviceOnly }) {
                    Text(if (deviceOnly) strings.bookmarkDeviceScope else strings.bookmarkGlobalScope)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(bookmarkName, deviceOnly) },
                enabled = bookmarkName.isNotBlank()
            ) {
                Text(strings.bookmarkConfirm)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.bookmarkCancel)
            }
        }
    )
}
