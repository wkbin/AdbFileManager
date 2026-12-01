package view

import androidx.compose.runtime.setValue

import androidx.compose.runtime.getValue

import io.github.composefluent.icons.Icons
import io.github.composefluent.icons.regular.Add
import io.github.composefluent.icons.regular.Apps
import io.github.composefluent.icons.regular.ArrowClockwise
import io.github.composefluent.icons.regular.ArrowDownload
import io.github.composefluent.icons.regular.ArrowLeft
import io.github.composefluent.icons.regular.ArrowRight
import io.github.composefluent.icons.regular.ArrowSort
import io.github.composefluent.icons.filled.Bookmark
import io.github.composefluent.icons.regular.Bookmark
import io.github.composefluent.icons.regular.Camera
import io.github.composefluent.icons.regular.Cast
import io.github.composefluent.icons.regular.CheckboxChecked
import io.github.composefluent.icons.regular.Checkmark
import io.github.composefluent.icons.regular.ClipboardPaste
import io.github.composefluent.icons.regular.Code
import io.github.composefluent.icons.regular.Delete
import io.github.composefluent.icons.regular.Document
import io.github.composefluent.icons.regular.DocumentAdd
import io.github.composefluent.icons.regular.Folder
import io.github.composefluent.icons.regular.FolderAdd
import io.github.composefluent.icons.regular.FolderArrowRight
import io.github.composefluent.icons.regular.FolderOpen
import io.github.composefluent.icons.regular.Image as ImageIcon
import io.github.composefluent.icons.regular.Info
import io.github.composefluent.icons.regular.LockClosed
import io.github.composefluent.icons.regular.Record
import io.github.composefluent.icons.regular.Search
import io.github.composefluent.icons.regular.SelectAllOff
import io.github.composefluent.icons.regular.Stop
import io.github.composefluent.icons.regular.Storage

import io.github.composefluent.FluentTheme
import io.github.composefluent.component.Text
import io.github.composefluent.component.Icon
import view.fluent.*

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.dp
import model.AppSettings
import model.Bookmark
import model.FileItem
import model.RemoteAccessMode
import model.SortType
import model.StringsManager
import model.isLikelyWritableLocalDirectory
import model.FileManagerLayoutPreferences
import view.components.ApkPreviewDialog
import view.components.ArchivePreviewDialog
import view.components.CreateDirectoryDialog
import view.components.CreateFileDialog
import view.components.EmptyView
import view.components.ErrorView
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.Image
import androidx.compose.foundation.focusable
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.runtime.produceState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import org.jetbrains.skia.Image as SkiaImage
import utils.SqliteReader
import view.components.FolderSyncDialog
import view.components.SqlitePreviewDialog
import view.components.FileListItem
import view.components.LoadingView
import view.components.LogcatDialog
import view.components.ChangePermissionsDialog
import view.components.RenameDialog
import view.components.PathNavigator
import view.components.toast.ToastModel
import view.components.toast.ToastUI
import view.components.toast.ToastUIState
import view.components.ToolbarButton
import view.components.dnd.adbDndSource
import view.components.dnd.adbDndTarget
import view.components.isEditableFile
import view.components.isImageFile
import view.effect.FileManagerEffect
import view.intent.FileManagerIntent
import viewmodel.FileManagerViewModel
import view.components.SearchDialog
import view.components.ImagePreviewDialog
import view.components.AppManagerDialog
import view.components.DeviceInfoDialog
import view.components.ClipboardDialog
import view.components.FileItemContextMenu
import view.components.ScrcpyDialog
import view.components.CodeEditorDialog
import view.components.LocalFilePane
import java.io.File
import javax.swing.JFileChooser

@Composable
fun FileManagerScreen(
    remoteViewModel: FileManagerViewModel,
    settingsVersion: Int = 0,
    onOpenSettings: () -> Unit = {}
) {
    var activePane by remember { mutableStateOf(FilePaneSide.LEFT) }
    var localDirectory by remember { mutableStateOf(File(System.getProperty("user.home"))) }
    var localRefreshVersion by remember { mutableStateOf(0) }
    var localPaneCollapsed by remember {
        mutableStateOf(FileManagerLayoutPreferences.isLocalPaneCollapsed())
    }
    var paneRatio by remember { mutableStateOf(AppSettings.localPaneRatio) }
    val strings by StringsManager.strings.collectAsState()
    LaunchedEffect(settingsVersion) {
        if (settingsVersion > 0) {
            remoteViewModel.reloadPreferences()
            paneRatio = AppSettings.localPaneRatio
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(6.dp)) {
        val dividerWidthDp = 10.dp
        val totalWidthPx = with(LocalDensity.current) { (maxWidth - dividerWidthDp).coerceAtLeast(1.dp).toPx() }
        Row(modifier = Modifier.fillMaxSize()) {
            val localPaneModifier = if (localPaneCollapsed) {
                Modifier.width(48.dp).fillMaxHeight()
            } else {
                Modifier.weight(paneRatio).fillMaxHeight()
            }
            LocalFilePane(
                isActive = activePane == FilePaneSide.LEFT,
                onActivate = { activePane = FilePaneSide.LEFT },
                onPathChanged = { localDirectory = it },
                onCopyToRemote = { files ->
                    remoteViewModel.dispatch(FileManagerIntent.ImportFiles(files))
                },
                onDropFromRemote = remoteViewModel::dropRemoteFile,
                onDropLocalFiles = remoteViewModel::copyDroppedLocalFiles,
                refreshVersion = localRefreshVersion,
                collapsed = localPaneCollapsed,
                onCollapsedChange = { collapsed ->
                    localPaneCollapsed = collapsed
                    FileManagerLayoutPreferences.setLocalPaneCollapsed(collapsed)
                },
                settingsVersion = settingsVersion,
                onInstallLocalApk = { apkFile ->
                    remoteViewModel.dispatch(FileManagerIntent.InspectLocalApk(apkFile))
                },
                modifier = localPaneModifier
            )
            if (localPaneCollapsed) {
                VerticalDivider(
                    modifier = Modifier.fillMaxHeight().padding(vertical = 4.dp),
                    thickness = 1.dp,
                    color = FluentTheme.colors.stroke.divider.default
                )
            } else {
                Box(
                    modifier = Modifier
                        .width(dividerWidthDp)
                        .fillMaxHeight()
                        .pointerHoverIcon(PointerIcon(java.awt.Cursor(java.awt.Cursor.E_RESIZE_CURSOR)))
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onDoubleTap = {
                                    paneRatio = 0.5f
                                    AppSettings.localPaneRatio = 0.5f
                                }
                            )
                        }
                        .draggable(
                            orientation = Orientation.Horizontal,
                            state = rememberDraggableState { deltaPx ->
                                paneRatio = (paneRatio + deltaPx / totalWidthPx).coerceIn(0.25f, 0.75f)
                            },
                            onDragStopped = {
                                AppSettings.localPaneRatio = paneRatio
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    VerticalDivider(
                        modifier = Modifier.fillMaxHeight().padding(vertical = 4.dp),
                        thickness = 1.dp,
                        color = FluentTheme.colors.stroke.divider.default
                    )
                }
            }
            FileManagerPane(
                viewModel = remoteViewModel,
                paneTitle = strings.panelRight,
                localDirectory = localDirectory,
                isActive = activePane == FilePaneSide.RIGHT,
                onActivate = { activePane = FilePaneSide.RIGHT },
                onLocalFilesChanged = { localRefreshVersion++ },
                onOpenSettings = onOpenSettings,
                modifier = Modifier.weight(if (localPaneCollapsed) 1f else 1f - paneRatio).fillMaxHeight()
            )
        }
    }
}

private enum class FilePaneSide { LEFT, RIGHT }

@Composable
private fun FileManagerPane(
    viewModel: FileManagerViewModel,
    paneTitle: String,
    localDirectory: File,
    isActive: Boolean,
    onActivate: () -> Unit,
    onLocalFilesChanged: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showSearch by remember { mutableStateOf(false) }
    val state by viewModel.state.collectAsState()
    
    val allFiles = remember(state.files) {
        when (val filesState = state.files) {
            is LoadState.Success -> filesState.data
            else -> emptyList()
        }
    }
    val strings by StringsManager.strings.collectAsState()
    val localDirectoryWritable = remember(localDirectory) {
        isLikelyWritableLocalDirectory(localDirectory)
    }

    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(isActive) {
        if (isActive) {
            try {
                focusRequester.requestFocus()
            } catch (_: Exception) {}
        }
    }

    Surface(
        modifier = modifier
            .focusRequester(focusRequester)
            .focusable()
            .onKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown) {
                    when {
                        keyEvent.key == Key.F5 || (keyEvent.isCtrlPressed && keyEvent.key == Key.R) -> {
                            viewModel.dispatch(FileManagerIntent.LoadFiles)
                            true
                        }
                        keyEvent.isCtrlPressed && keyEvent.key == Key.F -> {
                            showSearch = true
                            true
                        }
                        keyEvent.isCtrlPressed && keyEvent.key == Key.A -> {
                            if (!state.selectionMode) {
                                viewModel.dispatch(FileManagerIntent.ToggleSelectionMode)
                            }
                            viewModel.dispatch(FileManagerIntent.SelectAllFiles)
                            true
                        }
                        keyEvent.key == Key.Backspace || (keyEvent.isAltPressed && keyEvent.key == Key.DirectionLeft) -> {
                            viewModel.dispatch(FileManagerIntent.NavigateUp)
                            true
                        }
                        keyEvent.key == Key.Delete -> {
                            if (state.selectedFiles.isNotEmpty()) {
                                viewModel.dispatch(FileManagerIntent.RequestBatchDeleteConfirmation)
                                true
                            } else false
                        }
                        keyEvent.key == Key.Escape -> {
                            if (state.selectionMode) {
                                viewModel.dispatch(FileManagerIntent.ClearFileSelection)
                                viewModel.dispatch(FileManagerIntent.ToggleSelectionMode)
                                true
                            } else false
                        }
                        else -> false
                    }
                } else false
            }
            .border(
                width = if (isActive) 2.dp else 1.dp,
                color = if (isActive) FluentTheme.colors.text.accent.primary else FluentTheme.colors.stroke.divider.default,
                shape = FluentTheme.shapes.control
            )
            .shadow(
                elevation = 2.dp,
                shape = FluentTheme.shapes.control
            ),
        color = FluentTheme.colors.background.solid.tertiary
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            var showQuickPathsMenu by remember { mutableStateOf(false) }
            var showAccessModeMenu by remember { mutableStateOf(false) }
            var showRunAsPrompt by remember { mutableStateOf(false) }
            var runAsPackageDraft by remember(state.runAsPackage) { mutableStateOf(state.runAsPackage) }

            Surface(
                modifier = Modifier.fillMaxWidth().clickable(onClick = onActivate),
                color = FluentTheme.colors.subtleFill.secondary
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = paneTitle,
                        style = FluentTheme.typography.bodyStrong,
                        color = if (isActive) FluentTheme.colors.text.accent.primary else FluentTheme.colors.text.text.secondary
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { viewModel.dispatch(FileManagerIntent.ToggleGridViewMode) }) {
                        Icon(Icons.Regular.Apps, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (state.gridViewMode) strings.viewModeList else strings.viewModeGrid,
                            style = FluentTheme.typography.caption
                        )
                    }
                    TextButton(onClick = { viewModel.dispatch(FileManagerIntent.ShowFolderSync) }) {
                        Icon(Icons.Regular.ArrowClockwise, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = strings.folderSyncButton,
                            style = FluentTheme.typography.caption
                        )
                    }
                    Box {
                        TextButton(onClick = { showAccessModeMenu = true }) {
                            Icon(Icons.Regular.LockClosed, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = when (state.accessMode) {
                                    RemoteAccessMode.STANDARD -> strings.accessModeStandard
                                    RemoteAccessMode.ROOT_SU -> strings.accessModeRoot
                                    RemoteAccessMode.RUN_AS -> state.runAsPackage.ifBlank { strings.accessModeRunAs }
                                },
                                style = FluentTheme.typography.caption
                            )
                        }
                        DropdownMenu(showAccessModeMenu, onDismissRequest = { showAccessModeMenu = false }) {
                            DropdownMenuItem(
                                text = { Text(strings.accessModeStandard) },
                                onClick = {
                                    showAccessModeMenu = false
                                    viewModel.dispatch(FileManagerIntent.SetAccessMode(RemoteAccessMode.STANDARD))
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(strings.accessModeRoot) },
                                onClick = {
                                    showAccessModeMenu = false
                                    viewModel.dispatch(FileManagerIntent.SetAccessMode(RemoteAccessMode.ROOT_SU))
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(strings.accessModeRunAs) },
                                onClick = {
                                    showAccessModeMenu = false
                                    showRunAsPrompt = true
                                }
                            )
                        }
                    }
                }
            }

            if (showRunAsPrompt) {
                AlertDialog(
                    onDismissRequest = { showRunAsPrompt = false },
                    title = { Text(strings.accessModeRunAs) },
                    text = {
                        OutlinedTextField(
                            value = runAsPackageDraft,
                            onValueChange = { runAsPackageDraft = it },
                            label = { Text(strings.runAsPackageLabel) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    },
                    confirmButton = {
                        Button(
                            enabled = runAsPackageDraft.isNotBlank(),
                            onClick = {
                                showRunAsPrompt = false
                                viewModel.dispatch(
                                    FileManagerIntent.SetAccessMode(
                                        RemoteAccessMode.RUN_AS,
                                        runAsPackageDraft.trim()
                                    )
                                )
                            }
                        ) { Text(strings.commonConfirm) }
                    },
                    dismissButton = {
                        TextButton(onClick = { showRunAsPrompt = false }) { Text(strings.fileCancel) }
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(
                    onClick = { viewModel.dispatch(FileManagerIntent.NavigateBackHistory) },
                    enabled = state.canNavigateBack,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(Icons.Regular.ArrowLeft, contentDescription = strings.navBack, modifier = Modifier.size(16.dp))
                }
                IconButton(
                    onClick = { viewModel.dispatch(FileManagerIntent.NavigateForwardHistory) },
                    enabled = state.canNavigateForward,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(Icons.Regular.ArrowRight, contentDescription = strings.navForward, modifier = Modifier.size(16.dp))
                }

                PathNavigator(
                    currentPath = viewModel.directoryList,
                    onPathClick = { index ->
                        onActivate()
                        viewModel.dispatch(FileManagerIntent.NavigateToPathIndex(index))
                    },
                    onPathInput = { path ->
                        onActivate()
                        viewModel.dispatch(FileManagerIntent.ResetDirectory(path))
                    },
                    modifier = Modifier.weight(1f),
                    suggestPaths = viewModel::suggestDirectories
                )

                Box {
                    IconButton(
                        onClick = { showQuickPathsMenu = true },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(Icons.Regular.FolderOpen, contentDescription = strings.quickPathsTitle)
                    }
                    DropdownMenu(showQuickPathsMenu, onDismissRequest = { showQuickPathsMenu = false }) {
                        listOf(
                            "/storage/emulated/0",
                            "/storage/emulated/0/Download",
                            "/storage/emulated/0/DCIM/Camera",
                            "/storage/emulated/0/Pictures",
                            "/storage/emulated/0/Android/data",
                            "/data/local/tmp"
                        ).forEach { quickPath ->
                            DropdownMenuItem(
                                text = { Text(quickPath) },
                                onClick = {
                                    showQuickPathsMenu = false
                                    viewModel.dispatch(FileManagerIntent.ResetDirectory(quickPath))
                                }
                            )
                        }
                    }
                }

                IconButton(
                    onClick = {
                        if (state.currentPathBookmarked) {
                            state.bookmarks.find { it.path == "/${viewModel.directoryList.joinToString("/")}" }?.let { bookmark ->
                                viewModel.dispatch(FileManagerIntent.RemoveBookmark(bookmark))
                            }
                        } else {
                            viewModel.dispatch(FileManagerIntent.RequestAddBookmarkDialog)
                        }
                    },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = if (state.currentPathBookmarked) Icons.Filled.Bookmark else Icons.Regular.Bookmark,
                        contentDescription = if (state.currentPathBookmarked) strings.removeBookmark else strings.addBookmark,
                        tint = if (state.currentPathBookmarked) FluentTheme.colors.text.accent.primary else FluentTheme.colors.text.text.secondary
                    )
                }
                IconButton(
                    onClick = { showSearch = true },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Regular.Search,
                        contentDescription = strings.searchTitle,
                        tint = FluentTheme.colors.text.accent.primary
                    )
                }
            }
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 8.dp),
                thickness = 1.dp,
                color = FluentTheme.colors.stroke.divider.default
            )
            FileToolBar(
                currentSortType = state.sortType,
                onBackClick = {
                    viewModel.dispatch(FileManagerIntent.NavigateUp)
                }, 
                onSortTypeChange = {
                    viewModel.dispatch(FileManagerIntent.ResetSortType(it))
                },
                onCreateDirectoryClick = {
                    viewModel.dispatch(FileManagerIntent.ShowCreateDirectoryDialog)
                },
                onCreateFileClick = {
                    viewModel.dispatch(FileManagerIntent.ShowCreateFileDialog)
                },
                bookmarks = state.bookmarks,
                currentPathBookmarked = state.currentPathBookmarked,
                showBookmarkMenu = state.showBookmarkMenu,
                onBookmarkMenuClick = {
                    viewModel.dispatch(FileManagerIntent.RequestBookmarkMenu)
                },
                onDismissBookmarkMenu = {
                    viewModel.dispatch(FileManagerIntent.DismissBookmarkMenu)
                },
                onAddBookmarkClick = {
                    viewModel.dispatch(FileManagerIntent.RequestAddBookmarkDialog)
                },
                onRemoveBookmarkClick = { bookmark ->
                    viewModel.dispatch(FileManagerIntent.RemoveBookmark(bookmark))
                },
                onNavigateToBookmarkClick = { bookmark ->
                    viewModel.dispatch(FileManagerIntent.NavigateToBookmark(bookmark))
                },
                selectionMode = state.selectionMode,
                selectedCount = state.selectedFiles.size,
                totalCount = allFiles.size,
                onRefreshClick = { viewModel.dispatch(FileManagerIntent.LoadFiles) },
                onToggleSelectionMode = { viewModel.dispatch(FileManagerIntent.ToggleSelectionMode) },
                onSelectAllClick = { viewModel.dispatch(FileManagerIntent.SelectAllFiles) },
                onClearSelectionClick = { viewModel.dispatch(FileManagerIntent.ClearFileSelection) },
                onBatchDeleteClick = { viewModel.dispatch(FileManagerIntent.RequestBatchDeleteConfirmation) },
                onBatchExportClick = {
                    chooseExportDirectory()?.let { path ->
                        viewModel.dispatch(FileManagerIntent.BatchExportFiles(path))
                    }
                },
                onBatchCopyToOtherClick = {
                    viewModel.dispatch(FileManagerIntent.BatchExportFiles(localDirectory.absolutePath))
                },
                onBatchMoveToOtherClick = {
                    viewModel.dispatch(FileManagerIntent.BatchMoveToLocal(localDirectory.absolutePath))
                },
                onDeviceInfoClick = { viewModel.dispatch(FileManagerIntent.ShowDeviceInfo) },
                onMirrorClick = { viewModel.dispatch(FileManagerIntent.StartScreenMirror) },
                onAppsClick = { viewModel.dispatch(FileManagerIntent.ShowAppManager) },
                onScreenshotClick = { viewModel.dispatch(FileManagerIntent.TakeScreenshot) },
                onScreenRecordClick = { viewModel.dispatch(FileManagerIntent.ToggleScreenRecord) },
                isRecordingScreen = state.isRecordingScreen,
                onLogcatClick = { viewModel.dispatch(FileManagerIntent.ShowLogcat) },
                onClipboardClick = { viewModel.dispatch(FileManagerIntent.ShowClipboardDialog) },
                otherPaneWritable = localDirectoryWritable,
                compact = true
            )
            // 操作进行中的进度指示器
            AnimatedVisibility(
                visible = state.operationInProgress
            ) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(2.dp)
                )
            }
            FileListView(viewModel, onActivate, onLocalFilesChanged, localDirectory, localDirectoryWritable)
        }
    }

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
        onDismiss = { 
            viewModel.dispatch(FileManagerIntent.DismissCreateDialogs) 
        },
        onConfirm = { dirName ->
            viewModel.dispatch(FileManagerIntent.CreateDirectory(dirName))
        }
    )

    CreateFileDialog(
        visible = state.showCreateFileDialog,
        onDismiss = { 
            viewModel.dispatch(FileManagerIntent.DismissCreateDialogs) 
        },
        onConfirm = { fileName, content ->
            viewModel.dispatch(FileManagerIntent.CreateFile(fileName, content))
        }
    )

    AddBookmarkDialog(
        visible = state.showAddBookmarkDialog,
        currentPath = "/${viewModel.directoryList.joinToString("/")}",
        onDismiss = { 
            viewModel.dispatch(FileManagerIntent.DismissAddBookmarkDialog) 
        },
        onConfirm = { name, deviceOnly ->
            viewModel.dispatch(FileManagerIntent.AddBookmark(name, deviceOnly))
        }
    )

    ChangePermissionsDialog(
        visible = state.showChangePermissionsDialog,
        file = state.pendingChangePermissionsFile,
        onDismiss = { 
            viewModel.dispatch(FileManagerIntent.DismissChangePermissionsDialog) 
        },
        onConfirm = { fileName, permissions ->
            viewModel.dispatch(FileManagerIntent.ChangePermissions(fileName, permissions))
        }
    )

    state.pendingRenameFile?.let { file ->
        RenameDialog(
            visible = true,
            file = file,
            onDismiss = {
                viewModel.dispatch(FileManagerIntent.DismissRenameDialog)
            },
            onConfirm = { newName ->
                viewModel.dispatch(FileManagerIntent.RenameFile(file.fileName, newName))
            }
        )
    }

    // 复制/移动对话框
    if (state.showCopyMoveDialog && state.pendingCopyMoveFile != null) {
        var destPath by remember(state.pendingCopyMoveFile) { mutableStateOf(viewModel.currentDirectoryPath) }
        val isCopy = state.isCopyOperation
        val strings by StringsManager.strings.collectAsState()

        AlertDialog(
            onDismissRequest = {
                viewModel.dispatch(FileManagerIntent.DismissCopyMoveDialog)
            },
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
                TextButton(
                    onClick = { viewModel.dispatch(FileManagerIntent.DismissCopyMoveDialog) }
                ) {
                    Text(strings.fileCancel)
                }
            }
        )
    }

    SearchDialog(
        visible = showSearch,
        onDismiss = { showSearch = false },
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
        onBackup = { pkg, dest ->
            viewModel.dispatch(FileManagerIntent.BackupApk(pkg, dest))
        },
        onBatchBackup = { pkgs, dir ->
            viewModel.dispatch(FileManagerIntent.BatchBackupApks(pkgs, dir))
        },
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
        onExportSuccess = { path ->
            onLocalFilesChanged()
        },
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
        onDismiss = { viewModel.dispatch(FileManagerIntent.DismissSqlitePreview) }
    )

    FolderSyncDialog(
        visible = state.showFolderSyncDialog,
        localDir = localDirectory,
        remoteDir = viewModel.currentDirectoryPath,
        scanRemoteEntries = { viewModel.scanRemoteSyncEntries() },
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

@Composable
private fun FileToolBar(
    currentSortType: SortType,
    onBackClick: () -> Unit,
    onSortTypeChange: (SortType) -> Unit,
    onCreateDirectoryClick: () -> Unit,
    onCreateFileClick: () -> Unit,
    bookmarks: List<Bookmark>,
    currentPathBookmarked: Boolean,
    showBookmarkMenu: Boolean,
    onBookmarkMenuClick: () -> Unit,
    onDismissBookmarkMenu: () -> Unit,
    onAddBookmarkClick: () -> Unit,
    onRemoveBookmarkClick: (Bookmark) -> Unit,
    onNavigateToBookmarkClick: (Bookmark) -> Unit,
    selectionMode: Boolean,
    selectedCount: Int,
    totalCount: Int,
    onRefreshClick: () -> Unit,
    onToggleSelectionMode: () -> Unit,
    onSelectAllClick: () -> Unit,
    onClearSelectionClick: () -> Unit,
    onBatchDeleteClick: () -> Unit,
    onBatchExportClick: () -> Unit,
    onBatchCopyToOtherClick: () -> Unit,
    onBatchMoveToOtherClick: () -> Unit,
    otherPaneWritable: Boolean = true,
    onDeviceInfoClick: () -> Unit = {},
    onMirrorClick: () -> Unit = {},
    onAppsClick: () -> Unit = {},
    onScreenshotClick: () -> Unit = {},
    onScreenRecordClick: () -> Unit = {},
    isRecordingScreen: Boolean = false,
    onLogcatClick: () -> Unit = {},
    onClipboardClick: () -> Unit = {},
    compact: Boolean = false
) {
    var showSortMenu by remember { mutableStateOf(false) }
    var showCreateMenu by remember { mutableStateOf(false) }
    val strings by StringsManager.strings.collectAsState()

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = FluentTheme.colors.background.solid.tertiary
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Start
            ) {
                if (selectionMode) {
                    Text(
                        text = strings.commonSelectedCount(selectedCount),
                        style = FluentTheme.typography.bodyStrong,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                    ToolbarButton(
                        onClick = if (selectedCount == totalCount && totalCount > 0) onClearSelectionClick else onSelectAllClick,
                        icon = if (selectedCount == totalCount && totalCount > 0) Icons.Regular.SelectAllOff else Icons.Regular.CheckboxChecked,
                        text = if (selectedCount == totalCount && totalCount > 0) strings.commonDeselectAll else strings.commonSelectAll,
                        tint = FluentTheme.colors.text.accent.primary,
                        compact = compact
                    )
                    ToolbarButton(
                        onClick = onBatchExportClick,
                        icon = Icons.Regular.ArrowDownload,
                        text = strings.commonExport,
                        tint = FluentTheme.colors.text.accent.primary,
                        enabled = selectedCount > 0,
                        compact = compact
                    )
                    ToolbarButton(
                        onClick = onBatchCopyToOtherClick,
                        icon = Icons.Regular.ArrowLeft,
                        text = strings.panelCopyToOther,
                        tint = FluentTheme.colors.text.accent.secondary,
                        enabled = selectedCount > 0 && otherPaneWritable,
                        compact = compact
                    )
                    ToolbarButton(
                        onClick = onBatchMoveToOtherClick,
                        icon = Icons.Regular.FolderArrowRight,
                        text = strings.panelMoveToOther,
                        tint = FluentTheme.colors.text.accent.secondary,
                        enabled = selectedCount > 0 && otherPaneWritable,
                        compact = compact
                    )
                    ToolbarButton(
                        onClick = onBatchDeleteClick,
                        icon = Icons.Regular.Delete,
                        text = strings.fileDelete,
                        tint = FluentTheme.colors.system.critical,
                        enabled = selectedCount > 0,
                        compact = compact
                    )
                    ToolbarButton(
                        onClick = onToggleSelectionMode,
                        icon = Icons.Regular.SelectAllOff,
                        text = strings.commonExit,
                        tint = FluentTheme.colors.text.text.secondary,
                        compact = compact
                    )
                } else {
                ToolbarButton(
                    onClick = onBackClick,
                    icon = Icons.Regular.ArrowLeft,
                    text = strings.navBack,
                    tint = FluentTheme.colors.text.accent.primary,
                    compact = compact
                )
                Spacer(modifier = Modifier.width(4.dp))

                Box {
                    ToolbarButton(
                        onClick = { showCreateMenu = true },
                        icon = Icons.Regular.Add,
                        text = strings.fileCreate,
                        tint = FluentTheme.colors.text.accent.secondary,
                        compact = compact
                    )
                    DropdownMenu(
                        expanded = showCreateMenu,
                        onDismissRequest = { showCreateMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text(strings.fileNewFolder) },
                            onClick = {
                                showCreateMenu = false
                                onCreateDirectoryClick()
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Regular.FolderAdd,
                                    contentDescription = null,
                                    tint = FluentTheme.colors.text.accent.secondary
                                )
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(strings.fileNewFile) },
                            onClick = {
                                showCreateMenu = false
                                onCreateFileClick()
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Regular.DocumentAdd,
                                    contentDescription = null,
                                    tint = FluentTheme.colors.text.accent.primary
                                )
                            }
                        )
                    }
                }
                Spacer(modifier = Modifier.width(4.dp))

                Box {
                    ToolbarButton(
                        onClick = onBookmarkMenuClick,
                        icon = if (currentPathBookmarked) Icons.Filled.Bookmark else Icons.Regular.Bookmark,
                        text = strings.bookmark,
                        tint = if (currentPathBookmarked) FluentTheme.colors.text.accent.primary else FluentTheme.colors.text.text.secondary,
                        compact = compact
                    )
                    DropdownMenu(
                        expanded = showBookmarkMenu,
                        onDismissRequest = onDismissBookmarkMenu
                    ) {
                        if (bookmarks.isEmpty()) {
                            DropdownMenuItem(
                                text = { Text(strings.errorNoFiles) },
                                onClick = { }
                            )
                        } else {
                            bookmarks.forEach { bookmark ->
                                DropdownMenuItem(
                                    text = { Text(if (bookmark.deviceId == null) bookmark.name else "${bookmark.name} · ${strings.bookmarkDeviceScope}") },
                                    onClick = {
                                        onNavigateToBookmarkClick(bookmark)
                                    },
                                    trailingIcon = {
                                        IconButton(
                                            onClick = { onRemoveBookmarkClick(bookmark) }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Regular.Delete,
                                                contentDescription = strings.fileDelete,
                                                tint = FluentTheme.colors.system.critical
                                            )
                                        }
                                    }
                                )
                            }
                            HorizontalDivider()
                        }
                        
                        if (!currentPathBookmarked) {
                            DropdownMenuItem(
                                text = { Text(strings.bookmarkAddCurrentPath) },
                                onClick = {
                                    onDismissBookmarkMenu()
                                    onAddBookmarkClick()
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Regular.Bookmark,
                                        contentDescription = null,
                                        tint = FluentTheme.colors.text.accent.primary
                                    )
                                }
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(4.dp))

                Box {
                    ToolbarButton(
                        onClick = { showSortMenu = true },
                        icon = Icons.Regular.ArrowSort,
                        text = strings.sortTitle,
                        tint = FluentTheme.colors.text.accent.primary,
                        compact = compact
                    )
                    DropdownMenu(
                        expanded = showSortMenu,
                        onDismissRequest = { showSortMenu = false }
                    ) {
                        SortType.entries.forEach { sortType ->
                            DropdownMenuItem(
                                text = { Text(sortType.localizedName(strings)) },
                                onClick = {
                                    onSortTypeChange(sortType)
                                    showSortMenu = false
                                },
                                leadingIcon = {
                                    if (currentSortType == sortType) {
                                        Icon(
                                            imageVector = Icons.Regular.Checkmark,
                                            contentDescription = null,
                                            tint = FluentTheme.colors.text.accent.primary
                                        )
                                    }
                                }
                            )
                        }
                    }
                }

                ToolbarButton(
                    onClick = onRefreshClick,
                    icon = Icons.Regular.ArrowClockwise,
                    text = strings.commonRefresh,
                    tint = FluentTheme.colors.text.accent.primary,
                    compact = compact
                )
                ToolbarButton(
                    onClick = onToggleSelectionMode,
                    icon = Icons.Regular.CheckboxChecked,
                    text = strings.commonMultiSelect,
                    tint = FluentTheme.colors.text.accent.primary,
                    compact = compact
                )

                }
            }

            // Right side: utility buttons
            if (!selectionMode) Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ToolbarButton(
                    onClick = onDeviceInfoClick,
                    icon = Icons.Regular.Info,
                    text = strings.toolbarDeviceInfo,
                    tint = FluentTheme.colors.text.accent.primary,
                    compact = compact
                )
                ToolbarButton(
                    onClick = onMirrorClick,
                    icon = Icons.Regular.Cast,
                    text = strings.toolbarMirror,
                    tint = FluentTheme.colors.text.accent.primary,
                    compact = compact
                )
                ToolbarButton(
                    onClick = onAppsClick,
                    icon = Icons.Regular.Apps,
                    text = strings.toolbarApps,
                    tint = FluentTheme.colors.text.accent.primary,
                    compact = compact
                )
                ToolbarButton(
                    onClick = onScreenshotClick,
                    icon = Icons.Regular.Camera,
                    text = strings.toolbarScreenshot,
                    tint = FluentTheme.colors.text.accent.primary,
                    compact = compact
                )
                ToolbarButton(
                    onClick = onScreenRecordClick,
                    icon = if (isRecordingScreen) Icons.Regular.Stop else Icons.Regular.Record,
                    text = if (isRecordingScreen) strings.screenRecordStop else strings.screenRecordStart,
                    tint = if (isRecordingScreen) FluentTheme.colors.system.critical else FluentTheme.colors.text.accent.primary,
                    compact = compact
                )
                ToolbarButton(
                    onClick = onLogcatClick,
                    icon = Icons.Regular.Code,
                    text = "Logcat",
                    tint = FluentTheme.colors.text.accent.primary,
                    compact = compact
                )
                ToolbarButton(
                    onClick = onClipboardClick,
                    icon = Icons.Regular.ClipboardPaste,
                    text = strings.toolbarClipboard,
                    tint = FluentTheme.colors.text.accent.primary,
                    compact = compact
                )
            }
        }
    }
}

@Composable
private fun FileListView(
    viewModel: FileManagerViewModel,
    onActivate: () -> Unit,
    onLocalFilesChanged: () -> Unit,
    localDirectory: File,
    localDirectoryWritable: Boolean
) {
    val state by viewModel.state.collectAsState()
    val toastUiState = remember { ToastUIState() }

    LaunchedEffect(Unit) {
        viewModel.effect.collect { effect ->
            when (effect) {
                is FileManagerEffect.ShowSuccessTips -> {
                    toastUiState.show(ToastModel(effect.message, ToastModel.Type.Success))
                }

                is FileManagerEffect.ShowErrorTips -> {
                    toastUiState.show(ToastModel(effect.message, ToastModel.Type.Error))
                }

                FileManagerEffect.LocalFilesChanged -> onLocalFilesChanged()
            }
        }
    }

    when (state.files) {
        is LoadState.Idle -> {}
        is LoadState.Loading -> {
            LoadingView()
        }

        is LoadState.Empty -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .adbDndTarget { files ->
                        viewModel.dispatch(FileManagerIntent.ImportFiles(files))
                    }
            ) {
                EmptyView()
            }
        }

        is LoadState.Error -> {
            val error = (state.files as LoadState.Error).error
            ErrorView(error.message.toString())
        }

        is LoadState.Success -> {
            val data = (state.files as LoadState.Success<FileItem>).data
            val listState = rememberLazyListState()
            val preparedDragFiles by viewModel.preparedDragFiles.collectAsState()

            LaunchedEffect(state.highlightedFileName, data) {
                val target = state.highlightedFileName
                if (target != null) {
                    val targetIndex = data.indexOfFirst { it.fileName == target }
                    if (targetIndex >= 0) {
                        listState.animateScrollToItem(targetIndex)
                    }
                    kotlinx.coroutines.delay(3500)
                    viewModel.dispatch(FileManagerIntent.ClearHighlightedFile)
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .adbDndTarget { files ->
                        viewModel.dispatch(FileManagerIntent.ImportFiles(files))
                    }
            ) {
                if (state.gridViewMode) {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 118.dp),
                        modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(top = 8.dp, bottom = 80.dp, start = 4.dp, end = 4.dp)
                    ) {
                        gridItems(items = data, key = { it.fileName }) { file ->
                            RemoteFileGridTile(
                                file = file,
                                currentDirectoryPath = viewModel.currentDirectoryPath,
                                selectionMode = state.selectionMode,
                                isSelected = file.fileName in state.selectedFiles,
                                fetchThumbnail = { viewModel.fetchThumbnailFile(file) },
                                onClick = {
                                    onActivate()
                                    if (state.selectionMode) {
                                        viewModel.dispatch(FileManagerIntent.ToggleFileSelection(file.fileName))
                                    } else if (file.isDir) {
                                        if (file.link != null) {
                                            viewModel.dispatch(FileManagerIntent.NavigateTo(file.link))
                                        } else {
                                            viewModel.dispatch(FileManagerIntent.NavigateTo(file.fileName))
                                        }
                                    } else if (isImageFile(file.fileName)) {
                                        viewModel.dispatch(FileManagerIntent.PreviewImage(file.fileName))
                                    } else if (SqliteReader.isSqliteFile(file.fileName)) {
                                        viewModel.dispatch(FileManagerIntent.PreviewSqlite(file.fileName))
                                    } else if (isEditableFile(file.fileName)) {
                                        viewModel.dispatch(FileManagerIntent.LoadFileContent(file.fileName))
                                    }
                                },
                                onInstallApk = { viewModel.dispatch(FileManagerIntent.InstallApk(file.fileName)) },
                                onInspectApk = { viewModel.dispatch(FileManagerIntent.InspectRemoteApk(file.fileName)) },
                                onPreviewImage = { viewModel.dispatch(FileManagerIntent.PreviewImage(file.fileName)) },
                                onPreviewArchive = { viewModel.dispatch(FileManagerIntent.PreviewArchive(file.fileName)) },
                                onPreviewSqlite = { viewModel.dispatch(FileManagerIntent.PreviewSqlite(file.fileName)) },
                                onOpenWithSystem = { viewModel.dispatch(FileManagerIntent.OpenWithSystemApp(file.fileName)) },
                                onRenameFile = { viewModel.dispatch(FileManagerIntent.RequestRename(file)) },
                                onCopyWithinDevice = { viewModel.dispatch(FileManagerIntent.RequestCopy(file)) },
                                onMoveWithinDevice = { viewModel.dispatch(FileManagerIntent.RequestMove(file)) },
                                onChangePermissions = { viewModel.dispatch(FileManagerIntent.RequestChangePermissions(file)) },
                                onPrepareExternalDrag = { viewModel.prepareExternalDrag(file) },
                                onDownloadFile = {
                                    val exportDir = AppSettings.getExportDirectory()
                                    viewModel.dispatch(
                                        FileManagerIntent.ExportFile(file.fileName, File(exportDir, file.fileName).absolutePath)
                                    )
                                },
                                onDeleteFile = { viewModel.dispatch(FileManagerIntent.RequestDeleteConfirmation(file.fileName)) }
                            )
                        }
                    }
                } else {
                    ScrollableList(
                        state = listState,
                        modifier = Modifier.fillMaxSize()
                            .padding(horizontal = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        contentPadding = PaddingValues(
                            top = 8.dp,
                            bottom = 80.dp,
                            start = 4.dp,
                            end = 4.dp
                        )
                    ) {
                        items(
                            items = data,
                            key = { it.fileName }
                        ) { file ->
                            FileListItem(
                                file = file,
                                selectionMode = state.selectionMode,
                                compact = true,
                                copyIcon = Icons.Regular.ArrowLeft,
                                showDragHandle = true,
                                dragHandleModifier = Modifier.adbDndSource(
                                    captureSource = { viewModel.captureRemoteFile(file) },
                                    preparedFile = { preparedDragFiles[it] }
                                ),
                                copyEnabled = localDirectoryWritable,
                                moveEnabled = localDirectoryWritable,
                                isSelected = file.fileName in state.selectedFiles,
                                isHighlighted = file.fileName == state.highlightedFileName,
                                onSelectionChange = {
                                    viewModel.dispatch(FileManagerIntent.ToggleFileSelection(file.fileName))
                                },
                                onPreviewImage = {
                                    viewModel.dispatch(FileManagerIntent.PreviewImage(file.fileName))
                                },
                                onFileClick = {
                                    onActivate()
                                    if (file.isDir) {
                                        if (file.link != null) {
                                            viewModel.dispatch(FileManagerIntent.NavigateTo(file.link))
                                        } else {
                                            viewModel.dispatch(FileManagerIntent.NavigateTo(file.fileName))
                                        }
                                    } else {
                                        if (isImageFile(file.fileName)) {
                                            viewModel.dispatch(FileManagerIntent.PreviewImage(file.fileName))
                                        } else if (SqliteReader.isSqliteFile(file.fileName)) {
                                            viewModel.dispatch(FileManagerIntent.PreviewSqlite(file.fileName))
                                        } else if (isEditableFile(file.fileName)) {
                                            viewModel.dispatch(FileManagerIntent.LoadFileContent(file.fileName))
                                        }
                                    }
                                },
                                onEditFile = {
                                    viewModel.dispatch(FileManagerIntent.LoadFileContent(file.fileName))
                                },
                                onDeleteFile = {
                                    viewModel.dispatch(FileManagerIntent.RequestDeleteConfirmation(file.fileName))
                                },
                                onDownloadFile = {
                                    val exportDir = AppSettings.getExportDirectory()
                                    viewModel.dispatch(
                                        FileManagerIntent.ExportFile(
                                            file.fileName,
                                            File(exportDir, file.fileName).absolutePath
                                        )
                                    )
                                },
                                onPrepareExternalDrag = { viewModel.prepareExternalDrag(file) },
                                onPreviewArchive = {
                                    viewModel.dispatch(FileManagerIntent.PreviewArchive(file.fileName))
                                },
                                onPreviewSqlite = {
                                    viewModel.dispatch(FileManagerIntent.PreviewSqlite(file.fileName))
                                },
                                onOpenWithSystem = {
                                    viewModel.dispatch(FileManagerIntent.OpenWithSystemApp(file.fileName))
                                },
                                onInspectApk = {
                                    viewModel.dispatch(FileManagerIntent.InspectRemoteApk(file.fileName))
                                },
                                onCopyWithinDevice = {
                                    viewModel.dispatch(FileManagerIntent.RequestCopy(file))
                                },
                                onMoveWithinDevice = {
                                    viewModel.dispatch(FileManagerIntent.RequestMove(file))
                                },
                                onChangePermissions = {
                                    viewModel.dispatch(FileManagerIntent.RequestChangePermissions(file))
                                },
                                onRenameFile = {
                                    viewModel.dispatch(FileManagerIntent.RequestRename(file))
                                },
                                onInstallApk = {
                                    viewModel.dispatch(FileManagerIntent.InstallApk(file.fileName))
                                },
                                onCopyFile = {
                                    viewModel.dispatch(
                                        FileManagerIntent.ExportFile(
                                            file.fileName,
                                            File(localDirectory, file.fileName).absolutePath
                                        )
                                    )
                                },
                                onMoveFile = {
                                    viewModel.dispatch(
                                        FileManagerIntent.ExportFile(
                                            file.fileName,
                                            File(localDirectory, file.fileName).absolutePath,
                                            deleteRemoteAfterExport = true
                                        )
                                    )
                                }
                            )
                        }
                    }
                }

                Box(
                    Modifier.padding(bottom = 50.dp).fillMaxWidth()
                        .align(alignment = Alignment.BottomCenter),
                    contentAlignment = Alignment.Center
                ) {
                    ToastUI(hostState = toastUiState)
                }
            }
        }
    }
}

private fun chooseExportDirectory(): String? {
    val chooser = JFileChooser().apply {
        dialogTitle = StringsManager.strings.value.selectExportDirectory
        fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
        isAcceptAllFileFilterUsed = false
        currentDirectory = AppSettings.getExportDirectory()
    }
    return if (chooser.showSaveDialog(null) == JFileChooser.APPROVE_OPTION) {
        chooser.selectedFile?.absolutePath
    } else {
        null
    }
}

@Composable
private fun RemoteFileGridTile(
    file: FileItem,
    currentDirectoryPath: String,
    selectionMode: Boolean,
    isSelected: Boolean,
    fetchThumbnail: suspend () -> File?,
    onClick: () -> Unit,
    onInstallApk: () -> Unit,
    onInspectApk: () -> Unit,
    onPreviewImage: () -> Unit,
    onPreviewArchive: () -> Unit,
    onPreviewSqlite: () -> Unit,
    onOpenWithSystem: () -> Unit,
    onRenameFile: () -> Unit,
    onCopyWithinDevice: () -> Unit,
    onMoveWithinDevice: () -> Unit,
    onChangePermissions: () -> Unit,
    onPrepareExternalDrag: () -> Unit,
    onDownloadFile: () -> Unit,
    onDeleteFile: () -> Unit
) {
    var showContextMenu by remember { mutableStateOf(false) }
    val isImage = !file.isDir && isImageFile(file.fileName)
    val thumbnailBitmap by produceState<ImageBitmap?>(
        initialValue = null,
        key1 = currentDirectoryPath,
        key2 = file.fileName,
        key3 = file.sizeBytes
    ) {
        value = if (isImage) {
            val pulled = fetchThumbnail()
            if (pulled != null && pulled.isFile) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching { SkiaImage.makeFromEncoded(pulled.readBytes()).toComposeImageBitmap() }.getOrNull()
                }
            } else null
        } else null
    }

    Box {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(selectionMode) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (!selectionMode && event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                                event.changes.forEach { it.consume() }
                                showContextMenu = true
                            }
                        }
                    }
                }
                .clickable(onClick = onClick),
            border = if (isSelected) androidx.compose.foundation.BorderStroke(1.5.dp, FluentTheme.colors.text.accent.primary) else null,
            shape = FluentTheme.shapes.control
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(78.dp)
                        .clip(FluentTheme.shapes.control),
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = thumbnailBitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp,
                            contentDescription = file.fileName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        val tileIcon = when {
                            file.isDir -> Icons.Regular.Folder
                            isImage -> Icons.Regular.ImageIcon
                            SqliteReader.isSqliteFile(file.fileName) -> Icons.Regular.Storage
                            else -> Icons.Regular.Document
                        }
                        Icon(
                            imageVector = tileIcon,
                            contentDescription = null,
                            tint = if (file.isDir) FluentTheme.colors.text.accent.primary else FluentTheme.colors.text.text.secondary,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    if (selectionMode) {
                        Box(modifier = Modifier.align(Alignment.TopStart).padding(4.dp)) {
                            Checkbox(checked = isSelected, onCheckedChange = { onClick() })
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = file.fileName,
                    style = FluentTheme.typography.caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                if (!file.isDir && file.size.isNotEmpty()) {
                    Text(
                        text = file.size,
                        style = FluentTheme.typography.caption,
                        color = FluentTheme.colors.text.text.secondary,
                        maxLines = 1
                    )
                }
            }
        }
        FileItemContextMenu(
            file = file,
            expanded = showContextMenu,
            onDismiss = { showContextMenu = false },
            onInstallApk = onInstallApk,
            onInspectApk = onInspectApk,
            onPreviewImage = onPreviewImage,
            onPreviewArchive = onPreviewArchive,
            onPreviewSqlite = onPreviewSqlite,
            onOpenWithSystem = onOpenWithSystem,
            onRenameFile = onRenameFile,
            onCopyWithinDevice = onCopyWithinDevice,
            onMoveWithinDevice = onMoveWithinDevice,
            onChangePermissions = onChangePermissions,
            onPrepareExternalDrag = onPrepareExternalDrag,
            onDownloadFile = onDownloadFile,
            onDeleteFile = onDeleteFile
        )
    }
}
