package data.remote.adb

import model.BatteryInfo
import model.DeviceDetailedInfo
import model.StorageInfo
import model.Strings

data class BulkPackageMeta(
    val packageName: String,
    val apkPath: String,
    val versionCode: Long = 0L,
    val installSource: String? = null
)

internal fun parseBulkPackageLines(lines: List<String>): Map<String, BulkPackageMeta> {
    val result = LinkedHashMap<String, BulkPackageMeta>()
    val trailingMetaRegex = Regex("""(?:\s+(?:versionCode:\S+|installer=\S+|uid:\S+))+$""")
    val versionCodeRegex = Regex("""(?:^|\s)versionCode:(\d+)""")
    val installerRegex = Regex("""(?:^|\s)installer=(\S+)""")
    for (raw in lines) {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("package:")) continue
        val body = trimmed.removePrefix("package:").trim()
        val versionCode = versionCodeRegex.find(body)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val installer = installerRegex.find(body)?.groupValues?.get(1)?.takeUnless { it == "null" }
        val pathAndPkg = body.replace(trailingMetaRegex, "").trim()
        val eqIdx = pathAndPkg.lastIndexOf('=')
        if (eqIdx <= 0 || eqIdx == pathAndPkg.lastIndex) continue
        val apkPath = pathAndPkg.substring(0, eqIdx).trim()
        val pkg = pathAndPkg.substring(eqIdx + 1).trim()
        if (apkPath.isNotEmpty() && pkg.isNotEmpty()) {
            result[pkg] = BulkPackageMeta(
                packageName = pkg,
                apkPath = apkPath,
                versionCode = versionCode,
                installSource = installer
            )
        }
    }
    return result
}

internal fun parseDeviceDetailedInfo(
    lines: List<String>,
    strings: Strings
): DeviceDetailedInfo {
    val sections = mutableMapOf<String, MutableList<String>>()
    var currentSection = ""
    for (line in lines) {
        val trimmed = line.trim()
        if (trimmed.startsWith("__AFM_") && trimmed.endsWith("__")) {
            currentSection = trimmed
            sections.getOrPut(currentSection) { mutableListOf() }
        } else if (currentSection.isNotEmpty()) {
            sections.getValue(currentSection) += line
        }
    }

    val propRegex = Regex("""\[(.*?)\]:\s*\[(.*?)\]""")
    val props = mutableMapOf<String, String>()
    sections["__AFM_PROPS__"].orEmpty().forEach { line ->
        propRegex.find(line)?.let { match ->
            props[match.groupValues[1]] = match.groupValues[2]
        }
    }

    val sizeLines = sections["__AFM_WMSIZE__"].orEmpty()
    val screenSize = sizeLines.firstOrNull { it.contains("Physical size:") }?.substringAfter("Physical size:")?.trim()
        ?: sizeLines.firstOrNull { it.contains("size:") }?.substringAfter("size:")?.trim().orEmpty()

    val densityLines = sections["__AFM_WMDENSITY__"].orEmpty()
    val density = densityLines.firstOrNull { it.contains("Physical density:") }?.substringAfter("Physical density:")?.trim()
        ?: densityLines.firstOrNull { it.contains("density:") }?.substringAfter("density:")?.trim().orEmpty()

    var level = -1
    var scale = 100
    var tempRaw = 0
    var voltage = 0
    var statusStr = strings.batteryStatusNotCharging
    var powerSource = strings.batterySourceBattery
    var healthStr = strings.batteryHealthGood

    sections["__AFM_BATTERY__"].orEmpty().forEach { rawLine ->
        val line = rawLine.trim()
        when {
            line.startsWith("level:") -> level = line.substringAfter("level:").trim().toIntOrNull() ?: -1
            line.startsWith("scale:") -> scale = line.substringAfter("scale:").trim().toIntOrNull() ?: 100
            line.startsWith("temperature:") -> tempRaw = line.substringAfter("temperature:").trim().toIntOrNull() ?: 0
            line.startsWith("voltage:") -> voltage = line.substringAfter("voltage:").trim().toIntOrNull() ?: 0
            line.startsWith("AC powered: true") -> powerSource = strings.batterySourceAc
            line.startsWith("USB powered: true") -> powerSource = strings.batterySourceUsb
            line.startsWith("Wireless powered: true") -> powerSource = strings.batterySourceWireless
            line.startsWith("status:") -> {
                statusStr = when (line.substringAfter("status:").trim()) {
                    "2" -> strings.batteryStatusCharging
                    "3" -> strings.batteryStatusDischarging
                    "4" -> strings.batteryStatusNotCharging
                    "5" -> strings.batteryStatusFull
                    else -> strings.batteryStatusNormal
                }
            }
            line.startsWith("health:") -> {
                healthStr = when (line.substringAfter("health:").trim()) {
                    "2" -> strings.batteryHealthGood
                    "3" -> strings.batteryHealthOverheat
                    "4" -> strings.batteryHealthDead
                    "5" -> strings.batteryHealthOverVoltage
                    "6" -> strings.batteryHealthFailure
                    "7" -> strings.batteryHealthCold
                    else -> strings.batteryStatusNormal
                }
            }
        }
    }

    val dfLines = sections["__AFM_DF__"].orEmpty().filter { it.isNotBlank() }
    var totalBytes = 0L
    var usedBytes = 0L
    var freeBytes = 0L
    if (dfLines.size >= 2) {
        val dataLine = dfLines[1].trim().split(Regex("""\s+"""))
        if (dataLine.size >= 4) {
            totalBytes = (dataLine[1].toLongOrNull() ?: 0L) * 1024L
            usedBytes = (dataLine[2].toLongOrNull() ?: 0L) * 1024L
            freeBytes = (dataLine[3].toLongOrNull() ?: 0L) * 1024L
        }
    }

    val isRooted = sections["__AFM_SU__"].orEmpty().any { it.trim().endsWith("/su") || it.trim() == "su" }

    return DeviceDetailedInfo(
        model = props["ro.product.model"].orEmpty(),
        manufacturer = props["ro.product.manufacturer"].orEmpty(),
        brand = props["ro.product.brand"].orEmpty(),
        deviceName = props["ro.product.name"].orEmpty(),
        androidVersion = props["ro.build.version.release"].orEmpty(),
        sdkInt = props["ro.build.version.sdk"]?.toIntOrNull() ?: 0,
        abi = props["ro.product.cpu.abi"].orEmpty(),
        screenSize = screenSize,
        density = density,
        battery = BatteryInfo(
            level = level,
            scale = scale,
            temperature = tempRaw / 10f,
            voltage = voltage,
            health = healthStr,
            status = statusStr,
            powerSource = powerSource
        ),
        internalStorage = StorageInfo(
            totalBytes = totalBytes,
            usedBytes = usedBytes,
            freeBytes = freeBytes
        ),
        isRooted = isRooted
    )
}
