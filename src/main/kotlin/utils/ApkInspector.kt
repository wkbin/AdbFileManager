package utils

import model.ApkPreviewInfo
import net.dongliu.apk.parser.ApkFile
import net.dongliu.apk.parser.bean.Icon
import java.io.File
import java.nio.file.Files
import java.util.Locale
import java.util.zip.ZipFile

object ApkInspector {
    private val ICON_EXTENSIONS = setOf("png", "webp", "jpg", "jpeg")

    fun isApkPackageFile(file: File): Boolean =
        file.isFile && file.extension.lowercase() in setOf("apk", "apks", "xapk")

    fun inspectLocalPackage(file: File): ApkPreviewInfo {
        require(file.isFile) { "APK file does not exist: ${file.absolutePath}" }
        val ext = file.extension.lowercase()
        if (ext == "apk") {
            return parseSingleApk(file, originalFile = file, splitEntries = emptyList())
        }

        // For .apks / .xapk bundles, locate the primary apk inside the zip archive.
        val tempApk = Files.createTempFile("afm-inspect-", ".apk").toFile()
        try {
            var splitNames: List<String> = emptyList()
            ZipFile(file).use { zip ->
                val apkEntries = zip.entries().asSequence()
                    .filter { !it.isDirectory && it.name.endsWith(".apk", ignoreCase = true) }
                    .toList()
                require(apkEntries.isNotEmpty()) { "No .apk entries found inside ${file.name}" }
                splitNames = apkEntries.map { it.name }.sorted()
                val preferredBase = preferredApkBase(apkEntries.map { it.name })
                val primary = apkEntries.firstOrNull { it.name == preferredBase } ?: apkEntries.maxBy { it.size }
                zip.getInputStream(primary).use { input ->
                    tempApk.outputStream().use { output -> input.copyTo(output) }
                }
            }
            return parseSingleApk(tempApk, originalFile = file, splitEntries = splitNames)
        } finally {
            tempApk.delete()
        }
    }

    fun extractBestIcon(apk: ApkFile): ByteArray? = runCatching {
        apk.allIcons
            .asSequence()
            .filter { icon ->
                icon.isFile &&
                    icon.data?.isNotEmpty() == true &&
                    icon.path.substringAfterLast('.', "").lowercase() in ICON_EXTENSIONS
            }
            .maxByOrNull { icon -> (icon as? Icon)?.density ?: 0 }
            ?.data
    }.getOrNull()

    private fun parseSingleApk(
        apkToRead: File,
        originalFile: File,
        splitEntries: List<String>
    ): ApkPreviewInfo {
        return ApkFile(apkToRead).use { apk ->
            apk.preferredLocale = Locale.getDefault()
            val meta = apk.apkMeta
            val iconData = extractBestIcon(apk)

            ApkPreviewInfo(
                fileName = originalFile.name,
                localFile = originalFile,
                packageName = meta.packageName.orEmpty(),
                label = meta.label?.trim()?.takeIf { it.isNotEmpty() } ?: meta.packageName.orEmpty(),
                versionName = meta.versionName.orEmpty(),
                versionCode = meta.versionCode ?: 0L,
                minSdk = meta.minSdkVersion.orEmpty(),
                targetSdk = meta.targetSdkVersion.orEmpty(),
                sizeBytes = originalFile.length(),
                permissions = meta.usesPermissions.orEmpty().sorted(),
                iconData = iconData,
                splitEntries = splitEntries
            )
        }
    }
}
