package model

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skiko.hostOs
import java.io.File
import java.awt.Rectangle
import java.util.prefs.Preferences

enum class AdbMode(val displayName: String) {
    BUNDLED("内置 ADB (推荐)"),
    CUSTOM("自定义 ADB 路径"),
    SYSTEM("系统 PATH 环境变量")
}

object AppSettings {
    private const val KEY_ADB_MODE = "adbMode"
    private const val KEY_CUSTOM_ADB_PATH = "customAdbPath"
    private const val KEY_DEFAULT_EXPORT_DIR = "defaultExportDir"
    private const val KEY_SHOW_HIDDEN_FILES = "showHiddenFiles"
    private const val KEY_DEFAULT_SORT_TYPE = "defaultSortType"
    private const val KEY_THEME_MODE = "themeMode"
    private const val KEY_LANGUAGE_CODE = "languageCode"
    private const val KEY_LAST_LOCAL_DIR = "lastLocalDir"
    private const val KEY_LAST_REMOTE_DIR = "lastRemoteDir"
    private const val KEY_LOCAL_PANE_RATIO = "localPaneRatio"
    private const val KEY_GRID_VIEW_MODE = "gridViewMode"
    private const val KEY_LOCAL_GRID_VIEW_MODE = "localGridViewMode"
    private const val KEY_CUSTOM_TERMINAL_SNIPPETS = "customTerminalSnippets"
    private const val KEY_DEVICE_ALIAS_PREFIX = "deviceAlias_"
    // Scrcpy settings
    private const val KEY_SCRCPY_MAX_FPS = "scrcpyMaxFps"
    private const val KEY_SCRCPY_BITRATE = "scrcpyBitrate"
    private const val KEY_SCRCPY_TURN_SCREEN_OFF = "scrcpyTurnScreenOff"
    private const val KEY_SCRCPY_STAY_AWAKE = "scrcpyStayAwake"
    private const val KEY_SCRCPY_CUSTOM_PATH = "scrcpyCustomPath"

    private val preferences by lazy {
        Preferences.userNodeForPackage(AppSettings::class.java)
    }

    var adbMode: AdbMode
        get() {
            val name = runCatching { preferences.get(KEY_ADB_MODE, AdbMode.BUNDLED.name) }.getOrDefault(AdbMode.BUNDLED.name)
            return try {
                AdbMode.valueOf(name)
            } catch (_: Exception) {
                AdbMode.BUNDLED
            }
        }
        set(value) {
            runCatching { preferences.put(KEY_ADB_MODE, value.name) }
        }

    var useKadbWireless: Boolean
        get() = preferences.getBoolean("useKadbWireless", false)
        set(value) { preferences.putBoolean("useKadbWireless", value) }

    var customAdbPath: String
        get() = runCatching { preferences.get(KEY_CUSTOM_ADB_PATH, "") }.getOrDefault("")
        set(value) {
            runCatching { preferences.put(KEY_CUSTOM_ADB_PATH, value) }
        }

    var defaultExportDir: String
        get() {
            val defaultPath = File(System.getProperty("user.home"), "Downloads").absolutePath
            return runCatching { preferences.get(KEY_DEFAULT_EXPORT_DIR, defaultPath) }.getOrDefault(defaultPath)
        }
        set(value) {
            runCatching { preferences.put(KEY_DEFAULT_EXPORT_DIR, value) }
        }

    var showHiddenFiles: Boolean
        get() = runCatching { preferences.getBoolean(KEY_SHOW_HIDDEN_FILES, true) }.getOrDefault(true)
        set(value) {
            runCatching { preferences.putBoolean(KEY_SHOW_HIDDEN_FILES, value) }
        }

    var transferConcurrency: Int
        get() = preferences.getInt("transferConcurrency", 1).coerceIn(1, 4)
        set(value) { preferences.putInt("transferConcurrency", value.coerceIn(1, 4)) }

    var defaultSortType: SortType
        get() {
            val name = runCatching { preferences.get(KEY_DEFAULT_SORT_TYPE, SortType.TYPE_ASC.name) }.getOrDefault(SortType.TYPE_ASC.name)
            return try {
                SortType.valueOf(name)
            } catch (_: Exception) {
                SortType.TYPE_ASC
            }
        }
        set(value) {
            runCatching { preferences.put(KEY_DEFAULT_SORT_TYPE, value.name) }
        }

    /** Theme preference: "system", "light", or "dark" */
    var themeMode: String
        get() = runCatching { preferences.get(KEY_THEME_MODE, "system") }.getOrDefault("system")
        set(value) {
            runCatching { preferences.put(KEY_THEME_MODE, value) }
        }

    /** Language preference: "auto", "zh", or "en" */
    var languageCode: String
        get() = runCatching { preferences.get(KEY_LANGUAGE_CODE, "auto") }.getOrDefault("auto")
        set(value) {
            runCatching { preferences.put(KEY_LANGUAGE_CODE, value) }
        }

    /** Last visited local directory path */
    var lastLocalDir: String
        get() = runCatching { preferences.get(KEY_LAST_LOCAL_DIR, "") }.getOrDefault("")
        set(value) {
            runCatching { preferences.put(KEY_LAST_LOCAL_DIR, value) }
        }

    /** Last visited remote Android directory path */
    var lastRemoteDir: String
        get() = runCatching { preferences.get(KEY_LAST_REMOTE_DIR, "") }.getOrDefault("")
        set(value) {
            runCatching { preferences.put(KEY_LAST_REMOTE_DIR, value) }
        }

    fun remoteDirectory(deviceId: String): String {
        val devicePreferences = preferences.node("remoteDirectories")
        val key = remoteDirectoryKey(deviceId)
        val saved = devicePreferences.get(key, "")
        if (saved.isNotBlank()) return saved
        val legacy = lastRemoteDir
        if (legacy.isNotBlank()) {
            devicePreferences.put(key, legacy)
            preferences.remove(KEY_LAST_REMOTE_DIR)
        }
        return legacy
    }

    fun saveRemoteDirectory(deviceId: String, path: String) {
        val key = remoteDirectoryKey(deviceId)
        preferences.node("remoteDirectories").put(key, path)
    }

    private fun remoteDirectoryKey(deviceId: String): String = java.security.MessageDigest.getInstance("SHA-256")
        .digest(deviceId.toByteArray()).joinToString("") { "%02x".format(it) }

    var windowBounds: Rectangle?
        get() = preferences.get("windowBounds", "").split(',').mapNotNull(String::toIntOrNull)
            .takeIf { it.size == 4 && it[2] > 0 && it[3] > 0 }
            ?.let { Rectangle(it[0], it[1], it[2], it[3]) }
        set(value) {
            if (value != null && value.width > 0 && value.height > 0) {
                preferences.put("windowBounds", listOf(value.x, value.y, value.width, value.height).joinToString(","))
            }
        }

    fun getExportDirectory(): File {
        val configured = defaultExportDir.trim()
        val candidate = if (configured.isNotEmpty()) File(configured) else File(System.getProperty("user.home"), "Downloads")
        if (!candidate.exists()) candidate.mkdirs()
        return if (candidate.isDirectory) candidate else File(System.getProperty("user.home"), "Downloads").apply { mkdirs() }
    }

    fun getEffectiveAdbPath(bundledPath: String): String {
        return when (adbMode) {
            AdbMode.BUNDLED -> bundledPath
            AdbMode.CUSTOM -> {
                val custom = customAdbPath.trim()
                if (custom.isNotEmpty() && File(custom).exists()) custom else bundledPath
            }
            AdbMode.SYSTEM -> if (hostOs.isWindows) "adb.exe" else "adb"
        }
    }

    suspend fun testAdbVersion(executablePath: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val strings = StringsManager.strings.value
        var process: Process? = null
        try {
            val started = ProcessBuilder(executablePath, "version")
                .redirectErrorStream(true)
                .start()
            process = started
            val output = started.inputStream.bufferedReader().use { it.readText().trim() }
            val finished = started.waitFor(10, java.util.concurrent.TimeUnit.SECONDS)
            if (!finished) {
                started.destroyForcibly()
                return@withContext false to "${strings.settingsTestFailed} (timeout)"
            }
            val exitCode = started.exitValue()
            if (exitCode == 0 && output.contains("Android Debug Bridge", ignoreCase = true)) {
                true to output
            } else {
                false to (if (output.isNotEmpty()) output else "${strings.settingsTestFailed} (exitCode=$exitCode)")
            }
        } catch (e: Exception) {
            process?.destroyForcibly()
            false to "${strings.settingsTestFailed}: ${e.message ?: ""}"
        }
    }

    fun resetToDefaults() {
        useKadbWireless = false
        adbMode = AdbMode.BUNDLED
        customAdbPath = ""
        defaultExportDir = File(System.getProperty("user.home"), "Downloads").absolutePath
        showHiddenFiles = true
        defaultSortType = SortType.TYPE_ASC
        transferConcurrency = 1
        localPaneRatio = 0.5f
        gridViewMode = false
        localGridViewMode = false
        scrcpyMaxFps = 60
        scrcpyBitrate = 0
        scrcpyTurnScreenOff = false
        scrcpyStayAwake = false
        scrcpyCustomPath = ""
    }

    /** 设备文件窗格是否使用缩略图网格视图 */
    var gridViewMode: Boolean
        get() = runCatching { preferences.getBoolean(KEY_GRID_VIEW_MODE, false) }.getOrDefault(false)
        set(value) {
            runCatching { preferences.putBoolean(KEY_GRID_VIEW_MODE, value) }
        }

    /** 本地文件窗格是否使用缩略图网格视图 */
    var localGridViewMode: Boolean
        get() = runCatching { preferences.getBoolean(KEY_LOCAL_GRID_VIEW_MODE, false) }.getOrDefault(false)
        set(value) {
            runCatching { preferences.putBoolean(KEY_LOCAL_GRID_VIEW_MODE, value) }
        }

    /** 左右双栏宽度比例（左侧本地窗格占比，范围 0.25f..0.75f） */
    var localPaneRatio: Float
        get() = runCatching {
            preferences.getFloat(KEY_LOCAL_PANE_RATIO, 0.5f).coerceIn(0.25f, 0.75f)
        }.getOrDefault(0.5f)
        set(value) {
            runCatching { preferences.putFloat(KEY_LOCAL_PANE_RATIO, value.coerceIn(0.25f, 0.75f)) }
        }

    /** 自定义设备备注名（使用 SHA-256 Key 避免无线 mDNS 长设备名超出 Preferences 80 字符上限，并兼容迁移旧数据） */
    fun deviceAlias(deviceId: String): String = runCatching {
        val aliasesNode = preferences.node("deviceAliases")
        val hashedKey = remoteDirectoryKey(deviceId)
        val saved = aliasesNode.get(hashedKey, "")
        if (saved.isNotBlank()) return@runCatching saved
        val legacyKey = KEY_DEVICE_ALIAS_PREFIX + deviceId
        if (legacyKey.length <= Preferences.MAX_KEY_LENGTH) {
            val legacy = preferences.get(legacyKey, "")
            if (legacy.isNotBlank()) {
                aliasesNode.put(hashedKey, legacy)
                preferences.remove(legacyKey)
                return@runCatching legacy
            }
        }
        ""
    }.getOrDefault("")

    fun setDeviceAlias(deviceId: String, alias: String) {
        runCatching {
            val aliasesNode = preferences.node("deviceAliases")
            val hashedKey = remoteDirectoryKey(deviceId)
            val trimmed = alias.trim()
            if (trimmed.isEmpty()) {
                aliasesNode.remove(hashedKey)
            } else {
                aliasesNode.put(hashedKey, trimmed)
            }
            val legacyKey = KEY_DEVICE_ALIAS_PREFIX + deviceId
            if (legacyKey.length <= Preferences.MAX_KEY_LENGTH) {
                preferences.remove(legacyKey)
            }
        }
    }

    /** 终端自定义常用命令片段列表 */
    var customTerminalSnippets: List<String>
        get() = runCatching {
            val raw = preferences.get(KEY_CUSTOM_TERMINAL_SNIPPETS, "")
            if (raw.isBlank()) emptyList() else raw.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
        }.getOrDefault(emptyList())
        set(value) {
            runCatching {
                val cleaned = value.map { it.replace("\r", " ").replace("\n", " ").trim() }.filter { it.isNotEmpty() }.distinct()
                preferences.put(KEY_CUSTOM_TERMINAL_SNIPPETS, cleaned.joinToString("\n"))
            }
        }

    // ── Scrcpy 投屏设置 ─────────────────────────────────────────────

    /** 最大帧率 (1-120)，0 表示不限制 */
    var scrcpyMaxFps: Int
        get() = runCatching { preferences.getInt(KEY_SCRCPY_MAX_FPS, 60) }.getOrDefault(60)
        set(value) { runCatching { preferences.putInt(KEY_SCRCPY_MAX_FPS, value) } }

    /** 视频码率（Mbps），0 表示使用 scrcpy 默认 */
    var scrcpyBitrate: Int
        get() = runCatching { preferences.getInt(KEY_SCRCPY_BITRATE, 0) }.getOrDefault(0)
        set(value) { runCatching { preferences.putInt(KEY_SCRCPY_BITRATE, value) } }

    /** 投屏时关闭手机屏幕 */
    var scrcpyTurnScreenOff: Boolean
        get() = runCatching { preferences.getBoolean(KEY_SCRCPY_TURN_SCREEN_OFF, false) }.getOrDefault(false)
        set(value) { runCatching { preferences.putBoolean(KEY_SCRCPY_TURN_SCREEN_OFF, value) } }

    /** 投屏时保持手机屏幕常亮 */
    var scrcpyStayAwake: Boolean
        get() = runCatching { preferences.getBoolean(KEY_SCRCPY_STAY_AWAKE, false) }.getOrDefault(false)
        set(value) { runCatching { preferences.putBoolean(KEY_SCRCPY_STAY_AWAKE, value) } }

    /** 手动指定 scrcpy 可执行文件路径（留空则使用自动下载的版本） */
    var scrcpyCustomPath: String
        get() = runCatching { preferences.get(KEY_SCRCPY_CUSTOM_PATH, "") }.getOrDefault("")
        set(value) { runCatching { preferences.put(KEY_SCRCPY_CUSTOM_PATH, value) } }
}
