package model

import kotlinx.coroutines.Job
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TransferQueueTest {
    @Test
    fun `enqueue, update progress, complete and clear finished tasks`() {
        val manager = TransferQueueManager()
        val task = manager.enqueue("video.mp4", TransferDirection.UPLOAD, totalBytes = 1000L)

        assertEquals(TransferTaskStatus.QUEUED, manager.tasks.value.single().status)

        manager.markRunning(task.id, totalBytes = 1000L)
        manager.updateProgress(task.id, bytesTransferred = 500L)
        val running = manager.tasks.value.single()
        assertEquals(TransferTaskStatus.RUNNING, running.status)
        assertEquals(0.5f, running.fraction)

        manager.complete(task.id)
        val done = manager.tasks.value.single()
        assertEquals(TransferTaskStatus.COMPLETED, done.status)
        assertEquals(1f, done.fraction)
        assertTrue(done.isTerminal)

        manager.clearFinished()
        assertTrue(manager.tasks.value.isEmpty())
    }

    @Test
    fun `cancel terminates running job and marks task cancelled`() {
        val manager = TransferQueueManager()
        val task = manager.enqueue("archive.zip", TransferDirection.DOWNLOAD, totalBytes = 2000L)
        val job = Job()
        manager.attachJob(task.id, job)
        manager.markRunning(task.id)

        manager.cancel(task.id)

        assertTrue(job.isCancelled)
        assertEquals(TransferTaskStatus.CANCELLED, manager.tasks.value.single().status)
    }

    @Test
    fun `retry removes failed task and invokes retry callback`() {
        val manager = TransferQueueManager()
        var retried = false
        val task = manager.enqueue(
            title = "photo.jpg",
            direction = TransferDirection.DOWNLOAD,
            retryPayload = { retried = true }
        )
        manager.markRunning(task.id)
        manager.fail(task.id, "Connection reset")

        assertEquals(TransferTaskStatus.FAILED, manager.tasks.value.single().status)
        manager.retry(task.id)

        assertTrue(retried)
        assertFalse(manager.tasks.value.any { it.id == task.id })
    }
}
