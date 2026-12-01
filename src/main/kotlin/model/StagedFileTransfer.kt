package model

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path

enum class TransferConflictAction { SKIP, REPLACE, KEEP_BOTH }

data class TransferConflict(val source: String, val destination: String, val isBatch: Boolean, val deviceId: String? = null)

data class TransferConflictDecision(val action: TransferConflictAction, val applyToRemaining: Boolean)

internal data class TransferDestination<T>(val path: T, val replace: Boolean = false)

internal suspend fun <T> chooseTransferDestination(
    original: T,
    name: String,
    isDirectory: Boolean,
    sibling: (String) -> T,
    exists: suspend (T) -> Boolean,
    onConflict: suspend (T) -> TransferConflictAction
): TransferDestination<T>? {
    if (!exists(original)) return TransferDestination(original)
    return when (onConflict(original)) {
        TransferConflictAction.SKIP -> null
        TransferConflictAction.REPLACE -> TransferDestination(original, replace = true)
        TransferConflictAction.KEEP_BOTH -> {
            val dot = name.lastIndexOf('.')
            val split = if (!isDirectory && dot > 0) dot else name.length
            for (number in 2..Int.MAX_VALUE) {
                currentCoroutineContext().ensureActive()
                val candidate = sibling("${name.take(split)} ($number)${name.drop(split)}")
                if (!exists(candidate)) return TransferDestination(candidate)
            }
            error("No unused name for $original")
        }
    }
}

internal suspend fun stageLocalTransfer(
    destination: File,
    isDirectory: Boolean,
    onConflict: suspend (File) -> TransferConflictAction,
    write: suspend (File) -> Unit
): File? {
    val parent = destination.absoluteFile.parentFile
        ?: throw LocalDestinationException(LocalDestinationFailure.NOT_DIRECTORY, destination)
    validateLocalDestinationDirectory(parent)
    suspend fun choose() = chooseTransferDestination(
        destination, destination.name, isDirectory,
        sibling = { File(parent, it) },
        exists = { Files.exists(it.toPath(), NOFOLLOW_LINKS) },
        onConflict = onConflict
    )

    var selected = choose() ?: return null
    val temporary = Files.createTempDirectory(parent.toPath(), ".afm-transfer-")
    val staged = temporary.resolve("incoming")
    val backup = temporary.resolve("original")
    var preserveBackup = false
    try {
        write(staged.toFile())
        while (true) {
            currentCoroutineContext().ensureActive()
            val target = selected.path.toPath()
            var savedOriginal = false
            try {
                if (selected.replace && Files.exists(target, NOFOLLOW_LINKS)) {
                    Files.move(target, backup)
                    savedOriginal = true
                }
                Files.move(staged, target)
            } catch (error: Exception) {
                if (savedOriginal) {
                    try {
                        Files.move(backup, target)
                    } catch (restoreError: Exception) {
                        preserveBackup = true
                        error.addSuppressed(restoreError)
                        throw IllegalStateException("${error.message.orEmpty()} ($backup)", error)
                    }
                }
                if (!selected.replace && error is FileAlreadyExistsException) {
                    selected = choose() ?: return null
                    continue
                }
                throw error
            }
            return selected.path
        }
    } finally {
        runCatching { deleteLocalTransferTree(if (preserveBackup) staged else temporary) }
    }
}

internal fun deleteLocalTransferTree(path: Path) {
    if (!Files.exists(path, NOFOLLOW_LINKS)) return
    Files.walk(path).use { paths ->
        paths.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
    }
}
