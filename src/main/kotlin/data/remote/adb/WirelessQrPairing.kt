package data.remote.adb

import java.security.SecureRandom
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

class WirelessQrPairing private constructor(val serviceName: String, internal val password: String) {
    val payload: String get() = "WIFI:T:ADB;S:$serviceName;P:$password;;"

    companion object {
        private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
        private val random = SecureRandom()

        fun create() = WirelessQrPairing("studio-${randomToken(10)}", randomToken(16))

        private fun randomToken(length: Int) = buildString(length) {
            repeat(length) { append(ALPHABET[random.nextInt(ALPHABET.length)]) }
        }
    }
}

enum class WirelessQrStage { WAITING_FOR_SCAN, PAIRING, CONNECTING }

internal const val ADB_TLS_PAIRING = "_adb-tls-pairing._tcp"
internal const val ADB_TLS_CONNECT = "_adb-tls-connect._tcp"

internal suspend fun awaitQrPairingEndpoint(
    pairing: WirelessQrPairing,
    discover: suspend () -> List<WirelessEndpoint>
) = awaitWirelessEndpoint(120_000, discover) { endpoint ->
    endpoint.serviceType == ADB_TLS_PAIRING && endpoint.name.equals(pairing.serviceName, ignoreCase = true)
}

internal suspend fun awaitQrConnectionEndpoint(
    pairedEndpoint: WirelessEndpoint,
    discover: suspend () -> List<WirelessEndpoint>,
    guid: String? = null
) = awaitWirelessEndpoint(15_000, discover) { endpoint ->
    endpoint.serviceType == ADB_TLS_CONNECT && if (guid != null) {
        endpoint.name.equals(guid, ignoreCase = true) || endpoint.name.startsWith("$guid-", ignoreCase = true)
    } else {
        endpoint.host == pairedEndpoint.host
    }
}

private suspend fun awaitWirelessEndpoint(
    timeoutMillis: Long,
    discover: suspend () -> List<WirelessEndpoint>,
    matches: (WirelessEndpoint) -> Boolean
): WirelessEndpoint = withTimeoutOrNull(timeoutMillis) {
    var endpoint = discover().firstOrNull(matches)
    while (endpoint == null) {
        delay(400)
        endpoint = discover().firstOrNull(matches)
    }
    endpoint
} ?: throw AdbConnectionException("ADB mDNS discovery timed out")
