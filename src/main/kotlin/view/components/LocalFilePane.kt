package view.components

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import io.github.composefluent.FluentTheme
import io.github.composefluent.component.Icon
import io.github.composefluent.component.Text
import io.github.composefluent.icons.Icons
import io.github.composefluent.icons.regular.Apps
import io.github.composefluent.icons.regular.ArrowClockwise
import io.github.composefluent.icons.regular.ArrowLeft
import io.github.composefluent.icons.regular.ArrowRight
import io.github.composefluent.icons.regular.ArrowSort
import io.github.composefluent.icons.regular.Bookmark
import io.github.composefluent.icons.regular.CheckboxChecked
import io.github.composefluent.icons.regular.Checkmark
import io.github.composefluent.icons.regular.ChevronLeft
import io.github.composefluent.icons.regular.ChevronRight
import io.github.composefluent.icons.regular.Delete
import io.github.composefluent.icons.regular.Desktop
import io.github.composefluent.icons.regular.Dismiss
import io.github.composefluent.icons.regular.DocumentAdd
import io.github.composefluent.icons.regular.FolderAdd
import io.github.composefluent.icons.regular.FolderOpen
import io.github.composefluent.icons.regular.LockClosed
import io.github.composefluent.icons.regular.Search
import io.github.composefluent.icons.regular.SelectAllOff
import io.github.composefluent.icons.regular.Storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import model.AppSettings
import model.FileItem
import model.FileUtils
import model.SortType
import model.StringsManager
import model.isLikelyWritableLocalDirectory
import model.listLocalDirectoryItems
import utils.ApkInspector
import utils.ArchiveEntryInfo
import utils.ArchiveUtils
import utils.LocalTrashUtils
import utils.SqliteReader
import view.components.dnd.adbDndTarget
import model.RemoteFileTransfer
import view.components.dnd.localFileDndSource
import view.fluent.AlertDialog
import view.fluent.Button
import view.fluent.CircularProgressIndicator
import view.fluent.DropdownMenu
import view.fluent.DropdownMenuItem
import view.fluent.IconButton
import view.fluent.OutlinedTextField
import view.fluent.ScrollableList
import view.fluent.Surface
import view.fluent.TextButton
import java.awt.Desktop
import java.io.File

@Composable
fun LocalFilePane(
    isActive: Boolean,
    onActivate: () -> Unit,
    onPathChanged: (File) -> Unit,
    onCopyToRemote: (files: List<File>) -> Unit,
    onDropFromRemote: (RemoteFileTransfer, destinationDirectory: File) -> Unit,
    onDropLocalFiles: (List<File>, destinationDirectory: File) -> Unit,
    refreshVersion: Int,
    collapsed: Boolean,
    onCollapsedChange: (Boolean) -> Unit,
    settingsVersion: Int = 0,
    onInstallLocalApk: (File) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val strings by StringsManager.strings.collectAsState()
    var directory by remember { mutableStateOf(initialLocalDirectory()) }
    var refreshToken by remember { mutableStateOf(0) }
    var pathText by remember(directory) { mutableStateOf(directory.absolutePath) }
    var showRoots by remember { mutableStateOf(false) }
    var showQuickFolders by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showSearchBar by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var sortType by remember { mutableStateOf(AppSettings.defaultSortType) }
    var selectionMode by remember { mutableStateOf(false) }
    var selected by remember(directory) { mutableStateOf(emptySet<String>()) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var showCreateFileDialog by remember { mutableStateOf(false) }
    var localGridMode by remember { mutableStateOf(AppSettings.localGridViewMode) }
    var pendingRenameFile by remember { mutableStateOf<File?>(null) }
    var pendingDeleteFiles by remember { mutableStateOf<List<File>>(emptyList()) }
    var previewImageFile by remember { mutableStateOf<File?>(null) }
    var previewArchiveFile by remember { mutableStateOf<File?>(null) }
    var previewArchiveEntries by remember { mutableStateOf<List<ArchiveEntryInfo>>(emptyList()) }
    var previewSqliteFile by remember { mutableStateOf<File?>(null) }
    var previewHexFile by remember { mutableStateOf<File?>(null) }
    var previewHexPayload by remember { mutableStateOf<HexPreviewPayload?>(null) }
    var previewHexError by remember { mutableStateOf<String?>(null) }
    var localFiles by remember { mutableStateOf<List<File>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    val paneFocusRequester = remember { FocusRequester() }
    val searchFocusRequester = remember { FocusRequester() }
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(settingsVersion) {
        sortType = AppSettings.defaultSortType
    }

    LaunchedEffect(directory, refreshToken, refreshVersion, settingsVersion, sortType, searchQuery) {
        isLoading = true
        val showHidden = AppSettings.showHiddenFiles
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                listLocalDirectoryItems(directory, showHidden, sortType, searchQuery)
            }.getOrDefault(emptyList())
        }
        localFiles = loaded
        isLoading = false
    }

    val itemsByPath = remember(localFiles) { localFiles.associateBy { it.absolutePath } }
    val directoryWritable = remember(directory, refreshToken, refreshVersion) {
        isLikelyWritableLocalDirectory(directory)
    }

    fun navigate(target: File) {
        if (!target.isDirectory) return
        val resolved = target.absoluteFile
        directory = resolved
        AppSettings.lastLocalDir = resolved.absolutePath
        selected = emptySet()
        onPathChanged(directory)
        onActivate()
    }

    LaunchedEffect(Unit) { onPathChanged(directory) }
    LaunchedEffect(showSearchBar) {
        if (showSearchBar) {
            runCatching { searchFocusRequester.requestFocus() }
        }
    }

    Surface(
        modifier = modifier
            .focusRequester(paneFocusRequester)
            .focusable()
            .onKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) return@onKeyEvent false
                when {
                    keyEvent.key == Key.F5 || (keyEvent.isCtrlPressed && keyEvent.key == Key.R) -> {
                        refreshToken++
                        true
                    }
                    keyEvent.isCtrlPressed && keyEvent.key == Key.F -> {
                        showSearchBar = !showSearchBar
                        if (!showSearchBar) searchQuery = ""
                        true
                    }
                    keyEvent.isCtrlPressed && keyEvent.key == Key.A -> {
                        if (!selectionMode) selectionMode = true
                        selected = localFiles.map { it.absolutePath }.toSet()
                        true
                    }
                    keyEvent.key == Key.Backspace || (keyEvent.isAltPressed && keyEvent.key == Key.DirectionLeft) -> {
                        directory.parentFile?.let(::navigate)
                        true
                    }
                    keyEvent.key == Key.Delete && selectionMode && selected.isNotEmpty() -> {
                        pendingDeleteFiles = selected.mapNotNull(itemsByPath::get)
                        true
                    }
                    keyEvent.key == Key.Escape -> {
                        when {
                            showSearchBar -> {
                                showSearchBar = false
                                searchQuery = ""
                                true
                            }
                            selectionMode -> {
                                selectionMode = false
                                selected = emptySet()
                                true
                            }
                            else -> false
                        }
                    }
                    else -> false
                }
            }
            .border(
                if (isActive) 2.dp else 1.dp,
                if (isActive) FluentTheme.colors.text.accent.primary else FluentTheme.colors.stroke.divider.default,
                FluentTheme.shapes.control
            ),
        shape = FluentTheme.shapes.control
    ) {
        if (collapsed) {
            Column(
                modifier = Modifier.fillMaxSize().adbDndTarget(
                    onDropRemote = { onDropFromRemote(it, directory) },
                    onDropFiles = { onDropLocalFiles(it, directory) }
                ),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                IconButton(onClick = { onCollapsedChange(false) }) {
                    Icon(Icons.Regular.ChevronRight, strings.localPaneExpand)
                }
                Icon(
                    Icons.Regular.Desktop,
                    contentDescription = strings.panelLeft,
                    modifier = Modifier.size(22.dp),
                    tint = if (isActive) FluentTheme.colors.text.accent.primary else FluentTheme.colors.text.text.secondary
                )
            }
            return@Surface
        }

        Column(
            Modifier.fillMaxSize().adbDndTarget(
                onDropRemote = { onDropFromRemote(it, directory) },
                onDropFiles = { onDropLocalFiles(it, directory) }
            )
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth().clickable {
                    onActivate()
                    runCatching { paneFocusRequester.requestFocus() }
                },
                color = FluentTheme.colors.subtleFill.secondary
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        strings.panelLeft,
                        style = FluentTheme.typography.bodyStrong,
                        color = if (isActive) FluentTheme.colors.text.accent.primary else FluentTheme.colors.text.text.secondary
                    )
                    Spacer(Modifier.weight(1f))
                    if (!directoryWritable) {
                        Icon(
                            Icons.Regular.LockClosed,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = FluentTheme.colors.system.critical
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            strings.localDirectoryReadOnly,
                            style = FluentTheme.typography.caption,
                            color = FluentTheme.colors.system.critical
                        )
                    }
                    IconButton(
                        onClick = { onCollapsedChange(true) },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(Icons.Regular.ChevronLeft, strings.localPaneCollapse)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { directory.parentFile?.let(::navigate) }) {
                    Icon(Icons.Regular.ArrowLeft, strings.navBack)
                }
                Box {
                    IconButton(onClick = { showRoots = true }) {
                        Icon(Icons.Regular.Storage, strings.localDisks)
                    }
                    DropdownMenu(showRoots, onDismissRequest = { showRoots = false }) {
                        File.listRoots().forEach { root ->
                            DropdownMenuItem(
                                text = { Text(root.absolutePath) },
                                onClick = { showRoots = false; navigate(root) }
                            )
                        }
                    }
                }
                Box {
                    IconButton(onClick = { showQuickFolders = true }) {
                        Icon(Icons.Regular.Bookmark, strings.localQuickFolders)
                    }
                    DropdownMenu(showQuickFolders, onDismissRequest = { showQuickFolders = false }) {
                        val userHome = File(System.getProperty("user.home"))
                        listOf(
                            strings.localHome to userHome,
                            strings.localDesktop to File(userHome, "Desktop"),
                            strings.localDownloads to File(userHome, "Downloads"),
                            strings.localDocuments to File(userHome, "Documents")
                        ).filter { it.second.isDirectory }.forEach { (label, folder) ->
                            DropdownMenuItem(
                                text = { Text(label) },
                                onClick = { showQuickFolders = false; navigate(folder) }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = pathText,
                    onValueChange = { pathText = it },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    textStyle = FluentTheme.typography.caption,
                    trailingIcon = {
                        IconButton(onClick = { navigate(File(pathText)) }) {
                            Icon(Icons.Regular.ArrowRight, strings.localOpenPath)
                        }
                    }
                )
                IconButton(onClick = { refreshToken++ }) {
                    Icon(Icons.Regular.ArrowClockwise, strings.commonRefresh)
                }
            }

            val localPath = directory.absoluteFile.toPath()
            PathNavigator(
                currentPath = localPath.map { it.toString() },
                rootLabel = localPath.root?.toString(),
                onPathClick = { index ->
                    val root = localPath.root
                    if (root != null) navigate(
                        if (index < 0) root.toFile() else root.resolve(localPath.subpath(0, index + 1)).toFile()
                    )
                },
                onPathInput = {},
                showPathEditor = false,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ToolbarButton(
                    icon = if (selectionMode) Icons.Regular.SelectAllOff else Icons.Regular.CheckboxChecked,
                    text = if (selectionMode) strings.commonExitMultiSelect else strings.commonMultiSelect,
                    compact = true,
                    onClick = { selectionMode = !selectionMode; if (!selectionMode) selected = emptySet() }
                )
                if (selectionMode) {
                    Text(strings.commonSelectedCount(selected.size), style = FluentTheme.typography.caption)
                    Spacer(Modifier.weight(1f))
                    ToolbarButton(
                        icon = Icons.Regular.ArrowRight,
                        text = strings.localCopyToAndroid,
                        compact = true,
                        enabled = selected.isNotEmpty(),
                        onClick = { onCopyToRemote(selected.mapNotNull(itemsByPath::get)) }
                    )
                    ToolbarButton(
                        icon = Icons.Regular.Delete,
                        text = if (LocalTrashUtils.supportsMoveToTrash()) strings.localDeleteToTrash else strings.fileDelete,
                        compact = true,
                        enabled = selected.isNotEmpty() && directoryWritable,
                        onClick = { pendingDeleteFiles = selected.mapNotNull(itemsByPath::get) }
                    )
                } else {
                    ToolbarButton(
                        icon = Icons.Regular.FolderAdd,
                        text = strings.fileNewFolder,
                        compact = true,
                        enabled = directoryWritable,
                        onClick = { showCreateFolderDialog = true }
                    )
                    ToolbarButton(
                        icon = Icons.Regular.DocumentAdd,
                        text = strings.localNewFile,
                        compact = true,
                        enabled = directoryWritable,
                        onClick = { showCreateFileDialog = true }
                    )
                    ToolbarButton(
                        icon = Icons.Regular.Apps,
                        text = if (localGridMode) strings.viewModeList else strings.viewModeGrid,
                        compact = true,
                        onClick = {
                            val next = !localGridMode
                            localGridMode = next
                            AppSettings.localGridViewMode = next
                        }
                    )
                    Box {
                        ToolbarButton(
                            icon = Icons.Regular.ArrowSort,
                            text = strings.localSort,
                            compact = true,
                            onClick = { showSortMenu = true }
                        )
                        DropdownMenu(showSortMenu, onDismissRequest = { showSortMenu = false }) {
                            SortType.entries.forEach { type ->
                                DropdownMenuItem(
                                    text = { Text(type.localizedName(strings)) },
                                    leadingIcon = {
                                        if (sortType == type) {
                                            Icon(Icons.Regular.Checkmark, contentDescription = null)
                                        }
                                    },
                                    onClick = {
                                        sortType = type
                                        showSortMenu = false
                                    }
                                )
                            }
                        }
                    }
                    ToolbarButton(
                        icon = Icons.Regular.Search,
                        text = strings.searchTitle,
                        compact = true,
                        onClick = {
                            showSearchBar = !showSearchBar
                            if (!showSearchBar) searchQuery = ""
                        }
                    )
                    if (Desktop.isDesktopSupported()) {
                        ToolbarButton(
                            icon = Icons.Regular.FolderOpen,
                            text = strings.commonOpenInExplorer,
                            compact = true,
                            onClick = { runCatching { Desktop.getDesktop().open(directory) } }
                        )
                    }
                }
            }

            if (showSearchBar) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .focusRequester(searchFocusRequester),
                    singleLine = true,
                    placeholder = { Text(strings.localSearchPlaceholder) },
                    leadingIcon = { Icon(Icons.Regular.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Regular.Dismiss, contentDescription = strings.commonClear)
                            }
                        }
                    }
                )
            }

            when {
                isLoading && localFiles.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                localFiles.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(strings.errorEmptyDirectory, color = FluentTheme.colors.text.text.secondary)
                    }
                }
                else -> {
                    fun openArchive(file: File) {
                        coroutineScope.launch {
                            val entries = withContext(Dispatchers.IO) {
                                runCatching { ArchiveUtils.listZipEntries(file) }.getOrNull()
                            }
                            if (entries != null) {
                                previewArchiveFile = file
                                previewArchiveEntries = entries
                            }
                        }
                    }

                    fun openHex(file: File) {
                        previewHexFile = file
                        previewHexPayload = null
                        previewHexError = null
                        coroutineScope.launch(Dispatchers.IO) {
                            runCatching {
                                val maxBytes = 64 * 1024
                                val buf = ByteArray(maxBytes + 1)
                                var total = 0
                                file.inputStream().use { input ->
                                    while (total < buf.size) {
                                        val read = input.read(buf, total, buf.size - total)
                                        if (read <= 0) break
                                        total += read
                                    }
                                }
                                val truncated = total > maxBytes
                                HexPreviewPayload(buf.copyOf(minOf(total, maxBytes)), truncated)
                            }.onSuccess { payload ->
                                withContext(Dispatchers.Main) { previewHexPayload = payload }
                            }.onFailure { err ->
                                withContext(Dispatchers.Main) { previewHexError = err.message ?: strings.actionFailed }
                            }
                        }
                    }

                    fun openLocalFile(file: File) {
                        onActivate()
                        when {
                            file.isDirectory -> navigate(file)
                            ApkInspector.isApkPackageFile(file) -> onInstallLocalApk(file)
                            isImageFile(file.name) -> previewImageFile = file
                            ArchiveUtils.isPreviewableArchive(file.name) -> openArchive(file)
                            SqliteReader.isSqliteFile(file.name) -> previewSqliteFile = file
                        }
                    }

                    if (localGridMode) {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 116.dp),
                            modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 64.dp)
                        ) {
                            gridItems(localFiles, key = { it.absolutePath }) { file ->
                                val item: FileItem = FileUtils.fromLocalFile(file)
                                FileGridTile(
                                    file = item,
                                    directoryKey = directory.absolutePath,
                                    selectionMode = selectionMode,
                                    isSelected = file.absolutePath in selected,
                                    fetchThumbnail = { file.takeIf { it.isFile && isImageFile(it.name) && it.length() <= 16L * 1024L * 1024L } },
                                    allowAdministrativeActions = true,
                                    allowPermissionsAndDelete = false,
                                    allowDelete = directoryWritable,
                                    allowDownload = false,
                                    onClick = {
                                        if (selectionMode) {
                                            selected = if (file.absolutePath in selected) selected - file.absolutePath else selected + file.absolutePath
                                        } else {
                                            openLocalFile(file)
                                        }
                                    },
                                    onInstallApk = { onInstallLocalApk(file) },
                                    onPreviewImage = { previewImageFile = file },
                                    onPreviewArchive = if (!file.isDirectory && ArchiveUtils.isPreviewableArchive(file.name)) {
                                        { openArchive(file) }
                                    } else null,
                                    onPreviewSqlite = if (!file.isDirectory && SqliteReader.isSqliteFile(file.name)) {
                                        { previewSqliteFile = file }
                                    } else null,
                                    onPreviewHex = if (!file.isDirectory) {
                                        { openHex(file) }
                                    } else null,
                                    onOpenWithSystem = if (!file.isDirectory && Desktop.isDesktopSupported()) {
                                        { runCatching { Desktop.getDesktop().open(file) } }
                                    } else null,
                                    onRenameFile = { pendingRenameFile = file },
                                    onDeleteFile = { pendingDeleteFiles = listOf(file) }
                                )
                            }
                        }
                    } else {
                        ScrollableList(
                            modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            contentPadding = PaddingValues(bottom = 64.dp)
                        ) {
                            items(localFiles, key = { it.absolutePath }) { file ->
                                val item: FileItem = FileUtils.fromLocalFile(file)
                                FileListItem(
                                    file = item,
                                    compact = true,
                                    allowEdit = false,
                                    allowAdministrativeActions = true,
                                    allowPermissionsAndDelete = false,
                                    allowDelete = directoryWritable,
                                    allowDownload = false,
                                    allowMove = false,
                                    showDragHandle = true,
                                    dragHandleModifier = Modifier.localFileDndSource(file),
                                    copyIcon = Icons.Regular.ArrowRight,
                                    selectionMode = selectionMode,
                                    isSelected = file.absolutePath in selected,
                                    onSelectionChange = {
                                        selected = if (file.absolutePath in selected) selected - file.absolutePath else selected + file.absolutePath
                                    },
                                    onFileClick = { openLocalFile(file) },
                                    onEditFile = {},
                                    onDeleteFile = { pendingDeleteFiles = listOf(file) },
                                    onDownloadFile = {},
                                    onChangePermissions = {},
                                    onPreviewImage = { previewImageFile = file },
                                    onPreviewArchive = if (!file.isDirectory && ArchiveUtils.isPreviewableArchive(file.name)) {
                                        { openArchive(file) }
                                    } else null,
                                    onPreviewSqlite = if (!file.isDirectory && SqliteReader.isSqliteFile(file.name)) {
                                        { previewSqliteFile = file }
                                    } else null,
                                    onPreviewHex = if (!file.isDirectory) {
                                        { openHex(file) }
                                    } else null,
                                    onOpenWithSystem = if (!file.isDirectory && Desktop.isDesktopSupported()) {
                                        { runCatching { Desktop.getDesktop().open(file) } }
                                    } else null,
                                    onRenameFile = { pendingRenameFile = file },
                                    onInstallApk = { onInstallLocalApk(file) },
                                    onCopyFile = { onCopyToRemote(listOf(file)) },
                                    onMoveFile = {},
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    CreateDirectoryDialog(
        visible = showCreateFolderDialog,
        onDismiss = { showCreateFolderDialog = false },
        onConfirm = { name ->
            showCreateFolderDialog = false
            runCatching {
                File(directory, name).mkdirs()
                refreshToken++
            }
        }
    )

    pendingRenameFile?.let { target ->
        RenameDialog(
            visible = true,
            file = FileUtils.fromLocalFile(target),
            onDismiss = { pendingRenameFile = null },
            onConfirm = { newName ->
                pendingRenameFile = null
                runCatching {
                    target.renameTo(File(target.parentFile, newName))
                    refreshToken++
                }
            }
        )
    }

    if (pendingDeleteFiles.isNotEmpty()) {
        val targets = pendingDeleteFiles
        val toTrash = remember(targets) { LocalTrashUtils.supportsMoveToTrash() }
        val message = if (targets.size == 1) {
            val name = targets.single().name
            if (toTrash) strings.localDeleteTrashConfirm(name) else strings.localDeletePermanentConfirm(name)
        } else {
            strings.localDeleteBatchConfirm(targets.size, toTrash)
        }
        AlertDialog(
            onDismissRequest = { pendingDeleteFiles = emptyList() },
            title = { Text(strings.localDeleteTitle) },
            text = { Text(message) },
            confirmButton = {
                Button(
                    onClick = {
                        pendingDeleteFiles = emptyList()
                        coroutineScope.launch(Dispatchers.IO) {
                            targets.forEach { file ->
                                runCatching { LocalTrashUtils.deleteSafely(file) }
                            }
                            withContext(Dispatchers.Main) {
                                selected = selected - targets.map { it.absolutePath }.toSet()
                                if (selectionMode && selected.isEmpty()) selectionMode = false
                                refreshToken++
                            }
                        }
                    }
                ) {
                    Text(if (toTrash) strings.localDeleteToTrash else strings.localDeletePermanently)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteFiles = emptyList() }) {
                    Text(strings.fileCancel)
                }
            }
        )
    }

    previewSqliteFile?.let { db ->
        SqlitePreviewDialog(
            visible = true,
            dbName = db.name,
            dbFile = db,
            isLoading = false,
            error = null,
            onDismiss = { previewSqliteFile = null }
        )
    }

    CreateFileDialog(
        visible = showCreateFileDialog,
        onDismiss = { showCreateFileDialog = false },
        onConfirm = { name, content ->
            showCreateFileDialog = false
            coroutineScope.launch(Dispatchers.IO) {
                runCatching {
                    val target = File(directory, name)
                    if (!target.exists()) {
                        target.writeText(content)
                    }
                }
                withContext(Dispatchers.Main) { refreshToken++ }
            }
        }
    )

    previewImageFile?.let { img ->
        ImagePreviewDialog(
            visible = true,
            imageFile = img,
            fileName = img.name,
            fileSize = model.formatBytes(img.length()),
            isLoading = false,
            onDismiss = { previewImageFile = null },
            onExport = { destPath ->
                coroutineScope.launch(Dispatchers.IO) {
                    runCatching { img.copyTo(File(destPath), overwrite = true) }
                    withContext(Dispatchers.Main) { refreshToken++ }
                }
            }
        )
    }

    previewArchiveFile?.let { archive ->
        ArchivePreviewDialog(
            visible = true,
            archiveName = archive.name,
            entries = previewArchiveEntries,
            isLoading = false,
            onDismiss = {
                previewArchiveFile = null
                previewArchiveEntries = emptyList()
            },
            onExtractEntry = { entryName ->
                coroutineScope.launch(Dispatchers.IO) {
                    runCatching { ArchiveUtils.extractEntry(archive, entryName, AppSettings.getExportDirectory()) }
                    withContext(Dispatchers.Main) { refreshToken++ }
                }
            }
        )
    }

    previewHexFile?.let { hexFile ->
        HexPreviewDialog(
            visible = true,
            fileName = hexFile.name,
            payload = previewHexPayload,
            isLoading = previewHexPayload == null && previewHexError == null,
            error = previewHexError,
            onDismiss = {
                previewHexFile = null
                previewHexPayload = null
                previewHexError = null
            }
        )
    }
}

private fun initialLocalDirectory(): File {
    val saved = AppSettings.lastLocalDir.trim()
    if (saved.isNotEmpty()) {
        val candidate = File(saved)
        if (candidate.isDirectory) return candidate
    }
    return File(System.getProperty("user.home")).takeIf { it.isDirectory }
        ?: File.listRoots().firstOrNull()
        ?: File(".").absoluteFile
}
