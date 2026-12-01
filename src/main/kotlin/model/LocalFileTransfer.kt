package model

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS

internal suspend fun copyDroppedFile(
    source: File,
    destination: File,
    onConflict: suspend (File) -> TransferConflictAction
): File? = stageLocalTransfer(destination, source.isDirectory, onConflict) { staged ->
    val root = source.toPath()
    val target = staged.toPath()
    require(!target.parent.toRealPath().startsWith(root.toRealPath())) {
        "Cannot copy a directory into itself: $source"
    }
    Files.walk(root).use { paths ->
        for (path in paths) {
            currentCoroutineContext().ensureActive()
            Files.copy(path, target.resolve(root.relativize(path)), NOFOLLOW_LINKS)
        }
    }
}
