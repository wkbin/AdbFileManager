package view.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import io.github.composefluent.FluentTheme
import io.github.composefluent.component.Text
import model.StringsManager
import model.TransferConflict
import model.TransferConflictAction
import model.TransferConflictDecision
import view.fluent.AlertDialog
import view.fluent.Button
import view.fluent.Checkbox
import view.fluent.TextButton

@Composable
fun TransferConflictDialog(
    conflict: TransferConflict,
    onDecision: (TransferConflictDecision?) -> Unit
) {
    val strings by StringsManager.strings.collectAsState()
    var applyToRemaining by remember(conflict) { mutableStateOf(false) }
    fun choose(action: TransferConflictAction) = onDecision(TransferConflictDecision(action, applyToRemaining))

    AlertDialog(
        onDismissRequest = { onDecision(null) },
        title = { Text(strings.transferConflictTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                conflict.deviceId?.let { Text(strings.transferDevice(it), style = FluentTheme.typography.caption) }
                SelectionContainer {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(conflict.source, style = FluentTheme.typography.caption)
                        Text("→ ${conflict.destination}", style = FluentTheme.typography.bodyStrong)
                    }
                }
                Text(strings.transferConflictReplaceFolder, style = FluentTheme.typography.caption)
                if (conflict.isBatch) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Checkbox(checked = applyToRemaining, onCheckedChange = { applyToRemaining = it })
                        Text(strings.transferConflictApplyToRemaining)
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = { onDecision(null) }) { Text(strings.fileCancel) } },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { choose(TransferConflictAction.SKIP) }) { Text(strings.transferConflictSkip) }
                TextButton(onClick = { choose(TransferConflictAction.REPLACE) }) { Text(strings.transferConflictReplace) }
                Button(onClick = { choose(TransferConflictAction.KEEP_BOTH) }) { Text(strings.transferConflictKeepBoth) }
            }
        }
    )
}
