package view.components

import io.github.composefluent.icons.Icons
import io.github.composefluent.icons.regular.Dismiss
import io.github.composefluent.icons.regular.Document
import io.github.composefluent.icons.regular.Filter
import io.github.composefluent.icons.regular.Folder
import io.github.composefluent.icons.regular.Search

import io.github.composefluent.FluentTheme
import io.github.composefluent.component.Text
import io.github.composefluent.component.Icon
import view.fluent.*

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import model.FileItem
import model.StringsManager
import utils.ArchiveUtils
import utils.SqliteReader
import view.intent.FileManagerIntent
import viewmodel.FileManagerViewModel

private enum class SearchScope { CurrentDir, Recursive }
private enum class SearchFilter { All, DirectoriesOnly, FilesOnly }

@Composable
fun SearchDialog(
    visible: Boolean,
    onDismiss: () -> Unit,
    allFiles: List<FileItem>,
    viewModel: FileManagerViewModel
) {
    if (!visible) return

    val state by viewModel.state.collectAsState()
    var searchQuery by remember { mutableStateOf("") }
    var searchScope by remember { mutableStateOf(SearchScope.CurrentDir) }
    var filterType by remember { mutableStateOf(SearchFilter.All) }
    val focusRequester = remember { FocusRequester() }
    val strings by StringsManager.strings.collectAsState()

    // Local files filtered in current directory
    val localFilteredFiles = remember(searchQuery, allFiles, filterType) {
        if (searchQuery.isBlank()) {
            emptyList()
        } else {
            allFiles.filter { file ->
                val matchesQuery = file.fileName.contains(searchQuery, ignoreCase = true)
                val matchesFilter = when (filterType) {
                    SearchFilter.All -> true
                    SearchFilter.DirectoriesOnly -> file.isDir
                    SearchFilter.FilesOnly -> !file.isDir
                }
                matchesQuery && matchesFilter
            }
        }
    }

    // Recursive search results filtered
    val recursiveFilteredFiles = remember(state.recursiveSearchResults, filterType) {
        state.recursiveSearchResults.filter { file ->
            when (filterType) {
                SearchFilter.All -> true
                SearchFilter.DirectoriesOnly -> file.isDir
                SearchFilter.FilesOnly -> !file.isDir
            }
        }
    }

    // Trigger recursive search with debounce
    LaunchedEffect(searchQuery, searchScope) {
        if (searchScope == SearchScope.Recursive && searchQuery.isNotBlank()) {
            delay(400)
            viewModel.dispatch(FileManagerIntent.SearchRecursive(searchQuery))
        }
    }

    LaunchedEffect(visible) {
        if (visible) {
            delay(100)
            focusRequester.requestFocus()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        DialogSurface(
            modifier = Modifier
                .padding(horizontal = 16.dp).widthIn(max = 960.dp).fillMaxWidth()
                .heightIn(max = 760.dp).fillMaxHeight(0.9f),
            shape = FluentTheme.shapes.overlay
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
            ) {
                // Title & Close
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = strings.searchTitle,
                            style = FluentTheme.typography.subtitle,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Regular.Dismiss, contentDescription = strings.appClose)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Search Input Field
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                    placeholder = {
                        Text(
                            if (searchScope == SearchScope.Recursive)
                                strings.searchRecursivePlaceholder
                            else
                                strings.searchPlaceholder
                        )
                    },
                    leadingIcon = { Icon(Icons.Regular.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Regular.Dismiss, contentDescription = strings.commonClear)
                            }
                        }
                    },
                    singleLine = true
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Search Scope & Filter Controls
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Scope toggle
                    FilterChip(
                        selected = searchScope == SearchScope.CurrentDir,
                        onClick = { searchScope = SearchScope.CurrentDir },
                        label = { Text(strings.searchScopeCurrent) }
                    )
                    FilterChip(
                        selected = searchScope == SearchScope.Recursive,
                        onClick = {
                            searchScope = SearchScope.Recursive
                            if (searchQuery.isNotBlank()) {
                                viewModel.dispatch(FileManagerIntent.SearchRecursive(searchQuery))
                            }
                        },
                        label = { Text(strings.searchScopeRecursive) }
                    )

                    Spacer(Modifier.width(8.dp))
                    VerticalDivider(modifier = Modifier.height(24.dp))
                    Spacer(Modifier.width(8.dp))

                    Icon(
                        imageVector = Icons.Regular.Filter,
                        contentDescription = null,
                        tint = FluentTheme.colors.text.text.secondary,
                        modifier = Modifier.size(16.dp)
                    )

                    SearchFilter.entries.forEach { filter ->
                        FilterChip(
                            selected = filterType == filter,
                            onClick = { filterType = filter },
                            label = {
                                Text(
                                    text = when (filter) {
                                        SearchFilter.All -> strings.searchFilterAll
                                        SearchFilter.DirectoriesOnly -> strings.fileDirectory
                                        SearchFilter.FilesOnly -> strings.fileName
                                    },
                                    style = FluentTheme.typography.caption
                                )
                            }
                        )
                    }

                    Spacer(Modifier.weight(1f))

                    val resultCount = if (searchScope == SearchScope.Recursive)
                        recursiveFilteredFiles.size
                    else
                        localFilteredFiles.size

                    if (searchQuery.isNotBlank()) {
                        Text(
                            text = strings.searchResultCount(resultCount),
                            style = FluentTheme.typography.caption,
                            color = FluentTheme.colors.text.text.secondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Results view
                when {
                    searchScope == SearchScope.Recursive && state.isRecursiveSearching -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator()
                                Spacer(Modifier.height(12.dp))
                                Text(strings.searchRecursiveRunning, style = FluentTheme.typography.body)
                            }
                        }
                    }

                    searchQuery.isBlank() -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = strings.searchEmptyPrompt,
                                style = FluentTheme.typography.body,
                                color = FluentTheme.colors.text.text.secondary
                            )
                        }
                    }

                    searchScope == SearchScope.Recursive -> {
                        if (recursiveFilteredFiles.isEmpty()) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = strings.searchNoMatches,
                                    style = FluentTheme.typography.body,
                                    color = FluentTheme.colors.text.text.secondary
                                )
                            }
                        } else {
                            ScrollableList(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                contentPadding = PaddingValues(vertical = 4.dp)
                            ) {
                                items(recursiveFilteredFiles, key = { it.fileName }) { file ->
                                    val fileNameOnly = file.fileName.substringAfterLast('/')
                                    val parentPath = if (file.fileName.contains('/'))
                                        file.fileName.substringBeforeLast('/')
                                    else
                                        ""

                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                viewModel.dispatch(FileManagerIntent.NavigateToFileLocation(file.fileName))
                                            },
                                        colors = CardDefaults.cardColors(
                                            containerColor = FluentTheme.colors.subtleFill.secondary
                                        ),
                                        shape = FluentTheme.shapes.overlay
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = if (file.isDir) Icons.Regular.Folder else Icons.Regular.Document,
                                                contentDescription = null,
                                                tint = if (file.isDir) FluentTheme.colors.text.accent.primary else FluentTheme.colors.text.accent.secondary,
                                                modifier = Modifier.size(24.dp)
                                            )
                                            Spacer(Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = fileNameOnly,
                                                    style = FluentTheme.typography.bodyStrong,
                                                    fontWeight = FontWeight.Medium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (parentPath.isNotEmpty()) {
                                                    Text(
                                                        text = parentPath,
                                                        style = FluentTheme.typography.caption,
                                                        color = FluentTheme.colors.text.text.secondary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                text = if (file.isDir) "" else file.size,
                                                style = FluentTheme.typography.caption,
                                                color = FluentTheme.colors.text.text.secondary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    else -> {
                        if (localFilteredFiles.isEmpty()) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = strings.errorNoFiles,
                                    style = FluentTheme.typography.body,
                                    color = FluentTheme.colors.text.text.secondary
                                )
                            }
                        } else {
                            ScrollableList(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                contentPadding = PaddingValues(vertical = 4.dp)
                            ) {
                                items(localFilteredFiles, key = { it.fileName }) { file ->
                                    FileListItem(
                                        file = file,
                                        onFileClick = {
                                            if (file.isDir) {
                                                if (file.link != null) {
                                                    viewModel.dispatch(FileManagerIntent.NavigateTo(file.link))
                                                } else {
                                                    viewModel.dispatch(FileManagerIntent.NavigateTo(file.fileName))
                                                }
                                            } else {
                                                when {
                                                    isImageFile(file.fileName) ->
                                                        viewModel.dispatch(FileManagerIntent.PreviewImage(file.fileName))
                                                    SqliteReader.isSqliteFile(file.fileName) ->
                                                        viewModel.dispatch(FileManagerIntent.PreviewSqlite(file.fileName))
                                                    ArchiveUtils.isPreviewableArchive(file.fileName) ->
                                                        viewModel.dispatch(FileManagerIntent.PreviewArchive(file.fileName))
                                                    isEditableFile(file.fileName) ->
                                                        viewModel.dispatch(FileManagerIntent.LoadFileContent(file.fileName))
                                                }
                                            }
                                            onDismiss()
                                        },
                                        onPreviewImage = {
                                            viewModel.dispatch(FileManagerIntent.PreviewImage(file.fileName))
                                            onDismiss()
                                        },
                                        onPreviewArchive = {
                                            viewModel.dispatch(FileManagerIntent.PreviewArchive(file.fileName))
                                            onDismiss()
                                        },
                                        onPreviewSqlite = {
                                            viewModel.dispatch(FileManagerIntent.PreviewSqlite(file.fileName))
                                            onDismiss()
                                        },
                                        onPreviewHex = {
                                            viewModel.dispatch(FileManagerIntent.PreviewHex(file.fileName))
                                            onDismiss()
                                        },
                                        onOpenWithSystem = {
                                            viewModel.dispatch(FileManagerIntent.OpenWithSystemApp(file.fileName))
                                            onDismiss()
                                        },
                                        onInspectApk = {
                                            viewModel.dispatch(FileManagerIntent.InspectRemoteApk(file.fileName))
                                            onDismiss()
                                        },
                                        onInstallApk = {
                                            viewModel.dispatch(FileManagerIntent.InstallApk(file.fileName))
                                            onDismiss()
                                        },
                                        onRenameFile = {
                                            viewModel.dispatch(FileManagerIntent.RequestRename(file))
                                            onDismiss()
                                        },
                                        onCopyWithinDevice = {
                                            viewModel.dispatch(FileManagerIntent.RequestCopy(file))
                                            onDismiss()
                                        },
                                        onMoveWithinDevice = {
                                            viewModel.dispatch(FileManagerIntent.RequestMove(file))
                                            onDismiss()
                                        },
                                        onEditFile = {
                                            viewModel.dispatch(FileManagerIntent.LoadFileContent(file.fileName))
                                            onDismiss()
                                        },
                                        onDeleteFile = {
                                            viewModel.dispatch(FileManagerIntent.RequestDeleteConfirmation(file.fileName))
                                            onDismiss()
                                        },
                                        onDownloadFile = {
                                            val exportDir = model.AppSettings.getExportDirectory()
                                            viewModel.dispatch(
                                                FileManagerIntent.ExportFile(
                                                    file.fileName,
                                                    java.io.File(exportDir, file.fileName).absolutePath
                                                )
                                            )
                                            onDismiss()
                                        },
                                        onChangePermissions = {
                                            viewModel.dispatch(FileManagerIntent.RequestChangePermissions(file))
                                            onDismiss()
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
