package data.remote.adb

import model.EnStrings
import model.ZhStrings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AdbDeviceParsersTest {

    @Test
    fun `parseAdbDevicesOutput does not misparse device substring in unauthorized or offline lines`() {
        val output = listOf(
            "* daemon not running; starting now at tcp:5037",
            "* daemon started successfully",
            "List of devices attached",
            "emulator-5554\tdevice",
            "my-device-01\tunauthorized",
            "office-device-hub\toffline",
            "adb-serial._adb-tls-connect._tcp\tdevice product:husky model:Pixel_8"
        )

        val online = parseAdbDevicesOutput(output)
        assertEquals(listOf("emulator-5554", "adb-serial._adb-tls-connect._tcp"), online)

        val pending = parsePendingAdbDevices(output)
        assertEquals(
            listOf(
                PendingAdbDevice("my-device-01", "unauthorized"),
                PendingAdbDevice("office-device-hub", "offline")
            ),
            pending
        )
    }

    @Test
    fun `parseBulkPackageLines handles Android 11 base64 hashes and installer metadata`() {
        val lines = listOf(
            "package:/data/app/~~AbC123==/com.example.demo-XyZ987==/base.apk=com.example.demo versionCode:420 installer=com.android.vending",
            "package:/system/priv-app/My System App/MyApp.apk=com.android.myapp versionCode:34 installer=null",
            "package:/product/app/Simple/Simple.apk=com.simple.only"
        )

        val parsed = parseBulkPackageLines(lines)
        assertEquals(3, parsed.size)

        val demo = parsed.getValue("com.example.demo")
        assertEquals("/data/app/~~AbC123==/com.example.demo-XyZ987==/base.apk", demo.apkPath)
        assertEquals(420L, demo.versionCode)
        assertEquals("com.android.vending", demo.installSource)

        val sys = parsed.getValue("com.android.myapp")
        assertEquals("/system/priv-app/My System App/MyApp.apk", sys.apkPath)
        assertEquals(34L, sys.versionCode)
        assertEquals(null, sys.installSource)

        val simple = parsed.getValue("com.simple.only")
        assertEquals("/product/app/Simple/Simple.apk", simple.apkPath)
        assertEquals(0L, simple.versionCode)
    }

    @Test
    fun `parseDeviceDetailedInfo parses combined shell output and localizes battery fields`() {
        val combinedOutput = listOf(
            "__AFM_PROPS__",
            "[ro.product.model]: [Pixel 9 Pro]",
            "[ro.product.manufacturer]: [Google]",
            "[ro.product.brand]: [google]",
            "[ro.product.name]: [caiman]",
            "[ro.build.version.release]: [15]",
            "[ro.build.version.sdk]: [35]",
            "[ro.product.cpu.abi]: [arm64-v8a]",
            "__AFM_WMSIZE__",
            "Physical size: 1280x2856",
            "__AFM_WMDENSITY__",
            "Physical density: 480",
            "__AFM_BATTERY__",
            "Current Battery Service state:",
            "  AC powered: false",
            "  USB powered: true",
            "  status: 2",
            "  health: 2",
            "  level: 88",
            "  scale: 100",
            "  voltage: 4120",
            "  temperature: 315",
            "__AFM_DF__",
            "Filesystem     1K-blocks     Used Available Use% Mounted on",
            "/dev/block/dm-5 115343360 41943040  73400320  37% /data",
            "__AFM_SU__",
            "/system/bin/su"
        )

        val enInfo = parseDeviceDetailedInfo(combinedOutput, EnStrings())
        assertEquals("Pixel 9 Pro", enInfo.model)
        assertEquals(35, enInfo.sdkInt)
        assertEquals("1280x2856", enInfo.screenSize)
        assertEquals("480", enInfo.density)
        assertEquals(88, enInfo.battery.percentage)
        assertEquals(31.5f, enInfo.battery.temperature)
        assertEquals("Charging", enInfo.battery.status)
        assertEquals("USB", enInfo.battery.powerSource)
        assertEquals("Good", enInfo.battery.health)
        assertTrue(enInfo.isRooted)
        assertEquals(115343360L * 1024L, enInfo.internalStorage.totalBytes)

        val zhInfo = parseDeviceDetailedInfo(combinedOutput, ZhStrings())
        assertEquals("充电中", zhInfo.battery.status)
        assertEquals("USB 供电", zhInfo.battery.powerSource)
        assertEquals("良好", zhInfo.battery.health)
    }
}
