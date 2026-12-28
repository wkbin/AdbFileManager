package data.remote.adb

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.toList
import kotlinx.io.IOException
import data.remote.adb.env.Environment
import java.io.File

class AdbImpl(
    private val defaultAdbPath: String,
    private val terminal: Terminal
) : Adb {
    override fun getAdbPath(): String = model.AppSettings.getEffectiveAdbPath(defaultAdbPath)
    private val executablePath get() = getAdbPath()

    override suspend fun devices(): List<String> {
        val result = terminal.runSafe(listOf(executablePath, "devices"), timeoutMs = 8_000, logOutput = false)
        return parseAdbDevicesOutput(result)
    }

    override suspend fun pendingDevices(): List<PendingAdbDevice> {
        val result = terminal.runSafe(listOf(executablePath, "devices"), timeoutMs = 8_000, logOutput = false)
        return parsePendingAdbDevices(result)
    }

    override suspend fun wifiState(deviceId: String): AdbWifiState {
        deviceIdToAdbWifiState(deviceId)?.let { return it }
        val result = runCatching {
            terminal.runSafe(
                listOf(executablePath, "-s", deviceId, "shell", "ip", "route"),
                timeoutMs = 4_000,
                logOutput = false
            )
        }.getOrDefault(emptyList())

        val regex = """(\b\d{1,3}\.\d{1,3}\.\d{1,3}\.\d{1,3}\b)$""".toRegex()
        val ipAddress = result
            .filter { line -> line.contains("dev wlan0") }
            .map { line -> regex.find(line)?.value }
            .firstOrNull()
            ?: return AdbWifiState.WIFI_UNAVAILABLE
        val isConnected = deviceId.contains("adb-tls-connect")
        return AdbWifiState(isConnected, ipAddress, null)
    }

    override suspend fun connect(
        ipAddress: String,
        port: String
    ): AdbWifiState {
        terminal.runSafe(listOf(executablePath, "connect", "$ipAddress:$port"))
        return AdbWifiState(false, ipAddress, port)
    }

    override suspend fun pair(
        ipAddress: String,
        port: String,
        code: String
    ): List<String> {
        return terminal.runSafe(listOf(executablePath, "pair", "$ipAddress:$port", code))
    }

    override suspend fun pairAndConnectWithQrCode(pairing: WirelessQrPairing, onStage: (WirelessQrStage) -> Unit) {
        val paired = awaitQrPairingEndpoint(pairing, ::discoverWirelessServices)
        onStage(WirelessQrStage.PAIRING)
        val address = if (':' in paired.host) "[${paired.host}]:${paired.port}" else "${paired.host}:${paired.port}"
        val response = terminal.runSafe(
            listOf(executablePath, "pair", address),
            throwOnError = true,
            timeoutMs = 15_000,
            stdin = pairing.password
        )
        val success = response.firstOrNull { "Successfully paired to " in it }
            ?: throw AdbConnectionException("ADB pairing failed")
        val guid = success.substringAfter("[guid=", "").substringBefore(']').ifBlank { null }

        onStage(WirelessQrStage.CONNECTING)
        val endpoint = awaitQrConnectionEndpoint(paired, ::discoverWirelessServices, guid)
        val service = "${endpoint.name}.${endpoint.serviceType}"
        val connection = terminal.runSafe(listOf(executablePath, "connect", service), throwOnError = true)
        if (connection.none { it.startsWith("connected to ") || it.startsWith("already connected to ") }) {
            throw AdbConnectionException("ADB connection failed")
        }
    }

    private suspend fun discoverWirelessServices(): List<WirelessEndpoint> {
        val output = terminal.runSafe(listOf(executablePath, "mdns", "services"), throwOnError = true)
        return parseAdbMdnsServices(output)
    }

    override suspend fun listAvds(): List<AndroidVirtualDevice> {
        val androidHome = try {
            Environment.ANDROID_HOME
        } catch (tr: Throwable) {
            null
        } ?: return emptyList()

        return try {
            terminal.runSafe(listOf("$androidHome/emulator/emulator", "-list-avds"))
                .map { name -> AndroidVirtualDevice(name) }
        } catch (e: IOException) {
            emptyList()
        }
    }

    override suspend fun shell(
        adbDevice: AdbDevice,
        vararg args: String,
        throwOnError: Boolean
    ): List<String> {
        val commandArgs = mutableListOf(executablePath, "-s", adbDevice.deviceId, "shell")
        commandArgs.addAll(args)
        return terminal.runSafe(commandArgs, throwOnError)
    }

    override suspend fun shellQuiet(adbDevice: AdbDevice, vararg args: String, throwOnError: Boolean): List<String> =
        terminal.runSafe(listOf(executablePath, "-s", adbDevice.deviceId, "shell") + args,
            throwOnError, logOutput = false)

    override suspend fun push(
        adbDevice: AdbDevice,
        localPath: String,
        remotePath: String,
        throwOnError: Boolean
    ): List<String> {
        return terminal.runSafe(
            listOf(executablePath, "-s", adbDevice.deviceId, "push", localPath, remotePath),
            throwOnError
        )
    }

    override suspend fun pull(
        adbDevice: AdbDevice,
        remotePath: String,
        localPath: String,
        throwOnError: Boolean
    ): List<String> {
        val args = listOf(executablePath, "-s", adbDevice.deviceId, "pull", remotePath, localPath)
        return if (throwOnError) terminal.connectSafe(args).toList() else terminal.runSafe(args)
    }

    override fun pushWithProgress(
        adbDevice: AdbDevice,
        localPath: String,
        remotePath: String,
        progressCallback: AdbTransferProgress
    ): Flow<String> {
        val commandArgs = listOf(executablePath, "-s", adbDevice.deviceId, "push", "-p", localPath, remotePath)
        val progressRegex = Regex("""\[(\d+)%]""")
        return terminal.connectSafe(commandArgs).onEach { line ->
            progressRegex.find(line)?.groupValues?.get(1)?.toIntOrNull()?.let {
                progressCallback.onProgress(it)
            }
        }
    }

    override fun pullWithProgress(
        adbDevice: AdbDevice,
        remotePath: String,
        localPath: String,
        progressCallback: AdbTransferProgress
    ): Flow<String> {
        val commandArgs = listOf(executablePath, "-s", adbDevice.deviceId, "pull", "-p", remotePath, localPath)
        val progressRegex = Regex("""\[(\d+)%]""")
        return terminal.connectSafe(commandArgs).onEach { line ->
            progressRegex.find(line)?.groupValues?.get(1)?.toIntOrNull()?.let { pct ->
                progressCallback.onProgress(pct.coerceIn(0, 100))
            }
        }
    }

    override fun logcatFlow(adbDevice: AdbDevice): Flow<String> {
        return terminal.connectSafe(listOf(executablePath, "-s", adbDevice.deviceId, "logcat", "-v", "threadtime"))
    }

    private fun deviceIdToAdbWifiState(deviceId: String): AdbWifiState? {
        val regex = """(\d{1,3}\.\d{1,3}\.\d{1,3}\.\d{1,3}):(\d+)""".toRegex()
        val matchResult = regex.find(deviceId)
            ?: return null
        val (ipAddress, port) = matchResult.destructured
        return AdbWifiState(true, ipAddress, port)
    }
}

internal fun parseAdbDevicesOutput(output: List<String>): List<String> {
    val headerIdx = output.indexOfFirst { it.trim() == "List of devices attached" }
    if (headerIdx < 0) return emptyList()
    val onlineRegex = Regex("""^(\S+)\s+device(?:\s|$)""")
    return output.drop(headerIdx + 1)
        .mapNotNull { line -> onlineRegex.find(line.trim())?.groupValues?.get(1) }
}

internal fun parsePendingAdbDevices(output: List<String>): List<PendingAdbDevice> {
    val headerIdx = output.indexOfFirst { it.trim() == "List of devices attached" }
    if (headerIdx < 0) return emptyList()
    val pendingRegex = Regex("""^(\S+)\s+(unauthorized|offline|recovery|bootloader|sideload)(?:\s|$)""")
    return output.drop(headerIdx + 1)
        .mapNotNull { line ->
            val match = pendingRegex.find(line.trim()) ?: return@mapNotNull null
            PendingAdbDevice(deviceId = match.groupValues[1], state = match.groupValues[2])
        }
}

internal fun parseAdbMdnsServices(output: List<String>): List<WirelessEndpoint> = output.mapNotNull { line ->
    val fields = line.trim().split(Regex("\\s+"))
    if (fields.size != 3) return@mapNotNull null
    val (name, type, address) = fields
    val serviceType = type.removeSuffix(".local.").removeSuffix(".")
    if (serviceType != ADB_TLS_PAIRING && serviceType != ADB_TLS_CONNECT) return@mapNotNull null
    val host = address.substringBeforeLast(':', "").removeSurrounding("[", "]")
    val port = address.substringAfterLast(':').toIntOrNull() ?: return@mapNotNull null
    if (host.isBlank() || port !in 1..65535) return@mapNotNull null
    WirelessEndpoint(name, host, port, serviceType)
}
