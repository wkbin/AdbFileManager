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
import androidx.compose.foundation.focusable
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import utils.ArchiveUtils
import utils.SqliteReader
import view.components.FolderSyncDialog
import view.components.SqlitePreviewDialog
import view.components.FileListItem
import view.components.LoadingView
import view.components.LogcatDialog
import view.components.ChangePermissionsDialog
import view.components.RenameDialog
import view.components.PathNavigator
import view.components.PaneStatusBar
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
import view.components.FileGridTile
import view.components.HexPreviewDialog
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
    var focusedFileName by remember(viewModel.currentDirectoryPath) { mutableStateOf<String?>(null) }
    var selectionAnchorName by remember(viewModel.currentDirectoryPath) { mutableStateOf<String?>(null) }

    fun activateAndFocusPane() {
        onActivate()
        runCatching { focusRequester.requestFocus() }
    }

    fun handleModifierClick(fileName: String, ctrlOrMeta: Boolean, shift: Boolean) {
        activateAndFocusPane()
        focusedFileName = fileName
        if (shift && allFiles.isNotEmpty()) {
            val anchor = selectionAnchorName ?: fileName.also { selectionAnchorName = it }
            val anchorIdx = allFiles.indexOfFirst { it.fileName == anchor }.takeIf { it >= 0 } ?: 0
            val targetIdx = allFiles.indexOfFirst { it.fileName == fileName }.takeIf { it >= 0 } ?: anchorIdx
            val rangeNames = allFiles
                .subList(minOf(anchorIdx, targetIdx), maxOf(anchorIdx, targetIdx) + 1)
                .map { it.fileName }
                .toSet()
            viewModel.dispatch(FileManagerIntent.SelectFilesWithMode(rangeNames, toggleSingle = false))
        } else if (ctrlOrMeta) {
            selectionAnchorName = fileName
            viewModel.dispatch(FileManagerIntent.SelectFilesWithMode(setOf(fileName), toggleSingle = true))
        }
    }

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
                        keyEvent.key == Key.DirectionDown || keyEvent.key == Key.DirectionUp -> {
                            if (allFiles.isEmpty()) return@onKeyEvent false
                            val curIdx = allFiles.indexOfFirst { it.fileName == focusedFileName }
                            val nextIdx = if (keyEvent.key == Key.DirectionDown) {
                                if (curIdx < 0) 0 else (curIdx + 1).coerceAtMost(allFiles.lastIndex)
                            } else {
                                if (curIdx < 0) allFiles.lastIndex else (curIdx - 1).coerceAtLeast(0)
                            }
                            val nextName = allFiles[nextIdx].fileName
                            focusedFileName = nextName
                            if (keyEvent.isShiftPressed) {
                                val anchor = selectionAnchorName
                                    ?: allFiles[curIdx.coerceAtLeast(0)].fileName.also { selectionAnchorName = it }
                                val anchorIdx = allFiles.indexOfFirst { it.fileName == anchor }.takeIf { it >= 0 } ?: nextIdx
                                val rangeNames = allFiles
                                    .subList(minOf(anchorIdx, nextIdx), maxOf(anchorIdx, nextIdx) + 1)
                                    .map { it.fileName }
                                    .toSet()
                                viewModel.dispatch(FileManagerIntent.SelectFilesWithMode(rangeNames, toggleSingle = false))
                            } else {
                                selectionAnchorName = nextName
                            }
                            true
                        }
                        keyEvent.key == Key.Enter || keyEvent.key == Key.NumPadEnter -> {
                            val target = focusedFileName?.let { name -> allFiles.firstOrNull { it.fileName == name } }
                            if (target != null) {
                                openRemoteFileItem(target, viewModel)
                                true
                            } else false
                        }
                        keyEvent.key == Key.F2 -> {
                            val targetName = focusedFileName ?: state.selectedFiles.singleOrNull()
                            val target = targetName?.let { name -> allFiles.firstOrNull { it.fileName == name } }
                            if (target != null) {
                                viewModel.dispatch(FileManagerIntent.RequestRename(target))
                                true
                            } else false
                        }
                        keyEvent.key == Key.Spacebar -> {
                            val targetName = focusedFileName
                            if (targetName != null && allFiles.any { it.fileName == targetName }) {
                                viewModel.dispatch(FileManagerIntent.SelectFilesWithMode(setOf(targetName), toggleSingle = true))
                                true
                            } else false
                        }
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
                            when {
                                state.selectedFiles.isNotEmpty() -> {
                                    viewModel.dispatch(FileManagerIntent.RequestBatchDeleteConfirmation)
                                    true
                                }
                                focusedFileName != null && allFiles.any { it.fileName == focusedFileName } -> {
                                    viewModel.dispatch(FileManagerIntent.RequestDeleteConfirmation(focusedFileName!!))
                                    true
                                }
                                else -> false
                            }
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
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                view.components.TooltipIconButton(
                    tooltip = strings.navBack,
                    onClick = { viewModel.dispatch(FileManagerIntent.NavigateBackHistory) },
                    enabled = state.canNavigateBack,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(Icons.Regular.ArrowLeft, contentDescription = strings.navBack, modifier = Modifier.size(16.dp))
                }
                view.components.TooltipIconButton(
                    tooltip = strings.navForward,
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
                    view.components.TooltipIconButton(
                        tooltip = strings.quickPathsTitle,
                        onClick = { showQuickPathsMenu = true },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Regular.FolderOpen, contentDescription = strings.quickPathsTitle, modifier = Modifier.size(16.dp))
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

                val bookmarkTooltip = if (state.currentPathBookmarked) strings.removeBookmark else strings.addBookmark
                view.components.TooltipIconButton(
                    tooltip = bookmarkTooltip,
                    onClick = {
                        if (state.currentPathBookmarked) {
                            state.bookmarks.find { it.path == "/${viewModel.directoryList.joinToString("/")}" }?.let { bookmark ->
                                viewModel.dispatch(FileManagerIntent.RemoveBookmark(bookmark))
                            }
                        } else {
                            viewModel.dispatch(FileManagerIntent.RequestAddBookmarkDialog)
                        }
                    },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = if (state.currentPathBookmarked) Icons.Filled.Bookmark else Icons.Regular.Bookmark,
                        contentDescription = bookmarkTooltip,
                        tint = if (state.currentPathBookmarked) FluentTheme.colors.text.accent.primary else FluentTheme.colors.text.text.secondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
                view.components.TooltipIconButton(
                    tooltip = strings.searchTitle,
                    onClick = { showSearch = true },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Regular.Search,
                        contentDescription = strings.searchTitle,
                        tint = FluentTheme.colors.text.accent.primary,
                        modifier = Modifier.size(16.dp)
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
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                FileListView(
                    viewModel = viewModel,
                    onActivate = ::activateAndFocusPane,
                    focusedFileName = focusedFileName,
                    onFocusFile = { name ->
                        focusedFileName = name
                        selectionAnchorName = name
                    },
                    onModifierClick = ::handleModifierClick,
                    onLocalFilesChanged = onLocalFilesChanged,
                    localDirectory = localDirectory,
                    localDirectoryWritable = localDirectoryWritable
                )
            }
            PaneStatusBar(
                items = allFiles,
                selectedNames = state.selectedFiles
            )
        }
    }

    FileManagerDialogs(
        viewModel = viewModel,
        allFiles = allFiles,
        localDirectory = localDirectory,
        showSearch = showSearch,
        onDismissSearch = { showSearch = false },
        onLocalFilesChanged = onLocalFilesChanged,
        onOpenSettings = onOpenSettings
    )
}

@Composable
private fun FileListView(
    viewModel: FileManagerViewModel,
    onActivate: () -> Unit,
    focusedFileName: String?,
    onFocusFile: (String) -> Unit,
    onModifierClick: (fileName: String, ctrlOrMeta: Boolean, shift: Boolean) -> Unit,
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
            val gridState = rememberLazyGridState()
            val preparedDragFiles by viewModel.preparedDragFiles.collectAsState()

            LaunchedEffect(focusedFileName, data, state.gridViewMode) {
                val target = focusedFileName ?: return@LaunchedEffect
                val targetIndex = data.indexOfFirst { it.fileName == target }
                if (targetIndex < 0) return@LaunchedEffect
                if (state.gridViewMode) {
                    val visible = gridState.layoutInfo.visibleItemsInfo.any { it.index == targetIndex }
                    if (!visible) gridState.animateScrollToItem(targetIndex)
                } else {
                    val visible = listState.layoutInfo.visibleItemsInfo.any { it.index == targetIndex }
                    if (!visible) listState.animateScrollToItem(targetIndex)
                }
            }

            LaunchedEffect(state.highlightedFileName, data, state.gridViewMode) {
                val target = state.highlightedFileName
                if (target != null) {
                    val targetIndex = data.indexOfFirst { it.fileName == target }
                    if (targetIndex >= 0) {
                        if (state.gridViewMode) {
                            gridState.animateScrollToItem(targetIndex)
                        } else {
                            listState.animateScrollToItem(targetIndex)
                        }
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
                        state = gridState,
                        columns = GridCells.Adaptive(minSize = 118.dp),
                        modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp, start = 4.dp, end = 4.dp)
                    ) {
                        gridItems(items = data, key = { it.fileName }) { file ->
                            FileGridTile(
                                file = file,
                                directoryKey = viewModel.currentDirectoryPath,
                                selectionMode = state.selectionMode,
                                isSelected = file.fileName in state.selectedFiles,
                                initialThumbnail = { viewModel.peekThumbnailBitmap(file) },
                                fetchThumbnail = { viewModel.fetchThumbnailFile(file) },
                                isHighlighted = file.fileName == state.highlightedFileName,
                                isFocused = file.fileName == focusedFileName,
                                onFocusItem = {
                                    onActivate()
                                    onFocusFile(file.fileName)
                                },
                                onModifierClick = { ctrlOrMeta, shift ->
                                    onModifierClick(file.fileName, ctrlOrMeta, shift)
                                },
                                dragModifier = Modifier.adbDndSource(
                                    captureSource = { viewModel.captureRemoteFile(file) },
                                    preparedFile = { preparedDragFiles[it] }
                                ),
                                onClick = {
                                    onActivate()
                                    if (state.selectionMode) {
                                        viewModel.dispatch(FileManagerIntent.ToggleFileSelection(file.fileName))
                                    } else {
                                        openRemoteFileItem(file, viewModel)
                                    }
                                },
                                onEditFile = if (!file.isDir && isEditableFile(file.fileName)) {
                                    { viewModel.dispatch(FileManagerIntent.LoadFileContent(file.fileName)) }
                                } else null,
                                onInstallApk = { viewModel.dispatch(FileManagerIntent.InstallApk(file.fileName)) },
                                onInspectApk = { viewModel.dispatch(FileManagerIntent.InspectRemoteApk(file.fileName)) },
                                onPreviewImage = { viewModel.dispatch(FileManagerIntent.PreviewImage(file.fileName)) },
                                onPreviewArchive = { viewModel.dispatch(FileManagerIntent.PreviewArchive(file.fileName)) },
                                onPreviewSqlite = { viewModel.dispatch(FileManagerIntent.PreviewSqlite(file.fileName)) },
                                onPreviewHex = { viewModel.dispatch(FileManagerIntent.PreviewHex(file.fileName)) },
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
                            bottom = 24.dp,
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
                                isFocused = file.fileName == focusedFileName,
                                onFocusItem = {
                                    onActivate()
                                    onFocusFile(file.fileName)
                                },
                                onModifierClick = { ctrlOrMeta, shift ->
                                    onModifierClick(file.fileName, ctrlOrMeta, shift)
                                },
                                onSelectionChange = {
                                    viewModel.dispatch(FileManagerIntent.ToggleFileSelection(file.fileName))
                                },
                                onPreviewImage = {
                                    viewModel.dispatch(FileManagerIntent.PreviewImage(file.fileName))
                                },
                                onFileClick = {
                                    onActivate()
                                    openRemoteFileItem(file, viewModel)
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
                                onPreviewHex = {
                                    viewModel.dispatch(FileManagerIntent.PreviewHex(file.fileName))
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
                    Modifier.padding(bottom = 16.dp).fillMaxWidth()
                        .align(alignment = Alignment.BottomCenter),
                    contentAlignment = Alignment.Center
                ) {
                    ToastUI(hostState = toastUiState)
                }
            }
        }
    }
}

private fun openRemoteFileItem(file: FileItem, viewModel: FileManagerViewModel) {
    if (file.isDir) {
        viewModel.dispatch(FileManagerIntent.NavigateTo(file.link ?: file.fileName))
    } else if (file.fileName.substringAfterLast('.', "").lowercase() in setOf("apk", "apks", "xapk")) {
        viewModel.dispatch(FileManagerIntent.InspectRemoteApk(file.fileName))
    } else if (isImageFile(file.fileName)) {
        viewModel.dispatch(FileManagerIntent.PreviewImage(file.fileName))
    } else if (ArchiveUtils.isPreviewableArchive(file.fileName)) {
        viewModel.dispatch(FileManagerIntent.PreviewArchive(file.fileName))
    } else if (SqliteReader.isSqliteFile(file.fileName)) {
        viewModel.dispatch(FileManagerIntent.PreviewSqlite(file.fileName))
    } else if (isEditableFile(file.fileName)) {
        viewModel.dispatch(FileManagerIntent.LoadFileContent(file.fileName))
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
