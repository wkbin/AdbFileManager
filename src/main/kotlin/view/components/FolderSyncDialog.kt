package view.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.composefluent.FluentTheme
import io.github.composefluent.component.Icon
import io.github.composefluent.component.Text
import io.github.composefluent.icons.Icons
import io.github.composefluent.icons.regular.ArrowClockwise
import io.github.composefluent.icons.regular.ArrowLeft
import io.github.composefluent.icons.regular.ArrowRight
import io.github.composefluent.icons.regular.Checkmark
import io.github.composefluent.icons.regular.Delete
import io.github.composefluent.icons.regular.Dismiss
import io.github.composefluent.icons.regular.Folder
import io.github.composefluent.icons.regular.Search
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import model.FolderSyncAction
import model.FolderSyncDiffItem
import model.FolderSyncMode
import model.FolderSyncPlanner
import model.StringsManager
import model.SyncFileEntry
import model.formatBytes
import view.fluent.Button
import view.fluent.Checkbox
import view.fluent.CircularProgressIndicator
import view.fluent.DialogSurface
import view.fluent.FilterChip
import view.fluent.HorizontalDivider
import view.fluent.IconButton
import view.fluent.OutlinedButton
import view.fluent.OutlinedTextField
import view.fluent.ScrollableList
import view.fluent.TextButton
import java.io.File

private enum class SyncActionFilter { ALL, UPLOAD, DOWNLOAD, DELETE }

@Composable
fun FolderSyncDialog(
    visible: Boolean,
    localDir: File,
    remoteDir: String,
    scanRemoteEntries: suspend (maxDepth: Int) -> List<SyncFileEntry>,
    onExecuteSync: (List<FolderSyncDiffItem>) -> Unit,
    onDismiss: () -> Unit
) {
    if (!visible) return

    val strings by StringsManager.strings.collectAsState()
    var mode by remember { mutableStateOf(FolderSyncMode.TWO_WAY) }
    var maxDepth by remember { mutableStateOf(5) }
    var rescanVersion by remember { mutableStateOf(0) }
    var isScanning by remember { mutableStateOf(true) }
    var scanError by remember { mutableStateOf<String?>(null) }
    var localEntries by remember(localDir) { mutableStateOf<List<SyncFileEntry>>(emptyList()) }
    var remoteEntries by remember(remoteDir) { mutableStateOf<List<SyncFileEntry>>(emptyList()) }

    LaunchedEffect(visible, localDir, remoteDir, maxDepth, rescanVersion) {
        isScanning = true
        scanError = null
        try {
            localEntries = withContext(Dispatchers.IO) { FolderSyncPlanner.scanLocalFiles(localDir, maxDepth = maxDepth) }
            remoteEntries = withContext(Dispatchers.IO) { scanRemoteEntries(maxDepth) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            scanError = e.message ?: strings.actionFailed
        } finally {
            isScanning = false
        }
    }

    val diffItems = remember(localEntries, remoteEntries, mode) {
        FolderSyncPlanner.computePlan(localEntries, remoteEntries, mode)
    }
    val actionableItems = remember(diffItems) {
        diffItems.filter { it.action != FolderSyncAction.SAME }
    }
    var searchQuery by remember { mutableStateOf("") }
    var actionFilter by remember { mutableStateOf(SyncActionFilter.ALL) }
    val filteredItems = remember(actionableItems, searchQuery, actionFilter) {
        val trimmed = searchQuery.trim()
        actionableItems.filter { item ->
            val matchesAction = when (actionFilter) {
                SyncActionFilter.ALL -> true
                SyncActionFilter.UPLOAD -> item.action == FolderSyncAction.UPLOAD
                SyncActionFilter.DOWNLOAD -> item.action == FolderSyncAction.DOWNLOAD
                SyncActionFilter.DELETE ->
                    item.action == FolderSyncAction.DELETE_REMOTE || item.action == FolderSyncAction.DELETE_LOCAL
            }
            val matchesQuery = trimmed.isEmpty() || item.relativePath.contains(trimmed, ignoreCase = true)
            matchesAction && matchesQuery
        }
    }
    val checkedPaths = remember(diffItems) {
        mutableStateMapOf<String, Boolean>().apply {
            actionableItems.forEach { put(it.relativePath, true) }
        }
    }

    val uploadsSelected = actionableItems.count { it.action == FolderSyncAction.UPLOAD && checkedPaths[it.relativePath] == true }
    val downloadsSelected = actionableItems.count { it.action == FolderSyncAction.DOWNLOAD && checkedPaths[it.relativePath] == true }
    val deletesSelected = actionableItems.count {
        (it.action == FolderSyncAction.DELETE_REMOTE || it.action == FolderSyncAction.DELETE_LOCAL) &&
            checkedPaths[it.relativePath] == true
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        DialogSurface(
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .widthIn(max = 920.dp)
                .fillMaxWidth()
                .heightIn(max = 760.dp)
                .fillMaxHeight(0.86f),
            shape = FluentTheme.shapes.overlay
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(20.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Regular.Folder,
                        contentDescription = null,
                        tint = FluentTheme.colors.text.accent.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = strings.folderSyncTitle,
                        style = FluentTheme.typography.subtitle,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        enabled = !isScanning,
                        onClick = { rescanVersion++ }
                    ) {
                        Icon(Icons.Regular.ArrowClockwise, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.folderSyncRescan)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Regular.Dismiss, contentDescription = strings.appClose)
                    }
                }

                Spacer(Modifier.height(6.dp))
                Text(
                    text = "${localDir.absolutePath}  ↔  /${remoteDir.trimStart('/')}",
                    style = FluentTheme.typography.caption,
                    color = FluentTheme.colors.text.text.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = mode == FolderSyncMode.TWO_WAY,
                            onClick = { mode = FolderSyncMode.TWO_WAY },
                            label = { Text(strings.folderSyncModeTwoWay) }
                        )
                        FilterChip(
                            selected = mode == FolderSyncMode.UPLOAD_ONLY,
                            onClick = { mode = FolderSyncMode.UPLOAD_ONLY },
                            label = { Text(strings.folderSyncModeUploadOnly) }
                        )
                        FilterChip(
                            selected = mode == FolderSyncMode.DOWNLOAD_ONLY,
                            onClick = { mode = FolderSyncMode.DOWNLOAD_ONLY },
                            label = { Text(strings.folderSyncModeDownloadOnly) }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = mode == FolderSyncMode.MIRROR_UPLOAD,
                            onClick = { mode = FolderSyncMode.MIRROR_UPLOAD },
                            label = { Text(strings.folderSyncModeMirrorUpload) }
                        )
                        FilterChip(
                            selected = mode == FolderSyncMode.MIRROR_DOWNLOAD,
                            onClick = { mode = FolderSyncMode.MIRROR_DOWNLOAD },
                            label = { Text(strings.folderSyncModeMirrorDownload) }
                        )
                        Spacer(Modifier.weight(1f))
                        Text(strings.folderSyncDepthLabel, style = FluentTheme.typography.caption)
                        listOf(3, 5, 8, 12).forEach { depthOption ->
                            FilterChip(
                                selected = maxDepth == depthOption,
                                onClick = { maxDepth = depthOption },
                                label = { Text(depthOption.toString()) }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                if (actionableItems.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text(strings.folderSyncFilterPlaceholder) },
                            leadingIcon = { Icon(Icons.Regular.Search, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            trailingIcon = if (searchQuery.isNotEmpty()) {
                                {
                                    IconButton(onClick = { searchQuery = "" }, modifier = Modifier.size(24.dp)) {
                                        Icon(Icons.Regular.Dismiss, contentDescription = null, modifier = Modifier.size(14.dp))
                                    }
                                }
                            } else null,
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        val uploadTotal = actionableItems.count { it.action == FolderSyncAction.UPLOAD }
                        val downloadTotal = actionableItems.count { it.action == FolderSyncAction.DOWNLOAD }
                        val deleteTotal = actionableItems.count {
                            it.action == FolderSyncAction.DELETE_REMOTE || it.action == FolderSyncAction.DELETE_LOCAL
                        }
                        FilterChip(
                            selected = actionFilter == SyncActionFilter.ALL,
                            onClick = { actionFilter = SyncActionFilter.ALL },
                            label = { Text("${strings.folderSyncFilterAll} (${actionableItems.size})") }
                        )
                        if (uploadTotal > 0) {
                            FilterChip(
                                selected = actionFilter == SyncActionFilter.UPLOAD,
                                onClick = { actionFilter = SyncActionFilter.UPLOAD },
                                label = { Text("${strings.folderSyncUpload} ($uploadTotal)") }
                            )
                        }
                        if (downloadTotal > 0) {
                            FilterChip(
                                selected = actionFilter == SyncActionFilter.DOWNLOAD,
                                onClick = { actionFilter = SyncActionFilter.DOWNLOAD },
                                label = { Text("${strings.folderSyncDownload} ($downloadTotal)") }
                            )
                        }
                        if (deleteTotal > 0) {
                            FilterChip(
                                selected = actionFilter == SyncActionFilter.DELETE,
                                onClick = { actionFilter = SyncActionFilter.DELETE },
                                label = { Text("${strings.fileDelete} ($deleteTotal)") }
                            )
                        }
                        TextButton(
                            enabled = filteredItems.isNotEmpty(),
                            onClick = { filteredItems.forEach { checkedPaths[it.relativePath] = true } }
                        ) {
                            Text(strings.folderSyncSelectAllVisible, style = FluentTheme.typography.caption)
                        }
                        TextButton(
                            enabled = filteredItems.isNotEmpty(),
                            onClick = { filteredItems.forEach { checkedPaths[it.relativePath] = false } }
                        ) {
                            Text(strings.folderSyncClearVisible, style = FluentTheme.typography.caption)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                HorizontalDivider()

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        isScanning -> {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                CircularProgressIndicator()
                                Spacer(Modifier.height(8.dp))
                                Text(strings.folderSyncScanning, color = FluentTheme.colors.text.text.secondary)
                            }
                        }
                        scanError != null -> {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(scanError.orEmpty(), color = FluentTheme.colors.system.critical)
                            }
                        }
                        actionableItems.isEmpty() -> {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(strings.folderSyncNoDiff, color = FluentTheme.colors.text.text.secondary)
                            }
                        }
                        filteredItems.isEmpty() -> {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(strings.searchNoMatches, color = FluentTheme.colors.text.text.secondary)
                            }
                        }
                        else -> {
                            ScrollableList(
                                modifier = Modifier.fillMaxSize().padding(top = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                items(filteredItems, key = { "${it.action}:${it.relativePath}" }) { item ->
                                    val checked = checkedPaths[item.relativePath] == true
                                    val (actionIcon, actionTint, actionLabel) = when (item.action) {
                                        FolderSyncAction.UPLOAD -> Triple(Icons.Regular.ArrowRight, FluentTheme.colors.text.accent.primary, strings.folderSyncUpload)
                                        FolderSyncAction.DOWNLOAD -> Triple(Icons.Regular.ArrowLeft, FluentTheme.colors.system.success, strings.folderSyncDownload)
                                        FolderSyncAction.DELETE_REMOTE -> Triple(Icons.Regular.Delete, FluentTheme.colors.system.critical, strings.folderSyncDeleteRemote)
                                        FolderSyncAction.DELETE_LOCAL -> Triple(Icons.Regular.Delete, FluentTheme.colors.system.critical, strings.folderSyncDeleteLocal)
                                        FolderSyncAction.SAME -> Triple(Icons.Regular.Checkmark, FluentTheme.colors.text.text.secondary, strings.folderSyncSame)
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(FluentTheme.colors.background.card.default, FluentTheme.shapes.control)
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = checked,
                                            onCheckedChange = { checkedPaths[item.relativePath] = it }
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Icon(
                                            imageVector = actionIcon,
                                            contentDescription = null,
                                            tint = actionTint,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = actionLabel,
                                            color = actionTint,
                                            style = FluentTheme.typography.caption,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.width(64.dp)
                                        )
                                        Text(
                                            text = item.relativePath,
                                            style = FluentTheme.typography.body,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        val sizeBytes = item.localEntry?.size ?: item.remoteEntry?.size ?: 0L
                                        Text(
                                            text = formatBytes(sizeBytes),
                                            style = FluentTheme.typography.caption,
                                            color = FluentTheme.colors.text.text.secondary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (deletesSelected > 0) {
                            strings.folderSyncSummaryAll(uploadsSelected, downloadsSelected, deletesSelected)
                        } else {
                            strings.folderSyncSummary(uploadsSelected, downloadsSelected)
                        },
                        style = FluentTheme.typography.bodyStrong
                    )
                    Button(
                        enabled = !isScanning && (uploadsSelected + downloadsSelected + deletesSelected) > 0,
                        onClick = {
                            val selected = actionableItems.filter { checkedPaths[it.relativePath] == true }
                            onExecuteSync(selected)
                            onDismiss()
                        }
                    ) {
                        Icon(Icons.Regular.Checkmark, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.folderSyncExecute)
                    }
                }
            }
        }
    }
}
