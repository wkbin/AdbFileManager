package view.components

import androidx.compose.runtime.setValue

import androidx.compose.runtime.getValue

import io.github.composefluent.icons.Icons
import io.github.composefluent.icons.regular.ArrowDownload
import io.github.composefluent.icons.regular.Copy
import io.github.composefluent.icons.regular.Delete
import io.github.composefluent.icons.regular.Edit
import io.github.composefluent.icons.regular.FolderArrowRight
import io.github.composefluent.icons.regular.LockClosed
import io.github.composefluent.icons.regular.MoreVertical
import io.github.composefluent.icons.regular.Play
import io.github.composefluent.icons.regular.ReOrderDotsVertical
import io.github.composefluent.icons.regular.Document
import io.github.composefluent.icons.regular.DocumentText
import io.github.composefluent.icons.regular.DocumentPdf
import io.github.composefluent.icons.regular.Code
import io.github.composefluent.icons.regular.Folder
import io.github.composefluent.icons.regular.FolderZip
import io.github.composefluent.icons.regular.Image as ImageIcon
import io.github.composefluent.icons.regular.Storage
import io.github.composefluent.icons.regular.Video
import io.github.composefluent.icons.regular.Apps

import io.github.composefluent.FluentTheme
import io.github.composefluent.component.Text
import io.github.composefluent.component.Icon
import view.fluent.*

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import model.FileItem
import model.StringsManager
import utils.ArchiveUtils
import utils.SqliteReader
import utils.ThumbnailCacheManager
import java.io.File

/**
 * 判断文件是否可编辑
 */
fun isEditableFile(fileName: String): Boolean {
    if (fileName.isBlank()) return false

    // 获取文件扩展名
    val extension = fileName.substringAfterLast('.', "").lowercase()

    // 定义可编辑的文件类型
    val editableExtensions = setOf(
        "txt", "md", "json", "xml", "html", "css", "js", "ts",
        "jsx", "tsx", "java", "kt", "py", "sh", "bat", "c", "cpp",
        "h", "hpp", "gradle", "properties", "yaml", "yml", "toml",
        "ini", "conf", "csv", "log", "sql", "php", "rb", "cfg"
    )

    return extension in editableExtensions
}

/**
 * 判断文件是否为图片
 */
fun isImageFile(fileName: String): Boolean {
    if (fileName.isBlank()) return false
    val extension = fileName.substringAfterLast('.', "").lowercase()
    return extension in setOf("png", "jpg", "jpeg", "webp", "bmp", "gif", "ico")
}

/**
 * 文件列表项组件
 */
@Composable
fun FileItemContextMenu(
    file: FileItem,
    expanded: Boolean,
    onDismiss: () -> Unit,
    onEditFile: (() -> Unit)? = null,
    onInstallApk: () -> Unit = {},
    onInspectApk: (() -> Unit)? = null,
    onPreviewImage: () -> Unit = {},
    onPreviewArchive: (() -> Unit)? = null,
    onPreviewSqlite: (() -> Unit)? = null,
    onPreviewHex: (() -> Unit)? = null,
    onOpenWithSystem: (() -> Unit)? = null,
    onRenameFile: () -> Unit = {},
    onCopyWithinDevice: (() -> Unit)? = null,
    onMoveWithinDevice: (() -> Unit)? = null,
    onChangePermissions: () -> Unit = {},
    onPrepareExternalDrag: (() -> Unit)? = null,
    onDownloadFile: () -> Unit = {},
    onDeleteFile: () -> Unit = {},
    allowPermissionsAndDelete: Boolean = true,
    allowDelete: Boolean = allowPermissionsAndDelete,
    allowDownload: Boolean = true
) {
    val strings by StringsManager.strings.collectAsState()
    val isApk = !file.isDir && file.fileName.endsWith(".apk", ignoreCase = true)
    val isArchive = !file.isDir && ArchiveUtils.isPreviewableArchive(file.fileName)
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss
    ) {
        if (!file.isDir && onEditFile != null) DropdownMenuItem(
            text = { Text(strings.fileEdit) },
            onClick = { onDismiss(); onEditFile() }
        )
        if (isApk) DropdownMenuItem(
            text = { Text(strings.fileInstallApk) },
            onClick = { onDismiss(); onInstallApk() }
        )
        if (isApk && onInspectApk != null) DropdownMenuItem(
            text = { Text(strings.apkInspectTitle) },
            onClick = { onDismiss(); onInspectApk() }
        )
        if (isImageFile(file.fileName)) DropdownMenuItem(
            text = { Text(strings.commonPreviewImage) },
            onClick = { onDismiss(); onPreviewImage() }
        )
        if (isArchive && onPreviewArchive != null) DropdownMenuItem(
            text = { Text(strings.commonPreviewArchive) },
            onClick = { onDismiss(); onPreviewArchive() }
        )
        if (!file.isDir && SqliteReader.isSqliteFile(file.fileName) && onPreviewSqlite != null) DropdownMenuItem(
            text = { Text(strings.commonPreviewSqlite) },
            onClick = { onDismiss(); onPreviewSqlite() }
        )
        if (!file.isDir && onPreviewHex != null) DropdownMenuItem(
            text = { Text(strings.commonPreviewHex) },
            onClick = { onDismiss(); onPreviewHex() }
        )
        if (!file.isDir && onOpenWithSystem != null) DropdownMenuItem(
            text = { Text(strings.commonOpenWithSystem) },
            onClick = { onDismiss(); onOpenWithSystem() }
        )
        DropdownMenuItem(
            text = { Text(strings.fileRename) },
            onClick = { onDismiss(); onRenameFile() }
        )
        if (onCopyWithinDevice != null) DropdownMenuItem(
            text = { Text(strings.fileCopyTo) },
            onClick = { onDismiss(); onCopyWithinDevice() }
        )
        if (onMoveWithinDevice != null) DropdownMenuItem(
            text = { Text(strings.fileMoveTo) },
            onClick = { onDismiss(); onMoveWithinDevice() }
        )
        if (allowPermissionsAndDelete) DropdownMenuItem(
            text = { Text(strings.changePermissions) },
            onClick = { onDismiss(); onChangePermissions() }
        )
        if (onPrepareExternalDrag != null) DropdownMenuItem(
            text = { Text(strings.prepareExternalDrag) },
            onClick = { onDismiss(); onPrepareExternalDrag() }
        )
        if (allowDownload) DropdownMenuItem(
            text = { Text(strings.fileDownload) },
            onClick = { onDismiss(); onDownloadFile() }
        )
        if (allowDelete) DropdownMenuItem(
            text = { Text(strings.fileDelete) },
            onClick = { onDismiss(); onDeleteFile() }
        )
    }
}

@Composable
fun FileListItem(
    file: FileItem,
    onFileClick: () -> Unit,
    onEditFile: () -> Unit,
    onDeleteFile: () -> Unit,
    onDownloadFile: () -> Unit,
    onChangePermissions: () -> Unit,
    onRenameFile: () -> Unit = {},
    onInstallApk: () -> Unit = {},
    onCopyFile: () -> Unit = {},
    onMoveFile: () -> Unit = {},
    onPreviewImage: () -> Unit = {},
    onPreviewArchive: (() -> Unit)? = null,
    onPreviewSqlite: (() -> Unit)? = null,
    onPreviewHex: (() -> Unit)? = null,
    onOpenWithSystem: (() -> Unit)? = null,
    onInspectApk: (() -> Unit)? = null,
    onPrepareExternalDrag: (() -> Unit)? = null,
    onCopyWithinDevice: (() -> Unit)? = null,
    onMoveWithinDevice: (() -> Unit)? = null,
    selectionMode: Boolean = false,
    isSelected: Boolean = false,
    isHighlighted: Boolean = false,
    isFocused: Boolean = false,
    onFocusItem: (() -> Unit)? = null,
    onModifierClick: ((ctrlOrMeta: Boolean, shift: Boolean) -> Unit)? = null,
    onSelectionChange: () -> Unit = {},
    compact: Boolean = false,
    allowEdit: Boolean = true,
    allowAdministrativeActions: Boolean = true,
    allowPermissionsAndDelete: Boolean = true,
    allowDelete: Boolean = allowPermissionsAndDelete,
    allowDownload: Boolean = true,
    allowMove: Boolean = true,
    copyEnabled: Boolean = true,
    moveEnabled: Boolean = true,
    showDragHandle: Boolean = false,
    dragHandleModifier: Modifier = Modifier,
    copyIcon: ImageVector = Icons.Regular.Copy,
    modifier: Modifier = Modifier
) {
    // 状态
    var isHovered by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var lastPressModifiers by remember { mutableStateOf(PointerKeyboardModifiers(0)) }

    val strings by StringsManager.strings.collectAsState()

    val backgroundColor = when {
        isSelected -> FluentTheme.colors.fillAccent.default.copy(alpha = 0.12f)
        isHighlighted -> FluentTheme.colors.fillAccent.default.copy(alpha = 0.08f)
        isFocused || isHovered -> FluentTheme.colors.subtleFill.secondary
        else -> FluentTheme.colors.background.solid.tertiary
    }

    val border = when {
        isHighlighted && !isSelected -> BorderStroke(1.dp, FluentTheme.colors.text.accent.primary)
        isFocused -> BorderStroke(1.dp, FluentTheme.colors.text.accent.primary.copy(alpha = 0.65f))
        else -> null
    }

    val interactionSource = remember { MutableInteractionSource() }

    // 判断文件是否可编辑
    val isEditable = allowEdit && !file.isDir && isEditableFile(file.fileName)
    val fileIcon = when {
        file.isDir -> Icons.Regular.Folder
        isImageFile(file.fileName) -> Icons.Regular.ImageIcon
        file.fileName.endsWith(".pdf", ignoreCase = true) -> Icons.Regular.DocumentPdf
        file.fileName.endsWith(".apk", ignoreCase = true) -> Icons.Regular.Apps
        file.fileName.substringAfterLast('.', "").lowercase() in setOf("zip", "rar", "7z", "tar", "gz") -> Icons.Regular.FolderZip
        file.fileName.substringAfterLast('.', "").lowercase() in setOf("mp4", "mkv", "avi", "webm", "mov") -> Icons.Regular.Video
        SqliteReader.isSqliteFile(file.fileName) -> Icons.Regular.Storage
        file.fileName.substringAfterLast('.', "").lowercase() in setOf("kt", "java", "js", "ts", "py", "json", "xml", "html", "css", "sh") -> Icons.Regular.Code
        isEditable -> Icons.Regular.DocumentText
        else -> Icons.Regular.Document
    }

    // 主卡片
    Card(
        modifier = modifier
            .fillMaxWidth()
            .pointerInput(selectionMode, allowAdministrativeActions) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        when (event.type) {
                            PointerEventType.Enter -> isHovered = true
                            PointerEventType.Exit -> isHovered = false
                            PointerEventType.Press -> {
                                lastPressModifiers = event.keyboardModifiers
                                if (!selectionMode && allowAdministrativeActions && event.buttons.isSecondaryPressed) {
                                    event.changes.forEach { it.consume() }
                                    showMoreMenu = true
                                }
                            }
                        }
                    }
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null
            ) {
                onFocusItem?.invoke()
                val ctrlOrMeta = lastPressModifiers.isCtrlPressed || lastPressModifiers.isMetaPressed
                val shift = lastPressModifiers.isShiftPressed
                if (onModifierClick != null && (ctrlOrMeta || shift)) {
                    onModifierClick(ctrlOrMeta, shift)
                } else if (selectionMode) {
                    onSelectionChange()
                } else {
                    onFileClick()
                }
            },
        border = border,
        colors = CardDefaults.cardColors(
            containerColor = backgroundColor
        ),
        shape = FluentTheme.shapes.control
    ) {

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (compact) 8.dp else 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selectionMode) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onSelectionChange() }
                )
                Spacer(modifier = Modifier.width(8.dp))
            }

            // 文件图标容器
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(FluentTheme.shapes.overlay)
                    .padding(4.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    modifier = Modifier.fillMaxSize(),
                    imageVector = fileIcon,
                    tint = if (file.isDir) FluentTheme.colors.text.accent.primary else FluentTheme.colors.text.text.secondary,
                    contentDescription = null,
                )
            }

            Spacer(modifier = Modifier.width(if (compact) 10.dp else 16.dp))

            // 文件信息
            Column(
                modifier = Modifier.weight(1f)
            ) {
                // 文件名，如果是链接，显示链接信息
                Text(
                    text = file.link?.let { "${file.fileName} → $it" } ?: file.fileName,
                    style = FluentTheme.typography.body,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (file.link != null) FluentTheme.colors.text.accent.primary else FluentTheme.colors.text.text.primary
                )

                Spacer(modifier = Modifier.height(4.dp))

                // 文件信息（大小和日期）
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // 文件类型标签
                    if (file.isDir) {
                        Surface(
                            modifier = Modifier.padding(end = 8.dp),
                            shape = FluentTheme.shapes.control,
                            color = FluentTheme.colors.text.accent.primary.copy(alpha = 0.1f)
                        ) {
                            Text(
                                text = if (file.link != null) strings.fileLinkDirectory else strings.fileDirectory,
                                style = FluentTheme.typography.caption,
                                color = FluentTheme.colors.text.accent.primary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    } else if (file.link != null) {
                        Surface(
                            modifier = Modifier.padding(end = 8.dp),
                            shape = FluentTheme.shapes.control,
                            color = FluentTheme.colors.text.accent.secondary.copy(alpha = 0.1f)
                        ) {
                            Text(
                                text = strings.fileLink,
                                style = FluentTheme.typography.caption,
                                color = FluentTheme.colors.text.accent.secondary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    // 权限标签
                    if (!compact) Surface(
                        modifier = Modifier.padding(end = 8.dp),
                        shape = FluentTheme.shapes.control,
                        color = FluentTheme.colors.text.accent.primary.copy(alpha = 0.1f)
                    ) {
                        Text(
                            text = file.permissions,
                            style = FluentTheme.typography.caption,
                            color = FluentTheme.colors.text.accent.primary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }

                    // 文件大小
                    Text(
                        text = file.size,
                        maxLines = 1,
                        style = FluentTheme.typography.caption,
                        color = FluentTheme.colors.text.text.secondary,
                        modifier = Modifier.alpha(0.8f)
                    )

                    // 分隔点
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 6.dp)
                            .size(4.dp)
                            .clip(CircleShape)
                            .background(FluentTheme.colors.text.text.secondary.copy(alpha = 0.3f))
                    )

                    // 修改日期
                    Text(
                        text = file.date,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = FluentTheme.typography.caption,
                        color = FluentTheme.colors.text.text.secondary,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // 操作按钮
            Row(
                modifier = Modifier
                    .height(32.dp)
                    .alpha(if (!selectionMode && isHovered) 1f else 0f),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 拖放仅从独立手柄开始，避免点击进入目录时因鼠标轻微移动而误触复制。
                if (!selectionMode && showDragHandle) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .then(dragHandleModifier),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Regular.ReOrderDotsVertical,
                            contentDescription = strings.fileDragToCopy,
                            tint = FluentTheme.colors.text.text.secondary
                        )
                    }
                }

                // 编辑按钮 - 只为可编辑的文件显示
                if (!selectionMode && isEditable) {
                    IconButton(
                        onClick = onEditFile,
                        enabled = isHovered
                    ) {
                        Icon(
                            imageVector = Icons.Regular.Edit,
                            contentDescription = strings.fileEdit,
                            tint = FluentTheme.colors.text.accent.primary
                        )
                    }
                }

                // 重命名按钮
                if (!selectionMode && !compact) IconButton(
                    onClick = onRenameFile,
                    enabled = isHovered
                ) {
                    Icon(
                        imageVector = Icons.Regular.Edit,
                        contentDescription = strings.fileRename,
                        tint = FluentTheme.colors.text.accent.primary
                    )
                }

                // APK 安装按钮 - 仅为 .apk/.apks/.xapk 文件显示
                val isApk = file.fileName.substringAfterLast('.', "").lowercase() in setOf("apk", "apks", "xapk")
                val isArchive = !file.isDir && utils.ArchiveUtils.isPreviewableArchive(file.fileName)
                if (!selectionMode && isApk && !compact) {
                    IconButton(
                        onClick = onInstallApk,
                        enabled = isHovered
                    ) {
                        Icon(
                            imageVector = Icons.Regular.Play,
                            contentDescription = strings.fileInstallApk,
                            tint = FluentTheme.colors.text.accent.primary
                        )
                    }
                }

                // 修改权限按钮
                if (!selectionMode && !compact) IconButton(
                    onClick = onChangePermissions,
                    enabled = isHovered
                ) {
                    Icon(
                        imageVector = Icons.Regular.LockClosed,
                        contentDescription = strings.changePermissions,
                        tint = FluentTheme.colors.text.accent.secondary
                    )
                }

                // 复制按钮
                if (!selectionMode) IconButton(
                    onClick = onCopyFile,
                    enabled = isHovered && copyEnabled
                ) {
                    Icon(
                        imageVector = copyIcon,
                        contentDescription = strings.fileCopy,
                        tint = FluentTheme.colors.text.accent.secondary
                    )
                }

                if (!selectionMode && allowAdministrativeActions) Box {
                    if (compact) {
                        IconButton(onClick = { showMoreMenu = true }, enabled = isHovered) {
                            Icon(
                                imageVector = Icons.Regular.MoreVertical,
                                contentDescription = strings.commonMoreActions,
                                tint = FluentTheme.colors.text.text.secondary
                            )
                        }
                    }
                    FileItemContextMenu(
                        file = file,
                        expanded = showMoreMenu,
                        onDismiss = { showMoreMenu = false },
                        onEditFile = if (isEditable) onEditFile else null,
                        onInstallApk = onInstallApk,
                        onInspectApk = onInspectApk,
                        onPreviewImage = onPreviewImage,
                        onPreviewArchive = onPreviewArchive,
                        onPreviewSqlite = onPreviewSqlite,
                        onPreviewHex = onPreviewHex,
                        onOpenWithSystem = onOpenWithSystem,
                        onRenameFile = onRenameFile,
                        onCopyWithinDevice = onCopyWithinDevice,
                        onMoveWithinDevice = onMoveWithinDevice,
                        onChangePermissions = onChangePermissions,
                        onPrepareExternalDrag = onPrepareExternalDrag,
                        onDownloadFile = onDownloadFile,
                        onDeleteFile = onDeleteFile,
                        allowPermissionsAndDelete = allowPermissionsAndDelete,
                        allowDelete = allowDelete,
                        allowDownload = allowDownload
                    )
                }

                // 移动按钮
                if (!selectionMode && allowMove) IconButton(
                    onClick = onMoveFile,
                    enabled = isHovered && moveEnabled
                ) {
                    Icon(
                        imageVector = Icons.Regular.FolderArrowRight,
                        contentDescription = strings.fileMove,
                        tint = FluentTheme.colors.text.accent.secondary
                    )
                }

                // 下载按钮
                if (!selectionMode && !compact) IconButton(
                    onClick = onDownloadFile,
                    enabled = isHovered
                ) {
                    Icon(
                        imageVector = Icons.Regular.ArrowDownload,
                        contentDescription = strings.fileDownload,
                        tint = FluentTheme.colors.text.accent.primary
                    )
                }

                // 删除按钮
                if (!selectionMode && !compact) IconButton(
                    onClick = onDeleteFile,
                    enabled = isHovered
                ) {
                    Icon(
                        imageVector = Icons.Regular.Delete,
                        contentDescription = strings.fileDelete,
                        tint = FluentTheme.colors.system.critical
                    )
                }
            }
        }
    }
}

@Composable
fun FileGridTile(
    file: FileItem,
    directoryKey: String,
    selectionMode: Boolean,
    isSelected: Boolean,
    fetchThumbnail: suspend () -> File?,
    onClick: () -> Unit,
    initialThumbnail: (() -> ImageBitmap?)? = null,
    isHighlighted: Boolean = false,
    isFocused: Boolean = false,
    onFocusItem: (() -> Unit)? = null,
    onModifierClick: ((ctrlOrMeta: Boolean, shift: Boolean) -> Unit)? = null,
    dragModifier: Modifier = Modifier,
    onEditFile: (() -> Unit)? = null,
    onInstallApk: () -> Unit = {},
    onInspectApk: (() -> Unit)? = null,
    onPreviewImage: () -> Unit = {},
    onPreviewArchive: (() -> Unit)? = null,
    onPreviewSqlite: (() -> Unit)? = null,
    onPreviewHex: (() -> Unit)? = null,
    onOpenWithSystem: (() -> Unit)? = null,
    onRenameFile: () -> Unit = {},
    onCopyWithinDevice: (() -> Unit)? = null,
    onMoveWithinDevice: (() -> Unit)? = null,
    onChangePermissions: () -> Unit = {},
    onPrepareExternalDrag: (() -> Unit)? = null,
    onDownloadFile: () -> Unit = {},
    onDeleteFile: () -> Unit = {},
    allowAdministrativeActions: Boolean = true,
    allowPermissionsAndDelete: Boolean = true,
    allowDelete: Boolean = allowPermissionsAndDelete,
    allowDownload: Boolean = true
) {
    var showContextMenu by remember { mutableStateOf(false) }
    var isHovered by remember { mutableStateOf(false) }
    var lastPressModifiers by remember { mutableStateOf(PointerKeyboardModifiers(0)) }
    val isImage = !file.isDir && isImageFile(file.fileName)
    val cachedInitial = remember(directoryKey, file.fileName, file.sizeBytes) {
        if (isImage) initialThumbnail?.invoke() else null
    }
    val thumbnailBitmap by produceState<ImageBitmap?>(
        initialValue = cachedInitial,
        key1 = directoryKey,
        key2 = file.fileName,
        key3 = file.sizeBytes
    ) {
        if (cachedInitial != null) {
            value = cachedInitial
            return@produceState
        }
        value = if (isImage) {
            val resolved = fetchThumbnail()
            if (resolved != null && resolved.isFile) {
                ThumbnailCacheManager.peekMemoryBitmap(resolved)
                    ?: withContext(Dispatchers.IO) { ThumbnailCacheManager.loadThumbnailBitmap(resolved) }
            } else null
        } else null
    }

    val backgroundColor = when {
        isSelected -> FluentTheme.colors.fillAccent.default.copy(alpha = 0.12f)
        isHighlighted -> FluentTheme.colors.fillAccent.default.copy(alpha = 0.08f)
        isFocused || isHovered -> FluentTheme.colors.subtleFill.secondary
        else -> FluentTheme.colors.background.solid.tertiary
    }
    val tileBorder = when {
        isSelected || isHighlighted -> BorderStroke(1.5.dp, FluentTheme.colors.text.accent.primary)
        isFocused -> BorderStroke(1.25.dp, FluentTheme.colors.text.accent.primary.copy(alpha = 0.75f))
        isHovered -> BorderStroke(1.dp, FluentTheme.colors.text.accent.primary.copy(alpha = 0.5f))
        else -> null
    }

    Box {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(selectionMode, allowAdministrativeActions) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            when (event.type) {
                                PointerEventType.Enter -> isHovered = true
                                PointerEventType.Exit -> isHovered = false
                                PointerEventType.Press -> {
                                    lastPressModifiers = event.keyboardModifiers
                                    if (!selectionMode && allowAdministrativeActions && event.buttons.isSecondaryPressed) {
                                        event.changes.forEach { it.consume() }
                                        showContextMenu = true
                                    }
                                }
                            }
                        }
                    }
                }
                .then(dragModifier)
                .clickable {
                    onFocusItem?.invoke()
                    val ctrlOrMeta = lastPressModifiers.isCtrlPressed || lastPressModifiers.isMetaPressed
                    val shift = lastPressModifiers.isShiftPressed
                    if (onModifierClick != null && (ctrlOrMeta || shift)) {
                        onModifierClick(ctrlOrMeta, shift)
                    } else {
                        onClick()
                    }
                },
            border = tileBorder,
            colors = CardDefaults.cardColors(containerColor = backgroundColor),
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
        if (allowAdministrativeActions) {
            FileItemContextMenu(
                file = file,
                expanded = showContextMenu,
                onDismiss = { showContextMenu = false },
                onEditFile = onEditFile,
                onInstallApk = onInstallApk,
                onInspectApk = onInspectApk,
                onPreviewImage = onPreviewImage,
                onPreviewArchive = onPreviewArchive,
                onPreviewSqlite = onPreviewSqlite,
                onPreviewHex = onPreviewHex,
                onOpenWithSystem = onOpenWithSystem,
                onRenameFile = onRenameFile,
                onCopyWithinDevice = onCopyWithinDevice,
                onMoveWithinDevice = onMoveWithinDevice,
                onChangePermissions = onChangePermissions,
                onPrepareExternalDrag = onPrepareExternalDrag,
                onDownloadFile = onDownloadFile,
                onDeleteFile = onDeleteFile,
                allowPermissionsAndDelete = allowPermissionsAndDelete,
                allowDelete = allowDelete,
                allowDownload = allowDownload
            )
        }
    }
}
