package model

import java.io.File

enum class AppListFilter {
    THIRD_PARTY,
    SYSTEM,
    DISABLED,
    ALL
}

enum class RemoteAccessMode {
    STANDARD,
    ROOT_SU,
    RUN_AS
}

/** Information displayed by the application manager. */
data class AppInfo(
    val packageName: String,
    val label: String = packageName,
    val iconData: ByteArray? = null,
    val detailsLoaded: Boolean = false,
    val versionName: String = "",
    val versionCode: Long = 0L,
    val isSystemApp: Boolean = false,
    val isEnabled: Boolean = true,
    val apkSizeBytes: Long = 0L,
    val apkPath: String = "",
    val minSdkVersion: String = "",
    val targetSdkVersion: String = "",
    val installSource: String? = null,
    val requestedPermissions: List<String>? = null
)

/** Metadata extracted from a local APK / APKS / XAPK file before installation. */
data class ApkPreviewInfo(
    val fileName: String,
    val localFile: File,
    val packageName: String,
    val label: String,
    val versionName: String,
    val versionCode: Long,
    val minSdk: String,
    val targetSdk: String,
    val sizeBytes: Long,
    val permissions: List<String>,
    val iconData: ByteArray? = null,
    val splitEntries: List<String> = emptyList(),
    val installedPermissions: List<String>? = null,
    val temporaryDirectoryToClean: File? = null
)
