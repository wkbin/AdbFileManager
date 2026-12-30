package viewmodel

import data.remote.adb.AdbDevice
import data.remote.adb.AdbTransferProgress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withPermit
import model.ApkPreviewInfo
import model.AppInfo
import model.AppListFilter
import model.FileTransferBatch
import model.FileTransferItem
import model.RemoteAccessMode
import model.StringsManager
import model.TransferDirection
import model.TransferRoute
import model.stageLocalTransfer
import utils.ApkInspector
import view.effect.FileManagerEffect
import java.io.File
import java.nio.file.Files

internal fun FileManagerViewModel.showAppManager() {
    loadInstalledApps(_state.value.appListFilter, openDialog = true)
}

internal fun FileManagerViewModel.changeAppListFilter(filter: AppListFilter) {
    _state.update { it.copy(appListFilter = filter) }
    loadInstalledApps(filter, openDialog = false)
}

internal fun FileManagerViewModel.loadInstalledApps(filter: AppListFilter, openDialog: Boolean) {
    appDetailsRequested.clear()
    _state.update {
        it.copy(
            showAppManager = if (openDialog) true else it.showAppManager,
            appListLoading = true,
            appList = emptyList()
        )
    }
    deviceScope.launch(Dispatchers.IO) {
        try {
            val packages = adbDevicePoller.getInstalledPackages(filter).sorted()
            val (systemSet, disabledSet) = adbDevicePoller.getPackageFlags()
            val bulkMeta = runCatching { adbDevicePoller.getBulkPackageMetadata() }.getOrDefault(emptyMap())
            bulkPackageMetaCache.putAll(bulkMeta)
            _state.update {
                it.copy(
                    appList = packages.map { packageName ->
                        val isSys = packageName in systemSet
                        val isEn = packageName !in disabledSet
                        val meta = bulkPackageMetaCache[packageName]
                        val base = appInfoCache[packageName] ?: AppInfo(
                            packageName = packageName,
                            apkPath = meta?.apkPath.orEmpty(),
                            versionCode = meta?.versionCode ?: 0L,
                            installSource = meta?.installSource
                        )
                        base.copy(
                            isSystemApp = isSys,
                            isEnabled = isEn,
                            apkPath = base.apkPath.ifEmpty { meta?.apkPath.orEmpty() },
                            versionCode = if (base.versionCode > 0L) base.versionCode else (meta?.versionCode ?: 0L),
                            installSource = base.installSource ?: meta?.installSource
                        )
                    },
                    appListLoading = false
                )
            }
            packages.filterNot { appInfoCache.containsKey(it) }
                .forEach { loadAppDetails(it, includeIcon = false) }
        } catch (e: Exception) {
            _state.update { it.copy(appListLoading = false) }
            _effect.emit(FileManagerEffect.ShowErrorTips(e.message ?: strings.appManagerLoadFailed))
        }
    }
}

internal fun FileManagerViewModel.loadAppDetails(packageName: String, includeIcon: Boolean = true) {
    val requestKey = "${if (includeIcon) "icon" else "label"}:$packageName"
    if (packageName.isBlank() || !appDetailsRequested.add(requestKey)) return
    val existing = _state.value.appList.firstOrNull { it.packageName == packageName }
    deviceScope.launch(Dispatchers.IO) {
        val appInfo = try {
            val semaphore = if (includeIcon) appIconSemaphore else appLabelSemaphore
            semaphore.withPermit {
                adbDevicePoller.getAppInfo(
                    packageName = packageName,
                    includeIcon = includeIcon,
                    isSystemApp = existing?.isSystemApp ?: false,
                    isEnabled = existing?.isEnabled ?: true,
                    preloadedMeta = bulkPackageMetaCache[packageName]
                )
            }
        } catch (_: Exception) {
            AppInfo(
                packageName = packageName,
                detailsLoaded = includeIcon,
                isSystemApp = existing?.isSystemApp ?: false,
                isEnabled = existing?.isEnabled ?: true
            )
        }
        appInfoCache.compute(packageName) { _, cached ->
            cached?.copy(
                label = appInfo.label.takeUnless { it == packageName } ?: cached.label,
                iconData = appInfo.iconData ?: cached.iconData,
                detailsLoaded = cached.detailsLoaded || appInfo.detailsLoaded,
                versionName = appInfo.versionName.ifEmpty { cached.versionName },
                versionCode = if (appInfo.versionCode > 0L) appInfo.versionCode else cached.versionCode,
                apkSizeBytes = if (appInfo.apkSizeBytes > 0L) appInfo.apkSizeBytes else cached.apkSizeBytes,
                apkPath = appInfo.apkPath.ifEmpty { cached.apkPath },
                installSource = appInfo.installSource ?: cached.installSource,
                requestedPermissions = appInfo.requestedPermissions ?: cached.requestedPermissions,
                isSystemApp = existing?.isSystemApp ?: appInfo.isSystemApp,
                isEnabled = existing?.isEnabled ?: appInfo.isEnabled
            ) ?: appInfo
        }
        _state.update { state ->
            state.copy(
                appList = state.appList.map { current ->
                    if (current.packageName == packageName) {
                        current.copy(
                            label = appInfo.label.takeUnless { it == packageName } ?: current.label,
                            iconData = appInfo.iconData ?: current.iconData,
                            detailsLoaded = current.detailsLoaded || appInfo.detailsLoaded,
                            versionName = appInfo.versionName.ifEmpty { current.versionName },
                            versionCode = if (appInfo.versionCode > 0L) appInfo.versionCode else current.versionCode,
                            apkSizeBytes = if (appInfo.apkSizeBytes > 0L) appInfo.apkSizeBytes else current.apkSizeBytes,
                            apkPath = appInfo.apkPath.ifEmpty { current.apkPath },
                            installSource = appInfo.installSource ?: current.installSource,
                            requestedPermissions = appInfo.requestedPermissions ?: current.requestedPermissions
                        )
                    } else current
                }
            )
        }
    }
}

internal fun FileManagerViewModel.uninstallApp(packageName: String) {
    if (packageName.isBlank()) return
    _state.update { it.copy(operationInProgress = true) }
    deviceScope.launch(Dispatchers.IO) {
        try {
            adbDevicePoller.uninstallApp(packageName)
            appInfoCache.remove(packageName)
            _state.update { it.copy(appList = it.appList.filter { a -> a.packageName != packageName }) }
            _effect.emit(FileManagerEffect.ShowSuccessTips("${strings.appUninstalled}: $packageName"))
        } catch (e: Exception) {
            _effect.emit(FileManagerEffect.ShowErrorTips(e.message ?: strings.appUninstallFailed))
        } finally {
            _state.update { it.copy(operationInProgress = false) }
        }
    }
}

internal fun FileManagerViewModel.batchUninstallApps(packageNames: List<String>) {
    if (packageNames.isEmpty()) return
    _state.update { it.copy(operationInProgress = true) }
    deviceScope.launch(Dispatchers.IO) {
        val failures = mutableListOf<String>()
        packageNames.forEach { pkg ->
            try {
                adbDevicePoller.uninstallApp(pkg)
                appInfoCache.remove(pkg)
            } catch (_: Exception) {
                failures += pkg
            }
        }
        val succeeded = packageNames.filterNot { it in failures }.toSet()
        _state.update { state ->
            state.copy(
                appList = state.appList.filterNot { it.packageName in succeeded },
                operationInProgress = false
            )
        }
        if (failures.isEmpty()) {
            _effect.emit(FileManagerEffect.ShowSuccessTips("${strings.appUninstalled} · ${succeeded.size}"))
        } else {
            _effect.emit(FileManagerEffect.ShowErrorTips("${strings.appUninstallFailed}: ${failures.joinToString()}"))
        }
    }
}

internal fun FileManagerViewModel.setAppEnabled(packageName: String, enabled: Boolean) {
    if (packageName.isBlank()) return
    _state.update { it.copy(operationInProgress = true) }
    deviceScope.launch(Dispatchers.IO) {
        try {
            adbDevicePoller.setAppEnabled(packageName, enabled)
            appInfoCache[packageName]?.let { cached ->
                appInfoCache[packageName] = cached.copy(isEnabled = enabled)
            }
            _state.update { state ->
                state.copy(
                    appList = state.appList.map { app ->
                        if (app.packageName == packageName) app.copy(isEnabled = enabled) else app
                    }
                )
            }
            _effect.emit(FileManagerEffect.ShowSuccessTips("${if (enabled) strings.appEnabled else strings.appDisabled}: $packageName"))
        } catch (e: Exception) {
            _effect.emit(FileManagerEffect.ShowErrorTips(e.message ?: strings.actionFailed))
        } finally {
            _state.update { it.copy(operationInProgress = false) }
        }
    }
}

internal fun FileManagerViewModel.backupApk(packageName: String, destinationPath: String) {
    if (packageName.isBlank() || destinationPath.isBlank()) return
    enqueueApkBackups(listOf(packageName to File(destinationPath).absoluteFile))
}

internal fun FileManagerViewModel.batchBackupApks(packageNames: List<String>, destinationDirectory: String) {
    if (packageNames.isEmpty() || destinationDirectory.isBlank()) return
    val directory = File(destinationDirectory).absoluteFile
    enqueueApkBackups(packageNames.map { it to File(directory, "$it.apk") })
}

private fun FileManagerViewModel.enqueueApkBackups(backups: List<Pair<String, File>>) {
    val device = transferDevice() ?: return
    val operations = adbDevicePoller.filesFor(device)
    val apps = _state.value.appList.associateBy { it.packageName }
    val items = backups.map { (packageName, target) ->
        val app = apps[packageName]
        var path = app?.apkPath?.takeIf { it.isNotBlank() }
        FileTransferItem(
            TransferRoute(path ?: packageName, target.absolutePath), "$packageName.apk", app?.apkSizeBytes ?: 0
        ) { onConflict, progress ->
            stageLocalTransfer(target, false, { onConflict(it.absolutePath) }) { staged ->
                val sourcePath = path ?: operations.getAppApkPath(packageName)
                    ?: error("APK path not found for $packageName")
                path = sourcePath
                operations.pullTransfer(sourcePath, staged, false, RemoteAccessMode.STANDARD, "", AdbTransferProgress(progress))
            } != null
        }
    }
    enqueueFileBatch(device, TransferDirection.BACKUP_APK, FileTransferBatch(items)) {
        _effect.emit(FileManagerEffect.LocalFilesChanged)
    }
}

internal fun FileManagerViewModel.inspectLocalApk(file: File) {
    val device = transferDevice() ?: return
    _state.update { it.copy(operationInProgress = true) }
    deviceScope.launch(Dispatchers.IO) {
        try {
            val preview = inspectApkForDevice(file, device)
            val previousTempDir = _state.value.pendingApkPreview?.temporaryDirectoryToClean
            _state.update { it.copy(pendingApkPreview = preview) }
            previousTempDir?.let(::cleanupTempApkDir)
        } catch (e: Exception) {
            _effect.emit(FileManagerEffect.ShowErrorTips("${StringsManager.strings.value.apkInspectFailed}: ${e.message.orEmpty()}"))
        } finally {
            _state.update { it.copy(operationInProgress = false) }
        }
    }
}

internal fun FileManagerViewModel.inspectRemoteApk(fileName: String) {
    val device = transferDevice() ?: return
    val state = _state.value
    val remotePath = if (directoryPath.isEmpty()) fileName else "$directoryPath/$fileName"
    _state.update { it.copy(operationInProgress = true) }
    deviceScope.launch(Dispatchers.IO) {
        val tempDir = Files.createTempDirectory("afm-apk-inspect-").toFile().apply { deleteOnExit() }
        trackedTempApkDirs += tempDir
        val tempApk = File(tempDir, fileName).apply { deleteOnExit() }
        var publishedToState = false
        try {
            adbDevicePoller.filesFor(device).pull(remotePath, tempApk.absolutePath, state.accessMode, state.runAsPackage)
            val preview = inspectApkForDevice(tempApk, device).copy(temporaryDirectoryToClean = tempDir)
            val previousTempDir = _state.value.pendingApkPreview?.temporaryDirectoryToClean
            _state.update { it.copy(pendingApkPreview = preview) }
            publishedToState = true
            previousTempDir?.let(::cleanupTempApkDir)
        } catch (e: Exception) {
            _effect.emit(FileManagerEffect.ShowErrorTips("${StringsManager.strings.value.apkInspectFailed}: ${e.message.orEmpty()}"))
        } finally {
            if (!publishedToState) cleanupTempApkDir(tempDir)
            _state.update { it.copy(operationInProgress = false) }
        }
    }
}

internal fun FileManagerViewModel.dismissApkPreview() {
    val tempDir = _state.value.pendingApkPreview?.temporaryDirectoryToClean
    _state.update { it.copy(pendingApkPreview = null) }
    if (tempDir != null) {
        viewModelScopeCleanup(tempDir)
    }
}

private suspend fun FileManagerViewModel.inspectApkForDevice(file: File, device: AdbDevice): ApkPreviewInfo {
    val preview = ApkInspector.inspectLocalPackage(file)
    val permissions = if (preview.packageName.isNotBlank()) {
        _state.value.appList.firstOrNull { it.packageName == preview.packageName }?.requestedPermissions
            ?: adbDevicePoller.filesFor(device).getAppInfo(preview.packageName, includeIcon = false).requestedPermissions
    } else null
    return preview.copy(installedPermissions = permissions)
}

internal fun FileManagerViewModel.installLocalApk(file: File) {
    val device = transferDevice() ?: return
    val operations = adbDevicePoller.filesFor(device)
    val pendingPreview = _state.value.pendingApkPreview
    val tempDirToClean = pendingPreview?.takeIf { it.localFile == file }?.temporaryDirectoryToClean
    _state.update { it.copy(pendingApkPreview = null) }
    enqueueTransfer(
        title = file.name,
        direction = TransferDirection.UPLOAD,
        totalBytes = file.length(),
        device = device
    ) { taskId ->
        try {
            operations.installLocalPackage(file) { pct ->
                transferQueue.updateProgress(
                    taskId = taskId,
                    bytesTransferred = file.length() * pct / 100L,
                    totalBytes = file.length(),
                    currentItemLabel = if (pct >= 99) "pm install..." else file.name
                )
            }
            tempDirToClean?.let(::cleanupTempApkDir)
            _effect.emit(FileManagerEffect.ShowSuccessTips(StringsManager.strings.value.apkInstallSuccess))
            if (fileDevice?.deviceId == device.deviceId && _state.value.showAppManager) {
                appInfoCache.clear()
                loadInstalledApps(_state.value.appListFilter, openDialog = false)
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            tempDirToClean?.let(::cleanupTempApkDir)
            throw cancelled
        }
    }
}

internal fun FileManagerViewModel.launchApp(packageName: String) {
    deviceScope.launch(Dispatchers.IO) {
        try {
            adbDevicePoller.launchApp(packageName)
            _effect.emit(FileManagerEffect.ShowSuccessTips("${strings.appLaunchSent}: $packageName"))
        } catch (e: Exception) {
            _effect.emit(FileManagerEffect.ShowErrorTips("${strings.appLaunchFailed}: ${e.message.orEmpty()}"))
        }
    }
}

internal fun FileManagerViewModel.forceStopApp(packageName: String) {
    deviceScope.launch(Dispatchers.IO) {
        try {
            adbDevicePoller.forceStopApp(packageName)
            _effect.emit(FileManagerEffect.ShowSuccessTips("${strings.appStopped}: $packageName"))
        } catch (e: Exception) {
            _effect.emit(FileManagerEffect.ShowErrorTips("${strings.appStopFailed}: ${e.message.orEmpty()}"))
        }
    }
}

internal fun FileManagerViewModel.clearAppData(packageName: String) {
    deviceScope.launch(Dispatchers.IO) {
        try {
            adbDevicePoller.clearAppData(packageName)
            _effect.emit(FileManagerEffect.ShowSuccessTips("${strings.appDataCleared}: $packageName"))
        } catch (e: Exception) {
            _effect.emit(FileManagerEffect.ShowErrorTips("${strings.appClearFailed}: ${e.message.orEmpty()}"))
        }
    }
}
