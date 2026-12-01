package utils

import java.awt.Desktop
import java.io.File

enum class LocalDeleteOutcome {
    MOVED_TO_TRASH,
    PERMANENTLY_DELETED
}

/**
 * Safely deletes local files/directories by preferring the OS Trash / Recycle Bin
 * when supported by the JVM desktop integration, falling back to recursive delete.
 */
object LocalTrashUtils {
    fun supportsMoveToTrash(): Boolean =
        runCatching {
            Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.MOVE_TO_TRASH)
        }.getOrDefault(false)

    fun deleteSafely(
        target: File,
        trashMover: ((File) -> Boolean)? = defaultTrashMoverOrNull()
    ): LocalDeleteOutcome {
        require(target.exists()) { "Local target does not exist: ${target.absolutePath}" }
        if (trashMover != null) {
            val moved = runCatching { trashMover(target) }.getOrDefault(false)
            if (moved && !target.exists()) {
                return LocalDeleteOutcome.MOVED_TO_TRASH
            }
        }
        val deleted = if (target.isDirectory) target.deleteRecursively() else target.delete()
        check(deleted && !target.exists()) { "Unable to delete local target: ${target.absolutePath}" }
        return LocalDeleteOutcome.PERMANENTLY_DELETED
    }

    private fun defaultTrashMoverOrNull(): ((File) -> Boolean)? {
        if (!supportsMoveToTrash()) return null
        val desktop = Desktop.getDesktop()
        return { file -> desktop.moveToTrash(file) }
    }
}
