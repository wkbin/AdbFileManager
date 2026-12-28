package view.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.composefluent.FluentTheme
import io.github.composefluent.component.Icon
import io.github.composefluent.component.Text
import io.github.composefluent.icons.Icons
import io.github.composefluent.icons.regular.ArrowClockwise
import io.github.composefluent.icons.regular.ArrowDownload
import io.github.composefluent.icons.regular.ArrowUpload
import io.github.composefluent.icons.regular.CheckmarkCircle
import io.github.composefluent.icons.regular.ChevronDown
import io.github.composefluent.icons.regular.ChevronUp
import io.github.composefluent.icons.regular.Delete
import io.github.composefluent.icons.regular.Dismiss
import io.github.composefluent.icons.regular.ErrorCircle
import model.Strings
import model.StringsManager
import model.TransferDirection
import model.TransferTask
import model.TransferTaskStatus
import model.formatBytes
import view.fluent.Card
import view.fluent.CardDefaults
import view.fluent.HorizontalDivider
import view.fluent.IconButton
import view.fluent.LinearProgressIndicator
import view.fluent.ScrollableList
import view.fluent.Surface
import view.fluent.TextButton

@Composable
fun TransferQueueBar(
    tasks: List<TransferTask>,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onCancelTask: (String) -> Unit,
    onRetryTask: (String) -> Unit,
    onClearFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (tasks.isEmpty()) return

    val strings by StringsManager.strings.collectAsState()
    val running = tasks.firstOrNull { it.status == TransferTaskStatus.RUNNING }
    val queuedCount = tasks.count { it.status == TransferTaskStatus.QUEUED }
    val failedCount = tasks.count { it.status == TransferTaskStatus.FAILED }
    val finishedCount = tasks.count { it.isTerminal }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = FluentTheme.colors.background.solid.tertiary,
        shape = FluentTheme.shapes.control
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (running != null) {
                    Icon(
                        imageVector = if (running.direction == TransferDirection.UPLOAD) Icons.Regular.ArrowUpload else Icons.Regular.ArrowDownload,
                        contentDescription = null,
                        tint = FluentTheme.colors.text.accent.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = running.currentItemLabel?.let { "${running.title} · $it" } ?: running.title,
                                style = FluentTheme.typography.caption,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = formatTransferSummary(running, strings),
                                style = FluentTheme.typography.caption,
                                color = FluentTheme.colors.text.text.secondary,
                                maxLines = 1
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        if (running.totalBytes > 0L || running.totalItems > 1 || running.currentItemPercent != null) {
                            LinearProgressIndicator(
                                progress = { running.fraction },
                                modifier = Modifier.fillMaxWidth().height(3.dp)
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(3.dp))
                        }
                    }
                    if (queuedCount > 0) {
                        Text(
                            text = strings.transferQueuePending(queuedCount),
                            style = FluentTheme.typography.caption,
                            color = FluentTheme.colors.text.text.secondary
                        )
                    }
                    IconButton(
                        onClick = { onCancelTask(running.id) },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(Icons.Regular.Dismiss, contentDescription = strings.fileCancel, modifier = Modifier.size(14.dp))
                    }
                } else {
                    Icon(
                        imageVector = if (failedCount > 0) Icons.Regular.ErrorCircle else Icons.Regular.CheckmarkCircle,
                        contentDescription = null,
                        tint = if (failedCount > 0) FluentTheme.colors.system.critical else FluentTheme.colors.system.success,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = strings.transferQueueSummary(tasks.size, failedCount),
                        style = FluentTheme.typography.caption,
                        modifier = Modifier.weight(1f)
                    )
                    if (finishedCount > 0) {
                        TextButton(onClick = onClearFinished) {
                            Icon(Icons.Regular.Delete, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(strings.transferQueueClear, style = FluentTheme.typography.caption)
                        }
                    }
                }

                IconButton(onClick = onToggleExpand, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = if (expanded) Icons.Regular.ChevronDown else Icons.Regular.ChevronUp,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = strings.transferQueueTitle(tasks.size),
                            style = FluentTheme.typography.bodyStrong
                        )
                        if (finishedCount > 0) {
                            TextButton(onClick = onClearFinished) {
                                Text(strings.transferQueueClear, style = FluentTheme.typography.caption)
                            }
                        }
                    }
                    ScrollableList(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(tasks, key = { it.id }) { task ->
                            TransferTaskRow(
                                task = task,
                                strings = strings,
                                onCancel = { onCancelTask(task.id) },
                                onRetry = { onRetryTask(task.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TransferTaskRow(
    task: TransferTask,
    strings: Strings,
    onCancel: () -> Unit,
    onRetry: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = FluentTheme.colors.subtleFill.secondary)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = if (task.direction == TransferDirection.UPLOAD) Icons.Regular.ArrowUpload else Icons.Regular.ArrowDownload,
                contentDescription = null,
                tint = when (task.status) {
                    TransferTaskStatus.FAILED -> FluentTheme.colors.system.critical
                    TransferTaskStatus.COMPLETED -> FluentTheme.colors.system.success
                    else -> FluentTheme.colors.text.accent.primary
                },
                modifier = Modifier.size(16.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = task.title,
                    style = FluentTheme.typography.caption,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subtitle = when (task.status) {
                    TransferTaskStatus.QUEUED -> strings.transferStatusQueued
                    TransferTaskStatus.RUNNING -> formatTransferSummary(task, strings)
                    TransferTaskStatus.COMPLETED -> if (task.skippedItems == 0) strings.transferComplete
                    else "${strings.transferComplete} · ${strings.transferSkipped(task.skippedItems)}"
                    TransferTaskStatus.FAILED -> task.errorMessage ?: strings.transferStatusFailed
                    TransferTaskStatus.CANCELLED -> strings.transferStatusCancelled
                }
                Text(
                    text = subtitle,
                    style = FluentTheme.typography.caption,
                    color = if (task.status == TransferTaskStatus.FAILED) {
                        FluentTheme.colors.system.critical
                    } else {
                        FluentTheme.colors.text.text.secondary
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                task.deviceId?.let { deviceId ->
                    Text(strings.transferDevice(deviceId), style = FluentTheme.typography.caption)
                }
                if (task.routes.isNotEmpty()) {
                    var routesExpanded by remember(task.id) { mutableStateOf(false) }
                    val visibleRoutes = if (routesExpanded) task.routes.take(50) else task.routes.take(3)
                    SelectionContainer {
                        Column {
                            visibleRoutes.forEach { route ->
                                Text(
                                    text = route.source,
                                    style = FluentTheme.typography.caption,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "→ ${route.destination}",
                                    style = FluentTheme.typography.caption,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    if (task.routes.size > 3) {
                        TextButton(onClick = { routesExpanded = !routesExpanded }) {
                            Text(
                                text = if (routesExpanded) {
                                    strings.transferCollapseRoutes
                                } else {
                                    strings.transferMoreRoutes(task.routes.size - 3)
                                },
                                style = FluentTheme.typography.caption,
                                color = FluentTheme.colors.text.accent.primary
                            )
                        }
                    }
                }
                if (task.status == TransferTaskStatus.RUNNING) {
                    Spacer(Modifier.height(4.dp))
                    if (task.totalBytes > 0L || task.totalItems > 1 || task.currentItemPercent != null) {
                        LinearProgressIndicator(
                            progress = { task.fraction },
                            modifier = Modifier.fillMaxWidth().height(3.dp)
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(3.dp))
                    }
                }
            }

            if (!task.isTerminal) {
                IconButton(onClick = onCancel, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Regular.Dismiss, contentDescription = strings.fileCancel, modifier = Modifier.size(14.dp))
                }
            } else if (task.status == TransferTaskStatus.FAILED && task.retryPayload != null) {
                IconButton(onClick = onRetry, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Regular.ArrowClockwise, contentDescription = strings.transferRetry, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}

private fun formatTransferSummary(task: TransferTask, strings: Strings): String {
    val parts = mutableListOf<String>()
    if (task.totalBytes > 0L) {
        parts += "${formatBytes(task.bytesTransferred)} / ${formatBytes(task.totalBytes)} (${(task.fraction * 100).toInt()}%)"
    } else if (task.totalItems > 1) {
        parts += "${task.completedItems}/${task.totalItems}"
    } else {
        parts += strings.transferInProgress((task.fraction * 100).toInt())
    }
    if (task.speedBytesPerSec > 0L) {
        parts += "${formatBytes(task.speedBytesPerSec)}/s"
    }
    task.etaSeconds?.let { eta ->
        if (eta > 0) parts += formatEta(eta)
    }
    return parts.joinToString(" · ")
}

private fun formatEta(seconds: Long): String {
    val m = seconds / 60
    val s = seconds % 60
    return if (m > 0) "${m}m${s}s" else "${s}s"
}
