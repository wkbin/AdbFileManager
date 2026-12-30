package view.components

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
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
import model.LocalFileEntry
import model.SortType
import model.StringsManager
import model.encodeTextLosslessly
import model.isLikelyWritableLocalDirectory
import model.listLocalDirectoryEntries
import model.normalizeDetectedTextEncoding
import org.mozilla.universalchardet.UniversalDetector
import utils.ApkInspector
import utils.ArchiveEntryInfo
import utils.ArchiveUtils
import utils.LocalTrashUtils
import utils.SqliteReader
import view.components.dnd.adbDndTarget
import model.RemoteFileTransfer
import view.components.dnd.localFileDndSource
import view.components.toast.ToastModel
import view.components.toast.ToastUI
import view.components.toast.ToastUIState
import view.fluent.AlertDialog
import view.fluent.Button
import view.fluent.CircularProgressIndicator
import view.fluent.DropdownMenu
import view.fluent.DropdownMenuItem
import view.fluent.HorizontalDivider
import view.fluent.IconButton
import view.fluent.OutlinedTextField
import view.fluent.ScrollableList
import view.fluent.Surface
import view.fluent.TextButton
import java.awt.Desktop
import java.io.File
import java.nio.charset.Charset
import java.nio.file.Files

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
    var editingPathInline by remember { mutableStateOf(false) }
    var showRoots by remember { mutableStateOf(false) }
    var showQuickFolders by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showSearchBar by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var sortType by remember { mutableStateOf(AppSettings.defaultSortType) }
    var selectionMode by remember { mutableStateOf(false) }
    var selected by remember(directory) { mutableStateOf(emptySet<String>()) }
    var focusedPath by remember(directory) { mutableStateOf<String?>(null) }
    var selectionAnchorPath by remember(directory) { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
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
    var editorFile by remember { mutableStateOf<File?>(null) }
    var editorContent by remember { mutableStateOf<String?>(null) }
    var editorEncoding by remember { mutableStateOf("UTF-8") }
    var editorReadOnly by remember { mutableStateOf(false) }
    var pendingLargeEditorFile by remember { mutableStateOf<File?>(null) }
    var localEntries by remember { mutableStateOf<List<LocalFileEntry>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    val toastState = remember { ToastUIState() }
    val paneFocusRequester = remember { FocusRequester() }
    val searchFocusRequester = remember { FocusRequester() }
    val pathEditorFocusRequester = remember { FocusRequester() }
    val coroutineScope = rememberCoroutineScope()

    fun showToast(message: String, isError: Boolean = false) {
        coroutineScope.launch {
            toastState.show(
                ToastModel(
                    message = message,
                    type = if (isError) ToastModel.Type.Error else ToastModel.Type.Success
                )
            )
        }
    }

    fun openLocalTextEditor(file: File, truncateBytes: Int? = null, requestedEncoding: String? = null) {
        coroutineScope.launch(Dispatchers.IO) {
            runCatching {
                val rawBytes = if (truncateBytes != null) {
                    val buf = ByteArray(truncateBytes)
                    var total = 0
                    file.inputStream().use { input ->
                        while (total < buf.size) {
                            val read = input.read(buf, total, buf.size - total)
                            if (read <= 0) break
                            total += read
                        }
                    }
                    buf.copyOf(total)
                } else {
                    file.readBytes()
                }
                val encoding = requestedEncoding ?: run {
                    val detector = UniversalDetector(null)
                    detector.handleData(rawBytes, 0, minOf(rawBytes.size, 65536))
                    detector.dataEnd()
                    normalizeDetectedTextEncoding(detector.detectedCharset)
                }
                val decoded = String(rawBytes, Charset.forName(encoding))
                Triple(encoding, decoded, truncateBytes != null || !file.canWrite())
            }.onSuccess { (enc, text, readOnlyFlag) ->
                withContext(Dispatchers.Main) {
                    editorFile = file
                    editorEncoding = enc
                    editorContent = text
                    editorReadOnly = readOnlyFlag
                }
            }.onFailure { err ->
                withContext(Dispatchers.Main) {
                    showToast(err.message ?: strings.actionFailed, isError = true)
                }
            }
        }
    }

    LaunchedEffect(settingsVersion) {
        sortType = AppSettings.defaultSortType
    }

    LaunchedEffect(directory, refreshToken, refreshVersion, settingsVersion, sortType, searchQuery) {
        isLoading = true
        val showHidden = AppSettings.showHiddenFiles
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                listLocalDirectoryEntries(directory, showHidden, sortType, searchQuery)
            }.getOrDefault(emptyList())
        }
        localEntries = loaded
        isLoading = false
    }

    val itemsByPath = remember(localEntries) { localEntries.associate { it.file.absolutePath to it.file } }
    val directoryWritable = remember(directory, refreshToken, refreshVersion) {
        isLikelyWritableLocalDirectory(directory)
    }

    fun activateAndFocusPane() {
        onActivate()
        runCatching { paneFocusRequester.requestFocus() }
    }

    fun handleLocalModifierClick(path: String, ctrlOrMeta: Boolean, shift: Boolean) {
        activateAndFocusPane()
        focusedPath = path
        if (shift && localEntries.isNotEmpty()) {
            val anchor = selectionAnchorPath ?: path.also { selectionAnchorPath = it }
            val anchorIdx = localEntries.indexOfFirst { it.file.absolutePath == anchor }.takeIf { it >= 0 } ?: 0
            val targetIdx = localEntries.indexOfFirst { it.file.absolutePath == path }.takeIf { it >= 0 } ?: anchorIdx
            val rangeSet = localEntries
                .subList(minOf(anchorIdx, targetIdx), maxOf(anchorIdx, targetIdx) + 1)
                .map { it.file.absolutePath }
                .toSet()
            selected = selected + rangeSet
            selectionMode = selected.isNotEmpty()
        } else if (ctrlOrMeta) {
            selectionAnchorPath = path
            selected = if (path in selected) selected - path else selected + path
            selectionMode = selected.isNotEmpty()
        }
    }

    fun openArchive(file: File) {
        coroutineScope.launch {
            val entries = withContext(Dispatchers.IO) {
                runCatching { ArchiveUtils.listZipEntries(file) }
            }
            entries.onSuccess {
                previewArchiveFile = file
                previewArchiveEntries = it
            }.onFailure { err ->
                showToast("${strings.archiveReadFailed}: ${err.message.orEmpty()}", isError = true)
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

    fun requestEditLocalFile(file: File) {
        if (file.length() > LOCAL_LARGE_EDITOR_THRESHOLD_BYTES) {
            pendingLargeEditorFile = file
        } else {
            openLocalTextEditor(file)
        }
    }

    fun navigate(target: File, showInvalidFeedback: Boolean = false) {
        if (!target.isDirectory) {
            if (showInvalidFeedback) {
                showToast(strings.pathInvalid(target.path), isError = true)
            }
            return
        }
        val resolved = target.absoluteFile
        directory = resolved
        AppSettings.lastLocalDir = resolved.absolutePath
        selected = emptySet()
        onPathChanged(directory)
        onActivate()
    }

    fun openLocalFile(file: File) {
        onActivate()
        when {
            file.isDirectory -> navigate(file)
            ApkInspector.isApkPackageFile(file) -> onInstallLocalApk(file)
            isImageFile(file.name) -> previewImageFile = file
            ArchiveUtils.isPreviewableArchive(file.name) -> openArchive(file)
            SqliteReader.isSqliteFile(file.name) -> previewSqliteFile = file
            isEditableFile(file.name) -> requestEditLocalFile(file)
            Desktop.isDesktopSupported() -> {
                coroutineScope.launch(Dispatchers.IO) {
                    runCatching { Desktop.getDesktop().open(file) }.onFailure { err ->
                        withContext(Dispatchers.Main) {
                            showToast(err.message ?: strings.actionFailed, isError = true)
                        }
                    }
                }
            }
        }
    }

    LaunchedEffect(focusedPath, localEntries, localGridMode) {
        val target = focusedPath ?: return@LaunchedEffect
        val targetIdx = localEntries.indexOfFirst { it.file.absolutePath == target }
        if (targetIdx < 0) return@LaunchedEffect
        if (localGridMode) {
            val visible = gridState.layoutInfo.visibleItemsInfo.any { it.index == targetIdx }
            if (!visible) gridState.animateScrollToItem(targetIdx)
        } else {
            val visible = listState.layoutInfo.visibleItemsInfo.any { it.index == targetIdx }
            if (!visible) listState.animateScrollToItem(targetIdx)
        }
    }

    LaunchedEffect(Unit) { onPathChanged(directory) }
    LaunchedEffect(showSearchBar) {
        if (showSearchBar) {
            runCatching { searchFocusRequester.requestFocus() }
        }
    }
    LaunchedEffect(editingPathInline) {
        if (editingPathInline) {
            pathText = directory.absolutePath
            runCatching { pathEditorFocusRequester.requestFocus() }
        }
    }

    Surface(
        modifier = modifier
            .focusRequester(paneFocusRequester)
            .focusable()
            .onKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) return@onKeyEvent false
                when {
                    keyEvent.key == Key.DirectionDown || keyEvent.key == Key.DirectionUp -> {
                        if (localEntries.isEmpty()) return@onKeyEvent false
                        val curIdx = localEntries.indexOfFirst { it.file.absolutePath == focusedPath }
                        val nextIdx = if (keyEvent.key == Key.DirectionDown) {
                            if (curIdx < 0) 0 else (curIdx + 1).coerceAtMost(localEntries.lastIndex)
                        } else {
                            if (curIdx < 0) localEntries.lastIndex else (curIdx - 1).coerceAtLeast(0)
                        }
                        val nextPath = localEntries[nextIdx].file.absolutePath
                        focusedPath = nextPath
                        if (keyEvent.isShiftPressed) {
                            val anchor = selectionAnchorPath
                                ?: localEntries[curIdx.coerceAtLeast(0)].file.absolutePath.also { selectionAnchorPath = it }
                            val anchorIdx = localEntries.indexOfFirst { it.file.absolutePath == anchor }.takeIf { it >= 0 } ?: nextIdx
                            val rangeSet = localEntries
                                .subList(minOf(anchorIdx, nextIdx), maxOf(anchorIdx, nextIdx) + 1)
                                .map { it.file.absolutePath }
                                .toSet()
                            selected = selected + rangeSet
                            selectionMode = selected.isNotEmpty()
                        } else {
                            selectionAnchorPath = nextPath
                        }
                        true
                    }
                    keyEvent.key == Key.Enter || keyEvent.key == Key.NumPadEnter -> {
                        val target = focusedPath?.let(itemsByPath::get)
                        if (target != null) {
                            openLocalFile(target)
                            true
                        } else false
                    }
                    keyEvent.key == Key.F2 -> {
                        val targetPath = focusedPath ?: selected.singleOrNull()
                        val target = targetPath?.let(itemsByPath::get)
                        if (target != null && directoryWritable) {
                            pendingRenameFile = target
                            true
                        } else false
                    }
                    keyEvent.key == Key.Spacebar -> {
                        val targetPath = focusedPath
                        if (targetPath != null && itemsByPath.containsKey(targetPath)) {
                            selected = if (targetPath in selected) selected - targetPath else selected + targetPath
                            selectionMode = selected.isNotEmpty()
                            true
                        } else false
                    }
                    keyEvent.key == Key.F5 || (keyEvent.isCtrlPressed && keyEvent.key == Key.R) -> {
                        refreshToken++
                        true
                    }
                    keyEvent.isCtrlPressed && keyEvent.key == Key.L -> {
                        editingPathInline = true
                        true
                    }
                    keyEvent.isCtrlPressed && keyEvent.key == Key.F -> {
                        showSearchBar = !showSearchBar
                        if (!showSearchBar) searchQuery = ""
                        true
                    }
                    keyEvent.isCtrlPressed && keyEvent.key == Key.A -> {
                        if (!selectionMode) selectionMode = true
                        selected = localEntries.map { it.file.absolutePath }.toSet()
                        true
                    }
                    keyEvent.key == Key.Backspace || (keyEvent.isAltPressed && keyEvent.key == Key.DirectionLeft) -> {
                        directory.parentFile?.let(::navigate)
                        true
                    }
                    keyEvent.key == Key.Delete && directoryWritable -> {
                        when {
                            selected.isNotEmpty() -> {
                                pendingDeleteFiles = selected.mapNotNull(itemsByPath::get)
                                true
                            }
                            focusedPath != null && itemsByPath.containsKey(focusedPath) -> {
                                pendingDeleteFiles = listOfNotNull(itemsByPath[focusedPath])
                                true
                            }
                            else -> false
                        }
                    }
                    keyEvent.key == Key.Escape -> {
                        when {
                            editingPathInline -> {
                                editingPathInline = false
                                pathText = directory.absolutePath
                                true
                            }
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
                    TooltipIconButton(
                        tooltip = strings.localPaneCollapse,
                        onClick = { onCollapsedChange(true) },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(Icons.Regular.ChevronLeft, strings.localPaneCollapse)
                    }
                }
            }

            // 与右侧设备栏保持完全一致的单行路径导航栏高度，支持面包屑与行内路径编辑一键切换
            val localPath = directory.absoluteFile.toPath()
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TooltipIconButton(
                    tooltip = strings.navBack,
                    onClick = { directory.parentFile?.let { navigate(it) } },
                    enabled = directory.parentFile != null,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(Icons.Regular.ArrowLeft, strings.navBack, modifier = Modifier.size(16.dp))
                }
                Box {
                    TooltipIconButton(
                        tooltip = strings.localDisks,
                        onClick = { showRoots = true },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Regular.Storage, strings.localDisks, modifier = Modifier.size(16.dp))
                    }
                    DropdownMenu(showRoots, onDismissRequest = { showRoots = false }) {
                        File.listRoots().forEach { root ->
                            DropdownMenuItem(
                                text = { Text(root.absolutePath) },
                                onClick = { showRoots = false; editingPathInline = false; navigate(root) }
                            )
                        }
                    }
                }
                Box {
                    TooltipIconButton(
                        tooltip = strings.localQuickFolders,
                        onClick = { showQuickFolders = true },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Regular.Bookmark, strings.localQuickFolders, modifier = Modifier.size(16.dp))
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
                                onClick = { showQuickFolders = false; editingPathInline = false; navigate(folder) }
                            )
                        }
                    }
                }

                if (editingPathInline) {
                    OutlinedTextField(
                        value = pathText,
                        onValueChange = { pathText = it },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(pathEditorFocusRequester)
                            .onPreviewKeyEvent { keyEvent ->
                                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (keyEvent.key) {
                                    Key.Enter, Key.NumPadEnter -> {
                                        val target = File(pathText.trim())
                                        if (target.isDirectory) editingPathInline = false
                                        navigate(target, showInvalidFeedback = true)
                                        true
                                    }
                                    Key.Escape -> {
                                        editingPathInline = false
                                        pathText = directory.absolutePath
                                        true
                                    }
                                    else -> false
                                }
                            },
                        textStyle = FluentTheme.typography.caption,
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {
                                        val target = File(pathText.trim())
                                        if (target.isDirectory) editingPathInline = false
                                        navigate(target, showInvalidFeedback = true)
                                    },
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(Icons.Regular.ArrowRight, strings.localOpenPath, modifier = Modifier.size(14.dp))
                                }
                                IconButton(
                                    onClick = {
                                        editingPathInline = false
                                        pathText = directory.absolutePath
                                    },
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(Icons.Regular.Dismiss, strings.fileCancel, modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                    )
                } else {
                    PathNavigator(
                        currentPath = localPath.map { it.toString() },
                        rootLabel = localPath.root?.toString()?.trimEnd('\\', '/')?.ifEmpty { "/" },
                        onPathClick = { index ->
                            val root = localPath.root
                            if (root != null) navigate(
                                if (index < 0) root.toFile() else root.resolve(localPath.subpath(0, index + 1)).toFile()
                            )
                        },
                        onPathInput = { input ->
                            navigate(File(input.trim()), showInvalidFeedback = true)
                        },
                        showPathEditor = true,
                        onEditClick = { editingPathInline = true },
                        modifier = Modifier.weight(1f)
                    )
                }

                TooltipIconButton(
                    tooltip = strings.commonRefresh,
                    onClick = { refreshToken++ },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(Icons.Regular.ArrowClockwise, strings.commonRefresh, modifier = Modifier.size(16.dp))
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 8.dp),
                thickness = 1.dp,
                color = FluentTheme.colors.stroke.divider.default
            )

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val minWidth = maxWidth
                Row(
                    modifier = Modifier
                        .widthIn(min = minWidth)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 6.dp),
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
            }

            if (showSearchBar) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .focusRequester(searchFocusRequester)
                        .onPreviewKeyEvent { keyEvent ->
                            if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (keyEvent.key) {
                                Key.Escape -> {
                                    showSearchBar = false
                                    searchQuery = ""
                                    activateAndFocusPane()
                                    true
                                }
                                Key.DirectionDown -> {
                                    if (localEntries.isNotEmpty()) {
                                        focusedPath = localEntries.first().file.absolutePath
                                        selectionAnchorPath = focusedPath
                                        activateAndFocusPane()
                                    }
                                    true
                                }
                                else -> false
                            }
                        },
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

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                isLoading && localEntries.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                localEntries.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(strings.errorEmptyDirectory, color = FluentTheme.colors.text.text.secondary)
                    }
                }
                else -> {
                    if (localGridMode) {
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Adaptive(minSize = 116.dp),
                            modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)
                        ) {
                            gridItems(localEntries, key = { it.file.absolutePath }) { entry ->
                                val file = entry.file
                                val item = entry.item
                                FileGridTile(
                                    file = item,
                                    directoryKey = directory.absolutePath,
                                    selectionMode = selectionMode,
                                    isSelected = file.absolutePath in selected,
                                    isFocused = file.absolutePath == focusedPath,
                                    onFocusItem = {
                                        activateAndFocusPane()
                                        focusedPath = file.absolutePath
                                        selectionAnchorPath = file.absolutePath
                                    },
                                    onModifierClick = { ctrlOrMeta, shift ->
                                        handleLocalModifierClick(file.absolutePath, ctrlOrMeta, shift)
                                    },
                                    initialThumbnail = {
                                        if (file.isFile && isImageFile(file.name)) {
                                            utils.ThumbnailCacheManager.peekMemoryBitmap(file)
                                        } else null
                                    },
                                    fetchThumbnail = { file.takeIf { it.isFile && isImageFile(it.name) && it.length() <= 16L * 1024L * 1024L } },
                                    dragModifier = Modifier.localFileDndSource(file),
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
                                    onEditFile = if (!file.isDirectory && isEditableFile(file.name)) {
                                        { requestEditLocalFile(file) }
                                    } else null,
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
                            state = listState,
                            modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp)
                        ) {
                            items(localEntries, key = { it.file.absolutePath }) { entry ->
                                val file = entry.file
                                val item = entry.item
                                val canEdit = !file.isDirectory && isEditableFile(file.name)
                                FileListItem(
                                    file = item,
                                    compact = true,
                                    allowEdit = canEdit,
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
                                    isFocused = file.absolutePath == focusedPath,
                                    onFocusItem = {
                                        activateAndFocusPane()
                                        focusedPath = file.absolutePath
                                        selectionAnchorPath = file.absolutePath
                                    },
                                    onModifierClick = { ctrlOrMeta, shift ->
                                        handleLocalModifierClick(file.absolutePath, ctrlOrMeta, shift)
                                    },
                                    onSelectionChange = {
                                        selected = if (file.absolutePath in selected) selected - file.absolutePath else selected + file.absolutePath
                                    },
                                    onFileClick = { openLocalFile(file) },
                                    onEditFile = { if (canEdit) requestEditLocalFile(file) },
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
            ToastUI(
                hostState = toastState,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
            PaneStatusBar(
                items = remember(localEntries) { localEntries.map { it.item } },
                selectedNames = remember(selected, localEntries) {
                    if (selected.isEmpty()) emptySet()
                    else localEntries.asSequence()
                        .filter { it.file.absolutePath in selected }
                        .map { it.item.fileName }
                        .toSet()
                }
            )
        }
    }

    CreateDirectoryDialog(
        visible = showCreateFolderDialog,
        onDismiss = { showCreateFolderDialog = false },
        onConfirm = { name ->
            showCreateFolderDialog = false
            coroutineScope.launch(Dispatchers.IO) {
                val target = File(directory, name)
                val result = runCatching {
                    check(!target.exists()) { strings.localItemAlreadyExists(name) }
                    Files.createDirectories(target.toPath())
                }
                withContext(Dispatchers.Main) {
                    result.onSuccess {
                        refreshToken++
                        showToast(strings.folderCreatedSuccess)
                    }.onFailure { err ->
                        showToast(strings.folderCreatedFailed(err.message.orEmpty()), isError = true)
                    }
                }
            }
        }
    )

    pendingRenameFile?.let { target ->
        RenameDialog(
            visible = true,
            file = localEntries.firstOrNull { it.file == target }?.item ?: FileUtils.fromLocalFile(target),
            onDismiss = { pendingRenameFile = null },
            onConfirm = { newName ->
                pendingRenameFile = null
                coroutineScope.launch(Dispatchers.IO) {
                    val dest = File(target.parentFile, newName)
                    val result = runCatching {
                        val sameCaseInsensitive = target.absolutePath.equals(dest.absolutePath, ignoreCase = true)
                        if (dest.exists() && !sameCaseInsensitive) {
                            error(strings.localItemAlreadyExists(newName))
                        }
                        Files.move(target.toPath(), dest.toPath())
                    }
                    withContext(Dispatchers.Main) {
                        result.onSuccess {
                            refreshToken++
                            showToast(strings.renameSuccess)
                        }.onFailure { err ->
                            showToast(strings.renameFailed(err.message ?: strings.actionFailed), isError = true)
                        }
                    }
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
                            val failures = mutableListOf<String>()
                            targets.forEach { file ->
                                runCatching {
                                    LocalTrashUtils.deleteSafely(file)
                                }.onFailure {
                                    failures += file.name
                                }
                            }
                            withContext(Dispatchers.Main) {
                                val failedNames = failures.toSet()
                                val deletedPaths = targets.filterNot { it.name in failedNames }.map { it.absolutePath }.toSet()
                                selected = selected - deletedPaths
                                if (selectionMode && selected.isEmpty()) selectionMode = false
                                refreshToken++
                                if (failures.isEmpty()) {
                                    showToast(if (toTrash) strings.localTrashMoved else strings.fileDeleteSuccess)
                                } else {
                                    showToast(strings.fileDeleteFailed(failures.joinToString()), isError = true)
                                }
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
            onExportSuccess = { refreshToken++ },
            onDismiss = { previewSqliteFile = null }
        )
    }

    CreateFileDialog(
        visible = showCreateFileDialog,
        onDismiss = { showCreateFileDialog = false },
        onConfirm = { name, content ->
            showCreateFileDialog = false
            coroutineScope.launch(Dispatchers.IO) {
                val target = File(directory, name)
                val result = runCatching {
                    check(!target.exists()) { strings.localItemAlreadyExists(name) }
                    target.writeText(content)
                }
                withContext(Dispatchers.Main) {
                    result.onSuccess {
                        refreshToken++
                        showToast(strings.fileCreatedSuccess)
                    }.onFailure { err ->
                        showToast(strings.fileCreatedFailed(err.message.orEmpty()), isError = true)
                    }
                }
            }
        }
    )

    pendingLargeEditorFile?.let { largeFile ->
        AlertDialog(
            onDismissRequest = { pendingLargeEditorFile = null },
            title = { Text(strings.editorLargeFileTitle) },
            text = { Text(strings.editorLargeFileMessage(model.formatBytes(largeFile.length()))) },
            confirmButton = {
                Button(onClick = {
                    pendingLargeEditorFile = null
                    openLocalTextEditor(largeFile, truncateBytes = LOCAL_TRUNCATED_PREVIEW_BYTES)
                }) {
                    Text(strings.editorOpenTruncated)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingLargeEditorFile = null }) {
                    Text(strings.fileCancel)
                }
            }
        )
    }

    val activeEditorFile = editorFile
    val activeEditorContent = editorContent
    if (activeEditorFile != null && activeEditorContent != null) {
        CodeEditorDialog(
            visible = true,
            fileName = activeEditorFile.name,
            initialContent = activeEditorContent,
            fileEncoding = editorEncoding,
            readOnly = editorReadOnly,
            onDismiss = {
                editorFile = null
                editorContent = null
                editorReadOnly = false
            },
            onEncodingChange = { nextEnc ->
                if (!Charset.isSupported(nextEnc)) {
                    showToast(strings.editorUnsupportedEncoding(nextEnc), isError = true)
                } else {
                    openLocalTextEditor(
                        activeEditorFile,
                        truncateBytes = if (editorReadOnly && activeEditorFile.length() > LOCAL_LARGE_EDITOR_THRESHOLD_BYTES) {
                            LOCAL_TRUNCATED_PREVIEW_BYTES
                        } else null,
                        requestedEncoding = nextEnc
                    )
                }
            },
            onSave = { newContent ->
                val originalEnc = editorEncoding
                coroutineScope.launch(Dispatchers.IO) {
                    val result = runCatching {
                        val encoded = encodeTextLosslessly(newContent, originalEnc)
                        activeEditorFile.writeBytes(encoded.bytes)
                        encoded
                    }
                    withContext(Dispatchers.Main) {
                        result.onSuccess { encoded ->
                            editorContent = newContent
                            editorEncoding = encoded.encoding
                            refreshToken++
                            val msg = if (encoded.upgradedToUtf8) {
                                strings.editorSavedAsUtf8(originalEnc)
                            } else {
                                strings.fileSaveSuccess
                            }
                            showToast(msg)
                        }.onFailure { err ->
                            showToast(strings.fileSaveFailed(err.message.orEmpty()), isError = true)
                        }
                    }
                }
            }
        )
    }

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
                    val result = runCatching { ArchiveUtils.extractEntry(archive, entryName, AppSettings.getExportDirectory()) }
                    withContext(Dispatchers.Main) {
                        result.onSuccess { extracted ->
                            refreshToken++
                            showToast("${strings.archiveExtracted}: ${extracted.name}")
                        }.onFailure { err ->
                            showToast("${strings.archiveExtractFailed}: ${err.message.orEmpty()}", isError = true)
                        }
                    }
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

private const val LOCAL_LARGE_EDITOR_THRESHOLD_BYTES = 2L * 1024L * 1024L
private const val LOCAL_TRUNCATED_PREVIEW_BYTES = 512 * 1024
