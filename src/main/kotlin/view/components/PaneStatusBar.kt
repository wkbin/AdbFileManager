package view.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.composefluent.FluentTheme
import io.github.composefluent.component.Text
import model.FileItem
import model.StringsManager
import model.formatBytes
import view.fluent.HorizontalDivider
import view.fluent.Surface

@Composable
fun PaneStatusBar(
    items: List<FileItem>,
    selectedNames: Set<String> = emptySet(),
    modifier: Modifier = Modifier
) {
    val strings by StringsManager.strings.collectAsState()
    val (folderCount, fileCount, totalBytes) = remember(items) {
        var folders = 0
        var files = 0
        var bytes = 0L
        for (item in items) {
            if (item.isDir) {
                folders++
            } else {
                files++
                bytes += item.sizeBytes
            }
        }
        Triple(folders, files, bytes)
    }
    val (selectedCount, selectedBytes) = remember(items, selectedNames) {
        if (selectedNames.isEmpty()) {
            0 to 0L
        } else {
            var count = 0
            var bytes = 0L
            for (item in items) {
                if (item.fileName in selectedNames) {
                    count++
                    if (!item.isDir) {
                        bytes += item.sizeBytes
                    }
                }
            }
            count to bytes
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = FluentTheme.colors.subtleFill.secondary
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(
                thickness = 1.dp,
                color = FluentTheme.colors.stroke.divider.default
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = strings.statusBarSummary(folderCount, fileCount, formatBytes(totalBytes)),
                    style = FluentTheme.typography.caption,
                    color = FluentTheme.colors.text.text.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (selectedCount > 0) {
                    Text(
                        text = strings.statusBarSelectedSummary(selectedCount, formatBytes(selectedBytes)),
                        style = FluentTheme.typography.caption,
                        color = FluentTheme.colors.text.accent.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
