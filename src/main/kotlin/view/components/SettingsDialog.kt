package view.components

import io.github.composefluent.icons.Icons
import io.github.composefluent.icons.regular.ArrowSync
import io.github.composefluent.icons.regular.CheckmarkCircle
import io.github.composefluent.icons.regular.CloudArrowDown
import io.github.composefluent.icons.regular.Dismiss
import io.github.composefluent.icons.regular.ErrorCircle
import io.github.composefluent.icons.regular.FolderOpen
import io.github.composefluent.icons.regular.Save
import io.github.composefluent.icons.regular.Settings

import io.github.composefluent.FluentTheme
import io.github.composefluent.component.Text
import io.github.composefluent.component.Icon
import io.github.composefluent.component.RadioButton
import view.fluent.*

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import model.AdbMode
import model.AppSettings
import model.ScrcpyManager
import java.io.File
import javax.swing.JFileChooser

@Composable
fun SettingsDialog(
    visible: Boolean,
    bundledAdbPath: String,
    onDismiss: () -> Unit,
    onSaved: () -> Unit = {}
) {
    if (!visible) return

    val coroutineScope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

    val strings by model.StringsManager.strings.collectAsState()
    var useKadbWireless by remember(visible) { mutableStateOf(AppSettings.useKadbWireless) }
    var adbMode by remember(visible) { mutableStateOf(AppSettings.adbMode) }
    var customPath by remember(visible) { mutableStateOf(AppSettings.customAdbPath) }
    var defaultExportDir by remember(visible) { mutableStateOf(AppSettings.defaultExportDir) }
    var showHiddenFiles by remember(visible) { mutableStateOf(AppSettings.showHiddenFiles) }
    var defaultSortType by remember(visible) { mutableStateOf(AppSettings.defaultSortType) }
    var transferConcurrency by remember(visible) { mutableStateOf(AppSettings.transferConcurrency) }
    var showConcurrencyDropdown by remember(visible) { mutableStateOf(false) }
    var showSortDropdown by remember { mutableStateOf(false) }
    var scrcpyMaxFps by remember(visible) { mutableStateOf(AppSettings.scrcpyMaxFps.toString()) }
    var scrcpyBitrate by remember(visible) { mutableStateOf(AppSettings.scrcpyBitrate.toString()) }
    var scrcpyTurnScreenOff by remember(visible) { mutableStateOf(AppSettings.scrcpyTurnScreenOff) }
    var scrcpyStayAwake by remember(visible) { mutableStateOf(AppSettings.scrcpyStayAwake) }
    var scrcpyCustomPath by remember(visible) { mutableStateOf(AppSettings.scrcpyCustomPath) }
    var isUpdatingScrcpy by remember(visible) { mutableStateOf(false) }
    var scrcpyUpdateStatus by remember(visible) { mutableStateOf<String?>(null) }
    var scrcpyUpdateFailed by remember(visible) { mutableStateOf(false) }
    var thumbnailCacheStats by remember(visible) { mutableStateOf(utils.ThumbnailCacheManager.inspectStats()) }

    // Test ADB state
    var isTestingAdb by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    val effectivePath = remember(adbMode, customPath, bundledAdbPath) {
        when (adbMode) {
            AdbMode.BUNDLED -> bundledAdbPath
            AdbMode.CUSTOM -> customPath.trim().ifEmpty { bundledAdbPath }
            AdbMode.SYSTEM -> if (org.jetbrains.skiko.hostOs.isWindows) "adb.exe" else "adb"
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        DialogSurface(
            modifier = Modifier
                .padding(horizontal = 16.dp).widthIn(max = 960.dp).fillMaxWidth()
                .heightIn(max = 760.dp).fillMaxHeight(0.9f),
            shape = FluentTheme.shapes.overlay,

            color = FluentTheme.colors.background.solid.tertiary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Regular.Settings,
                        contentDescription = null,
                        tint = FluentTheme.colors.text.accent.primary,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = strings.settingsTitle,
                        style = FluentTheme.typography.subtitle,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Regular.Dismiss, contentDescription = strings.appClose)
                    }
                }

                Spacer(Modifier.height(16.dp))
                HorizontalDivider(color = FluentTheme.colors.stroke.divider.default)
                Spacer(Modifier.height(16.dp))

                // Scrollable Content
                ScrollableColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    scrollState = scrollState
                ) {
                    // ── ADB Configuration ──────────────────────────────────
                    Text(
                        text = strings.settingsAdbSection,
                        style = FluentTheme.typography.bodyStrong,
                        fontWeight = FontWeight.Bold,
                        color = FluentTheme.colors.text.accent.primary
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = strings.settingsAdbSectionDesc,
                        style = FluentTheme.typography.caption,
                        color = FluentTheme.colors.text.text.secondary
                    )
                    Spacer(Modifier.height(12.dp))

                    // Mode selections
                    AdbMode.entries.forEach { mode ->
                        val isSelected = adbMode == mode
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .clip(FluentTheme.shapes.control)
                                .border(
                                    width = if (isSelected) 1.5.dp else 1.dp,
                                    color = if (isSelected) FluentTheme.colors.text.accent.primary else FluentTheme.colors.stroke.divider.default,
                                    shape = FluentTheme.shapes.control
                                )
                                .clickable { adbMode = mode },
                            color = if (isSelected)
                                FluentTheme.colors.subtleFill.secondary
                            else
                                FluentTheme.colors.background.solid.tertiary
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = isSelected,
                                    onClick = { adbMode = mode }
                                )
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = when (mode) {
                                            AdbMode.BUNDLED -> strings.adbModeBundled
                                            AdbMode.CUSTOM -> strings.adbModeCustom
                                            AdbMode.SYSTEM -> strings.adbModeSystem
                                        },
                                        style = FluentTheme.typography.body,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                    Text(
                                        text = when (mode) {
                                            AdbMode.BUNDLED -> strings.settingsAdbBundledDesc(bundledAdbPath)
                                            AdbMode.CUSTOM -> strings.settingsAdbCustomDesc
                                            AdbMode.SYSTEM -> strings.settingsAdbSystemDesc
                                        },
                                        style = FluentTheme.typography.caption,
                                        color = FluentTheme.colors.text.text.secondary
                                    )
                                }
                            }
                        }
                    }

                    // Custom path input (shown when CUSTOM is selected)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(strings.kadbWirelessTitle, style = FluentTheme.typography.bodyStrong)
                            Text(strings.kadbWirelessDescription,
                                style = FluentTheme.typography.caption)
                        }
                        Switch(checked = useKadbWireless, onCheckedChange = { useKadbWireless = it })
                    }

                    if (adbMode == AdbMode.CUSTOM) {
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = customPath,
                                onValueChange = { customPath = it },
                                label = { Text(strings.settingsAdbCustomLabel) },
                                placeholder = { Text(strings.settingsAdbCustomPlaceholder) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            FilledTonalButton(
                                onClick = {
                                    val chooser = JFileChooser().apply {
                                        dialogTitle = strings.settingsAdbCustomLabel
                                        fileSelectionMode = JFileChooser.FILES_ONLY
                                    }
                                    if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                                        customPath = chooser.selectedFile.absolutePath
                                    }
                                }
                            ) {
                                Icon(Icons.Regular.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(strings.settingsBrowse)
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    // Test ADB Version Button & Result Box
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                isTestingAdb = true
                                testResult = null
                                coroutineScope.launch {
                                    val result = AppSettings.testAdbVersion(effectivePath)
                                    testResult = result
                                    isTestingAdb = false
                                }
                            },
                            enabled = !isTestingAdb
                        ) {
                            if (isTestingAdb) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Regular.CheckmarkCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(strings.settingsTestAdb)
                        }
                    }

                    testResult?.let { (success, msg) ->
                        Spacer(Modifier.height(10.dp))
                        Surface(
                            shape = FluentTheme.shapes.control,
                            color = if (success) FluentTheme.colors.system.successBackground else FluentTheme.colors.system.criticalBackground,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = if (success) Icons.Regular.CheckmarkCircle else Icons.Regular.ErrorCircle,
                                        contentDescription = null,
                                        tint = if (success) FluentTheme.colors.system.success else FluentTheme.colors.system.critical,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = if (success) strings.settingsTestPassed else strings.settingsTestFailed,
                                        fontWeight = FontWeight.Bold,
                                        style = FluentTheme.typography.body,
                                        color = if (success) FluentTheme.colors.system.success else FluentTheme.colors.system.critical
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = msg,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    color = FluentTheme.colors.text.text.primary
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(24.dp))
                    HorizontalDivider(color = FluentTheme.colors.stroke.divider.default)
                    Spacer(Modifier.height(16.dp))

                    // ── General Preferences ────────────────────────────────
                    Text(
                        text = strings.settingsGeneralSection,
                        style = FluentTheme.typography.bodyStrong,
                        fontWeight = FontWeight.Bold,
                        color = FluentTheme.colors.text.accent.primary
                    )
                    Spacer(Modifier.height(12.dp))

                    // Default Export Directory
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = defaultExportDir,
                            onValueChange = { defaultExportDir = it },
                            label = { Text(strings.settingsDefaultExportDir) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        FilledTonalButton(
                            onClick = {
                                val chooser = JFileChooser().apply {
                                    dialogTitle = strings.settingsDefaultExportDir
                                    fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
                                    selectedFile = File(defaultExportDir)
                                }
                                if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                                    defaultExportDir = chooser.selectedFile.absolutePath
                                }
                            }
                        ) {
                            Icon(Icons.Regular.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.settingsChange)
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    // Show hidden files switch
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(FluentTheme.shapes.control)
                            .clickable { showHiddenFiles = !showHiddenFiles },
                        color = FluentTheme.colors.subtleFill.secondary
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(strings.settingsShowHidden, style = FluentTheme.typography.body, fontWeight = FontWeight.Medium)
                                Text(strings.settingsShowHiddenDesc, style = FluentTheme.typography.caption, color = FluentTheme.colors.text.text.secondary)
                            }
                            Switch(
                                checked = showHiddenFiles,
                                onCheckedChange = { showHiddenFiles = it }
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    // Default sort type selector
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(strings.settingsDefaultSort, style = FluentTheme.typography.body, fontWeight = FontWeight.Medium)
                            Text(strings.settingsDefaultSortDesc, style = FluentTheme.typography.caption, color = FluentTheme.colors.text.text.secondary)
                        }
                        Box {
                            OutlinedButton(onClick = { showSortDropdown = true }) {
                                Text(defaultSortType.localizedName(strings))
                            }
                            DropdownMenu(
                                expanded = showSortDropdown,
                                onDismissRequest = { showSortDropdown = false }
                            ) {
                                model.SortType.entries.forEach { type ->
                                    DropdownMenuItem(
                                        text = { Text(type.localizedName(strings)) },
                                        onClick = {
                                            defaultSortType = type
                                            showSortDropdown = false
                                        }
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(strings.transferConcurrency, modifier = Modifier.weight(1f))
                        Box {
                            OutlinedButton(onClick = { showConcurrencyDropdown = true }) { Text(transferConcurrency.toString()) }
                            DropdownMenu(showConcurrencyDropdown, onDismissRequest = { showConcurrencyDropdown = false }) {
                                (1..4).forEach { count ->
                                    DropdownMenuItem(text = { Text(count.toString()) }, onClick = {
                                        transferConcurrency = count
                                        showConcurrencyDropdown = false
                                    })
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(strings.settingsThumbnailCache, style = FluentTheme.typography.body, fontWeight = FontWeight.Medium)
                            Text(
                                text = strings.settingsThumbnailCacheDesc(
                                    model.formatBytes(thumbnailCacheStats.totalBytes),
                                    thumbnailCacheStats.fileCount
                                ),
                                style = FluentTheme.typography.caption,
                                color = FluentTheme.colors.text.text.secondary
                            )
                        }
                        OutlinedButton(
                            enabled = thumbnailCacheStats.fileCount > 0,
                            onClick = {
                                coroutineScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                                    utils.ThumbnailCacheManager.clearCache()
                                    val updated = utils.ThumbnailCacheManager.inspectStats()
                                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                                        thumbnailCacheStats = updated
                                    }
                                }
                            }
                        ) {
                            Text(strings.settingsClearThumbnailCache)
                        }
                    }

                    Spacer(Modifier.height(24.dp))
                    HorizontalDivider(color = FluentTheme.colors.stroke.divider.default)
                    Spacer(Modifier.height(16.dp))

                    Text(
                        text = strings.settingsScrcpySection,
                        style = FluentTheme.typography.bodyStrong,
                        fontWeight = FontWeight.Bold,
                        color = FluentTheme.colors.text.accent.primary
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = strings.settingsScrcpyDesc,
                        style = FluentTheme.typography.caption,
                        color = FluentTheme.colors.text.text.secondary
                    )
                    Spacer(Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedTextField(
                            value = scrcpyBitrate,
                            onValueChange = { value ->
                                if (value.all(Char::isDigit) && value.length <= 3) scrcpyBitrate = value
                            },
                            label = { Text(strings.settingsScrcpyBitrate) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = scrcpyMaxFps,
                            onValueChange = { value ->
                                if (value.all(Char::isDigit) && value.length <= 3) scrcpyMaxFps = value
                            },
                            label = { Text(strings.settingsScrcpyMaxFps) },
                            singleLine = true,
                            isError = (scrcpyMaxFps.toIntOrNull() ?: 0) !in 0..120,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ScrcpySettingSwitch(
                            title = strings.settingsScrcpyTurnOff,
                            checked = scrcpyTurnScreenOff,
                            onCheckedChange = { scrcpyTurnScreenOff = it },
                            modifier = Modifier.weight(1f)
                        )
                        ScrcpySettingSwitch(
                            title = strings.settingsScrcpyStayAwake,
                            checked = scrcpyStayAwake,
                            onCheckedChange = { scrcpyStayAwake = it },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = scrcpyCustomPath,
                            onValueChange = { scrcpyCustomPath = it },
                            label = { Text(strings.settingsScrcpyCustomPath) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        FilledTonalButton(
                            onClick = {
                                val chooser = JFileChooser().apply {
                                    dialogTitle = strings.settingsScrcpyCustomPath
                                    fileSelectionMode = JFileChooser.FILES_ONLY
                                    scrcpyCustomPath.takeIf(String::isNotBlank)?.let { selectedFile = File(it) }
                                }
                                if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                                    scrcpyCustomPath = chooser.selectedFile.absolutePath
                                }
                            }
                        ) {
                            Icon(Icons.Regular.FolderOpen, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(strings.settingsBrowse)
                        }
                    }
                    Spacer(Modifier.height(12.dp))

                    OutlinedButton(
                        enabled = !isUpdatingScrcpy,
                        onClick = {
                            isUpdatingScrcpy = true
                            scrcpyUpdateStatus = strings.scrcpyChecking
                            coroutineScope.launch {
                                runCatching {
                                    ScrcpyManager.forceUpdate(
                                        onProgress = { progress ->
                                            coroutineScope.launch {
                                                scrcpyUpdateStatus = "${(progress.fraction * 100).toInt()}%"
                                            }
                                        },
                                        onStatusText = { status ->
                                            coroutineScope.launch { scrcpyUpdateStatus = status }
                                        }
                                    )
                                }.onSuccess {
                                    scrcpyUpdateFailed = false
                                    scrcpyUpdateStatus = strings.scrcpyReady
                                }.onFailure {
                                    scrcpyUpdateFailed = true
                                    scrcpyUpdateStatus = it.message ?: strings.actionFailed
                                }
                                isUpdatingScrcpy = false
                            }
                        }
                    ) {
                        if (isUpdatingScrcpy) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Regular.CloudArrowDown, contentDescription = null, Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(strings.settingsScrcpyRedownload)
                    }
                    scrcpyUpdateStatus?.let { status ->
                        Spacer(Modifier.height(8.dp))
                        Text(
                            status,
                            style = FluentTheme.typography.caption,
                            color = if (scrcpyUpdateFailed) {
                                FluentTheme.colors.system.critical
                            } else FluentTheme.colors.text.text.secondary
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))
                HorizontalDivider(color = FluentTheme.colors.stroke.divider.default)
                Spacer(Modifier.height(16.dp))

                // Footer Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            AppSettings.resetToDefaults()
                            useKadbWireless = AppSettings.useKadbWireless
                            adbMode = AppSettings.adbMode
                            customPath = AppSettings.customAdbPath
                            defaultExportDir = AppSettings.defaultExportDir
                            showHiddenFiles = AppSettings.showHiddenFiles
                            defaultSortType = AppSettings.defaultSortType
                            transferConcurrency = AppSettings.transferConcurrency
                            scrcpyMaxFps = AppSettings.scrcpyMaxFps.toString()
                            scrcpyBitrate = AppSettings.scrcpyBitrate.toString()
                            scrcpyTurnScreenOff = AppSettings.scrcpyTurnScreenOff
                            scrcpyStayAwake = AppSettings.scrcpyStayAwake
                            scrcpyCustomPath = AppSettings.scrcpyCustomPath
                            testResult = null
                        }
                    ) {
                        Icon(Icons.Regular.ArrowSync, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.settingsResetDefaults)
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick = onDismiss) {
                            Text(strings.fileCancel)
                        }
                        Button(
                            onClick = {
                                AppSettings.useKadbWireless = useKadbWireless
                                AppSettings.adbMode = adbMode
                                AppSettings.customAdbPath = customPath
                                AppSettings.defaultExportDir = defaultExportDir
                                AppSettings.showHiddenFiles = showHiddenFiles
                                AppSettings.defaultSortType = defaultSortType
                                AppSettings.transferConcurrency = transferConcurrency
                                AppSettings.scrcpyMaxFps = (scrcpyMaxFps.toIntOrNull() ?: 0).coerceIn(0, 120)
                                AppSettings.scrcpyBitrate = (scrcpyBitrate.toIntOrNull() ?: 0).coerceAtLeast(0)
                                AppSettings.scrcpyTurnScreenOff = scrcpyTurnScreenOff
                                AppSettings.scrcpyStayAwake = scrcpyStayAwake
                                AppSettings.scrcpyCustomPath = scrcpyCustomPath.trim()
                                onSaved()
                                onDismiss()
                            }
                        ) {
                            Icon(Icons.Regular.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.settingsSave)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScrcpySettingSwitch(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(FluentTheme.shapes.control)
            .clickable { onCheckedChange(!checked) },
        color = FluentTheme.colors.subtleFill.secondary
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, style = FluentTheme.typography.caption, modifier = Modifier.weight(1f))
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}
