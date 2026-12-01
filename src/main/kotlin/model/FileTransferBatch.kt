package model

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal class FileTransferItem(
    val route: TransferRoute,
    val label: String,
    val bytes: Long,
    val measureBytes: suspend () -> Long? = { bytes },
    val transfer: suspend (onConflict: suspend (String) -> TransferConflictAction, onProgress: (Int) -> Unit) -> Boolean
)

internal class FileTransferBatch(items: List<FileTransferItem>) {
    private val pending = items.toMutableList()
    val remaining: List<FileTransferItem> get() = pending.toList()
    private val isBatch = items.size > 1
    private var conflictAction: TransferConflictAction? = null

    suspend fun run(
        ask: suspend (TransferConflict) -> TransferConflictDecision,
        progress: (index: Int, item: FileTransferItem, percent: Int) -> Unit,
        onSkipped: () -> Unit
    ): List<Pair<FileTransferItem, Exception>> {
        val failures = mutableListOf<Pair<FileTransferItem, Exception>>()
        remaining.forEachIndexed { index, item ->
            currentCoroutineContext().ensureActive()
            try {
                progress(index, item, 0)
                val copied = item.transfer(
                    { destination ->
                        conflictAction ?: ask(TransferConflict(item.route.source, destination, isBatch)).let {
                            if (it.applyToRemaining) conflictAction = it.action
                            it.action
                        }
                    },
                    { percent -> progress(index, item, percent.coerceIn(0, 99)) }
                )
                pending.remove(item)
                if (!copied) onSkipped()
                progress(index, item, 100)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                failures += item to error
            }
        }
        return failures
    }
}
