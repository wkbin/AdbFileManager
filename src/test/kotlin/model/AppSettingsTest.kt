package model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AppSettingsTest {

    @Test
    fun `getEffectiveAdbPath resolves bundled adb path by default`() {
        AppSettings.adbMode = AdbMode.BUNDLED
        val bundledPath = "C:\\path\\to\\bundled\\adb.exe"
        val effective = AppSettings.getEffectiveAdbPath(bundledPath)
        assertEquals(bundledPath, effective)
    }

    @Test
    fun `getEffectiveAdbPath resolves system adb path when system mode is selected`() {
        AppSettings.adbMode = AdbMode.SYSTEM
        val bundledPath = "C:\\path\\to\\bundled\\adb.exe"
        val effective = AppSettings.getEffectiveAdbPath(bundledPath)
        assertTrue(effective == "adb.exe" || effective == "adb")
    }

    @Test
    fun `resetToDefaults resets all configuration values`() {
        AppSettings.adbMode = AdbMode.CUSTOM
        AppSettings.customAdbPath = "/custom/path/adb"
        AppSettings.showHiddenFiles = false

        AppSettings.resetToDefaults()

        assertEquals(AdbMode.BUNDLED, AppSettings.adbMode)
        assertEquals("", AppSettings.customAdbPath)
        assertTrue(AppSettings.showHiddenFiles)
        assertEquals(SortType.TYPE_ASC, AppSettings.defaultSortType)
        assertEquals(0.5f, AppSettings.localPaneRatio)
    }

    @Test
    fun `clamps localPaneRatio and persists deviceAlias and terminal snippets`() {
        val prevRatio = AppSettings.localPaneRatio
        val prevSnippets = AppSettings.customTerminalSnippets
        val testId = "test-device-alias-spec"
        try {
            AppSettings.localPaneRatio = 0.05f
            assertEquals(0.25f, AppSettings.localPaneRatio)
            AppSettings.localPaneRatio = 0.95f
            assertEquals(0.75f, AppSettings.localPaneRatio)
            AppSettings.localPaneRatio = 0.6f
            assertEquals(0.6f, AppSettings.localPaneRatio)

            AppSettings.setDeviceAlias(testId, "Pixel 测试机")
            assertEquals("Pixel 测试机", AppSettings.deviceAlias(testId))
            val dev = data.remote.adb.AdbDevice(testId, data.remote.adb.AdbWifiState(false, "", ""), "Pixel 8")
            assertEquals("Pixel 测试机 ($testId)", dev.displayName(AppSettings.deviceAlias(testId)))
            AppSettings.setDeviceAlias(testId, "   ")
            assertEquals("Pixel 8 ($testId)", dev.displayName(AppSettings.deviceAlias(testId)))

            AppSettings.customTerminalSnippets = listOf("dumpsys battery", "getprop", "dumpsys battery")
            assertEquals(listOf("dumpsys battery", "getprop"), AppSettings.customTerminalSnippets)
        } finally {
            AppSettings.localPaneRatio = prevRatio
            AppSettings.setDeviceAlias(testId, "")
            AppSettings.customTerminalSnippets = prevSnippets
        }
    }

    @Test
    fun `deviceAlias supports long mDNS wireless device IDs exceeding 80 chars`() {
        val longMdnsId = "adb-1234567890abcdef1234567890abcdef-XyZaBc._adb-tls-connect._tcp.local.extra-segment-padding"
        assertTrue(longMdnsId.length > 80)
        try {
            AppSettings.setDeviceAlias(longMdnsId, "客厅无线测试机")
            assertEquals("客厅无线测试机", AppSettings.deviceAlias(longMdnsId))
            AppSettings.setDeviceAlias(longMdnsId, "")
            assertEquals("", AppSettings.deviceAlias(longMdnsId))
        } finally {
            AppSettings.setDeviceAlias(longMdnsId, "")
        }
    }

    @Test
    fun `gradle properties app version matches Constants VERSION`() {
        val propsFile = java.io.File("gradle.properties")
        if (propsFile.isFile) {
            val props = java.util.Properties().apply {
                propsFile.inputStream().use { load(it) }
            }
            assertEquals(Constants.VERSION, props.getProperty("app.version"))
        }
    }
}
