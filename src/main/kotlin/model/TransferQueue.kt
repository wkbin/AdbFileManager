package model

import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class TransferDirection {
    UPLOAD,
    DOWNLOAD,
    LOCAL_COPY,
    BACKUP_APK,
    RECORDING
}

data class TransferRoute(val source: String, val destination: String)

enum class TransferTaskStatus {
    QUEUED,
    RUNNING,
    COMPLETED,
    FAILED,
    CANCELLED
}

data class TransferTask(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val direction: TransferDirection,
    val totalBytes: Long = 0L,
    val bytesTransferred: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val status: TransferTaskStatus = TransferTaskStatus.QUEUED,
    val currentItemLabel: String? = null,
    val currentItemPercent: Int? = null,
    val completedItems: Int = 0,
    val totalItems: Int = 1,
    val skippedItems: Int = 0,
    val deviceId: String? = null,
    val routes: List<TransferRoute> = emptyList(),
    val errorMessage: String? = null,
    val createdAtMs: Long = System.currentTimeMillis(),
    val retryPayload: (() -> Unit)? = null
) {
    val fraction: Float
        get() = when {
            status == TransferTaskStatus.COMPLETED -> 1f
            totalBytes > 0L -> (bytesTransferred.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            totalItems > 1 || currentItemPercent != null ->
                ((completedItems + (currentItemPercent ?: 0) / 100f) / totalItems).coerceIn(0f, 1f)
            else -> 0f
        }

    val etaSeconds: Long?
        get() {
            if (status != TransferTaskStatus.RUNNING || totalBytes <= 0L || speedBytesPerSec <= 0L) return null
            val remaining = (totalBytes - bytesTransferred).coerceAtLeast(0L)
            return remaining / speedBytesPerSec
        }

    val isTerminal: Boolean
        get() = status == TransferTaskStatus.COMPLETED ||
            status == TransferTaskStatus.FAILED ||
            status == TransferTaskStatus.CANCELLED
}

class TransferQueueManager {
    private val _tasks = MutableStateFlow<List<TransferTask>>(emptyList())
    val tasks: StateFlow<List<TransferTask>> = _tasks.asStateFlow()

    private val _expanded = MutableStateFlow(false)
    val expanded: StateFlow<Boolean> = _expanded.asStateFlow()

    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val lastSamples = ConcurrentHashMap<String, Pair<Long, Long>>() // id -> (timeMs, bytes)

    fun setExpanded(expanded: Boolean) {
        _expanded.value = expanded
    }

    fun toggleExpanded() {
        _expanded.value = !_expanded.value
    }

    fun enqueue(
        title: String,
        direction: TransferDirection,
        totalBytes: Long = 0L,
        totalItems: Int = 1,
        deviceId: String? = null,
        routes: List<TransferRoute> = emptyList(),
        retryPayload: (() -> Unit)? = null
    ): TransferTask {
        val task = TransferTask(
            title = title,
            direction = direction,
            totalBytes = totalBytes,
            totalItems = totalItems.coerceAtLeast(1),
            deviceId = deviceId,
            routes = routes,
            status = TransferTaskStatus.QUEUED,
            retryPayload = retryPayload
        )
        _tasks.update { current -> listOf(task) + current }
        return task
    }

    fun attachJob(taskId: String, job: Job) {
        activeJobs[taskId] = job
        job.invokeOnCompletion {
            activeJobs.remove(taskId, job)
        }
        if (_tasks.value.none { it.id == taskId && !it.isTerminal }) job.cancel()
    }

    fun markRunning(taskId: String, totalBytes: Long? = null, totalItems: Int? = null, itemLabel: String? = null) {
        val now = System.currentTimeMillis()
        lastSamples[taskId] = now to 0L
        _tasks.update { list ->
            list.map { task ->
                if (task.id == taskId && task.status == TransferTaskStatus.QUEUED) {
                    task.copy(
                        status = TransferTaskStatus.RUNNING,
                        totalBytes = totalBytes ?: task.totalBytes,
                        totalItems = totalItems ?: task.totalItems,
                        currentItemLabel = itemLabel ?: task.currentItemLabel,
                        errorMessage = null
                    )
                } else task
            }
        }
    }

    fun updateProgress(
        taskId: String,
        bytesTransferred: Long,
        totalBytes: Long? = null,
        completedItems: Int? = null,
        totalItems: Int? = null,
        currentItemLabel: String? = null,
        currentItemPercent: Int? = null
    ) {
        val now = System.currentTimeMillis()
        val prev = lastSamples[taskId]
        val computedSpeed: Long? = if (prev != null && now - prev.first >= 350L) {
            val deltaBytes = (bytesTransferred - prev.second).coerceAtLeast(0L)
            val deltaMs = (now - prev.first).coerceAtLeast(1L)
            lastSamples[taskId] = now to bytesTransferred
            (deltaBytes * 1000L) / deltaMs
        } else null

        _tasks.update { list ->
            list.map { task ->
                if (task.id == taskId && task.status == TransferTaskStatus.RUNNING) {
                    task.copy(
                        bytesTransferred = bytesTransferred.coerceAtLeast(0L),
                        totalBytes = totalBytes ?: task.totalBytes,
                        completedItems = completedItems ?: task.completedItems,
                        totalItems = totalItems ?: task.totalItems,
                        currentItemLabel = currentItemLabel ?: task.currentItemLabel,
                        currentItemPercent = currentItemPercent,
                        speedBytesPerSec = computedSpeed ?: task.speedBytesPerSec
                    )
                } else task
            }
        }
    }

    fun complete(taskId: String) {
        lastSamples.remove(taskId)
        activeJobs.remove(taskId)
        _tasks.update { list ->
            list.map { task ->
                if (task.id == taskId && task.status == TransferTaskStatus.RUNNING) {
                    task.copy(
                        status = TransferTaskStatus.COMPLETED,
                        bytesTransferred = if (task.totalBytes > 0L) task.totalBytes else task.bytesTransferred,
                        completedItems = task.totalItems,
                        speedBytesPerSec = 0L,
                        currentItemLabel = null,
                        currentItemPercent = null,
                        retryPayload = null
                    )
                } else task
            }
        }
    }

    fun recordSkipped(taskId: String) {
        _tasks.update { list ->
            list.map { task ->
                if (task.id == taskId) task.copy(skippedItems = task.skippedItems + 1) else task
            }
        }
    }

    fun fail(taskId: String, error: String) {
        lastSamples.remove(taskId)
        activeJobs.remove(taskId)
        _tasks.update { list ->
            list.map { task ->
                if (task.id == taskId && !task.isTerminal) {
                    task.copy(
                        status = TransferTaskStatus.FAILED,
                        speedBytesPerSec = 0L,
                        errorMessage = error
                    )
                } else task
            }
        }
    }

    fun cancel(taskId: String) {
        lastSamples.remove(taskId)
        _tasks.update { list ->
            list.map { task ->
                if (task.id == taskId && !task.isTerminal) {
                    task.copy(
                        status = TransferTaskStatus.CANCELLED,
                        speedBytesPerSec = 0L,
                        retryPayload = null
                    )
                } else task
            }
        }
        activeJobs.remove(taskId)?.cancel()
    }

    fun retry(taskId: String) {
        while (true) {
            val current = _tasks.value
            val target = current.firstOrNull { it.id == taskId && it.status == TransferTaskStatus.FAILED } ?: return
            val action = target.retryPayload ?: return
            if (_tasks.compareAndSet(current, current - target)) {
                action()
                return
            }
        }
    }

    fun clearFinished() {
        _tasks.update { list -> list.filterNot { it.isTerminal } }
    }

    fun cancelAll() {
        val activeIds = _tasks.value.filterNot { it.isTerminal }.map { it.id }
        activeIds.forEach { cancel(it) }
    }
}
