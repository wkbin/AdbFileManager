package view.components.dnd

import data.remote.adb.AdbDevice
import data.remote.adb.AdbWifiState
import model.RemoteAccessMode
import model.RemoteFileTransfer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RemoteFileDragTest {
    @Test
    fun `internal drop supplies the captured remote source without downloading a temporary file`() {
        val source = RemoteFileTransfer(
            AdbDevice("original-device", AdbWifiState.WIFI_UNAVAILABLE),
            "/original/path/sample.txt", "sample.txt", false, 12L, RemoteAccessMode.STANDARD, ""
        )
        val transferable = PlaceholderTransferable(source)

        assertTrue(transferable.isDataFlavorSupported(PlaceholderTransferable.remoteFileFlavor))
        assertEquals(source, transferable.getTransferData(PlaceholderTransferable.remoteFileFlavor))
        kotlin.test.assertFalse(transferable.isDataFlavorSupported(java.awt.datatransfer.DataFlavor.javaFileListFlavor))
    }
}
