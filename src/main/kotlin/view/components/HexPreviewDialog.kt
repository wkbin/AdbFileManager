package view.components

import androidx.compose.foundation.background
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import io.github.composefluent.icons.regular.Copy
import io.github.composefluent.icons.regular.Dismiss
import io.github.composefluent.icons.regular.Document
import model.StringsManager
import utils.HexDumpUtils
import view.fluent.CircularProgressIndicator
import view.fluent.DialogSurface
import view.fluent.HorizontalDivider
import view.fluent.IconButton
import view.fluent.OutlinedButton
import view.fluent.ScrollableList

class HexPreviewPayload(
    val bytes: ByteArray,
    val truncated: Boolean
)

@Composable
fun HexPreviewDialog(
    visible: Boolean,
    fileName: String,
    payload: HexPreviewPayload?,
    isLoading: Boolean,
    error: String?,
    onDismiss: () -> Unit
) {
    if (!visible) return

    val strings by StringsManager.strings.collectAsState()
    val horizontalScrollState = rememberScrollState()
    val bytes = payload?.bytes
    val truncated = payload?.truncated == true
    val lines = remember(payload) {
        if (bytes == null) emptyList() else HexDumpUtils.formatLines(bytes)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        DialogSurface(
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .widthIn(max = 960.dp)
                .fillMaxWidth()
                .heightIn(max = 760.dp)
                .fillMaxHeight(0.85f),
            shape = FluentTheme.shapes.overlay
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(20.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Regular.Document,
                        contentDescription = null,
                        tint = FluentTheme.colors.text.accent.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.hexPreviewTitle(fileName),
                            style = FluentTheme.typography.subtitle,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (bytes != null) {
                            Text(
                                text = strings.hexPreviewSummary(bytes.size, truncated),
                                style = FluentTheme.typography.caption,
                                color = FluentTheme.colors.text.text.secondary
                            )
                        }
                    }
                    OutlinedButton(
                        enabled = bytes != null && bytes.isNotEmpty(),
                        onClick = {
                            bytes?.let {
                                val selection = java.awt.datatransfer.StringSelection(HexDumpUtils.formatPlainText(it))
                                runCatching {
                                    java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(selection, null)
                                }
                            }
                        }
                    ) {
                        Icon(Icons.Regular.Copy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.hexPreviewCopyHex)
                    }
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
                    error != null -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(error, color = FluentTheme.colors.system.critical)
                        }
                    }
                    lines.isEmpty() -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(strings.hexPreviewEmpty, color = FluentTheme.colors.text.text.secondary)
                        }
                    }
                    else -> {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                                .background(FluentTheme.colors.background.solid.base, FluentTheme.shapes.control)
                                .horizontalScroll(horizontalScrollState)
                                .padding(10.dp)
                        ) {
                            SelectionContainer {
                                ScrollableList(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    items(lines, key = { it.offsetHex }) { line ->
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = line.offsetHex,
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 12.sp,
                                                color = FluentTheme.colors.text.accent.primary,
                                                modifier = Modifier.width(82.dp)
                                            )
                                            Text(
                                                text = line.hexBytes.padEnd(49, ' '),
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 12.sp,
                                                color = FluentTheme.colors.text.text.primary,
                                                modifier = Modifier.width(380.dp)
                                            )
                                            Text(
                                                text = "|${line.asciiText}|",
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 12.sp,
                                                color = FluentTheme.colors.text.text.secondary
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
