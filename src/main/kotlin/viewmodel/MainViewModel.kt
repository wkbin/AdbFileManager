package viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import data.remote.adb.Adb
import data.remote.adb.AdbDevice
import data.remote.adb.AdbDevicePoller
import data.remote.adb.PendingAdbDevice
import data.remote.adb.WirelessEndpoint
import data.remote.adb.WirelessQrPairing
import data.remote.adb.WirelessQrStage
import java.io.File
import utils.UpdateInfo
import utils.VersionChecker

class MainViewModel(
    private val adbDevicePoller: AdbDevicePoller,
    private val adb: Adb
) : ViewModel() {

    val devices: StateFlow<List<AdbDevice>> get() = adbDevicePoller.devices
    val pendingDevices: StateFlow<List<PendingAdbDevice>> get() = adbDevicePoller.pendingDevices
    val currentDevice: StateFlow<AdbDevice?> get() = adbDevicePoller.currentDevice
    val discoveredEndpoints: StateFlow<List<WirelessEndpoint>> get() = adbDevicePoller.discoveredEndpoints

    private val _connectionError = MutableStateFlow<String?>(null)
    val connectionError: StateFlow<String?> = _connectionError

    fun dismissConnectionError() { _connectionError.value = null }

    private val _updateInfo = MutableStateFlow<UpdateInfo?>(null)
    val updateInfo: StateFlow<UpdateInfo?> get() = _updateInfo

    init {
        adbDevicePoller.startPolling(viewModelScope)
        checkUpdate()
    }

    override fun onCleared() {
        (adb as? AutoCloseable)?.close()
        super.onCleared()
    }

    private fun checkUpdate() {
        viewModelScope.launch(Dispatchers.IO) {
            _updateInfo.value = VersionChecker.checkForUpdates()
        }
    }

    fun pairAndConnectDevice(ipAddress: String, port: String, pairingPort: String, pairingCode: String) {
        viewModelScope.launch(Dispatchers.IO) {
            _connectionError.value = null
            try {
                require(pairingPort.isBlank() == pairingCode.isBlank()) {
                    model.StringsManager.strings.value.wirelessPairFieldsIncomplete
                }
                if (pairingPort.isNotEmpty() && pairingCode.isNotEmpty()) {
                    // Pair first using Adb directly
                    adb.pair(ipAddress, pairingPort, pairingCode)
                }
                // Connect using Adb directly
                val ipPort = if (adb is data.remote.adb.KadbAdb && model.AppSettings.useKadbWireless) port else port.ifEmpty { "5555" }
                adb.connect(ipAddress, ipPort)
                
                // Update device list manually or wait for poller to pick it up
                // The poller should detect the new connection
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                _connectionError.value = e.message ?: "Connection failed"
            }
        }
    }

    suspend fun pairAndConnectWithQrCode(pairing: WirelessQrPairing, onStage: (WirelessQrStage) -> Unit) {
        adb.pairAndConnectWithQrCode(pairing, onStage)
    }

    fun refreshWirelessDiscovery() {
        viewModelScope.launch(Dispatchers.IO) {
            adbDevicePoller.refreshDiscoveredEndpoints()
        }
    }

    suspend fun runShellOnDevice(device: AdbDevice, command: String): List<String> {
        val quoted = "'${command.replace("'", "'\\''")}'"
        return adb.shell(device, "sh", "-c", quoted, throwOnError = true)
    }

    suspend fun installApkOnDevice(
        device: AdbDevice,
        apkFile: File,
        onProgress: (Int) -> Unit = {}
    ): String = adbDevicePoller.filesFor(device).installLocalPackage(apkFile, onProgress)

    suspend fun pushLocalPathToDevice(
        device: AdbDevice,
        localSource: File,
        remoteDirectory: String
    ): String {
        val cleanDestDir = "/${remoteDirectory.trim().trim('/')}"
        val remoteTarget = if (cleanDestDir == "/") "/${localSource.name}" else "$cleanDestDir/${localSource.name}"
        val ops = adbDevicePoller.filesFor(device)
        if (localSource.isDirectory) {
            ops.pushDirectoryWithProgress(localSource, remoteTarget) { _, _, _, _, _ -> }
        } else {
            ops.push(localSource.absolutePath, remoteTarget)
        }
        return remoteTarget
    }

    fun connect(device: AdbDevice) {
        adbDevicePoller.connect(device)
    }

    fun disconnect() {
        adbDevicePoller.disconnect()
    }
}
