package view.components

import androidx.compose.foundation.Image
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.composefluent.FluentTheme
import io.github.composefluent.component.Icon
import io.github.composefluent.component.Text
import io.github.composefluent.icons.Icons
import io.github.composefluent.icons.regular.Add
import io.github.composefluent.icons.regular.Apps
import io.github.composefluent.icons.regular.ArrowDownload
import io.github.composefluent.icons.regular.Broom
import io.github.composefluent.icons.regular.CheckboxChecked
import io.github.composefluent.icons.regular.Delete
import io.github.composefluent.icons.regular.Dismiss
import io.github.composefluent.icons.regular.LockClosed
import io.github.composefluent.icons.regular.MoreVertical
import io.github.composefluent.icons.regular.Play
import io.github.composefluent.icons.regular.Search
import io.github.composefluent.icons.regular.SelectAllOff
import io.github.composefluent.icons.regular.Stop
import model.AppInfo
import model.AppListFilter
import model.AppSettings
import model.Strings
import model.StringsManager
import model.formatBytes
import org.jetbrains.skia.Image as SkiaImage
import utils.ApkInspector
import view.components.dnd.adbDndTarget
import view.fluent.AlertDialog
import view.fluent.Button
import view.fluent.ButtonDefaults
import view.fluent.Checkbox
import view.fluent.CircularProgressIndicator
import view.fluent.DialogSurface
import view.fluent.DropdownMenu
import view.fluent.DropdownMenuItem
import view.fluent.FilterChip
import view.fluent.HorizontalDivider
import view.fluent.IconButton
import view.fluent.OutlinedButton
import view.fluent.OutlinedTextField
import view.fluent.ScrollableList
import view.fluent.Surface
import view.fluent.TextButton
import java.io.File
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter

@Composable
fun AppManagerDialog(
    visible: Boolean,
    appList: List<AppInfo>,
    isLoading: Boolean,
    currentFilter: AppListFilter = AppListFilter.THIRD_PARTY,
    onFilterChange: (AppListFilter) -> Unit = {},
    onRequestDetails: (packageName: String) -> Unit,
    onDismiss: () -> Unit,
    onUninstall: (packageName: String) -> Unit,
    onBatchUninstall: (packageNames: List<String>) -> Unit = {},
    onBackup: (packageName: String, destinationPath: String) -> Unit,
    onBatchBackup: (packageNames: List<String>, destinationDirectory: String) -> Unit = { _, _ -> },
    onLaunch: (packageName: String) -> Unit = {},
    onForceStop: (packageName: String) -> Unit = {},
    onClearData: (packageName: String) -> Unit = {},
    onSetEnabled: (packageName: String, enabled: Boolean) -> Unit = { _, _ -> },
    onInspectLocalApk: (File) -> Unit = {}
) {
    if (!visible) return

    val strings by StringsManager.strings.collectAsState()
    var query by remember { mutableStateOf("") }
    var pendingUninstall by remember { mutableStateOf<AppInfo?>(null) }
    var pendingClearData by remember { mutableStateOf<AppInfo?>(null) }
    var detailsPackage by remember { mutableStateOf<String?>(null) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedPackages by remember(currentFilter) { mutableStateOf(emptySet<String>()) }
    var confirmBatchUninstall by remember { mutableStateOf(false) }

    val filteredApps = remember(appList, query) {
        val normalizedQuery = query.trim()
        if (normalizedQuery.isEmpty()) appList else appList.filter { app ->
            app.label.contains(normalizedQuery, ignoreCase = true) ||
                app.packageName.contains(normalizedQuery, ignoreCase = true)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        DialogSurface(
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .widthIn(max = 980.dp)
                .fillMaxWidth()
                .heightIn(max = 780.dp)
                .fillMaxHeight(0.9f)
                .adbDndTarget { files ->
                    val apk = files.firstOrNull { ApkInspector.isApkPackageFile(it) }
                    if (apk != null) onInspectLocalApk(apk)
                },
            shape = FluentTheme.shapes.overlay
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(24.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Regular.Apps,
                        contentDescription = null,
                        tint = FluentTheme.colors.text.accent.primary,
                        modifier = Modifier.size(24.dp)
                    )
                    Text(
                        text = strings.appManagerTitle,
                        style = FluentTheme.typography.subtitle,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(onClick = {
                        chooseLocalApkFile()?.let(onInspectLocalApk)
                    }) {
                        Icon(Icons.Regular.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.appManagerInstallApk)
                    }
                    OutlinedButton(onClick = {
                        selectionMode = !selectionMode
                        if (!selectionMode) selectedPackages = emptySet()
                    }) {
                        Icon(
                            if (selectionMode) Icons.Regular.SelectAllOff else Icons.Regular.CheckboxChecked,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (selectionMode) strings.commonExitMultiSelect else strings.commonMultiSelect)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Regular.Dismiss, contentDescription = strings.appClose)
                    }
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = currentFilter == AppListFilter.THIRD_PARTY,
                        onClick = { onFilterChange(AppListFilter.THIRD_PARTY) },
                        label = { Text(strings.appManagerFilterThirdParty) }
                    )
                    FilterChip(
                        selected = currentFilter == AppListFilter.SYSTEM,
                        onClick = { onFilterChange(AppListFilter.SYSTEM) },
                        label = { Text(strings.appManagerFilterSystem) }
                    )
                    FilterChip(
                        selected = currentFilter == AppListFilter.DISABLED,
                        onClick = { onFilterChange(AppListFilter.DISABLED) },
                        label = { Text(strings.appManagerFilterDisabled) }
                    )
                    FilterChip(
                        selected = currentFilter == AppListFilter.ALL,
                        onClick = { onFilterChange(AppListFilter.ALL) },
                        label = { Text(strings.appManagerFilterAll) }
                    )
                    Spacer(Modifier.weight(1f))
                    if (selectionMode) {
                        Text(strings.commonSelectedCount(selectedPackages.size), style = FluentTheme.typography.caption)
                        OutlinedButton(
                            enabled = selectedPackages.isNotEmpty(),
                            onClick = {
                                chooseApkBatchDirectory()?.let { dir ->
                                    onBatchBackup(selectedPackages.toList(), dir)
                                }
                            }
                        ) {
                            Text(strings.appManagerBatchBackup)
                        }
                        Button(
                            enabled = selectedPackages.isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(containerColor = FluentTheme.colors.system.critical),
                            onClick = { confirmBatchUninstall = true }
                        ) {
                            Text(strings.appManagerBatchUninstall)
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(strings.appManagerSearch) },
                    leadingIcon = { Icon(Icons.Regular.Search, contentDescription = null) }
                )
                Spacer(Modifier.height(12.dp))

                when {
                    isLoading && appList.isEmpty() -> Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }

                    filteredApps.isEmpty() -> Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (query.isBlank()) strings.appManagerEmpty else strings.appManagerNoMatch,
                            color = FluentTheme.colors.text.text.secondary
                        )
                    }

                    else -> ScrollableList(modifier = Modifier.weight(1f)) {
                        items(filteredApps, key = { it.packageName }) { app ->
                            AppRow(
                                app = app,
                                strings = strings,
                                selectionMode = selectionMode,
                                isSelected = app.packageName in selectedPackages,
                                onToggleSelect = {
                                    selectedPackages = if (app.packageName in selectedPackages) {
                                        selectedPackages - app.packageName
                                    } else {
                                        selectedPackages + app.packageName
                                    }
                                },
                                onRequestDetails = { onRequestDetails(app.packageName) },
                                onShowDetails = { detailsPackage = app.packageName },
                                onLaunch = { onLaunch(app.packageName) },
                                onForceStop = { onForceStop(app.packageName) },
                                onClearData = { pendingClearData = app },
                                onToggleEnabled = { onSetEnabled(app.packageName, !app.isEnabled) },
                                onBackup = {
                                    chooseApkDestination(app)?.let { destination ->
                                        onBackup(app.packageName, destination)
                                    }
                                },
                                onUninstall = { pendingUninstall = app }
                            )
                            HorizontalDivider()
                        }
                    }
                }

                if (isLoading && appList.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(strings.appManagerLoadingInfo, style = FluentTheme.typography.caption)
                    }
                }
            }
        }
    }

    appList.firstOrNull { it.packageName == detailsPackage }?.let { app ->
        AlertDialog(
            onDismissRequest = { detailsPackage = null },
            title = { Text(app.label) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(app.packageName)
                    Text("${strings.apkVersion} · ${app.versionName.ifEmpty { "–" }} (${app.versionCode.takeIf { it > 0 } ?: "–"})")
                    Text("${strings.appManagerApkSize} · ${formatBytes(app.apkSizeBytes)}")
                    Text("${strings.appManagerInstallSource} · ${app.installSource ?: strings.appManagerUnknown}")
                    Text(strings.apkPermissions, style = FluentTheme.typography.bodyStrong)
                    val permissions = app.requestedPermissions
                    if (permissions.isNullOrEmpty()) {
                        Text(if (permissions == null) strings.appManagerUnknown else "–")
                    } else {
                        ScrollableList(Modifier.fillMaxWidth().heightIn(max = 240.dp)) {
                            items(permissions) { permission -> Text(permission, style = FluentTheme.typography.caption) }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { detailsPackage = null }) { Text(strings.appClose) } }
        )
    }

    pendingUninstall?.let { app ->
        AlertDialog(
            onDismissRequest = { pendingUninstall = null },
            title = { Text(strings.appManagerUninstall) },
            text = { Text(strings.appManagerUninstallConfirm(app.label, app.packageName)) },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = FluentTheme.colors.system.critical),
                    onClick = {
                        val target = pendingUninstall?.packageName
                        pendingUninstall = null
                        if (target != null) onUninstall(target)
                    }
                ) { Text(strings.appManagerUninstall) }
            },
            dismissButton = {
                TextButton(onClick = { pendingUninstall = null }) { Text(strings.fileCancel) }
            }
        )
    }

    pendingClearData?.let { app ->
        AlertDialog(
            onDismissRequest = { pendingClearData = null },
            title = { Text(strings.appManagerClearData) },
            text = { Text(strings.appManagerClearDataConfirm(app.label)) },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = FluentTheme.colors.system.critical),
                    onClick = {
                        val target = pendingClearData?.packageName
                        pendingClearData = null
                        if (target != null) onClearData(target)
                    }
                ) { Text(strings.appManagerClearData) }
            },
            dismissButton = {
                TextButton(onClick = { pendingClearData = null }) { Text(strings.fileCancel) }
            }
        )
    }

    if (confirmBatchUninstall) {
        AlertDialog(
            onDismissRequest = { confirmBatchUninstall = false },
            title = { Text(strings.appManagerBatchUninstall) },
            text = { Text(strings.batchDeleteMessage(selectedPackages.size)) },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = FluentTheme.colors.system.critical),
                    onClick = {
                        val targets = selectedPackages.toList()
                        confirmBatchUninstall = false
                        selectedPackages = emptySet()
                        onBatchUninstall(targets)
                    }
                ) { Text(strings.appManagerBatchUninstall) }
            },
            dismissButton = {
                TextButton(onClick = { confirmBatchUninstall = false }) { Text(strings.fileCancel) }
            }
        )
    }
}

@Composable
private fun AppRow(
    app: AppInfo,
    strings: Strings,
    selectionMode: Boolean,
    isSelected: Boolean,
    onToggleSelect: () -> Unit,
    onRequestDetails: () -> Unit,
    onShowDetails: () -> Unit,
    onLaunch: () -> Unit,
    onForceStop: () -> Unit,
    onClearData: () -> Unit,
    onToggleEnabled: () -> Unit,
    onBackup: () -> Unit,
    onUninstall: () -> Unit
) {
    var showMenu by remember { mutableStateOf(false) }
    val iconBitmap = remember(app.iconData) {
        app.iconData?.let { data ->
            runCatching { SkiaImage.makeFromEncoded(data).toComposeImageBitmap() }.getOrNull()
        }
    }

    LaunchedEffect(app.packageName, app.detailsLoaded) {
        if (!app.detailsLoaded) onRequestDetails()
    }

    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selectionMode) {
            Checkbox(checked = isSelected, onCheckedChange = { onToggleSelect() })
            Spacer(Modifier.width(8.dp))
        }
        Surface(
            modifier = Modifier.size(44.dp).clip(FluentTheme.shapes.control),
            color = FluentTheme.colors.subtleFill.secondary,
            shape = FluentTheme.shapes.control
        ) {
            when {
                iconBitmap != null -> Image(
                    bitmap = iconBitmap,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize().padding(3.dp),
                    contentScale = ContentScale.Fit
                )
                !app.detailsLoaded -> Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                }
                else -> Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Regular.Apps,
                        contentDescription = null,
                        tint = FluentTheme.colors.text.text.secondary
                    )
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = app.label,
                    style = FluentTheme.typography.bodyStrong,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!app.isEnabled) {
                    Surface(
                        shape = FluentTheme.shapes.control,
                        color = FluentTheme.colors.system.criticalBackground
                    ) {
                        Text(
                            text = strings.appManagerFilterDisabled,
                            style = FluentTheme.typography.caption,
                            color = FluentTheme.colors.system.critical,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                }
            }
            val metaParts = buildList {
                if (app.label != app.packageName) add(app.packageName)
                if (app.versionName.isNotEmpty()) add("v${app.versionName}")
                if (app.apkSizeBytes > 0L) add(formatBytes(app.apkSizeBytes))
            }
            if (metaParts.isNotEmpty()) {
                Text(
                    text = metaParts.joinToString(" · "),
                    style = FluentTheme.typography.caption,
                    color = FluentTheme.colors.text.text.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        IconButton(onClick = onLaunch) {
            Icon(
                Icons.Regular.Play,
                contentDescription = strings.appManagerLaunch,
                tint = FluentTheme.colors.text.accent.primary
            )
        }

        IconButton(onClick = onBackup) {
            Icon(Icons.Regular.ArrowDownload, contentDescription = strings.appManagerBackupApk)
        }

        Box {
            IconButton(onClick = { showMenu = true }) {
                Icon(Icons.Regular.MoreVertical, contentDescription = strings.commonMoreActions)
            }
            DropdownMenu(
                expanded = showMenu,
                onDismissRequest = { showMenu = false }
            ) {
                DropdownMenuItem(
                    text = { Text(strings.appManagerDetails) },
                    onClick = { showMenu = false; onShowDetails() }
                )
                DropdownMenuItem(
                    text = { Text(strings.appManagerLaunch) },
                    leadingIcon = { Icon(Icons.Regular.Play, contentDescription = null) },
                    onClick = {
                        showMenu = false
                        onLaunch()
                    }
                )
                DropdownMenuItem(
                    text = { Text(strings.appManagerForceStop) },
                    leadingIcon = { Icon(Icons.Regular.Stop, contentDescription = null) },
                    onClick = {
                        showMenu = false
                        onForceStop()
                    }
                )
                DropdownMenuItem(
                    text = { Text(if (app.isEnabled) strings.appManagerFreeze else strings.appManagerUnfreeze) },
                    leadingIcon = { Icon(Icons.Regular.LockClosed, contentDescription = null) },
                    onClick = {
                        showMenu = false
                        onToggleEnabled()
                    }
                )
                DropdownMenuItem(
                    text = { Text(strings.appManagerClearData) },
                    leadingIcon = { Icon(Icons.Regular.Broom, contentDescription = null) },
                    onClick = {
                        showMenu = false
                        onClearData()
                    }
                )
                DropdownMenuItem(
                    text = { Text(strings.appManagerBackupApk) },
                    leadingIcon = { Icon(Icons.Regular.ArrowDownload, contentDescription = null) },
                    onClick = {
                        showMenu = false
                        onBackup()
                    }
                )
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text(strings.appManagerUninstall, color = FluentTheme.colors.system.critical) },
                    leadingIcon = { Icon(Icons.Regular.Delete, contentDescription = null, tint = FluentTheme.colors.system.critical) },
                    onClick = {
                        showMenu = false
                        onUninstall()
                    }
                )
            }
        }
    }
}

private fun chooseApkDestination(app: AppInfo): String? {
    val chooser = JFileChooser().apply {
        dialogTitle = StringsManager.strings.value.apkSaveTitle
        dialogType = JFileChooser.SAVE_DIALOG
        currentDirectory = AppSettings.getExportDirectory()
        fileFilter = FileNameExtensionFilter(StringsManager.strings.value.androidPackageFilter, "apk")
        selectedFile = File(currentDirectory, sanitizeFileName(app.label).ifBlank { app.packageName } + ".apk")
    }
    if (chooser.showSaveDialog(null) != JFileChooser.APPROVE_OPTION) return null
    val selected = chooser.selectedFile ?: return null
    return if (selected.extension.equals("apk", ignoreCase = true)) {
        selected.absolutePath
    } else {
        selected.absolutePath + ".apk"
    }
}

private fun chooseApkBatchDirectory(): String? {
    val chooser = JFileChooser().apply {
        dialogTitle = StringsManager.strings.value.backupDirectoryTitle
        fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
        isAcceptAllFileFilterUsed = false
        currentDirectory = AppSettings.getExportDirectory()
    }
    return if (chooser.showSaveDialog(null) == JFileChooser.APPROVE_OPTION) {
        chooser.selectedFile?.absolutePath
    } else null
}

internal fun chooseLocalApkFile(): File? {
    val chooser = JFileChooser().apply {
        dialogTitle = StringsManager.strings.value.apkSelectTitle
        fileSelectionMode = JFileChooser.FILES_ONLY
        fileFilter = FileNameExtensionFilter(StringsManager.strings.value.androidBundleFilter, "apk", "apks", "xapk")
        currentDirectory = AppSettings.getExportDirectory()
    }
    return if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
        chooser.selectedFile
    } else null
}

private fun sanitizeFileName(value: String): String =
    value.replace(Regex("[<>:\"/\\|?*]"), "_").trim().trimEnd('.')
