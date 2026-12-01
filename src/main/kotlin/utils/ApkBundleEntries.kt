package utils

import kotlin.math.abs

private val apkAbis = listOf("arm64_v8a", "armeabi_v7a", "armeabi", "x86_64", "x86", "riscv64")
private val apkDensities = mapOf(
    "ldpi" to 120, "mdpi" to 160, "tvdpi" to 213, "hdpi" to 240, "xhdpi" to 320,
    "xxhdpi" to 480, "xxxhdpi" to 640
)

internal fun preferredApkBase(entries: List<String>): String? {
    val candidates = listOf("universal.apk", "base.apk", "base-master.apk", "base-master_2.apk")
    return candidates.firstNotNullOfOrNull { base ->
        entries.firstOrNull { it.substringAfterLast('/').equals(base, ignoreCase = true) }
    }
}

internal fun selectApkBundleEntries(
    entries: List<String>,
    supportedAbis: List<String>,
    density: Int?,
    languageTag: String
): List<String> {
    val primary = preferredApkBase(entries)
    if (primary?.endsWith("/universal.apk", ignoreCase = true) == true ||
        primary.equals("universal.apk", ignoreCase = true)
    ) return listOfNotNull(primary)

    val splitDirectory = entries.filter { it.startsWith("splits/", ignoreCase = true) }
    val standalone = entries.filter { it.startsWith("standalones/", ignoreCase = true) }
    if (splitDirectory.isEmpty() && standalone.isNotEmpty() && primary == null) {
        val normalizedAbis = supportedAbis.map { it.replace('-', '_') }
        val chosen = normalizedAbis.firstNotNullOfOrNull { abi ->
            standalone.firstOrNull { it.substringAfterLast('/').contains(abi, ignoreCase = true) }
        }
        return listOf(chosen ?: standalone.first())
    }

    val candidates = if (splitDirectory.isNotEmpty() && (primary == null || primary in splitDirectory)) {
        splitDirectory
    } else entries - standalone.toSet()
    val normalizedAbis = supportedAbis.map { it.replace('-', '_').lowercase() }
    val language = languageTag.lowercase().substringBefore('-').substringBefore('_')
    val chosen = mutableSetOf<String>()
    val abiByModule = mutableMapOf<String, MutableList<Pair<String, String>>>()
    val densityByModule = mutableMapOf<String, MutableList<Pair<String, Int>>>()
    for (entry in candidates) {
        val stem = entry.substringAfterLast('/').substringBeforeLast('.').lowercase()
        val normalizedStem = stem.replace('-','_')
        val abi = apkAbis.firstOrNull { normalizedStem.endsWith("_$it") || stem.endsWith(".$it") }
        val densityToken = apkDensities.keys.firstOrNull { stem.endsWith("-$it") || stem.endsWith(".$it") }
        when {
            abi != null -> abiByModule.getOrPut(normalizedStem.dropLast(abi.length + 1)) { mutableListOf() }
                .add(entry to abi)
            densityToken != null -> {
                val splitDensity = apkDensities.getValue(densityToken)
                densityByModule.getOrPut(stem.dropLast(densityToken.length + 1)) { mutableListOf() }
                    .add(entry to splitDensity)
            }
            stem.contains("config.") || entry.startsWith("splits/", ignoreCase = true) -> {
                val suffix = if (stem.contains("config.")) stem.substringAfterLast("config.") else stem.substringAfterLast('-')
                val locale = suffix.takeIf { it.matches(Regex("[a-z]{2,3}([_-]r?[a-z]{2})?")) }
                if (locale == null || language.isBlank() || locale.substringBefore('-').substringBefore('_') == language) {
                    chosen += entry
                }
            }
            else -> chosen += entry
        }
    }
    for (options in abiByModule.values) {
        val match = normalizedAbis.firstNotNullOfOrNull { abi -> options.firstOrNull { it.second == abi } }
        if (match != null) chosen += match.first else if (normalizedAbis.isEmpty()) chosen += options.first().first
    }
    for (options in densityByModule.values) {
        val match = options.minBy { abs(it.second - (density ?: 160)) }
        chosen += match.first
    }
    if (primary != null) chosen += primary
    return candidates.filter { it in chosen }.sortedBy { it != primary }
}
