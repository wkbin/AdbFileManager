package view.components.dnd

import androidx.compose.foundation.draganddrop.dragAndDropSource
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragAndDropTransferAction
import androidx.compose.ui.draganddrop.DragAndDropTransferData
import androidx.compose.ui.draganddrop.DragAndDropTransferable
import androidx.compose.ui.draganddrop.awtTransferable
import model.RemoteFileTransfer
import java.awt.datatransfer.DataFlavor
import java.io.File

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun Modifier.adbDndSource(
    captureSource: () -> RemoteFileTransfer?,
    preparedFile: (RemoteFileTransfer) -> File?
): Modifier {
    return dragAndDropSource {
        val source = captureSource() ?: return@dragAndDropSource null
        DragAndDropTransferData(
            transferable = DragAndDropTransferable(
                PlaceholderTransferable(
                    source,
                    preparedFile(source)
                )
            ),
            supportedActions = listOf(DragAndDropTransferAction.Copy),
            onTransferCompleted = {
                println("$it transfer completed")
            }
        )
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun Modifier.adbDndTarget(
    onDropRemote: ((RemoteFileTransfer) -> Unit)? = null,
    onDropFiles: (List<File>) -> Unit
): Modifier {
    val currentOnDropFiles = rememberUpdatedState(onDropFiles)
    val currentOnDropRemote = rememberUpdatedState(onDropRemote)
    val dropTarget = remember {
        object : DragAndDropTarget {
            override fun onStarted(event: DragAndDropEvent) {}

            override fun onEnded(event: DragAndDropEvent) {}

            override fun onDrop(event: DragAndDropEvent): Boolean {
                val transferable = event.awtTransferable
                if (transferable.isDataFlavorSupported(PlaceholderTransferable.remoteFileFlavor)) {
                    val handler = currentOnDropRemote.value ?: return false
                    val source = transferable.getTransferData(PlaceholderTransferable.remoteFileFlavor) as? RemoteFileTransfer
                        ?: return false
                    handler(source)
                    return true
                }
                if (transferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
                    val data =
                        (transferable.getTransferData(DataFlavor.javaFileListFlavor) as? List<*>)?.filterIsInstance<File>()
                    if (!data.isNullOrEmpty()) {
                        currentOnDropFiles.value(data)
                        return true
                    }
                }
                return false
            }
        }
    }
    return dragAndDropTarget(shouldStartDragAndDrop = { true }, target = dropTarget)
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun Modifier.localFileDndSource(file: File): Modifier {
    return dragAndDropSource {
        DragAndDropTransferData(
            transferable = DragAndDropTransferable(
                LocalFileTransferable(file)
            ),
            supportedActions = listOf(DragAndDropTransferAction.Copy)
        )
    }
}
