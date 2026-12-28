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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import data.remote.adb.AdbDevice
import io.github.composefluent.FluentTheme
import io.github.composefluent.component.Icon
import io.github.composefluent.component.Text
import io.github.composefluent.icons.Icons
import io.github.composefluent.icons.regular.Apps
import io.github.composefluent.icons.regular.Checkmark
import io.github.composefluent.icons.regular.Code
import io.github.composefluent.icons.regular.Dismiss
import io.github.composefluent.icons.regular.FolderOpen
import io.github.composefluent.icons.regular.Play
import io.github.composefluent.icons.regular.PlugConnected
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import model.AppSettings
import model.StringsManager
import view.fluent.Button
import view.fluent.Card
import view.fluent.CardDefaults
import view.fluent.Checkbox
import view.fluent.CircularProgressIndicator
import view.fluent.DialogSurface
import view.fluent.DropdownMenu
import view.fluent.DropdownMenuItem
import view.fluent.FilterChip
import view.fluent.HorizontalDivider
import view.fluent.IconButton
import view.fluent.LinearProgressIndicator
import view.fluent.OutlinedButton
import view.fluent.OutlinedTextField
import view.fluent.ScrollableList
import java.io.File
import javax.swing.JFileChooser

private enum class BroadcastTab { SHELL, INSTALL_APK, PUSH_FILES }

data class BroadcastDeviceResult(
    val device: AdbDevice,
    val success: Boolean,
    val output: String
)

@Composable
fun MultiDeviceBroadcastDialog(
    visible: Boolean,
    devices: List<AdbDevice>,
    onRunShell: suspend (AdbDevice, String) -> List<String>,
    onInstallApk: suspend (AdbDevice, File, (Int) -> Unit) -> String,
    onPushPath: suspend (AdbDevice, File, String) -> String = { _, _, _ -> "" },
    onDismiss: () -> Unit
) {
    if (!visible) return

    val strings by StringsManager.strings.collectAsState()
    val scope = rememberCoroutineScope()
    val selectedIds = remember(visible, devices.map { it.deviceId }) {
        mutableStateMapOf<String, Boolean>().apply {
            devices.forEach { put(it.deviceId, true) }
        }
    }
    var activeTab by remember { mutableStateOf(BroadcastTab.SHELL) }
    var command by remember { mutableStateOf("") }
    var showShellSnippets by remember { mutableStateOf(false) }
    var remoteDestDir by remember { mutableStateOf("/sdcard/Download") }
    var isRunning by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<BroadcastDeviceResult>>(emptyList()) }
    val progressByDevice = remember { mutableStateMapOf<String, Int>() }

    val selectedDevices = devices.filter { selectedIds[it.deviceId] == true }

    fun executeBroadcast(action: suspend (AdbDevice) -> String) {
        if (selectedDevices.isEmpty() || isRunning) return
        isRunning = true
        results = emptyList()
        progressByDevice.clear()
        scope.launch {
            try {
                val collected = coroutineScope {
                    selectedDevices.map { target ->
                        async(Dispatchers.IO) {
                            try {
                                BroadcastDeviceResult(target, success = true, output = action(target).ifBlank { "OK" })
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (e: Exception) {
                                BroadcastDeviceResult(target, success = false, output = e.message ?: strings.actionFailed)
                            }
                        }
                    }.awaitAll()
                }
                results = collected
            } finally {
                isRunning = false
            }
        }
    }

    Dialog(
        onDismissRequest = { if (!isRunning) onDismiss() },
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
            Column(modifier = Modifier.fillMaxSize().padding(20.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Regular.PlugConnected,
                        contentDescription = null,
                        tint = FluentTheme.colors.text.accent.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = strings.multiDeviceBroadcast,
                        style = FluentTheme.typography.subtitle,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss, enabled = !isRunning) {
                        Icon(Icons.Regular.Dismiss, contentDescription = strings.appClose)
                    }
                }

                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(strings.multiDeviceTargetDevices, style = FluentTheme.typography.bodyStrong)
                    FilterChip(
                        selected = selectedDevices.size == devices.size && devices.isNotEmpty(),
                        onClick = {
                            val selectAll = selectedDevices.size != devices.size
                            devices.forEach { selectedIds[it.deviceId] = selectAll }
                        },
                        label = { Text(strings.multiDeviceSelectAll) }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    devices.forEach { dev ->
                        val checked = selectedIds[dev.deviceId] == true
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (checked) FluentTheme.colors.subtleFill.secondary else FluentTheme.colors.background.card.default
                            ),
                            shape = FluentTheme.shapes.control
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { selectedIds[dev.deviceId] = it }
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = dev.displayName(AppSettings.deviceAlias(dev.deviceId)),
                                    style = FluentTheme.typography.caption
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = activeTab == BroadcastTab.SHELL,
                        onClick = { activeTab = BroadcastTab.SHELL },
                        label = { Text(strings.multiDeviceShellTab) }
                    )
                    FilterChip(
                        selected = activeTab == BroadcastTab.INSTALL_APK,
                        onClick = { activeTab = BroadcastTab.INSTALL_APK },
                        label = { Text(strings.multiDeviceApkTab) }
                    )
                    FilterChip(
                        selected = activeTab == BroadcastTab.PUSH_FILES,
                        onClick = { activeTab = BroadcastTab.PUSH_FILES },
                        label = { Text(strings.multiDevicePushTab) }
                    )
                }

                Spacer(Modifier.height(10.dp))
                when (activeTab) {
                    BroadcastTab.SHELL -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = command,
                                onValueChange = { command = it },
                                singleLine = true,
                                placeholder = { Text(strings.multiDeviceCommandPlaceholder) },
                                leadingIcon = { Icon(Icons.Regular.Code, contentDescription = null) },
                                modifier = Modifier
                                    .weight(1f)
                                    .onPreviewKeyEvent { event ->
                                        if (event.type == KeyEventType.KeyDown &&
                                            (event.key == Key.Enter || event.key == Key.NumPadEnter)
                                        ) {
                                            val cmd = command.trim()
                                            if (!isRunning && selectedDevices.isNotEmpty() && cmd.isNotEmpty()) {
                                                executeBroadcast { dev -> onRunShell(dev, cmd).joinToString("\n") }
                                            }
                                            true
                                        } else false
                                    }
                            )
                            Box {
                                OutlinedButton(onClick = { showShellSnippets = true }) {
                                    Text(strings.multiDeviceSnippets)
                                }
                                DropdownMenu(
                                    expanded = showShellSnippets,
                                    onDismissRequest = { showShellSnippets = false }
                                ) {
                                    val deviceSnippets = remember(showShellSnippets) {
                                        val defaults = view.TERMINAL_SNIPPETS
                                            .filter { it.startsWith("adb shell ") }
                                            .map { it.removePrefix("adb shell ") }
                                        val customs = AppSettings.customTerminalSnippets
                                            .map { it.removePrefix("adb shell ") }
                                        (customs + defaults).distinct()
                                    }
                                    deviceSnippets.forEach { snippet ->
                                        DropdownMenuItem(
                                            text = { Text(snippet, fontFamily = FontFamily.Monospace) },
                                            onClick = {
                                                command = snippet
                                                showShellSnippets = false
                                            }
                                        )
                                    }
                                }
                            }
                            Button(
                                onClick = {
                                    val cmd = command.trim()
                                    if (cmd.isNotEmpty()) {
                                        executeBroadcast { dev ->
                                            onRunShell(dev, cmd).joinToString("\n")
                                        }
                                    }
                                },
                                enabled = !isRunning && selectedDevices.isNotEmpty() && command.isNotBlank()
                            ) {
                                Icon(Icons.Regular.Play, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(strings.multiDeviceRunCommand)
                            }
                        }
                    }
                    BroadcastTab.INSTALL_APK -> {
                        Button(
                            onClick = {
                                val apk = chooseLocalApkFile()
                                if (apk != null) {
                                    executeBroadcast { dev ->
                                        onInstallApk(dev, apk) { pct -> progressByDevice[dev.deviceId] = pct }
                                    }
                                }
                            },
                            enabled = !isRunning && selectedDevices.isNotEmpty()
                        ) {
                            Icon(Icons.Regular.Apps, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.multiDeviceChooseApkAndInstall)
                        }
                    }
                    BroadcastTab.PUSH_FILES -> {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = remoteDestDir,
                                onValueChange = { remoteDestDir = it },
                                singleLine = true,
                                label = { Text(strings.multiDeviceRemoteDestLabel) },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    enabled = !isRunning && selectedDevices.isNotEmpty() && remoteDestDir.isNotBlank(),
                                    onClick = {
                                        val picked = chooseLocalSourceForPush(directoriesOnly = false)
                                        if (picked != null) {
                                            executeBroadcast { dev -> onPushPath(dev, picked, remoteDestDir) }
                                        }
                                    }
                                ) {
                                    Icon(Icons.Regular.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.multiDeviceChooseFileAndPush)
                                }
                                Button(
                                    enabled = !isRunning && selectedDevices.isNotEmpty() && remoteDestDir.isNotBlank(),
                                    onClick = {
                                        val picked = chooseLocalSourceForPush(directoriesOnly = true)
                                        if (picked != null) {
                                            executeBroadcast { dev -> onPushPath(dev, picked, remoteDestDir) }
                                        }
                                    }
                                ) {
                                    Icon(Icons.Regular.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.multiDeviceChooseFolderAndPush)
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                if (isRunning) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Text(strings.multiDeviceRunning)
                        }
                        selectedDevices.forEach { dev ->
                            val pct = progressByDevice[dev.deviceId]
                            if (pct != null) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = dev.displayName(AppSettings.deviceAlias(dev.deviceId)),
                                        style = FluentTheme.typography.caption,
                                        modifier = Modifier.width(180.dp)
                                    )
                                    LinearProgressIndicator(
                                        progress = { pct.coerceIn(0, 100) / 100f },
                                        modifier = Modifier.weight(1f).height(4.dp)
                                    )
                                    Text("${pct.coerceIn(0, 100)}%", style = FluentTheme.typography.caption)
                                }
                            }
                        }
                    }
                } else if (results.isNotEmpty()) {
                    val ok = results.count { it.success }
                    val fail = results.size - ok
                    Text(
                        text = strings.multiDeviceSummary(ok, fail),
                        style = FluentTheme.typography.bodyStrong,
                        color = if (fail == 0) FluentTheme.colors.system.success else FluentTheme.colors.system.critical
                    )
                }

                Spacer(Modifier.height(8.dp))
                HorizontalDivider()
                ScrollableList(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(results, key = { it.device.deviceId }) { res ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = FluentTheme.colors.background.card.default),
                            shape = FluentTheme.shapes.control,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = if (res.success) Icons.Regular.Checkmark else Icons.Regular.Dismiss,
                                        contentDescription = null,
                                        tint = if (res.success) FluentTheme.colors.system.success else FluentTheme.colors.system.critical,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = res.device.displayName(AppSettings.deviceAlias(res.device.deviceId)),
                                        style = FluentTheme.typography.bodyStrong
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                SelectionContainer {
                                    Text(
                                        text = res.output,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        color = FluentTheme.colors.text.text.secondary,
                                        modifier = Modifier.fillMaxWidth().background(FluentTheme.colors.background.solid.base).padding(6.dp)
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

private fun chooseLocalSourceForPush(directoriesOnly: Boolean): File? {
    val chooser = JFileChooser().apply {
        dialogTitle = if (directoriesOnly) {
            StringsManager.strings.value.multiDeviceChooseFolderAndPush
        } else {
            StringsManager.strings.value.multiDeviceChooseFileAndPush
        }
        fileSelectionMode = if (directoriesOnly) JFileChooser.DIRECTORIES_ONLY else JFileChooser.FILES_ONLY
        currentDirectory = AppSettings.getExportDirectory()
    }
    return if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
        chooser.selectedFile
    } else null
}
