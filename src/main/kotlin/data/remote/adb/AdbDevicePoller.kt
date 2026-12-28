package data.remote.adb

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.milliseconds

class AdbDevicePoller(private val adb: Adb) {
    private data class CachedWifiState(val state: AdbWifiState, val timestampMs: Long)

    private val _devices = MutableStateFlow<List<AdbDevice>>(emptyList())
    val devices: StateFlow<List<AdbDevice>> = _devices

    private val _pendingDevices = MutableStateFlow<List<PendingAdbDevice>>(emptyList())
    val pendingDevices: StateFlow<List<PendingAdbDevice>> = _pendingDevices

    private val _currentDevice = MutableStateFlow<AdbDevice?>(null)
    val currentDevice: StateFlow<AdbDevice?> = _currentDevice

    private val _discoveredEndpoints = MutableStateFlow<List<WirelessEndpoint>>(emptyList())
    val discoveredEndpoints: StateFlow<List<WirelessEndpoint>> = _discoveredEndpoints

    private val modelNameCache = ConcurrentHashMap<String, String>()
    private val wifiStateCache = ConcurrentHashMap<String, CachedWifiState>()

    private val fileOperations = AdbFileOperations(adb, { _currentDevice.value })

    fun filesFor(device: AdbDevice): AdbFileOperations = AdbFileOperations(adb, { device })

    suspend fun refreshDiscoveredEndpoints() {
        wifiStateCache.clear()
        runCatching { adb.startWirelessDiscovery() }
        _discoveredEndpoints.value = adb.discoveredConnectEndpoints()
    }

    private suspend fun resolveWifiStateCached(deviceId: String): AdbWifiState {
        val now = System.currentTimeMillis()
        val cached = wifiStateCache[deviceId]
        if (cached != null && now - cached.timestampMs < WIFI_CACHE_TTL_MS) {
            return cached.state
        }
        val fresh = runCatching { adb.wifiState(deviceId) }.getOrDefault(AdbWifiState.WIFI_UNAVAILABLE)
        wifiStateCache[deviceId] = CachedWifiState(fresh, now)
        return fresh
    }

    fun startPolling(scope: CoroutineScope) = scope.launch(Dispatchers.IO) {
        while (isActive) {
            try {
                val (deviceIds, pending) = coroutineScope {
                    val onlineDeferred = async { adb.devices() }
                    val pendingDeferred = async { runCatching { adb.pendingDevices() }.getOrDefault(emptyList()) }
                    onlineDeferred.await() to pendingDeferred.await()
                }
                val activeSet = deviceIds.toSet()
                wifiStateCache.keys.retainAll(activeSet)

                val list = coroutineScope {
                    deviceIds.map { id ->
                        async {
                            val wifiState = resolveWifiStateCached(id)
                            val baseDevice = AdbDevice(id, wifiState)
                            val modelName = modelNameCache[id] ?: runCatching {
                                adb.shellQuiet(baseDevice, "getprop", "ro.product.model", throwOnError = false)
                                    .firstOrNull()
                                    ?.trim()
                                    .orEmpty()
                            }.getOrDefault("").also { resolved ->
                                if (resolved.isNotEmpty()) modelNameCache[id] = resolved
                            }
                            baseDevice.copy(modelName = modelName)
                        }
                    }.awaitAll()
                }
                _devices.value = list
                _pendingDevices.value = pending
                _discoveredEndpoints.value = adb.discoveredConnectEndpoints()

                val current = _currentDevice.value
                if (current == null || list.none { it.deviceId == current.deviceId }) {
                    _currentDevice.value = pickFallbackDevice(list)
                } else {
                    val refreshed = list.firstOrNull { it.deviceId == current.deviceId }
                    if (refreshed != null && refreshed != current) {
                        _currentDevice.value = refreshed
                    }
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

    suspend fun listFilesForSync(
        directoryPath: String,
        maxDepth: Int = 5,
        accessMode: model.RemoteAccessMode = model.RemoteAccessMode.STANDARD,
        runAsPackage: String = ""
    ): List<model.SyncFileEntry> = fileOperations.listFilesForSync(directoryPath, maxDepth, accessMode, runAsPackage)

    suspend fun push(
        originPath: String,
        destinationPath: String,
        accessMode: model.RemoteAccessMode = model.RemoteAccessMode.STANDARD,
        runAsPackage: String = ""
    ) = fileOperations.push(originPath, destinationPath, accessMode, runAsPackage)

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

    suspend fun createFile(
        directoryPath: String,
        fileName: String,
        content: String,
        accessMode: model.RemoteAccessMode = model.RemoteAccessMode.STANDARD,
        runAsPackage: String = ""
    ) = fileOperations.createFile(directoryPath, fileName, content, accessMode, runAsPackage)

    suspend fun changePermissions(
        directoryPath: String,
        fileName: String,
        permissions: String,
        accessMode: model.RemoteAccessMode = model.RemoteAccessMode.STANDARD,
        runAsPackage: String = ""
    ) = fileOperations.changePermissions(directoryPath, fileName, permissions, accessMode, runAsPackage)

    suspend fun installApk(filePath: String): String = fileOperations.installApk(filePath)
    suspend fun installLocalPackage(localFile: java.io.File, onProgress: (Int) -> Unit = {}): String =
        fileOperations.installLocalPackage(localFile, onProgress)

    suspend fun copyFile(
        sourcePath: String,
        destDirectory: String,
        accessMode: model.RemoteAccessMode = model.RemoteAccessMode.STANDARD,
        runAsPackage: String = ""
    ) = fileOperations.copyFile(sourcePath, destDirectory, accessMode, runAsPackage)

    suspend fun moveFile(
        sourcePath: String,
        destDirectory: String,
        accessMode: model.RemoteAccessMode = model.RemoteAccessMode.STANDARD,
        runAsPackage: String = ""
    ) = fileOperations.moveFile(sourcePath, destDirectory, accessMode, runAsPackage)
    suspend fun getInstalledPackages(filter: model.AppListFilter = model.AppListFilter.THIRD_PARTY) =
        fileOperations.getInstalledPackages(filter)
    suspend fun getPackageFlags() = fileOperations.getPackageFlags()
    suspend fun getAppInfo(
        packageName: String,
        includeIcon: Boolean = true,
        isSystemApp: Boolean = false,
        isEnabled: Boolean = true,
        preloadedMeta: BulkPackageMeta? = null
    ) = fileOperations.getAppInfo(packageName, includeIcon, isSystemApp, isEnabled, preloadedMeta)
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
    suspend fun logcatProcesses() = fileOperations.logcatProcesses()
    suspend fun clearLogcat() = fileOperations.clearLogcat()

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

    suspend fun getBulkPackageMetadata() = fileOperations.getBulkPackageMetadata()

    companion object {
        private const val POLLING_INTERVAL_MS = 3000L
        private const val WIFI_CACHE_TTL_MS = 30_000L
    }
}
