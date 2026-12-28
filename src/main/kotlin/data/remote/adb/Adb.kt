package data.remote.adb

data class PendingAdbDevice(
    val deviceId: String,
    val state: String
)

interface Adb {
    fun getAdbPath(): String
    suspend fun devices(): List<String>
    suspend fun pendingDevices(): List<PendingAdbDevice> = emptyList()
    suspend fun wifiState(deviceId: String): AdbWifiState
    suspend fun connect(ipAddress: String, port: String): AdbWifiState
    suspend fun pair(ipAddress: String, port: String, code: String): List<String>
    suspend fun pairAndConnectWithQrCode(pairing: WirelessQrPairing, onStage: (WirelessQrStage) -> Unit)
    suspend fun listAvds(): List<AndroidVirtualDevice>
    
    suspend fun shell(adbDevice: AdbDevice, vararg args: String, throwOnError: Boolean = false): List<String>
    suspend fun shellQuiet(adbDevice: AdbDevice, vararg args: String, throwOnError: Boolean = false): List<String> =
        shell(adbDevice, *args, throwOnError = throwOnError)
    suspend fun push(adbDevice: AdbDevice, localPath: String, remotePath: String, throwOnError: Boolean = false): List<String>
    suspend fun pull(adbDevice: AdbDevice, remotePath: String, localPath: String, throwOnError: Boolean = false): List<String>
    
    fun pushWithProgress(adbDevice: AdbDevice, localPath: String, remotePath: String, progressCallback: AdbTransferProgress): kotlinx.coroutines.flow.Flow<String>
    fun pullWithProgress(adbDevice: AdbDevice, remotePath: String, localPath: String, progressCallback: AdbTransferProgress): kotlinx.coroutines.flow.Flow<String>
    fun logcatFlow(adbDevice: AdbDevice): kotlinx.coroutines.flow.Flow<String> = kotlinx.coroutines.flow.emptyFlow()
    suspend fun startWirelessDiscovery() = Unit
    fun discoveredConnectEndpoints(): List<WirelessEndpoint> = emptyList()

}
