package view

import androidx.compose.runtime.setValue

import androidx.compose.runtime.getValue

import io.github.composefluent.icons.Icons
import io.github.composefluent.icons.regular.Add
import io.github.composefluent.icons.regular.Code
import io.github.composefluent.icons.regular.Dismiss
import io.github.composefluent.icons.regular.DocumentText
import io.github.composefluent.icons.regular.Folder

import io.github.composefluent.FluentTheme
import io.github.composefluent.component.Text
import io.github.composefluent.component.Icon
import view.fluent.*

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import model.StringsManager
import navigation.Screen
import org.koin.compose.viewmodel.koinViewModel
import view.components.CustomWindowFrame
import view.components.DeviceConnectionWizard
import view.components.LogcatPanel
import view.components.MultiDeviceBroadcastDialog
import view.components.SettingsDialog
import view.components.TransferConflictDialog
import view.components.TransferQueueBar
import view.intent.FileManagerIntent
import viewmodel.FileManagerViewModel
import viewmodel.MainViewModel
import data.remote.adb.AdbShellSession
import data.remote.adb.AdbShellSessionFactory

@Composable
fun FrameWindowScope.MainScreen(
    viewModel: MainViewModel = koinViewModel<MainViewModel>(),
    shellSessionFactory: AdbShellSessionFactory,
    runtimeInitError: String? = null,
    onDismissRuntimeError: () -> Unit = {},
    onCloseRequest: () -> Unit
) {
    val navController = rememberNavController()
    val devices by viewModel.devices.collectAsState()
    val pendingDevices by viewModel.pendingDevices.collectAsState()
    val currentDevice by viewModel.currentDevice.collectAsState()
    val discoveredEndpoints by viewModel.discoveredEndpoints.collectAsState()
    val updateInfo by viewModel.updateInfo.collectAsState()
    val connectionError by viewModel.connectionError.collectAsState()
    val fileManager = koinViewModel<FileManagerViewModel>(key = "remote-file-pane")
    val transferTasks by fileManager.transferTasks.collectAsState()
    val transferQueueExpanded by fileManager.transferQueueExpanded.collectAsState()
    val transferConflict by fileManager.transferConflict.collectAsState()
    var showUpdateDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showMultiDeviceDialog by remember { mutableStateOf(false) }
    var settingsVersion by remember { mutableIntStateOf(0) }
    val adbStore = org.koin.compose.koinInject<runtime.AdbStore>()
    val bundledAdbPath = remember(adbStore) {
        java.io.File(adbStore.adbHostFile, if (org.jetbrains.skiko.hostOs.isWindows) "adb.exe" else "adb").absolutePath
    }
    val terminalSessions = remember { mutableStateListOf<AdbShellSession>() }
    var selectedTerminalIndex by remember { mutableIntStateOf(-1) }
    var logcatEverOpened by remember { mutableStateOf(false) }

    fun openTerminal() {
        val device = currentDevice ?: return
        terminalSessions += shellSessionFactory.create(device)
        selectedTerminalIndex = terminalSessions.lastIndex
    }

    fun closeTerminal(index: Int) {
        val session = terminalSessions.getOrNull(index) ?: return
        session.close()
        terminalSessions.removeAt(index)
        selectedTerminalIndex = when {
            terminalSessions.isEmpty() -> -1
            index > terminalSessions.lastIndex -> terminalSessions.lastIndex
            else -> index
        }
    }

    DisposableEffect(Unit) {
        onDispose { terminalSessions.forEach(AdbShellSession::close) }
    }

    LaunchedEffect(currentDevice?.deviceId) {
        fileManager.showFileDevice(currentDevice)
        if (currentDevice == null) {
            if (selectedTerminalIndex == -2) selectedTerminalIndex = -1
            logcatEverOpened = false
            navController.navigate(Screen.ConnectionWizard.name) {
                popUpTo(0)
            }
        } else {
            navController.navigate(Screen.FileManager.name) {
                popUpTo(0)
            }
        }
    }

    LaunchedEffect(updateInfo) {
        showUpdateDialog = updateInfo != null
    }

    val strings by StringsManager.strings.collectAsState()

    CustomWindowFrame(
        title = strings.appTitle,
        currentDevice = currentDevice,
        devices = devices,
        onConnect = {
            viewModel.connect(it)
        },
        onTerminalClick = ::openTerminal,
        onSettingsClick = { showSettingsDialog = true },
        onMultiDeviceClick = { showMultiDeviceDialog = true },
        onCloseRequest = onCloseRequest
    ) {
        Column(Modifier.fillMaxSize()) {
            if (currentDevice != null || terminalSessions.isNotEmpty()) {
                TerminalTabBar(
                    sessions = terminalSessions,
                    selectedIndex = selectedTerminalIndex,
                    showLogcatTab = currentDevice != null,
                    canOpenNewTerminal = currentDevice != null,
                    onSelectFiles = { selectedTerminalIndex = -1 },
                    onSelectLogcat = {
                        logcatEverOpened = true
                        selectedTerminalIndex = -2
                    },
                    onSelectTerminal = { selectedTerminalIndex = it },
                    onCloseTerminal = ::closeTerminal,
                    onNewTerminal = ::openTerminal
                )
            }

            Box(Modifier.weight(1f).fillMaxWidth()) {
                val selectedSession = terminalSessions.getOrNull(selectedTerminalIndex)
                val showLogcat = selectedTerminalIndex == -2 && currentDevice != null
                val showTerminal = selectedSession != null
                val showFiles = !showLogcat && !showTerminal

                // 保持双栏文件管理器与连接向导常驻组合树，避免切换终端/Logcat 标签时丢失滚动位置、选中态和本地目录
                KeepAlivePanel(visible = showFiles) {
                    NavHost(navController = navController, startDestination = Screen.ConnectionWizard.name) {
                        composable(Screen.ConnectionWizard.name) {
                            DeviceConnectionWizard(
                                onRefresh = { viewModel.refreshWirelessDiscovery() },
                                onPairAndConnectDevice = viewModel::pairAndConnectDevice,
                                onPairAndConnectWithQrCode = viewModel::pairAndConnectWithQrCode,
                                discoveredEndpoints = discoveredEndpoints,
                                pendingDevices = pendingDevices,
                                onOpenWirelessDiscovery = viewModel::refreshWirelessDiscovery
                            )
                        }
                        composable(Screen.FileManager.name) {
                            FileManagerScreen(
                                remoteViewModel = fileManager,
                                settingsVersion = settingsVersion,
                                onOpenSettings = { showSettingsDialog = true }
                            )
                        }
                    }
                }

                if ((logcatEverOpened || showLogcat) && currentDevice != null) {
                    KeepAlivePanel(visible = showLogcat) {
                        LogcatPanel(
                            streamKey = currentDevice?.deviceId,
                            logcatFlowProvider = fileManager::logcatFlow,
                            loadProcesses = fileManager::logcatProcesses,
                            onClearDeviceLogcat = fileManager::clearLogcat,
                            onExportSuccess = {},
                            modifier = Modifier.fillMaxSize().padding(12.dp)
                        )
                    }
                }

                if (selectedSession != null) {
                    TerminalPanel(selectedSession)
                }
            }
            TransferQueueBar(
                tasks = transferTasks,
                expanded = transferQueueExpanded,
                onToggleExpand = { fileManager.dispatch(FileManagerIntent.ToggleTransferQueueExpanded) },
                onCancelTask = { fileManager.dispatch(FileManagerIntent.CancelTransferTask(it)) },
                onRetryTask = { fileManager.dispatch(FileManagerIntent.RetryTransferTask(it)) },
                onClearFinished = { fileManager.dispatch(FileManagerIntent.ClearFinishedTransfers) }
            )
        }
    }

    transferConflict?.let { conflict ->
        TransferConflictDialog(conflict, fileManager::resolveTransferConflict)
    }

    runtimeInitError?.let { message ->
        AlertDialog(
            onDismissRequest = onDismissRuntimeError,
            title = { Text(strings.errorTitle) },
            text = { Text(strings.adbPermissionError(message)) },
            confirmButton = {
                Button(onClick = {
                    onDismissRuntimeError()
                    showSettingsDialog = true
                }) { Text(strings.settingsTitle) }
            },
            dismissButton = {
                TextButton(onClick = onDismissRuntimeError) { Text(strings.appClose) }
            }
        )
    }

    connectionError?.let { message ->
        AlertDialog(
            onDismissRequest = viewModel::dismissConnectionError,
            title = { Text(strings.deviceConnectionFailed) },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = viewModel::dismissConnectionError) { Text(strings.appClose) }
            }
        )
    }

    if (showUpdateDialog) {
        view.components.UpdateDialog(
            updateInfo = updateInfo!!,
            onDismiss = { showUpdateDialog = false }
        )
    }

    if (showSettingsDialog) {
        SettingsDialog(
            visible = showSettingsDialog,
            bundledAdbPath = bundledAdbPath,
            onDismiss = { showSettingsDialog = false },
            onSaved = {
                settingsVersion++
                fileManager.reloadTransferConcurrency()
            }
        )
    }

    if (showMultiDeviceDialog) {
        MultiDeviceBroadcastDialog(
            visible = showMultiDeviceDialog,
            devices = devices,
            onRunShell = viewModel::runShellOnDevice,
            onInstallApk = { device, apk, onProgress -> viewModel.installApkOnDevice(device, apk, onProgress) },
            onPushPath = { device, file, remoteDir -> viewModel.pushLocalPathToDevice(device, file, remoteDir) },
            onDismiss = { showMultiDeviceDialog = false }
        )
    }
}

@Composable
private fun KeepAlivePanel(
    visible: Boolean,
    content: @Composable () -> Unit
) {
    Layout(content = content) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints) }
        if (visible) {
            layout(constraints.maxWidth, constraints.maxHeight) {
                placeables.forEach { it.placeRelative(0, 0) }
            }
        } else {
            layout(0, 0) {}
        }
    }
}

@Composable
internal fun TerminalTabBar(
    sessions: List<AdbShellSession> = emptyList(),
    terminalTabCount: Int = sessions.size,
    selectedIndex: Int,
    showLogcatTab: Boolean = true,
    canOpenNewTerminal: Boolean = true,
    onSelectFiles: () -> Unit = {},
    onSelectLogcat: () -> Unit = {},
    onSelectTerminal: (Int) -> Unit = {},
    onCloseTerminal: (Int) -> Unit = {},
    onNewTerminal: () -> Unit = {}
) {
    val strings by StringsManager.strings.collectAsState()
    Surface(color = FluentTheme.colors.subtleFill.secondary) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .background(
                            if (selectedIndex == -1) FluentTheme.colors.background.solid.tertiary else Color.Transparent,
                            FluentTheme.shapes.control
                        )
                        .clickable(onClick = onSelectFiles)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Regular.Folder, contentDescription = null)
                    Text(strings.terminalFilesTab, modifier = Modifier.padding(start = 6.dp))
                }

                if (showLogcatTab) {
                    Row(
                        modifier = Modifier
                            .padding(start = 4.dp)
                            .background(
                                if (selectedIndex == -2) FluentTheme.colors.background.solid.tertiary else Color.Transparent,
                                FluentTheme.shapes.control
                            )
                            .clickable(onClick = onSelectLogcat)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Regular.DocumentText, contentDescription = null)
                        Text(strings.dockedLogcatTab, modifier = Modifier.padding(start = 6.dp))
                    }
                }

                repeat(terminalTabCount) { index ->
                    Row(
                        modifier = Modifier
                            .padding(start = 4.dp)
                            .background(
                                if (selectedIndex == index) FluentTheme.colors.background.solid.tertiary else Color.Transparent,
                                FluentTheme.shapes.control
                            )
                            .clickable { onSelectTerminal(index) }
                            .padding(start = 12.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Regular.Code, contentDescription = null)
                        Text("${strings.terminalTitle} ${index + 1}", modifier = Modifier.padding(start = 6.dp))
                        IconButton(onClick = { onCloseTerminal(index) }) {
                            Icon(Icons.Regular.Dismiss, contentDescription = strings.terminalClose)
                        }
                    }
                }
            }

            if (canOpenNewTerminal) {
                view.components.TooltipIconButton(
                    tooltip = strings.terminalNew,
                    onClick = onNewTerminal
                ) {
                    Icon(Icons.Regular.Add, contentDescription = strings.terminalNew)
                }
            }
        }
    }
}
