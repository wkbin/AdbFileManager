import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import data.remote.adb.Adb
import data.remote.adb.AdbDevice
import data.remote.adb.AdbDevicePoller
import data.remote.adb.AdbTransferProgress
import data.remote.adb.AdbWifiState
import data.remote.adb.AndroidVirtualDevice
import data.remote.adb.WirelessQrPairing
import data.remote.adb.WirelessQrStage
import data.repository.BookmarkRepository
import io.github.composefluent.FluentTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import model.AppSettings
import model.BatteryInfo
import model.DeviceDetailedInfo
import model.FileManagerLayoutPreferences
import model.Language
import model.StorageInfo
import model.StringsManager
import model.TransferDirection
import model.TransferRoute
import model.TransferTask
import model.TransferTaskStatus
import org.jetbrains.skia.EncodedImageFormat
import org.junit.Assume
import org.junit.Test
import view.FileManagerScreen
import view.TerminalTabBar
import view.components.CustomWindowChrome
import view.components.DeviceInfoDialogContent
import view.components.LogcatPanel
import view.components.SqlitePreviewDialogContent
import view.components.TransferQueueBar
import view.theme.AdbFileManagerTheme
import view.theme.ThemeState
import viewmodel.FileManagerViewModel
import java.awt.BasicStroke
import java.awt.GradientPaint
import java.awt.RenderingHints
import java.awt.geom.Ellipse2D
import java.awt.geom.Path2D
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import javax.imageio.ImageIO
import javax.swing.SwingUtilities
import kotlin.test.assertTrue

class ReadmeScreenshotGeneratorTest {

    @Test
    fun `renders high-dpi README preview screenshots from live Fluent UI components`() {
        Assume.assumeTrue(java.lang.Boolean.getBoolean("generateReadmeScreenshots"))

        val savedLang = AppSettings.languageCode
        val savedTheme = AppSettings.themeMode
        val savedLastLocal = AppSettings.lastLocalDir
        val savedRemoteGrid = AppSettings.gridViewMode
        val savedLocalGrid = AppSettings.localGridViewMode
        val savedRatio = AppSettings.localPaneRatio
        val savedCollapsed = FileManagerLayoutPreferences.isLocalPaneCollapsed()

        val candidateDemoRoot = File("C:/work2/Workspace")
        val createdCleanRoot = !candidateDemoRoot.exists() && candidateDemoRoot.mkdirs()
        val tempRoot = if (createdCleanRoot || candidateDemoRoot.isDirectory) {
            File(candidateDemoRoot, "PixelDemo").apply { mkdirs() }
        } else {
            Files.createTempDirectory("afm-demo-").toFile()
        }
        try {
            val outDir = File("docs/images").apply { mkdirs() }
            val localWorkspace = File(tempRoot, "AndroidRelease").apply { mkdirs() }
            val localPhotos = File(tempRoot, "CameraExports").apply { mkdirs() }
            val remoteThumbsSource = File(tempRoot, "RemoteCameraPool").apply { mkdirs() }
            val bookmarksFile = File(tempRoot, "bookmarks.json")
            val demoSqliteDb = File(tempRoot, "app_telemetry.db")

            populateDemoWorkspace(localWorkspace)
            val generatedPhotos = populateSampleArtworkPhotos(localPhotos, remoteThumbsSource)
            buildMultiTableSqliteDatabase(demoSqliteDb)

            StringsManager.setLanguage(Language.ZH, persist = false)
            FileManagerLayoutPreferences.setLocalPaneCollapsed(false)
            AppSettings.localPaneRatio = 0.46f

            val pixelDevice = AdbDevice(
                deviceId = "192.168.1.28:5555",
                adbWifiState = AdbWifiState(true, "192.168.1.28", "5555"),
                modelName = "Google Pixel 9 Pro"
            )
            val tabletDevice = AdbDevice(
                deviceId = "R52X409ABCD",
                adbWifiState = AdbWifiState.WIFI_UNAVAILABLE,
                modelName = "Xiaomi Pad 7 Pro"
            )
            val allDevices = listOf(pixelDevice, tabletDevice)

            val fakeAdb = DemoScreenshotAdb(generatedPhotos)

            // 1. Hero Screenshot: Light Theme Dual-Pane File Manager + Active Transfer Queue
            AppSettings.lastLocalDir = localWorkspace.absolutePath
            AppSettings.gridViewMode = false
            AppSettings.localGridViewMode = false
            AppSettings.saveRemoteDirectory(pixelDevice.deviceId, "/storage/emulated/0/Download")
            ThemeState.isDarkMode.value = false

            val heroPoller = AdbDevicePoller(fakeAdb).also { it.connect(pixelDevice) }
            val heroVm = FileManagerViewModel(heroPoller, BookmarkRepository(bookmarksFile)).also {
                it.showFileDevice(pixelDevice)
            }
            val demoTasks = listOf(
                TransferTask(
                    id = "t-upload-1",
                    title = "批量推送至 Download (3 项)",
                    direction = TransferDirection.UPLOAD,
                    totalBytes = 48_234_496L,
                    bytesTransferred = 33_185_330L,
                    speedBytesPerSec = 27_682_406L,
                    status = TransferTaskStatus.RUNNING,
                    currentItemLabel = "app-release-v3.4.0.apk",
                    currentItemPercent = 69,
                    completedItems = 1,
                    totalItems = 3,
                    deviceId = pixelDevice.deviceId,
                    routes = listOf(
                        TransferRoute(
                            "${localWorkspace.name}/app-release-v3.4.0.apk",
                            "/storage/emulated/0/Download/app-release-v3.4.0.apk"
                        )
                    )
                ),
                TransferTask(
                    id = "t-pull-2",
                    title = "ota_patch_2026.zip",
                    direction = TransferDirection.DOWNLOAD,
                    totalBytes = 18_450_000L,
                    bytesTransferred = 18_450_000L,
                    status = TransferTaskStatus.COMPLETED,
                    completedItems = 1,
                    totalItems = 1,
                    deviceId = pixelDevice.deviceId
                )
            )

            renderSceneToPng(File(outDir, "hero-dual-pane.png")) {
                DemoWindowShell(pixelDevice, allDevices) {
                    Column(Modifier.fillMaxSize()) {
                        TerminalTabBar(terminalTabCount = 1, selectedIndex = -1)
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            FileManagerScreen(remoteViewModel = heroVm)
                        }
                        TransferQueueBar(
                            tasks = demoTasks,
                            expanded = false,
                            onToggleExpand = {},
                            onCancelTask = {},
                            onRetryTask = {},
                            onClearFinished = {}
                        )
                    }
                }
            }

            // 2. Dark Theme + Thumbnail Grid View (/storage/emulated/0/DCIM/Camera)
            AppSettings.lastLocalDir = localPhotos.absolutePath
            AppSettings.gridViewMode = true
            AppSettings.localGridViewMode = true
            AppSettings.saveRemoteDirectory(pixelDevice.deviceId, "/storage/emulated/0/DCIM/Camera")
            ThemeState.isDarkMode.value = true

            val gridPoller = AdbDevicePoller(fakeAdb).also { it.connect(pixelDevice) }
            val gridVm = FileManagerViewModel(gridPoller, BookmarkRepository(bookmarksFile)).also {
                it.showFileDevice(pixelDevice)
            }
            Thread.sleep(250L)
            SwingUtilities.invokeAndWait { }
            val createdDemoThumbCacheFiles = mutableListOf<File>()
            localPhotos.listFiles()?.filter { it.extension == "png" }?.forEach { photo ->
                utils.ThumbnailCacheManager.loadThumbnailBitmap(photo)
            }
            kotlinx.coroutines.runBlocking {
                generatedPhotos.entries.forEachIndexed { idx, (name, file) ->
                    val fakeItem = model.FileUtils.fromLocalFile(file).copy(
                        fileName = name,
                        sizeBytes = file.length() * 24,
                        modifiedEpochSeconds = 1735540000L + idx * 180L
                    )
                    gridVm.fetchThumbnailFile(fakeItem)?.let { cached ->
                        createdDemoThumbCacheFiles += cached
                        utils.ThumbnailCacheManager.loadThumbnailBitmap(cached)
                    }
                }
            }

            renderSceneToPng(File(outDir, "dark-grid-thumbnails.png"), settlePasses = 10) {
                DemoWindowShell(pixelDevice, allDevices) {
                    Column(Modifier.fillMaxSize()) {
                        TerminalTabBar(terminalTabCount = 1, selectedIndex = -1)
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            FileManagerScreen(remoteViewModel = gridVm)
                        }
                    }
                }
            }
            createdDemoThumbCacheFiles.forEach { it.delete() }

            // 3. Dark Theme: Docked Logcat & Multi-Tab Terminal
            renderSceneToPng(File(outDir, "logcat-and-terminal.png"), settlePasses = 5) {
                DemoWindowShell(pixelDevice, allDevices) {
                    Column(Modifier.fillMaxSize()) {
                        TerminalTabBar(terminalTabCount = 2, selectedIndex = -2)
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            LogcatPanel(
                                streamKey = "demo-logcat",
                                logcatFlowProvider = { flowOf(*DEMO_LOGCAT_LINES) },
                                loadProcesses = {
                                    mapOf(
                                        "4821" to "top.wkbin.filemanager",
                                        "1402" to "system_server",
                                        "6190" to "com.google.android.apps.photos"
                                    )
                                },
                                onClearDeviceLogcat = {},
                                onExportSuccess = {},
                                modifier = Modifier.fillMaxSize().padding(12.dp)
                            )
                        }
                    }
                }
            }

            // 4. Device Status & Hardware Dashboard (Light Theme modal overlay)
            AppSettings.lastLocalDir = localWorkspace.absolutePath
            AppSettings.gridViewMode = false
            AppSettings.localGridViewMode = false
            ThemeState.isDarkMode.value = false

            val demoDeviceInfo = DeviceDetailedInfo(
                model = "Pixel 9 Pro",
                manufacturer = "Google",
                brand = "google",
                deviceName = "komodo",
                androidVersion = "16",
                sdkInt = 36,
                abi = "arm64-v8a",
                screenSize = "1344 × 2992",
                density = "480 dpi",
                battery = BatteryInfo(
                    level = 88,
                    scale = 100,
                    temperature = 31.2f,
                    voltage = 4312,
                    status = "充电中",
                    health = "良好",
                    powerSource = "USB 供电"
                ),
                internalStorage = StorageInfo(
                    totalBytes = 256L * 1024L * 1024L * 1024L,
                    usedBytes = 158L * 1024L * 1024L * 1024L,
                    freeBytes = 98L * 1024L * 1024L * 1024L
                ),
                isRooted = true
            )

            renderSceneToPng(File(outDir, "device-dashboard.png")) {
                DemoWindowShell(pixelDevice, allDevices) {
                    Box(Modifier.fillMaxSize()) {
                        Column(Modifier.fillMaxSize()) {
                            TerminalTabBar(terminalTabCount = 1, selectedIndex = -1)
                            Box(Modifier.weight(1f).fillMaxWidth()) {
                                FileManagerScreen(remoteViewModel = heroVm)
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.36f))
                                .padding(vertical = 6.dp, horizontal = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            DeviceInfoDialogContent(
                                deviceInfo = demoDeviceInfo,
                                isLoading = false
                            )
                        }
                    }
                }
            }

            // 5. Built-in SQLite3 Database Viewer (Dark Theme modal overlay with DDL Schema)
            ThemeState.isDarkMode.value = true
            renderSceneToPng(File(outDir, "sqlite-viewer.png"), settlePasses = 5) {
                DemoWindowShell(pixelDevice, allDevices) {
                    Box(Modifier.fillMaxSize()) {
                        Column(Modifier.fillMaxSize()) {
                            TerminalTabBar(terminalTabCount = 1, selectedIndex = -1)
                            Box(Modifier.weight(1f).fillMaxWidth()) {
                                FileManagerScreen(remoteViewModel = heroVm)
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.45f))
                                .padding(vertical = 20.dp, horizontal = 36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            SqlitePreviewDialogContent(
                                dbName = "app_telemetry.db",
                                dbFile = demoSqliteDb,
                                isLoading = false,
                                error = null,
                                initialShowSchema = true
                            )
                        }
                    }
                }
            }

            listOf(
                "hero-dual-pane.png",
                "dark-grid-thumbnails.png",
                "logcat-and-terminal.png",
                "device-dashboard.png",
                "sqlite-viewer.png"
            ).forEach { fileName ->
                val out = File(outDir, fileName)
                assertTrue(out.isFile && out.length() > 20_000L, "Expected non-empty screenshot: $fileName")
            }
        } finally {
            AppSettings.languageCode = savedLang
            AppSettings.themeMode = savedTheme
            AppSettings.lastLocalDir = savedLastLocal
            AppSettings.gridViewMode = savedRemoteGrid
            AppSettings.localGridViewMode = savedLocalGrid
            AppSettings.localPaneRatio = savedRatio
            FileManagerLayoutPreferences.setLocalPaneCollapsed(savedCollapsed)
            ThemeState.init()
            StringsManager.init()
            tempRoot.deleteRecursively()
            if (createdCleanRoot) {
                candidateDemoRoot.deleteRecursively()
            }
        }
    }

    @Composable
    private fun DemoWindowShell(
        currentDevice: AdbDevice,
        devices: List<AdbDevice>,
        content: @Composable () -> Unit
    ) {
        AdbFileManagerTheme {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(1.dp, FluentTheme.colors.stroke.divider.default)
            ) {
                CustomWindowChrome(
                    title = StringsManager.strings.value.appTitle,
                    currentDevice = currentDevice,
                    devices = devices,
                    onMultiDeviceClick = {},
                    content = content
                )
            }
        }
    }

    private fun renderSceneToPng(
        outputFile: File,
        widthPx: Int = 1920,
        heightPx: Int = 1280,
        densityScale: Float = 1.5f,
        settlePasses: Int = 8,
        content: @Composable () -> Unit
    ) {
        var sceneRef: ImageComposeScene? = null
        try {
            SwingUtilities.invokeAndWait {
                val scene = ImageComposeScene(
                    width = widthPx,
                    height = heightPx,
                    density = Density(densityScale),
                    coroutineContext = Dispatchers.Main
                )
                scene.setContent(content)
                scene.render(0L)
                sceneRef = scene
            }
            var nanoTime = 16_000_000L
            repeat(settlePasses) {
                Thread.sleep(160L)
                SwingUtilities.invokeAndWait {
                    Snapshot.sendApplyNotifications()
                    sceneRef?.render(nanoTime)
                    nanoTime += 32_000_000L
                }
            }
            var extraGuard = 0
            while (extraGuard < 10) {
                var needsMore = false
                SwingUtilities.invokeAndWait {
                    Snapshot.sendApplyNotifications()
                    val s = sceneRef ?: return@invokeAndWait
                    if (s.hasInvalidations()) {
                        s.render(nanoTime)
                        nanoTime += 16_000_000L
                        Snapshot.sendApplyNotifications()
                        needsMore = s.hasInvalidations()
                    }
                }
                if (!needsMore) break
                Thread.sleep(60L)
                extraGuard++
            }
            var encodedBytes: ByteArray? = null
            SwingUtilities.invokeAndWait {
                Snapshot.sendApplyNotifications()
                val img = sceneRef!!.render(nanoTime)
                encodedBytes = img.encodeToData(EncodedImageFormat.PNG)?.bytes
            }
            val bytes = requireNotNull(encodedBytes) { "Failed to encode PNG for ${outputFile.name}" }
            outputFile.writeBytes(bytes)
        } finally {
            SwingUtilities.invokeAndWait {
                runCatching { sceneRef?.close() }
            }
        }
    }

    private fun populateDemoWorkspace(dir: File) {
        val baseTime = 1735536000000L
        File(dir, "Screenshots").apply { mkdirs(); setLastModified(baseTime) }
        File(dir, "ApkBundles").apply { mkdirs(); setLastModified(baseTime + 60_000L) }
        File(dir, "app-release-v3.4.0.apk").apply {
            writeBytes(ByteArray(148_000) { (it and 0xFF).toByte() })
            setLastModified(baseTime + 120_000L)
        }
        File(dir, "AndroidManifest.xml").apply {
            writeText("<manifest package=\"top.wkbin.demo\"/>\n")
            setLastModified(baseTime + 180_000L)
        }
        File(dir, "build.gradle.kts").apply {
            writeText("plugins { kotlin(\"jvm\") }\n".repeat(40))
            setLastModified(baseTime + 240_000L)
        }
        File(dir, "app_telemetry.db").apply {
            writeBytes(ByteArray(32_768))
            setLastModified(baseTime + 300_000L)
        }
        File(dir, "sync-profile.json").apply {
            writeText("{\"mode\":\"TWO_WAY\",\"maxDepth\":5}\n")
            setLastModified(baseTime + 360_000L)
        }
        File(dir, "release-notes-v3.4.0.md").apply {
            writeText("# Release v3.4.0\n\n- Fluent UI dual-pane ADB file manager\n".repeat(12))
            setLastModified(baseTime + 420_000L)
        }
    }

    private fun populateSampleArtworkPhotos(localPhotosDir: File, remotePoolDir: File): Map<String, File> {
        val palettes = listOf(
            Triple("IMG_20261228_Sunset.png", ColorSpec(0xFF512F, 0xDD2476, 0xFFD166), 1),
            Triple("IMG_20261228_Aurora.png", ColorSpec(0x0F2027, 0x2C5364, 0x38EF7D), 2),
            Triple("IMG_20261229_Mountain.png", ColorSpec(0x1D2B64, 0x4A69BB, 0xF8CDDA), 3),
            Triple("IMG_20261229_Ocean.png", ColorSpec(0x005C97, 0x363795, 0x00D2FF), 4),
            Triple("IMG_20261230_NeonCity.png", ColorSpec(0x2B1055, 0x7597DE, 0xFF6B9D), 5),
            Triple("Screenshot_Home.png", ColorSpec(0x134E5E, 0x71B280, 0xE0F7FA), 6),
            Triple("Screenshot_Metrics.png", ColorSpec(0x232526, 0x414345, 0x64B5F6), 7),
            Triple("Poster_Keynote.png", ColorSpec(0x3A1C71, 0xD76D77, 0xFFAF7B), 8)
        )
        val result = linkedMapOf<String, File>()
        palettes.forEachIndexed { idx, (name, spec, seed) ->
            val img = renderLandscapeArtwork(360, 240, spec, seed)
            val remoteFile = File(remotePoolDir, name)
            ImageIO.write(img, "png", remoteFile)
            result[name] = remoteFile
            if (idx < 6) {
                val localCopy = File(localPhotosDir, name)
                remoteFile.copyTo(localCopy, overwrite = true)
            }
        }
        File(localPhotosDir, "VID_20261230_4K60.mp4").writeBytes(ByteArray(96_000))
        File(localPhotosDir, "RAW_Album_Backup.zip").writeBytes(ByteArray(64_000))
        return result
    }

    private data class ColorSpec(val topRgb: Int, val bottomRgb: Int, val accentRgb: Int)

    private fun renderLandscapeArtwork(width: Int, height: Int, spec: ColorSpec, seed: Int): BufferedImage {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        val g = image.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.paint = GradientPaint(
            0f, 0f, java.awt.Color(spec.topRgb),
            width * 0.4f, height.toFloat(), java.awt.Color(spec.bottomRgb)
        )
        g.fillRect(0, 0, width, height)

        // Glowing sun / moon orb
        val sunX = (width * (0.24 + (seed % 4) * 0.16)).toFloat()
        val sunY = (height * (0.26 + (seed % 2) * 0.1)).toFloat()
        g.color = java.awt.Color((spec.accentRgb shr 16) and 0xFF, (spec.accentRgb shr 8) and 0xFF, spec.accentRgb and 0xFF, 215)
        g.fill(Ellipse2D.Float(sunX - 34f, sunY - 34f, 68f, 68f))

        // Layered mountain silhouettes
        val ridge1 = Path2D.Float().apply {
            moveTo(0f, height.toFloat())
            lineTo(0f, height * 0.66f)
            lineTo(width * 0.28f, height * (0.44f + (seed % 3) * 0.04f))
            lineTo(width * 0.56f, height * 0.62f)
            lineTo(width * 0.82f, height * 0.41f)
            lineTo(width.toFloat(), height * 0.58f)
            lineTo(width.toFloat(), height.toFloat())
            closePath()
        }
        g.color = java.awt.Color(15, 23, 42, 140)
        g.fill(ridge1)

        val ridge2 = Path2D.Float().apply {
            moveTo(0f, height.toFloat())
            lineTo(0f, height * 0.78f)
            lineTo(width * 0.36f, height * 0.58f)
            lineTo(width * 0.68f, height * 0.74f)
            lineTo(width.toFloat(), height * 0.63f)
            lineTo(width.toFloat(), height.toFloat())
            closePath()
        }
        g.color = java.awt.Color(9, 14, 28, 205)
        g.fill(ridge2)

        g.stroke = BasicStroke(2f)
        g.color = java.awt.Color(255, 255, 255, 45)
        g.drawRoundRect(8, 8, width - 16, height - 16, 16, 16)
        g.dispose()
        return image
    }

    private fun buildMultiTableSqliteDatabase(target: File) {
        val pageSize = 4096
        val image = ByteArray(pageSize * 4)
        "SQLite format 3\u0000".toByteArray(StandardCharsets.US_ASCII).copyInto(image, 0)
        putUShort(image, 16, pageSize)
        image[18] = 1
        image[19] = 1
        putInt(image, 28, 4) // 4 pages
        putInt(image, 56, 1) // UTF-8

        val schema1 = encodeRecord(
            listOf(
                "table",
                "sync_sessions",
                "sync_sessions",
                2L,
                "CREATE TABLE sync_sessions (session_id TEXT, device_model TEXT, files_synced INTEGER, speed_mbps REAL, status TEXT)"
            )
        )
        val schema2 = encodeRecord(
            listOf(
                "table",
                "installed_modules",
                "installed_modules",
                3L,
                "CREATE TABLE installed_modules (module_name TEXT, version TEXT, enabled INTEGER)"
            )
        )
        val schema3 = encodeRecord(
            listOf(
                "table",
                "feature_flags",
                "feature_flags",
                4L,
                "CREATE TABLE feature_flags (flag_key TEXT, rollout_pct INTEGER)"
            )
        )
        writeLeafPage(image, 0, 100, pageSize, listOf(1L to schema1, 2L to schema2, 3L to schema3))

        val sessionRows = listOf(
            1L to encodeRecord(listOf("SYNC-2026-091", "Pixel 9 Pro", 84L, 38.6, "COMPLETED")),
            2L to encodeRecord(listOf("SYNC-2026-092", "Pixel 9 Pro", 16L, 42.1, "COMPLETED")),
            3L to encodeRecord(listOf("SYNC-2026-093", "Xiaomi Pad 7 Pro", 120L, 35.4, "COMPLETED")),
            4L to encodeRecord(listOf("SYNC-2026-094", "Galaxy S25 Ultra", 47L, 40.8, "COMPLETED")),
            5L to encodeRecord(listOf("SYNC-2026-095", "OnePlus 13", 19L, 29.5, "MIRROR_OK")),
            6L to encodeRecord(listOf("SYNC-2026-096", "Pixel 9 Pro", 63L, 44.2, "COMPLETED"))
        )
        writeLeafPage(image, pageSize, 0, pageSize, sessionRows)
        writeLeafPage(
            image,
            pageSize * 2,
            0,
            pageSize,
            listOf(1L to encodeRecord(listOf("kadb-wireless-tls", "2.1.5", 1L)))
        )
        writeLeafPage(
            image,
            pageSize * 3,
            0,
            pageSize,
            listOf(1L to encodeRecord(listOf("thumbnail_lru_cache", 100L)))
        )
        target.writeBytes(image)
    }

    private fun writeLeafPage(
        page: ByteArray,
        pageOffset: Int,
        btreeHeaderOffset: Int,
        pageSize: Int,
        cells: List<Pair<Long, ByteArray>>
    ) {
        val hdr = pageOffset + btreeHeaderOffset
        page[hdr] = 0x0D
        putUShort(page, hdr + 3, cells.size)
        var contentCursor = pageSize
        val pointerArrayStart = hdr + 8
        cells.forEachIndexed { index, (rowId, payload) ->
            val encodedPayloadSize = encodeVarint(payload.size.toLong())
            val encodedRowId = encodeVarint(rowId)
            val totalCellLen = encodedPayloadSize.size + encodedRowId.size + payload.size
            contentCursor -= totalCellLen
            var writeAt = pageOffset + contentCursor
            encodedPayloadSize.copyInto(page, writeAt); writeAt += encodedPayloadSize.size
            encodedRowId.copyInto(page, writeAt); writeAt += encodedRowId.size
            payload.copyInto(page, writeAt)
            putUShort(page, pointerArrayStart + index * 2, contentCursor)
        }
        putUShort(page, hdr + 5, contentCursor)
    }

    private fun encodeRecord(values: List<Any?>): ByteArray {
        val headerBody = ByteArrayOutputStream()
        val dataBody = ByteArrayOutputStream()
        for (value in values) {
            when (value) {
                null -> headerBody.write(encodeVarint(0L))
                is Long -> when (value) {
                    0L -> headerBody.write(encodeVarint(8L))
                    1L -> headerBody.write(encodeVarint(9L))
                    else -> {
                        headerBody.write(encodeVarint(1L))
                        dataBody.write(value.toInt() and 0xFF)
                    }
                }
                is Double -> {
                    headerBody.write(encodeVarint(7L))
                    dataBody.write(ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN).putDouble(value).array())
                }
                is String -> {
                    val bytes = value.toByteArray(StandardCharsets.UTF_8)
                    headerBody.write(encodeVarint(bytes.size.toLong() * 2L + 13L))
                    dataBody.write(bytes)
                }
            }
        }
        val rawHeader = headerBody.toByteArray()
        val headerLenByteCount = encodeVarint((rawHeader.size + 1).toLong())
        val totalHeaderSize = headerLenByteCount.size + rawHeader.size
        val out = ByteArrayOutputStream()
        out.write(encodeVarint(totalHeaderSize.toLong()))
        out.write(rawHeader)
        out.write(dataBody.toByteArray())
        return out.toByteArray()
    }

    private fun encodeVarint(v: Long): ByteArray {
        var value = v
        val parts = ArrayList<Int>(9)
        do {
            parts.add((value and 0x7F).toInt())
            value = value ushr 7
        } while (value != 0L)
        parts.reverse()
        for (i in 0 until parts.lastIndex) {
            parts[i] = parts[i] or 0x80
        }
        return ByteArray(parts.size) { parts[it].toByte() }
    }

    private fun putUShort(buf: ByteArray, pos: Int, value: Int) {
        buf[pos] = ((value ushr 8) and 0xFF).toByte()
        buf[pos + 1] = (value and 0xFF).toByte()
    }

    private fun putInt(buf: ByteArray, pos: Int, value: Int) {
        ByteBuffer.wrap(buf, pos, 4).order(ByteOrder.BIG_ENDIAN).putInt(value)
    }

    private class DemoScreenshotAdb(
        private val cameraPhotos: Map<String, File>
    ) : Adb {
        override fun getAdbPath(): String = "adb"
        override suspend fun devices(): List<String> = listOf("192.168.1.28:5555", "R52X409ABCD")
        override suspend fun wifiState(deviceId: String): AdbWifiState =
            if (deviceId.contains(":")) AdbWifiState(true, "192.168.1.28", "5555") else AdbWifiState.WIFI_UNAVAILABLE
        override suspend fun connect(ipAddress: String, port: String): AdbWifiState =
            AdbWifiState(true, ipAddress, port)
        override suspend fun pair(ipAddress: String, port: String, code: String): List<String> = emptyList()
        override suspend fun pairAndConnectWithQrCode(pairing: WirelessQrPairing, onStage: (WirelessQrStage) -> Unit) = Unit
        override suspend fun listAvds(): List<AndroidVirtualDevice> = emptyList()

        override suspend fun shell(adbDevice: AdbDevice, vararg args: String, throwOnError: Boolean): List<String> {
            val joined = args.joinToString(" ")
            return when {
                joined.contains("/storage/emulated/0/DCIM/Camera") -> cameraPhotos.entries.mapIndexed { idx, (name, file) ->
                    "regular file|-rw-rw----|1|u0_a192|everybody|${file.length() * 24}|${1735540000L + idx * 180}|./$name|'./$name'"
                } + listOf(
                    "directory|drwxrwx--x|2|u0_a192|everybody|4096|1735542000|./Panorama|'./Panorama'",
                    "regular file|-rw-rw----|1|u0_a192|everybody|184549376|1735542600|./VID_20261230_4K60.mp4|'./VID_20261230_4K60.mp4'"
                )
                joined.contains("find . -maxdepth 1") -> listOf(
                    "directory|drwxrwx--x|4|u0_a192|everybody|4096|1735539600|./ApkBackups|'./ApkBackups'",
                    "directory|drwxrwx--x|3|u0_a192|everybody|4096|1735540200|./CameraExports|'./CameraExports'",
                    "regular file|-rw-rw----|1|u0_a192|everybody|48234496|1735543200|./app-release-v3.4.0.apk|'./app-release-v3.4.0.apk'",
                    "regular file|-rw-rw----|1|u0_a192|everybody|2490368|1735542900|./app_telemetry.db|'./app_telemetry.db'",
                    "regular file|-rw-rw----|1|u0_a192|everybody|184320|1735542100|./crash_trace_2026.log|'./crash_trace_2026.log'",
                    "regular file|-rw-rw----|1|u0_a192|everybody|15728640|1735541800|./ota_patch_2026.zip|'./ota_patch_2026.zip'",
                    "regular file|-rw-rw----|1|u0_a192|everybody|4194304|1735541500|./poster_keynote_4k.png|'./poster_keynote_4k.png'",
                    "regular file|-rw-rw----|1|u0_a192|everybody|6144|1735541200|./sync_manifest.json|'./sync_manifest.json'"
                )
                else -> emptyList()
            }
        }

        override suspend fun push(adbDevice: AdbDevice, localPath: String, remotePath: String, throwOnError: Boolean): List<String> = emptyList()

        override suspend fun pull(adbDevice: AdbDevice, remotePath: String, localPath: String, throwOnError: Boolean): List<String> {
            val name = remotePath.substringAfterLast('/')
            val src = cameraPhotos[name]
            if (src != null && src.isFile) {
                src.copyTo(File(localPath), overwrite = true)
            }
            return emptyList()
        }

        override fun pushWithProgress(adbDevice: AdbDevice, localPath: String, remotePath: String, progressCallback: AdbTransferProgress): Flow<String> = flowOf()
        override fun pullWithProgress(adbDevice: AdbDevice, remotePath: String, localPath: String, progressCallback: AdbTransferProgress): Flow<String> = flowOf()
    }

    companion object {
        private val DEMO_LOGCAT_LINES = arrayOf(
            "12-30 16:28:01.104  1402  1488 I ActivityTaskManager: START u0 {act=android.intent.action.MAIN cat=[android.intent.category.LAUNCHER] cmp=top.wkbin.filemanager/.MainActivity}",
            "12-30 16:28:01.142  4821  4821 D AdbFileManager: Connected wireless TLS session to Google Pixel 9 Pro (192.168.1.28:5555)",
            "12-30 16:28:01.189  4821  4856 I KadbTransport: Sync channel negotiated (maxPayload=65536, compression=zstd)",
            "12-30 16:28:01.245  4821  4860 D ThumbnailCache: Memory LRU hit ratio 96.4% (downsampled <= 256px, 42 entries active)",
            "12-30 16:28:01.310  1402  1512 I PackageManager: Verification completed for /data/local/tmp/afm-install-release.apk (elapsed=84ms)",
            "12-30 16:28:01.402  4821  4856 D FolderSyncPlanner: Scanned 318 local entries vs 315 remote entries in 46ms (3 uploads queued)",
            "12-30 16:28:01.518  6190  6214 W Choreographer: Skipped 3 frames! The application may be doing too much work on its main thread.",
            "12-30 16:28:01.635  4821  4872 I SqliteInspector: Opened app_telemetry.db (pageSize=4096, encoding=UTF-8, tables=3)",
            "12-30 16:28:01.790  1402  2109 W ConnectivityService: NetworkAgentInfo [WIFI () - 104] validation latency 198ms exceeds threshold",
            "12-30 16:28:01.912  4821  4856 I TransferQueue: Completed ota_patch_2026.zip (18.4 MB in 0.62s, avg 29.7 MB/s)",
            "12-30 16:28:02.044  7310  7341 E AndroidRuntime: java.net.SocketTimeoutException: timeout waiting for upstream telemetry endpoint",
            "12-30 16:28:02.045  7310  7341 E AndroidRuntime: \tat okhttp3.internal.http2.Http2Stream\$StreamTimeout.newTimeoutException(Http2Stream.kt:675)",
            "12-30 16:28:02.180  4821  4821 D WindowFrame: Restored maximized work-area bounds (1860x1170 @ 1.5x HiDPI)"
        )
    }
}
