package data.remote.adb

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

class AdbDevicePoller(private val adb: Adb) {
    private val _devices = MutableStateFlow<List<AdbDevice>>(emptyList())
    val devices: StateFlow<List<AdbDevice>> = _devices

    private val _currentDevice = MutableStateFlow<AdbDevice?>(null)
    val currentDevice: StateFlow<AdbDevice?> = _currentDevice

    private val fileOperations = AdbFileOperations(adb, { _currentDevice.value })

    fun startPolling(scope: CoroutineScope) = scope.launch(Dispatchers.IO) {
        while (isActive) {
            try {
                val deviceIds = adb.devices()
                val list = deviceIds.map { id -> AdbDevice(id, adb.wifiState(id)) }
                _devices.value = list

                val current = _currentDevice.value
                if (current == null || list.none { it.deviceId == current.deviceId }) {
                    _currentDevice.value = pickFallbackDevice(list)
                }
            } catch (e: Exception) {
                println("ADB polling error: ${e.message}")
            }
            delay(POLLING_INTERVAL_MS.milliseconds)
        }
    }

    fun connect(device: AdbDevice) {
        _currentDevice.value = device
    }

    fun disconnect() {
        _currentDevice.value = null
    }

    private fun pickFallbackDevice(list: List<AdbDevice>): AdbDevice? {
        return list.firstOrNull()
    }

    suspend fun delete(
        filePath: String,
        accessMode: model.RemoteAccessMode = model.RemoteAccessMode.STANDARD,
        runAsPackage: String = ""
    ) = fileOperations.delete(filePath, accessMode, runAsPackage)

    suspend fun loadFiles(
        directoryPath: String,
        showHiddenFiles: Boolean = model.AppSettings.showHiddenFiles,
        accessMode: model.RemoteAccessMode = model.RemoteAccessMode.STANDARD,
        runAsPackage: String = ""
    ): List<String> = fileOperations.loadFiles(directoryPath, showHiddenFiles, accessMode, runAsPackage)

    suspend fun searchFiles(
        directoryPath: String,
        query: String,
        maxDepth: Int = 4,
        accessMode: model.RemoteAccessMode = model.RemoteAccessMode.STANDARD,
        runAsPackage: String = ""
    ): List<String> = fileOperations.searchFiles(directoryPath, query, maxDepth, accessMode, runAsPackage)

    suspend fun push(originPath: String, destinationPath: String) = fileOperations.push(originPath, destinationPath)

    suspend fun pull(
        originPath: String,
        destinationPath: String,
        accessMode: model.RemoteAccessMode = model.RemoteAccessMode.STANDARD,
        runAsPackage: String = ""
    ) = fileOperations.pull(originPath, destinationPath, accessMode, runAsPackage)

    suspend fun pushDirectoryWithProgress(
        originDir: java.io.File,
        destinationPath: String,
        onProgress: (currentFile: String, completedBytes: Long, totalBytes: Long, completedFiles: Int, totalFiles: Int) -> Unit
    ) = fileOperations.pushDirectoryWithProgress(originDir, destinationPath, onProgress)

    suspend fun pullDirectoryWithProgress(
        remoteDir: String,
        localDir: java.io.File,
        onProgress: (currentFile: String, completedBytes: Long, totalBytes: Long, completedFiles: Int, totalFiles: Int) -> Unit
    ) = fileOperations.pullDirectoryWithProgress(remoteDir, localDir, onProgress)

    suspend fun checkPermission(
        directoryPath: String,
        accessMode: model.RemoteAccessMode = model.RemoteAccessMode.STANDARD,
        runAsPackage: String = ""
    ): Boolean = fileOperations.checkPermission(directoryPath, accessMode, runAsPackage)

    suspend fun renameFile(
        directoryPath: String,
        oldName: String,
        newName: String,
        accessMode: model.RemoteAccessMode = model.RemoteAccessMode.STANDARD,
        runAsPackage: String = ""
    ) = fileOperations.renameFile(directoryPath, oldName, newName, accessMode, runAsPackage)

    suspend fun createDirectory(
        directoryPath: String,
        dirName: String,
        accessMode: model.RemoteAccessMode = model.RemoteAccessMode.STANDARD,
        runAsPackage: String = ""
    ) = fileOperations.createDirectory(directoryPath, dirName, accessMode, runAsPackage)

    suspend fun createFile(directoryPath: String, fileName: String, content: String) = fileOperations.createFile(directoryPath, fileName, content)
    suspend fun changePermissions(directoryPath: String, fileName: String, permissions: String) = fileOperations.changePermissions(directoryPath, fileName, permissions)
    suspend fun installApk(filePath: String): String = fileOperations.installApk(filePath)
    suspend fun installLocalPackage(localFile: java.io.File, onProgress: (Int) -> Unit = {}): String =
        fileOperations.installLocalPackage(localFile, onProgress)
    suspend fun copyFile(sourcePath: String, destDirectory: String) = fileOperations.copyFile(sourcePath, destDirectory)
    suspend fun moveFile(sourcePath: String, destDirectory: String) = fileOperations.moveFile(sourcePath, destDirectory)
    suspend fun getInstalledPackages(filter: model.AppListFilter = model.AppListFilter.THIRD_PARTY) =
        fileOperations.getInstalledPackages(filter)
    suspend fun getPackageFlags() = fileOperations.getPackageFlags()
    suspend fun getAppInfo(
        packageName: String,
        includeIcon: Boolean = true,
        isSystemApp: Boolean = false,
        isEnabled: Boolean = true
    ) = fileOperations.getAppInfo(packageName, includeIcon, isSystemApp, isEnabled)
    suspend fun getAppApkPath(packageName: String) = fileOperations.getAppApkPath(packageName)
    suspend fun uninstallApp(packageName: String) = fileOperations.uninstallApp(packageName)
    suspend fun backupApk(packageName: String, destinationPath: String, onProgress: (Int) -> Unit = {}) =
        fileOperations.backupApk(packageName, destinationPath, onProgress)
    suspend fun launchApp(packageName: String) = fileOperations.launchApp(packageName)
    suspend fun forceStopApp(packageName: String) = fileOperations.forceStopApp(packageName)
    suspend fun clearAppData(packageName: String) = fileOperations.clearAppData(packageName)
    suspend fun setAppEnabled(packageName: String, enabled: Boolean) = fileOperations.setAppEnabled(packageName, enabled)
    suspend fun rebootDevice(mode: model.RebootMode) = fileOperations.rebootDevice(mode)
    suspend fun getDeviceDetailedInfo(): model.DeviceDetailedInfo = fileOperations.getDeviceDetailedInfo()
    suspend fun takeScreenshot(destinationPath: String) = fileOperations.takeScreenshot(destinationPath)
    suspend fun pushClipboard(text: String) = fileOperations.pushClipboard(text)
    suspend fun readClipboardAttempt(): String? = fileOperations.readClipboardAttempt()
    fun logcatFlow(): kotlinx.coroutines.flow.Flow<String> = fileOperations.logcatFlow()
    suspend fun clearLogcat() = fileOperations.clearLogcat()
    suspend fun startScreenRecord(remotePath: String) = fileOperations.startScreenRecord(remotePath)
    suspend fun stopScreenRecordAndPull(remotePath: String, destinationPath: String) =
        fileOperations.stopScreenRecordAndPull(remotePath, destinationPath)

    fun pushWithProgress(
        localPath: String,
        remotePath: String,
        progressCallback: AdbTransferProgress
    ): kotlinx.coroutines.flow.Flow<String> =
        fileOperations.pushWithProgress(localPath, remotePath, progressCallback)

    fun pullWithProgress(
        remotePath: String,
        localPath: String,
        progressCallback: AdbTransferProgress
    ): kotlinx.coroutines.flow.Flow<String> {
        val device = _currentDevice.value ?: throw AdbDeviceNotFoundException()
        return adb.pullWithProgress(device, remotePath, localPath, progressCallback)
    }

    suspend fun pair(ipAddress: String, port: String, pairingPort: String, pairingCode: String) {
        val device = _currentDevice.value ?: return
        val ipPort = port.ifEmpty { "5555" }
        if (pairingPort.isNotEmpty() && pairingCode.isNotEmpty()) {
            adb.pair(ipAddress, pairingPort, pairingCode)
        } else {
            adb.shell(device, "tcpip", ipPort, throwOnError = true)
        }
    }

    companion object {
        private const val POLLING_INTERVAL_MS = 3000L
    }
}
