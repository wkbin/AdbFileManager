package data.remote.adb

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShellOutputFilterTest {

    @Test
    fun `normal command output passes through`() {
        var detectedDir: String? = null
        val filter = ShellOutputFilter { detectedDir = it }

        assertEquals("audio  dev  mnt  proc", filter.filter("audio  dev  mnt  proc"))
        assertNull(detectedDir)
    }

    @Test
    fun `pwd marker output updates directory and is filtered out`() {
        var detectedDir: String? = null
        val filter = ShellOutputFilter { detectedDir = it }

        val result = filter.filter("__AFM_PWD__=/system/bin")
        assertNull(result)
        assertEquals("/system/bin", detectedDir)
    }

    @Test
    fun `pwd command echo from shell is filtered out`() {
        var detectedDir: String? = null
        val filter = ShellOutputFilter { detectedDir = it }

        assertNull(filter.filter("printf '__AFM_PWD__=%s\\n' \"\$PWD\""))
        assertNull(filter.filter("[root@r2335_debug:/]# printf '\\n__AFM_PWD__=%s\\n' \"\$PWD\""))
        assertNull(filter.filter("n' \"\$PWD\""))
        assertNull(filter.filter("stty -echo 2>/dev/null; export PS1=''"))
    }

    @Test
    fun `device prompt line is filtered out`() {
        var detectedDir: String? = null
        val filter = ShellOutputFilter { detectedDir = it }

        assertNull(filter.filter("[root@r2335_debug:/]# "))
        assertNull(filter.filter("root@r2335_debug:/ #"))
        assertNull(filter.filter("/ $ "))
        assertNull(filter.filter("$ "))
        assertNull(filter.filter("# "))
    }

    @Test
    fun `buildAdbCommandArgs injects device serial only for device-scoped commands`() {
        assertEquals(
            listOf("/bin/adb", "-s", "emulator-5554", "push", "a.txt", "/sdcard/"),
            buildAdbCommandArgs("/bin/adb", "emulator-5554", listOf("push", "a.txt", "/sdcard/"))
        )
        assertEquals(
            listOf("/bin/adb", "devices", "-l"),
            buildAdbCommandArgs("/bin/adb", "emulator-5554", listOf("devices", "-l"))
        )
        assertEquals(
            listOf("/bin/adb", "connect", "192.168.1.5:5555"),
            buildAdbCommandArgs("/bin/adb", "emulator-5554", listOf("connect", "192.168.1.5:5555"))
        )
        assertEquals(
            listOf("/bin/adb", "-s", "other-serial", "shell", "id"),
            buildAdbCommandArgs("/bin/adb", "emulator-5554", listOf("-s", "other-serial", "shell", "id"))
        )
    }

    @Test
    fun `shouldQueryPwdAfter skips interactive stdin and exit commands`() {
        assertTrue(shouldQueryPwdAfter("cd /sdcard/Download"))
        assertTrue(shouldQueryPwdAfter("ls -la"))
        assertTrue(shouldQueryPwdAfter("cat /proc/version"))

        assertFalse(shouldQueryPwdAfter("exit"))
        assertFalse(shouldQueryPwdAfter("cd /sdcard && exit"))
        assertFalse(shouldQueryPwdAfter("su"))
        assertFalse(shouldQueryPwdAfter("cat > /sdcard/note.txt"))
        assertFalse(shouldQueryPwdAfter("cat"))
        assertFalse(shouldQueryPwdAfter("tail -f /sdcard/app.log"))
        assertFalse(shouldQueryPwdAfter("top"))
    }
}
