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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.composefluent.FluentTheme
import io.github.composefluent.component.Icon
import io.github.composefluent.component.Text
import io.github.composefluent.icons.Icons
import io.github.composefluent.icons.regular.ArrowDownload
import io.github.composefluent.icons.regular.Code
import io.github.composefluent.icons.regular.Delete
import io.github.composefluent.icons.regular.Dismiss
import io.github.composefluent.icons.regular.Pause
import io.github.composefluent.icons.regular.Play
import io.github.composefluent.icons.regular.Search
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import model.AppSettings
import model.LogLevel
import model.LogcatEntry
import model.LogcatParser
import model.StringsManager
import view.fluent.DialogSurface
import view.fluent.FilterChip
import view.fluent.HorizontalDivider
import view.fluent.IconButton
import view.fluent.OutlinedButton
import view.fluent.OutlinedTextField
import view.fluent.ScrollableList
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date

@Composable
fun LogcatDialog(
    visible: Boolean,
    logcatFlowProvider: () -> Flow<String>,
    loadProcesses: suspend () -> Map<String, String>,
    onClearDeviceLogcat: suspend () -> Unit,
    onExportSuccess: (String) -> Unit,
    onDismiss: () -> Unit
) {
    if (!visible) return

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        DialogSurface(
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .widthIn(max = 1080.dp)
                .fillMaxWidth()
                .heightIn(max = 800.dp)
                .fillMaxHeight(0.9f),
            shape = FluentTheme.shapes.overlay
        ) {
            LogcatPanel(
                streamKey = visible,
                logcatFlowProvider = logcatFlowProvider,
                loadProcesses = loadProcesses,
                onClearDeviceLogcat = onClearDeviceLogcat,
                onExportSuccess = onExportSuccess,
                onDismiss = onDismiss,
                modifier = Modifier.fillMaxSize().padding(20.dp)
            )
        }
    }
}

@Composable
fun LogcatPanel(
    streamKey: Any?,
    logcatFlowProvider: () -> Flow<String>,
    loadProcesses: suspend () -> Map<String, String>,
    onClearDeviceLogcat: suspend () -> Unit,
    onExportSuccess: (String) -> Unit,
    onDismiss: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val strings by StringsManager.strings.collectAsState()
    val entries = remember(streamKey) { mutableStateListOf<LogcatEntry>() }
    var entriesRevision by remember(streamKey) { mutableStateOf(0) }
    var minLevel by remember { mutableStateOf(LogLevel.VERBOSE) }
    var filterQuery by remember { mutableStateOf("") }
    var processQuery by remember { mutableStateOf("") }
    var processes by remember { mutableStateOf(emptyMap<String, String>()) }
    var paused by remember { mutableStateOf(false) }
    var autoScroll by remember { mutableStateOf(true) }
    var exportError by remember { mutableStateOf<String?>(null) }
    var exportSuccessPath by remember { mutableStateOf<String?>(null) }
    var filteredEntries by remember(streamKey) { mutableStateOf<List<LogcatEntry>>(emptyList()) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(streamKey) {
        entries.clear()
        filteredEntries = emptyList()
        entriesRevision++
        var nextId = 1L
        val lineChannel = Channel<String>( capacity = Channel.BUFFERED )
        val collectorJob = launch(Dispatchers.IO) {
            try {
                logcatFlowProvider().collect { line ->
                    if (!paused) {
                        lineChannel.send(line)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // The device may disconnect while the panel is open.
            } finally {
                lineChannel.close()
            }
        }
        try {
            val batch = ArrayList<LogcatEntry>(256)
            while (isActive) {
                val first = lineChannel.receiveCatching().getOrNull() ?: break
                batch.clear()
                batch.add(LogcatParser.parseLine(nextId++, first))
                val deadlineNs = System.nanoTime() + 75_000_000L // 75ms coalescing window
                while (batch.size < 500 && System.nanoTime() < deadlineNs) {
                    val extra = lineChannel.tryReceive().getOrNull() ?: break
                    batch.add(LogcatParser.parseLine(nextId++, extra))
                }
                if (!paused && batch.isNotEmpty()) {
                    entries.addAll(batch)
                    if (entries.size > MAX_LOGCAT_ENTRIES) {
                        entries.removeRange(0, entries.size - MAX_LOGCAT_ENTRIES)
                    }
                    entriesRevision++
                }
            }
        } finally {
            collectorJob.cancel()
        }
    }

    LaunchedEffect(streamKey, processQuery.isNotBlank()) {
        if (processQuery.isBlank()) return@LaunchedEffect
        while (true) {
            try {
                processes = withContext(Dispatchers.IO) { loadProcesses() }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                processes = emptyMap()
            }
            delay(2_000)
        }
    }

    LaunchedEffect(entriesRevision, minLevel, filterQuery, processQuery, processes) {
        val snapshot = entries.toList()
        val q = filterQuery.trim()
        val process = processQuery.trim()
        val procSnapshot = processes
        val levelSnap = minLevel
        filteredEntries = withContext(Dispatchers.Default) {
            if (levelSnap == LogLevel.VERBOSE && q.isEmpty() && process.isEmpty()) {
                snapshot
            } else {
                snapshot.filter { entry ->
                    entry.level.priority >= levelSnap.priority &&
                        (process.isEmpty() || if (process.all(Char::isDigit)) {
                            entry.pid == process
                        } else {
                            procSnapshot[entry.pid]?.let { it == process || it.startsWith("$process:") } == true
                        }) &&
                        (q.isEmpty() ||
                            entry.tag.contains(q, ignoreCase = true) ||
                            entry.message.contains(q, ignoreCase = true) ||
                            entry.pid.contains(q, ignoreCase = true))
                }
            }
        }
    }

    LaunchedEffect(filteredEntries.lastOrNull()?.id, autoScroll) {
        if (autoScroll && filteredEntries.isNotEmpty()) {
            listState.scrollToItem(filteredEntries.lastIndex)
        }
    }

    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                Icons.Regular.Code,
                contentDescription = null,
                tint = FluentTheme.colors.text.accent.primary,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = strings.logcatTitle,
                style = FluentTheme.typography.subtitle,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(onClick = { paused = !paused }) {
                Icon(
                    imageVector = if (paused) Icons.Regular.Play else Icons.Regular.Pause,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(if (paused) strings.logcatResume else strings.logcatPause)
            }
            OutlinedButton(onClick = {
                entries.clear()
                filteredEntries = emptyList()
                entriesRevision++
                scope.launch(Dispatchers.IO) { runCatching { onClearDeviceLogcat() } }
            }) {
                Icon(Icons.Regular.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(strings.commonClear)
            }
            OutlinedButton(onClick = {
                scope.launch {
                    exportError = null
                    exportSuccessPath = null
                    try {
                        val outFile = withContext(Dispatchers.IO) {
                            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS").format(Date())
                            File(AppSettings.getExportDirectory(), "logcat_$timestamp.log").apply {
                                writeText(filteredEntries.joinToString("\n") { it.rawLine })
                            }
                        }
                        exportSuccessPath = outFile.absolutePath
                        onExportSuccess(outFile.absolutePath)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        exportError = strings.fileExportFailed(error.message.orEmpty())
                    }
                }
            }) {
                Icon(Icons.Regular.ArrowDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(strings.logcatExport)
            }
            if (onDismiss != null) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Regular.Dismiss, contentDescription = strings.appClose)
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = filterQuery,
                onValueChange = { filterQuery = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                placeholder = { Text(strings.logcatFilterPlaceholder) },
                leadingIcon = { Icon(Icons.Regular.Search, contentDescription = null) }
            )
            LogLevel.entries.forEach { level ->
                FilterChip(
                    selected = minLevel == level,
                    onClick = { minLevel = level },
                    label = { Text(level.label) }
                )
            }
            FilterChip(
                selected = autoScroll,
                onClick = { autoScroll = !autoScroll },
                label = { Text(strings.logcatAutoScroll) }
            )
        }

        OutlinedTextField(
            value = processQuery,
            onValueChange = { processQuery = it },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            singleLine = true,
            placeholder = { Text(strings.logcatProcessFilter) }
        )
        exportError?.let { Text(it, color = FluentTheme.colors.system.critical) }
        exportSuccessPath?.let { path ->
            Text(
                text = strings.logcatExportedInline(path),
                color = FluentTheme.colors.system.success,
                style = FluentTheme.typography.caption,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        Spacer(Modifier.height(10.dp))
        HorizontalDivider()

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(FluentTheme.colors.background.solid.base)
                .padding(8.dp)
        ) {
            ScrollableList(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                items(filteredEntries, key = { it.id }) { entry ->
                    SelectionContainer {
                        Text(
                            text = entry.rawLine,
                            color = logLevelColor(entry.level),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    }
                }
            }
        }
    }
}

private const val MAX_LOGCAT_ENTRIES = 3000

@Composable
private fun logLevelColor(level: LogLevel): Color = when (level) {
    LogLevel.VERBOSE -> FluentTheme.colors.text.text.secondary
    LogLevel.DEBUG -> FluentTheme.colors.text.accent.secondary
    LogLevel.INFO -> FluentTheme.colors.text.text.primary
    LogLevel.WARN -> Color(0xFFD97706)
    LogLevel.ERROR, LogLevel.ASSERT -> FluentTheme.colors.system.critical
}
