package utils

import java.io.File

/**
 * 统一管理应用在用户主目录下的持久化配置、密钥、日志与缓存目录（~/.adbfilemanager）。
 */
object AppDirectories {
    fun rootDir(userHome: String = System.getProperty("user.home")): File =
        File(userHome, ".adbfilemanager").also { if (!it.exists()) it.mkdirs() }

    val kadbDir: File get() = File(rootDir(), "kadb")
    val logsDir: File get() = File(rootDir(), "logs").also { if (!it.exists()) it.mkdirs() }
    val appIconsDir: File get() = File(rootDir(), "app-icons")
    val thumbnailsDir: File get() = File(rootDir(), "thumbnails")

    fun scrcpyDir(userHome: String = System.getProperty("user.home")): File =
        File(rootDir(userHome), "scrcpy")

    val bookmarksFile: File get() = File(rootDir(), "bookmarks.json")
    val updateConfigFile: File get() = File(rootDir(), "update_config.json")
}
