package view.components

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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.composefluent.component.Text
import io.github.composefluent.FluentTheme
import model.StringsManager
import view.fluent.AlertDialog
import view.fluent.Button
import view.fluent.CircularProgressIndicator
import view.fluent.OutlinedButton
import view.fluent.OutlinedTextField
import view.fluent.TextButton

@Composable
fun ClipboardDialog(
    visible: Boolean,
    readClipboardText: String? = null,
    isReading: Boolean = false,
    onReadClipboard: () -> Unit = {},
    onDismiss: () -> Unit,
    onPush: (text: String) -> Unit
) {
    if (!visible) return

    val strings by StringsManager.strings.collectAsState()
    var text by remember { mutableStateOf("") }

    LaunchedEffect(readClipboardText) {
        if (readClipboardText != null) {
            text = readClipboardText
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.clipboardTitle) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(strings.clipboardPrompt)
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(onClick = onReadClipboard, enabled = !isReading) {
                        if (isReading) {
                            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(strings.clipboardRead)
                    }
                }
                if (isReading) Text(strings.clipboardConfirmOnDevice, style = FluentTheme.typography.caption)
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp).padding(top = 12.dp),
                    placeholder = { Text(strings.clipboardPlaceholder) },
                    minLines = 5,
                    maxLines = 12
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onPush(text) },
                enabled = text.isNotBlank()
            ) { Text(strings.clipboardSend) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.fileCancel) }
        }
    )
}
