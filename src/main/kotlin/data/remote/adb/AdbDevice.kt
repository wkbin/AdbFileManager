package data.remote.adb

data class AdbDevice(
    val deviceId: String,
    val adbWifiState: AdbWifiState,
    val modelName: String = ""
) {
    fun isEmulator(): Boolean = deviceId.startsWith("emulator-")

    fun displayName(alias: String = ""): String {
        val cleanAlias = alias.trim()
        if (cleanAlias.isNotEmpty()) return "$cleanAlias ($deviceId)"
        val cleanModel = modelName.trim()
        return if (cleanModel.isNotEmpty()) "$cleanModel ($deviceId)" else deviceId
    }
}