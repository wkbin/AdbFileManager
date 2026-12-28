package view

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.composefluent.FluentTheme
import io.github.composefluent.component.Icon
import io.github.composefluent.component.Text
import io.github.composefluent.icons.Icons
import io.github.composefluent.icons.filled.Bookmark
import io.github.composefluent.icons.regular.Add
import io.github.composefluent.icons.regular.Apps
import io.github.composefluent.icons.regular.ArrowClockwise
import io.github.composefluent.icons.regular.ArrowDownload
import io.github.composefluent.icons.regular.ArrowLeft
import io.github.composefluent.icons.regular.ArrowSort
import io.github.composefluent.icons.regular.Bookmark
import io.github.composefluent.icons.regular.Camera
import io.github.composefluent.icons.regular.Cast
import io.github.composefluent.icons.regular.CheckboxChecked
import io.github.composefluent.icons.regular.Checkmark
import io.github.composefluent.icons.regular.ClipboardPaste
import io.github.composefluent.icons.regular.Code
import io.github.composefluent.icons.regular.Delete
import io.github.composefluent.icons.regular.DocumentAdd
import io.github.composefluent.icons.regular.FolderAdd
import io.github.composefluent.icons.regular.FolderArrowRight
import io.github.composefluent.icons.regular.Info
import io.github.composefluent.icons.regular.Record
import io.github.composefluent.icons.regular.SelectAllOff
import io.github.composefluent.icons.regular.Stop
import model.Bookmark
import model.SortType
import model.StringsManager
import view.components.ToolbarButton
import view.fluent.DropdownMenu
import view.fluent.DropdownMenuItem
import view.fluent.HorizontalDivider
import view.fluent.IconButton
import view.fluent.Surface

@Composable
internal fun FileToolBar(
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
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val minToolbarWidth = maxWidth
            Row(
                modifier = Modifier
                    .widthIn(min = minToolbarWidth)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp),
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
}
