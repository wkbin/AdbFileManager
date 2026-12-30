package view.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.composefluent.FluentTheme
import io.github.composefluent.component.Icon
import io.github.composefluent.component.Text
import io.github.composefluent.icons.Icons
import io.github.composefluent.icons.regular.ArrowDownload
import io.github.composefluent.icons.regular.Dismiss
import io.github.composefluent.icons.regular.Search
import io.github.composefluent.icons.regular.Storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import model.AppSettings
import model.StringsManager
import utils.SqliteReader
import view.fluent.AlertDialog
import view.fluent.CircularProgressIndicator
import view.fluent.DialogSurface
import view.fluent.FilterChip
import view.fluent.HorizontalDivider
import view.fluent.IconButton
import view.fluent.OutlinedButton
import view.fluent.OutlinedTextField
import view.fluent.ScrollableList
import view.fluent.TextButton
import view.fluent.VerticalDivider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date

private const val SQLITE_PAGE_LIMIT = 100

@Composable
fun SqlitePreviewDialog(
    visible: Boolean,
    dbName: String,
    dbFile: File?,
    isLoading: Boolean,
    error: String?,
    onExportSuccess: () -> Unit = {},
    onDismiss: () -> Unit
) {
    if (!visible) return

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        SqlitePreviewDialogContent(
            dbName = dbName,
            dbFile = dbFile,
            isLoading = isLoading,
            error = error,
            onExportSuccess = onExportSuccess,
            onDismiss = onDismiss
        )
    }
}

@Composable
internal fun SqlitePreviewDialogContent(
    dbName: String,
    dbFile: File?,
    isLoading: Boolean,
    error: String?,
    initialShowSchema: Boolean = false,
    onExportSuccess: () -> Unit = {},
    onDismiss: () -> Unit = {}
) {
    val strings by StringsManager.strings.collectAsState()
    val scope = rememberCoroutineScope()
    var tables by remember(dbFile) { mutableStateOf<List<SqliteReader.TableSchema>>(emptyList()) }
    var selectedTable by remember(dbFile) { mutableStateOf<SqliteReader.TableSchema?>(null) }
    var pageData by remember(dbFile) { mutableStateOf<SqliteReader.TablePageData?>(null) }
    var pageOffset by remember(dbFile) { mutableIntStateOf(0) }
    var filterQuery by remember(dbFile) { mutableStateOf("") }
    var showSchema by remember(dbFile) { mutableStateOf(initialShowSchema) }
    var parseError by remember(dbFile) { mutableStateOf<String?>(null) }
    var csvExportMessage by remember(dbFile) { mutableStateOf<String?>(null) }
    var csvExportFailed by remember(dbFile) { mutableStateOf(false) }
    var inspectedCell by remember(dbFile) { mutableStateOf<Pair<String, String>?>(null) }
    val horizontalScrollState = rememberScrollState()

    LaunchedEffect(dbFile) {
        if (dbFile == null) {
            tables = emptyList()
            selectedTable = null
            pageData = null
            parseError = null
            csvExportMessage = null
            return@LaunchedEffect
        }
        parseError = null
        csvExportMessage = null
        val loaded = withContext(Dispatchers.IO) { runCatching { SqliteReader.listTables(dbFile) } }
        loaded.onSuccess { list ->
            tables = list
            selectedTable = list.firstOrNull()
            pageOffset = 0
        }.onFailure { err ->
            parseError = err.message ?: strings.sqliteReadFailed
        }
    }

    LaunchedEffect(dbFile, selectedTable, pageOffset, filterQuery) {
        val file = dbFile ?: return@LaunchedEffect
        val table = selectedTable ?: run {
            pageData = null
            return@LaunchedEffect
        }
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                SqliteReader.readTablePage(
                    dbFile = file,
                    table = table,
                    offset = pageOffset,
                    limit = SQLITE_PAGE_LIMIT,
                    filterQuery = filterQuery
                )
            }
        }
        loaded.onSuccess { pageData = it }
            .onFailure { parseError = it.message ?: strings.sqliteReadFailed }
    }

    DialogSurface(
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .widthIn(max = 1080.dp)
                .fillMaxWidth()
                .heightIn(max = 800.dp)
                .fillMaxHeight(0.88f),
            shape = FluentTheme.shapes.overlay
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(20.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Regular.Storage,
                        contentDescription = null,
                        tint = FluentTheme.colors.text.accent.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = strings.sqliteTitle(dbName),
                        style = FluentTheme.typography.subtitle,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Regular.Dismiss, contentDescription = strings.appClose)
                    }
                }

                Spacer(Modifier.height(10.dp))
                HorizontalDivider()

                when {
                    isLoading -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    error != null || parseError != null -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(error ?: parseError.orEmpty(), color = FluentTheme.colors.system.critical)
                        }
                    }
                    tables.isEmpty() -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(strings.sqliteNoTables, color = FluentTheme.colors.text.text.secondary)
                        }
                    }
                    else -> {
                        Row(modifier = Modifier.weight(1f).fillMaxWidth().padding(top = 10.dp)) {
                            Column(modifier = Modifier.width(210.dp).fillMaxHeight()) {
                                Text(
                                    text = strings.sqliteTables,
                                    style = FluentTheme.typography.bodyStrong,
                                    modifier = Modifier.padding(bottom = 6.dp)
                                )
                                ScrollableList(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    items(tables, key = { it.name }) { table ->
                                        val isCurrent = table.name == selectedTable?.name
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(
                                                    if (isCurrent) FluentTheme.colors.subtleFill.secondary
                                                    else FluentTheme.colors.background.card.default,
                                                    FluentTheme.shapes.control
                                                )
                                                .clickable {
                                                    selectedTable = table
                                                    pageOffset = 0
                                                    csvExportMessage = null
                                                }
                                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                        ) {
                                            Text(
                                                text = table.name,
                                                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }

                            VerticalDivider(
                                modifier = Modifier.fillMaxHeight().padding(horizontal = 10.dp),
                                thickness = 1.dp,
                                color = FluentTheme.colors.stroke.divider.default
                            )

                            Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                val data = pageData
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "${selectedTable?.name.orEmpty()} · ${strings.sqliteRowCount(data?.totalRows ?: 0)}",
                                        style = FluentTheme.typography.bodyStrong,
                                        modifier = Modifier.weight(1f)
                                    )
                                    FilterChip(
                                        selected = showSchema,
                                        onClick = { showSchema = !showSchema },
                                        label = { Text(strings.sqliteShowSchema) }
                                    )
                                    OutlinedButton(
                                        enabled = dbFile != null && selectedTable != null,
                                        onClick = {
                                            val file = dbFile ?: return@OutlinedButton
                                            val table = selectedTable ?: return@OutlinedButton
                                            scope.launch {
                                                val ts = SimpleDateFormat("yyyyMMdd_HHmmss").format(Date())
                                                val safeName = table.name.replace(Regex("[<>:\"/\\\\|?*]"), "_")
                                                val out = File(AppSettings.getExportDirectory(), "${safeName}_$ts.csv")
                                                val result = withContext(Dispatchers.IO) {
                                                    runCatching { SqliteReader.exportTableCsv(file, table, out, filterQuery) }
                                                }
                                                result.onSuccess {
                                                    csvExportFailed = false
                                                    csvExportMessage = strings.sqliteCsvExported(out.absolutePath)
                                                    onExportSuccess()
                                                }.onFailure { err ->
                                                    csvExportFailed = true
                                                    csvExportMessage = strings.fileExportFailed(err.message.orEmpty())
                                                }
                                            }
                                        }
                                    ) {
                                        Icon(Icons.Regular.ArrowDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(strings.sqliteExportCsv)
                                    }
                                    OutlinedButton(
                                        enabled = pageOffset > 0,
                                        onClick = { pageOffset = (pageOffset - SQLITE_PAGE_LIMIT).coerceAtLeast(0) }
                                    ) {
                                        Text(strings.sqlitePrevPage)
                                    }
                                    OutlinedButton(
                                        enabled = data != null && pageOffset + SQLITE_PAGE_LIMIT < data.totalRows,
                                        onClick = { pageOffset += SQLITE_PAGE_LIMIT }
                                    ) {
                                        Text(strings.sqliteNextPage)
                                    }
                                }

                                OutlinedTextField(
                                    value = filterQuery,
                                    onValueChange = {
                                        filterQuery = it
                                        pageOffset = 0
                                    },
                                    singleLine = true,
                                    placeholder = { Text(strings.sqliteSearchPlaceholder) },
                                    leadingIcon = { Icon(Icons.Regular.Search, contentDescription = null) },
                                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                                )

                                csvExportMessage?.let { msg ->
                                    Text(
                                        text = msg,
                                        color = if (csvExportFailed) FluentTheme.colors.system.critical else FluentTheme.colors.system.success,
                                        style = FluentTheme.typography.caption,
                                        modifier = Modifier.padding(top = 4.dp)
                                    )
                                }

                                if (showSchema && selectedTable != null) {
                                    SelectionContainer {
                                        Text(
                                            text = selectedTable?.sql.orEmpty(),
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 12.sp,
                                            color = FluentTheme.colors.text.text.secondary,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 8.dp)
                                                .background(FluentTheme.colors.background.solid.base, FluentTheme.shapes.control)
                                                .padding(8.dp)
                                        )
                                    }
                                }

                                Spacer(Modifier.height(8.dp))

                                if (data != null) {
                                    val cellWidth = 140.dp
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .border(1.dp, FluentTheme.colors.stroke.divider.default, FluentTheme.shapes.control)
                                            .horizontalScroll(horizontalScrollState)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .background(FluentTheme.colors.subtleFill.secondary)
                                                .padding(vertical = 6.dp, horizontal = 8.dp)
                                        ) {
                                            data.columns.forEach { col ->
                                                Text(
                                                    text = col,
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = 12.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.width(cellWidth).padding(end = 8.dp)
                                                )
                                            }
                                        }
                                        HorizontalDivider()
                                        ScrollableList(modifier = Modifier.fillMaxSize()) {
                                            items(data.rows) { row ->
                                                Row(
                                                    modifier = Modifier
                                                        .padding(vertical = 5.dp, horizontal = 8.dp)
                                                ) {
                                                    row.forEachIndexed { colIndex, cell ->
                                                        val colName = data.columns.getOrElse(colIndex) { "" }
                                                        Text(
                                                            text = cell,
                                                            fontFamily = FontFamily.Monospace,
                                                            fontSize = 12.sp,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier
                                                                .width(cellWidth)
                                                                .clickable { inspectedCell = colName to cell }
                                                                .padding(end = 8.dp)
                                                        )
                                                    }
                                                }
                                                HorizontalDivider()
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

    inspectedCell?.let { (column, value) ->
        AlertDialog(
            onDismissRequest = { inspectedCell = null },
            title = { Text("${strings.sqliteCellDetail} · $column") },
            text = {
                SelectionContainer {
                    Text(
                        text = value,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { inspectedCell = null }) {
                    Text(strings.appClose)
                }
            }
        )
    }
}
