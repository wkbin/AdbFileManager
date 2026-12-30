package view.components

import androidx.compose.runtime.setValue

import androidx.compose.runtime.getValue

import io.github.composefluent.icons.Icons
import io.github.composefluent.icons.regular.ArrowRedo
import io.github.composefluent.icons.regular.ArrowUndo
import io.github.composefluent.icons.regular.Dismiss
import io.github.composefluent.icons.regular.Save
import io.github.composefluent.icons.regular.Search
import io.github.composefluent.icons.regular.TextGrammarWand

import io.github.composefluent.FluentTheme
import io.github.composefluent.component.ScrollbarContainer
import io.github.composefluent.component.rememberScrollbarAdapter
import io.github.composefluent.component.Text
import io.github.composefluent.component.Icon
import view.fluent.*

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import model.StringsManager
import kotlin.math.roundToInt

@Composable
fun CodeEditorDialog(
    visible: Boolean,
    fileName: String,
    initialContent: String,
    onDismiss: () -> Unit,
    onSave: (content: String) -> Unit,
    fileEncoding: String,
    onEncodingChange: (String) -> Unit,
    readOnly: Boolean = false
) {
    if (!visible) return

    var value by remember(fileName, initialContent) {
        mutableStateOf(TextFieldValue(initialContent))
    }
    val undoStack = remember(fileName, initialContent) { mutableStateListOf<TextFieldValue>() }
    val redoStack = remember(fileName, initialContent) { mutableStateListOf<TextFieldValue>() }
    var findText by remember(fileName) { mutableStateOf("") }
    var replaceText by remember(fileName) { mutableStateOf("") }
    var showFind by remember(fileName) { mutableStateOf(false) }
    var showReplace by remember(fileName) { mutableStateOf(false) }
    var showGoToLine by remember(fileName) { mutableStateOf(false) }
    var goToLineText by remember(fileName) { mutableStateOf("") }
    var formatError by remember(fileName) { mutableStateOf<String?>(null) }
    var matchIndex by remember(fileName) { mutableStateOf(-1) }
    var hasSearched by remember(fileName) { mutableStateOf(false) }
    var showEncodingMenu by remember { mutableStateOf(false) }
    var confirmDiscard by remember(fileName) { mutableStateOf(false) }

    val strings by StringsManager.strings.collectAsState()
    val coroutineScope = rememberCoroutineScope()
    val verticalScroll = rememberScrollState()
    val horizontalScroll = rememberScrollState()
    val lineHeight = 20.sp
    val lineHeightPx = with(LocalDensity.current) { lineHeight.toPx() }
    val lineCount = remember(value.text) { value.text.count { it == '\n' } + 1 }
    val hasChanges = !readOnly && value.text != initialContent
    val (caretLine, caretColumn) = remember(value.text, value.selection.end) {
        val caret = value.selection.end.coerceIn(0, value.text.length)
        val line = value.text.substring(0, caret).count { it == '\n' } + 1
        val lastNewline = if (caret == 0) -1 else value.text.lastIndexOf('\n', startIndex = caret - 1)
        line to (caret - lastNewline)
    }
    val colors = EditorSyntaxColors(
        plain = FluentTheme.colors.text.text.primary,
        comment = FluentTheme.colors.text.text.secondary,
        string = FluentTheme.colors.text.accent.primary,
        number = FluentTheme.colors.text.accent.secondary,
        keyword = FluentTheme.colors.text.accent.primary,
        property = FluentTheme.colors.system.critical,
        tag = FluentTheme.colors.text.accent.primary
    )
    val syncHighlighted = remember(value.text, fileName, colors) {
        if (value.text.length <= SYNC_HIGHLIGHT_LIMIT) {
            highlightedText(value.text, fileName, colors)
        } else null
    }
    var asyncHighlighted by remember(fileName) { mutableStateOf<AnnotatedString?>(null) }
    LaunchedEffect(value.text, fileName, colors) {
        if (value.text.length > SYNC_HIGHLIGHT_LIMIT) {
            val snapshot = value.text
            delay(120)
            val computed = withContext(Dispatchers.Default) {
                highlightedText(snapshot, fileName, colors)
            }
            asyncHighlighted = computed
        } else {
            asyncHighlighted = null
        }
    }
    val cachedHighlighted = when {
        syncHighlighted != null -> syncHighlighted
        asyncHighlighted?.text == value.text -> asyncHighlighted!!
        else -> remember(value.text) { AnnotatedString(value.text) }
    }

    fun scrollToOffset(charOffset: Int) {
        val clamped = charOffset.coerceIn(0, value.text.length)
        val zeroBasedLine = value.text.substring(0, clamped).count { it == '\n' }
        val viewport = verticalScroll.viewportSize.takeIf { it > 0 } ?: 400
        val targetPx = ((zeroBasedLine * lineHeightPx) - viewport / 3f)
            .roundToInt()
            .coerceIn(0, verticalScroll.maxValue)
        coroutineScope.launch {
            verticalScroll.animateScrollTo(targetPx)
        }
    }

    fun commit(next: TextFieldValue) {
        if (readOnly) {
            value = value.copy(selection = next.selection)
            return
        }
        formatError = null
        if (next.text != value.text) {
            if (undoStack.lastOrNull() != value) undoStack += value
            if (undoStack.size > HISTORY_LIMIT) undoStack.removeAt(0)
            redoStack.clear()
        }
        value = next
    }

    fun goToLine(lineNumber: Int) {
        if (lineNumber <= 1) {
            value = value.copy(selection = androidx.compose.ui.text.TextRange(0))
            scrollToOffset(0)
            return
        }
        var currentLine = 1
        var idx = 0
        while (idx < value.text.length && currentLine < lineNumber) {
            if (value.text[idx] == '\n') currentLine++
            idx++
        }
        val targetOffset = idx.coerceIn(0, value.text.length)
        value = value.copy(selection = androidx.compose.ui.text.TextRange(targetOffset))
        scrollToOffset(targetOffset)
    }

    fun formatContent(compact: Boolean = false) {
        runCatching { utils.CodeFormatter.format(value.text, fileName, compact) }
            .onSuccess { formatted ->
                if (formatted != value.text) commit(TextFieldValue(formatted))
            }
            .onFailure { err ->
                formatError = strings.editorFormatFailed(err.message ?: "")
            }
    }

    fun undo() {
        if (undoStack.isEmpty()) return
        redoStack += value
        value = undoStack.removeAt(undoStack.lastIndex)
    }

    fun redo() {
        if (redoStack.isEmpty()) return
        undoStack += value
        value = redoStack.removeAt(redoStack.lastIndex)
    }

    fun findNext() {
        if (findText.isEmpty()) return
        hasSearched = true
        val start = if (value.selection.end < value.text.length) value.selection.end else 0
        var found = value.text.indexOf(findText, start, ignoreCase = true)
        if (found < 0 && start > 0) found = value.text.indexOf(findText, 0, ignoreCase = true)
        matchIndex = found
        if (found >= 0) {
            value = value.copy(selection = androidx.compose.ui.text.TextRange(found, found + findText.length))
            scrollToOffset(found)
        }
    }

    fun replaceCurrent() {
        val selection = value.selection
        if (!selection.collapsed && value.text.substring(selection.min, selection.max).equals(findText, ignoreCase = true)) {
            val nextText = value.text.replaceRange(selection.min, selection.max, replaceText)
            commit(TextFieldValue(nextText, androidx.compose.ui.text.TextRange(selection.min + replaceText.length)))
        } else {
            findNext()
        }
    }

    fun replaceAll() {
        if (findText.isEmpty()) return
        val regex = Regex(Regex.escape(findText), RegexOption.IGNORE_CASE)
        val replaced = regex.replace(value.text) { replaceText }
        if (replaced != value.text) commit(TextFieldValue(replaced))
    }

    fun requestClose() {
        if (hasChanges) confirmDiscard = true else onDismiss()
    }

    Window(
        state = rememberWindowState(width = 1100.dp, height = 780.dp),
        title = strings.editorTitleWithName(fileName),
        onCloseRequest = ::requestClose
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = FluentTheme.colors.background.mica.base) {
            Column(modifier = Modifier.fillMaxSize()) {
                EditorToolbar(
                    fileName = fileName,
                    language = syntaxLanguage(fileName),
                    fileEncoding = fileEncoding,
                    canUndo = !readOnly && undoStack.isNotEmpty(),
                    canRedo = !readOnly && redoStack.isNotEmpty(),
                    canFormat = !readOnly && utils.CodeFormatter.canFormat(fileName),
                    showEncodingMenu = showEncodingMenu,
                    encodingEnabled = !hasChanges,
                    onShowEncodingMenu = { showEncodingMenu = it },
                    onEncodingChange = onEncodingChange,
                    onUndo = ::undo,
                    onRedo = ::redo,
                    onFind = { showFind = !showFind },
                    onGoToLine = { showGoToLine = !showGoToLine },
                    onFormat = { formatContent() },
                    onMinify = { formatContent(compact = true) },
                    onDismiss = ::requestClose
                )

                formatError?.let { msg ->
                    Text(
                        text = msg,
                        style = FluentTheme.typography.caption,
                        color = FluentTheme.colors.system.critical,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }

                if (showGoToLine) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = goToLineText,
                            onValueChange = { if (it.all(Char::isDigit)) goToLineText = it },
                            label = { Text(strings.editorLineNumberLabel) },
                            singleLine = true,
                            modifier = Modifier
                                .width(180.dp)
                                .onPreviewKeyEvent { event ->
                                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                    when (event.key) {
                                        Key.Enter, Key.NumPadEnter -> {
                                            goToLineText.toIntOrNull()?.let {
                                                goToLine(it)
                                                showGoToLine = false
                                            }
                                            true
                                        }
                                        Key.Escape -> {
                                            showGoToLine = false
                                            true
                                        }
                                        else -> false
                                    }
                                }
                        )
                        Button(
                            enabled = goToLineText.toIntOrNull() != null,
                            onClick = {
                                goToLineText.toIntOrNull()?.let(::goToLine)
                                showGoToLine = false
                            }
                        ) { Text(strings.editorGoToLine) }
                        IconButton(onClick = { showGoToLine = false }) {
                            Icon(Icons.Regular.Dismiss, strings.editorClose)
                        }
                    }
                }

                if (showFind) {
                    FindReplaceBar(
                        findText = findText,
                        replaceText = replaceText,
                        showReplace = showReplace,
                        showNoMatch = hasSearched && matchIndex < 0,
                        onFindTextChange = { findText = it; matchIndex = -1; hasSearched = false },
                        onReplaceTextChange = { replaceText = it },
                        onFindNext = ::findNext,
                        onToggleReplace = { showReplace = !showReplace },
                        onReplace = ::replaceCurrent,
                        onReplaceAll = ::replaceAll,
                        onClose = { showFind = false }
                    )
                }

                Surface(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(12.dp),
                    shape = FluentTheme.shapes.overlay,
                    color = FluentTheme.colors.background.solid.tertiary
                ) {
                    ScrollbarContainer(adapter = rememberScrollbarAdapter(verticalScroll)) {
                        ScrollbarContainer(adapter = rememberScrollbarAdapter(horizontalScroll), isVertical = false) {
                            Row(modifier = Modifier.fillMaxSize()) {
                                Box(
                                    modifier = Modifier.width(58.dp).fillMaxHeight()
                                        .background(FluentTheme.colors.subtleFill.secondary)
                                ) {
                                    Text(
                                        text = (1..lineCount).joinToString("\n"),
                                        modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 10.dp)
                                            .verticalScroll(verticalScroll),
                                        color = FluentTheme.colors.text.text.secondary,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 13.sp,
                                        lineHeight = lineHeight,
                                        maxLines = lineCount,
                                        overflow = TextOverflow.Visible
                                    )
                                }
                                BasicTextField(
                                    value = value,
                                    onValueChange = ::commit,
                                    modifier = Modifier.fillMaxSize().padding(10.dp)
                                        .verticalScroll(verticalScroll)
                                        .horizontalScroll(horizontalScroll)
                                        .onPreviewKeyEvent { event ->
                                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                            when {
                                                event.isCtrlPressed && event.key == Key.S -> {
                                                    if (hasChanges) onSave(value.text)
                                                    true
                                                }
                                                event.isCtrlPressed && event.key == Key.Z -> { undo(); true }
                                                event.isCtrlPressed && event.key == Key.Y -> { redo(); true }
                                                event.isCtrlPressed && event.key == Key.F -> { showFind = true; true }
                                                event.isCtrlPressed && event.key == Key.G -> { showGoToLine = !showGoToLine; true }
                                                event.key == Key.Tab && !readOnly -> {
                                                    val selection = value.selection
                                                    val next = value.text.replaceRange(selection.min, selection.max, "    ")
                                                    commit(TextFieldValue(next, androidx.compose.ui.text.TextRange(selection.min + 4)))
                                                    true
                                                }
                                                else -> false
                                            }
                                        },
                                    textStyle = TextStyle(
                                        color = colors.plain,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 14.sp,
                                        lineHeight = lineHeight
                                    ),
                                    cursorBrush = SolidColor(FluentTheme.colors.text.accent.primary),
                                    visualTransformation = {
                                        androidx.compose.ui.text.input.TransformedText(
                                            cachedHighlighted,
                                            androidx.compose.ui.text.input.OffsetMapping.Identity
                                        )
                                    }
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = strings.editorPosition(caretLine, caretColumn, lineCount, value.text.length),
                        style = FluentTheme.typography.caption,
                        color = FluentTheme.colors.text.text.secondary,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (hasChanges) Text(strings.editorModified, color = FluentTheme.colors.text.accent.primary)
                    OutlinedButton(onClick = ::requestClose) { Text(strings.fileCancel) }
                    Button(onClick = { onSave(value.text) }, enabled = hasChanges) {
                        Icon(Icons.Regular.Save, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(strings.fileSave)
                    }
                }
            }

            if (confirmDiscard) {
                AlertDialog(
                    onDismissRequest = { confirmDiscard = false },
                    title = { Text(strings.editorDiscardTitle) },
                    text = { Text(strings.editorDiscardMessage) },
                    confirmButton = {
                        Button(onClick = onDismiss) { Text(strings.editorDiscard) }
                    },
                    dismissButton = {
                        TextButton(onClick = { confirmDiscard = false }) { Text(strings.editorContinueEditing) }
                    }
                )
            }
        }
    }
}

@Composable
private fun EditorToolbar(
    fileName: String,
    language: String,
    fileEncoding: String,
    canUndo: Boolean,
    canRedo: Boolean,
    canFormat: Boolean,
    showEncodingMenu: Boolean,
    encodingEnabled: Boolean,
    onShowEncodingMenu: (Boolean) -> Unit,
    onEncodingChange: (String) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onFind: () -> Unit,
    onGoToLine: () -> Unit,
    onFormat: () -> Unit,
    onMinify: () -> Unit,
    onDismiss: () -> Unit
) {
    val strings by StringsManager.strings.collectAsState()
    Surface() {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(fileName, style = FluentTheme.typography.bodyStrong, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(language, style = FluentTheme.typography.caption, color = FluentTheme.colors.text.accent.primary)
            }
            if (canFormat) {
                TextButton(onClick = onFormat) { Text(strings.editorFormatCode) }
                TextButton(onClick = onMinify) { Text(strings.editorMinifyCode) }
            }
            TextButton(onClick = onGoToLine) { Text(strings.editorGoToLine) }
            IconButton(onClick = onUndo, enabled = canUndo) { Icon(Icons.Regular.ArrowUndo, strings.editorUndo) }
            IconButton(onClick = onRedo, enabled = canRedo) { Icon(Icons.Regular.ArrowRedo, strings.editorRedo) }
            IconButton(onClick = onFind) { Icon(Icons.Regular.Search, strings.editorFind) }
            Box {
                TextButton(
                    onClick = { onShowEncodingMenu(true) },
                    enabled = encodingEnabled
                ) { Text(fileEncoding) }
                DropdownMenu(expanded = showEncodingMenu, onDismissRequest = { onShowEncodingMenu(false) }) {
                    ENCODINGS.forEach { encoding ->
                        DropdownMenuItem(text = { Text(encoding) }, onClick = {
                            onEncodingChange(encoding)
                            onShowEncodingMenu(false)
                        })
                    }
                }
            }
            IconButton(onClick = onDismiss) { Icon(Icons.Regular.Dismiss, strings.editorClose) }
        }
    }
}

@Composable
private fun FindReplaceBar(
    findText: String,
    replaceText: String,
    showReplace: Boolean,
    showNoMatch: Boolean,
    onFindTextChange: (String) -> Unit,
    onReplaceTextChange: (String) -> Unit,
    onFindNext: () -> Unit,
    onToggleReplace: () -> Unit,
    onReplace: () -> Unit,
    onReplaceAll: () -> Unit,
    onClose: () -> Unit
) {
    val strings by StringsManager.strings.collectAsState()
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = findText,
                onValueChange = onFindTextChange,
                label = { Text(strings.editorFind) },
                singleLine = true,
                modifier = Modifier
                    .width(240.dp)
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.Enter, Key.NumPadEnter -> {
                                if (findText.isNotEmpty()) onFindNext()
                                true
                            }
                            Key.Escape -> {
                                onClose()
                                true
                            }
                            else -> false
                        }
                    }
            )
            IconButton(onClick = onFindNext, enabled = findText.isNotEmpty()) { Icon(Icons.Regular.Search, strings.editorFindNext) }
            IconButton(onClick = onToggleReplace) { Icon(Icons.Regular.TextGrammarWand, strings.editorReplace) }
        }
        if (showReplace) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = replaceText,
                    onValueChange = onReplaceTextChange,
                    label = { Text(strings.editorReplaceWith) },
                    singleLine = true,
                    modifier = Modifier
                        .width(240.dp)
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (event.key) {
                                Key.Enter, Key.NumPadEnter -> {
                                    if (findText.isNotEmpty()) onReplace()
                                    true
                                }
                                Key.Escape -> {
                                    onClose()
                                    true
                                }
                                else -> false
                            }
                        }
                )
                TextButton(onClick = onReplace, enabled = findText.isNotEmpty()) { Text(strings.editorReplace) }
                TextButton(onClick = onReplaceAll, enabled = findText.isNotEmpty()) { Text(strings.editorReplaceAll) }
            }
        }
        if (findText.isNotEmpty() && showNoMatch) Text(strings.editorNoMatch, color = FluentTheme.colors.system.critical)
        IconButton(onClick = onClose, modifier = Modifier.align(Alignment.Bottom)) { Icon(Icons.Regular.Dismiss, strings.editorCloseFind) }
    }
}

private val ENCODINGS = listOf("UTF-8", "GBK", "GB18030", "GB2312", "UTF-16", "UTF-32", "ISO-8859-1", "BIG5", "Shift-JIS", "EUC-JP", "EUC-KR")
private const val HISTORY_LIMIT = 100
private const val SYNC_HIGHLIGHT_LIMIT = 32_000
