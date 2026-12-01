package view.components.dnd

import model.RemoteFileTransfer
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.io.File

internal class PlaceholderTransferable(
    private val source: RemoteFileTransfer,
    private val preparedFile: File? = null
) : Transferable {
    override fun getTransferDataFlavors(): Array<DataFlavor> =
        if (preparedFile == null) arrayOf(remoteFileFlavor) else arrayOf(DataFlavor.javaFileListFlavor, remoteFileFlavor)

    override fun isDataFlavorSupported(flavor: DataFlavor?): Boolean =
        flavor == remoteFileFlavor || (preparedFile != null && flavor == DataFlavor.javaFileListFlavor)

    override fun getTransferData(flavor: DataFlavor?): Any = when {
        flavor == remoteFileFlavor -> source
        flavor == DataFlavor.javaFileListFlavor && preparedFile != null -> listOf(preparedFile)
        else -> throw UnsupportedFlavorException(flavor)
    }

    companion object {
        val remoteFileFlavor = DataFlavor(
            "${DataFlavor.javaJVMLocalObjectMimeType};class=${RemoteFileTransfer::class.java.name}",
            "ADB remote file"
        )
    }
}
