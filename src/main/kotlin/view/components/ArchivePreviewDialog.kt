package view.components

import androidx.compose.foundation.clickable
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.composefluent.FluentTheme
import io.github.composefluent.component.Icon
import io.github.composefluent.component.Text
import io.github.composefluent.icons.Icons
import io.github.composefluent.icons.regular.ArrowDownload
import io.github.composefluent.icons.regular.ArrowUp
import io.github.composefluent.icons.regular.Dismiss
import io.github.composefluent.icons.regular.Document
import io.github.composefluent.icons.regular.Folder
import io.github.composefluent.icons.regular.FolderZip
import io.github.composefluent.icons.regular.Search
import model.StringsManager
import model.formatBytes
import utils.ArchiveEntryInfo
import view.fluent.Card
import view.fluent.CardDefaults
import view.fluent.CircularProgressIndicator
import view.fluent.DialogSurface
import view.fluent.HorizontalDivider
import view.fluent.IconButton
import view.fluent.OutlinedTextField
import view.fluent.ScrollableList
import view.fluent.TextButton

@Composable
fun ArchivePreviewDialog(
    visible: Boolean,
    archiveName: String,
    entries: List<ArchiveEntryInfo>,
    isLoading: Boolean,
    onDismiss: () -> Unit,
    onExtractEntry: (String) -> Unit
) {
    if (!visible) return
    val strings by StringsManager.strings.collectAsState()
    var query by remember(archiveName) { mutableStateOf("") }
    var folder by remember(archiveName) { mutableStateOf("") }

    val filtered = remember(entries, query, folder) {
        val search = query.trim()
        if (search.isNotEmpty()) {
            entries.filter { it.name.startsWith(folder) && it.name.contains(search, ignoreCase = true) }
        } else {
            val children = mutableMapOf<String, ArchiveEntryInfo>()
            for (entry in entries) {
                if (!entry.name.startsWith(folder)) continue
                val relative = entry.name.removePrefix(folder)
                if (relative.isEmpty()) continue
                val childName = relative.substringBefore('/')
                val child = if ('/' in relative) {
                    ArchiveEntryInfo("$folder$childName/", true, 0L, 0L)
                } else entry
                children[child.name] = child
            }
            children.values.sortedWith(compareByDescending<ArchiveEntryInfo> { it.isDirectory }.thenBy { it.name.lowercase() })
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        DialogSurface(
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .widthIn(max = 880.dp)
                .fillMaxWidth()
                .heightIn(max = 720.dp)
                .fillMaxHeight(0.85f),
            shape = FluentTheme.shapes.overlay
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(24.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Regular.FolderZip,
                        contentDescription = null,
                        tint = FluentTheme.colors.text.accent.primary,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.archiveTitle(archiveName),
                            style = FluentTheme.typography.subtitle,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = strings.archiveEntryCount(filtered.size),
                            style = FluentTheme.typography.caption,
                            color = FluentTheme.colors.text.text.secondary
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Regular.Dismiss, contentDescription = strings.appClose)
                    }
                }

                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text(strings.searchPlaceholder) },
                    leadingIcon = { Icon(Icons.Regular.Search, contentDescription = null) }
                )
                Spacer(Modifier.height(12.dp))
                HorizontalDivider()
                if (folder.isNotEmpty()) {
                    TextButton(onClick = {
                        val parent = folder.trimEnd('/').substringBeforeLast('/', "")
                        folder = if (parent.isEmpty()) "" else "$parent/"
                    }) {
                        Icon(Icons.Regular.ArrowUp, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("${strings.archiveParent} · /${folder.trimEnd('/')}")
                    }
                }
                Spacer(Modifier.height(8.dp))

                when {
                    isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                    filtered.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(strings.errorNoFiles, color = FluentTheme.colors.text.text.secondary)
                    }
                    else -> ScrollableList(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(filtered, key = { it.name }) { entry ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = FluentTheme.colors.subtleFill.secondary)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth()
                                        .then(if (entry.isDirectory) Modifier.clickable {
                                            folder = entry.name.trimEnd('/') + "/"
                                            query = ""
                                        } else Modifier)
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = if (entry.isDirectory) Icons.Regular.Folder else Icons.Regular.Document,
                                        contentDescription = null,
                                        tint = if (entry.isDirectory) FluentTheme.colors.text.accent.primary else FluentTheme.colors.text.text.secondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = if (query.isBlank()) entry.name.removePrefix(folder).trimEnd('/') else entry.name,
                                        style = FluentTheme.typography.caption,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (!entry.isDirectory) {
                                        Text(
                                            text = formatBytes(entry.sizeBytes),
                                            style = FluentTheme.typography.caption,
                                            color = FluentTheme.colors.text.text.secondary
                                        )
                                        IconButton(
                                            onClick = { onExtractEntry(entry.name) },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(
                                                Icons.Regular.ArrowDownload,
                                                contentDescription = strings.archiveExtractFile,
                                                modifier = Modifier.size(16.dp)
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
    }
}
