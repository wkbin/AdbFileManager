package view.components

import io.github.composefluent.icons.Icons
import io.github.composefluent.icons.regular.ArrowClockwise
import io.github.composefluent.icons.regular.Cast
import io.github.composefluent.icons.regular.ErrorCircle
import io.github.composefluent.icons.regular.Settings

import io.github.composefluent.FluentTheme
import io.github.composefluent.component.Text
import io.github.composefluent.component.Icon
import view.fluent.*

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import model.StringsManager
import model.formatBytes
import view.state.ScrcpyPhase

@Composable
fun ScrcpyDialog(
    visible: Boolean,
    phase: ScrcpyPhase,
    downloadProgress: Float,
    downloadedBytes: Long,
    totalBytes: Long,
    statusText: String,
    version: String,
    error: String?,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit
) {
    if (!visible) return
    val strings by StringsManager.strings.collectAsState()

    Dialog(
        onDismissRequest = {
            // 仅在非下载中状态允许关闭
            if (phase != ScrcpyPhase.DOWNLOADING && phase != ScrcpyPhase.EXTRACTING) {
                onDismiss()
            }
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        DialogSurface(
            modifier = Modifier
                .width(420.dp)
                .wrapContentHeight(),
            shape = FluentTheme.shapes.overlay,

            color = FluentTheme.colors.background.solid.tertiary
        ) {
            Column(
                modifier = Modifier.padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                // 标题行
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        Icons.Regular.Cast,
                        contentDescription = null,
                        tint = FluentTheme.colors.text.accent.primary,
                        modifier = Modifier.size(24.dp)
                    )
                    Column {
                        Text(
                            text = strings.scrcpyDialogTitle,
                            style = FluentTheme.typography.subtitle,
                            color = FluentTheme.colors.text.text.primary
                        )
                        if (version.isNotEmpty()) {
                            Text(
                                text = "v$version",
                                style = FluentTheme.typography.caption,
                                color = FluentTheme.colors.text.text.secondary
                            )
                        }
                    }
                }

                HorizontalDivider()

                // 主体内容
                when (phase) {
                    ScrcpyPhase.CHECKING -> {
                        CheckingPhaseContent(statusText)
                    }
                    ScrcpyPhase.DOWNLOADING -> {
                        DownloadingPhaseContent(downloadProgress, downloadedBytes, totalBytes, statusText)
                    }
                    ScrcpyPhase.EXTRACTING -> {
                        ExtractingPhaseContent(statusText)
                    }
                    ScrcpyPhase.ERROR -> {
                        ErrorPhaseContent(
                            errorMessage = error ?: strings.scrcpyUnknownError,
                            onRetry = onRetry,
                            onDismiss = onDismiss,
                            onOpenSettings = onOpenSettings
                        )
                    }
                    ScrcpyPhase.IDLE -> {
                        CheckingPhaseContent(strings.scrcpyInitializing)
                    }
                }
            }
        }
    }
}

@Composable
private fun CheckingPhaseContent(statusText: String) {
    val strings by StringsManager.strings.collectAsState()
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(48.dp),
            strokeWidth = 3.dp
        )
        Text(
            text = statusText.ifEmpty { strings.scrcpyChecking },
            style = FluentTheme.typography.body,
            color = FluentTheme.colors.text.text.secondary,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun DownloadingPhaseContent(
    progress: Float,
    downloadedBytes: Long,
    totalBytes: Long,
    statusText: String
) {
    val strings by StringsManager.strings.collectAsState()
    val animatedProgress by animateFloatAsState(
        targetValue = progress,
        animationSpec = tween(durationMillis = 200),
        label = "download_progress"
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = statusText.ifEmpty { "${strings.scrcpyDownloading}…" },
            style = FluentTheme.typography.body,
            color = FluentTheme.colors.text.text.primary
        )
        LinearProgressIndicator(
            progress = { animatedProgress },
            modifier = Modifier.fillMaxWidth().height(8.dp),

            color = FluentTheme.colors.text.accent.primary
        )
        Text(
            text = buildString {
                append("${(animatedProgress * 100).toInt()}%")
                if (totalBytes > 0) {
                    append("  ·  ${formatBytes(downloadedBytes)} / ${formatBytes(totalBytes)}")
                }
            },
            style = FluentTheme.typography.caption,
            color = FluentTheme.colors.text.text.secondary
        )
        Text(
            text = strings.scrcpyKeepOpenHint,
            style = FluentTheme.typography.caption,
            color = FluentTheme.colors.text.text.secondary,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun ExtractingPhaseContent(statusText: String) {
    val strings by StringsManager.strings.collectAsState()
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(48.dp),
            strokeWidth = 3.dp
        )
        Text(
            text = statusText.ifEmpty { strings.scrcpyExtracting },
            style = FluentTheme.typography.body,
            color = FluentTheme.colors.text.text.secondary,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun ErrorPhaseContent(
    errorMessage: String,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val strings by StringsManager.strings.collectAsState()
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(
            Icons.Regular.ErrorCircle,
            contentDescription = null,
            tint = FluentTheme.colors.system.critical,
            modifier = Modifier.size(48.dp)
        )
        Text(
            text = strings.scrcpyDownloadFailedTitle,
            style = FluentTheme.typography.bodyStrong,
            color = FluentTheme.colors.system.critical
        )
        Surface(
            color = FluentTheme.colors.system.criticalBackground.copy(alpha = 0.4f),
            shape = FluentTheme.shapes.overlay
        ) {
            Text(
                text = errorMessage,
                style = FluentTheme.typography.caption.copy(fontFamily = FontFamily.Monospace),
                color = FluentTheme.colors.system.critical,
                modifier = Modifier.padding(12.dp),
                textAlign = TextAlign.Start
            )
        }
        Text(
            text = strings.scrcpyErrorGuidance,
            style = FluentTheme.typography.caption,
            color = FluentTheme.colors.text.text.secondary,
            textAlign = TextAlign.Center
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedButton(onClick = onDismiss) {
                Text(strings.appClose)
            }
            OutlinedButton(onClick = onOpenSettings) {
                Icon(Icons.Regular.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(strings.scrcpySpecifyPath)
            }
            Button(onClick = onRetry) {
                Icon(
                    Icons.Regular.ArrowClockwise,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(strings.commonRetry)
            }
        }
    }
}
