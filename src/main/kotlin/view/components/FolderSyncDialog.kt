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
import io.github.composefluent.icons.regular.ArrowLeft
import io.github.composefluent.icons.regular.ArrowRight
import io.github.composefluent.icons.regular.Checkmark
import io.github.composefluent.icons.regular.Dismiss
import io.github.composefluent.icons.regular.Folder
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
import view.fluent.ScrollableList
import java.io.File

@Composable
fun FolderSyncDialog(
    visible: Boolean,
    localDir: File,
    remoteDir: String,
    scanRemoteEntries: suspend () -> List<SyncFileEntry>,
    onExecuteSync: (List<FolderSyncDiffItem>) -> Unit,
    onDismiss: () -> Unit
) {
    if (!visible) return

    val strings by StringsManager.strings.collectAsState()
    var mode by remember { mutableStateOf(FolderSyncMode.TWO_WAY) }
    var isScanning by remember { mutableStateOf(true) }
    var scanError by remember { mutableStateOf<String?>(null) }
    var localEntries by remember(localDir) { mutableStateOf<List<SyncFileEntry>>(emptyList()) }
    var remoteEntries by remember(remoteDir) { mutableStateOf<List<SyncFileEntry>>(emptyList()) }

    LaunchedEffect(visible, localDir, remoteDir) {
        isScanning = true
        scanError = null
        try {
            localEntries = withContext(Dispatchers.IO) { FolderSyncPlanner.scanLocalFiles(localDir) }
            remoteEntries = withContext(Dispatchers.IO) { scanRemoteEntries() }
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
    val checkedPaths = remember(diffItems) {
        mutableStateMapOf<String, Boolean>().apply {
            actionableItems.forEach { put(it.relativePath, true) }
        }
    }

    val uploadsSelected = actionableItems.count { it.action == FolderSyncAction.UPLOAD && checkedPaths[it.relativePath] == true }
    val downloadsSelected = actionableItems.count { it.action == FolderSyncAction.DOWNLOAD && checkedPaths[it.relativePath] == true }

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

                Spacer(Modifier.height(10.dp))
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
                        else -> {
                            ScrollableList(
                                modifier = Modifier.fillMaxSize().padding(top = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                items(actionableItems, key = { it.relativePath }) { item ->
                                    val checked = checkedPaths[item.relativePath] == true
                                    val isUpload = item.action == FolderSyncAction.UPLOAD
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
                                            imageVector = if (isUpload) Icons.Regular.ArrowRight else Icons.Regular.ArrowLeft,
                                            contentDescription = null,
                                            tint = if (isUpload) FluentTheme.colors.text.accent.primary else FluentTheme.colors.system.success,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = if (isUpload) strings.folderSyncUpload else strings.folderSyncDownload,
                                            style = FluentTheme.typography.caption,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.width(56.dp)
                                        )
                                        Text(
                                            text = item.relativePath,
                                            style = FluentTheme.typography.body,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        val sizeBytes = if (isUpload) item.localEntry?.size ?: 0L else item.remoteEntry?.size ?: 0L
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
                        text = strings.folderSyncSummary(uploadsSelected, downloadsSelected),
                        style = FluentTheme.typography.bodyStrong
                    )
                    Button(
                        enabled = !isScanning && (uploadsSelected + downloadsSelected) > 0,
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
