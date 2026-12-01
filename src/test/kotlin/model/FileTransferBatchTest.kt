package model

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FileTransferBatchTest {
    @Test
    fun `retry keeps original routes and reruns only failed items`() = runBlocking {
        val attempts = mutableListOf<TransferRoute>()
        val first = TransferRoute("original/one.txt", "/destination/one.txt")
        val second = TransferRoute("original/two.txt", "/destination/two.txt")
        val third = TransferRoute("original/three.txt", "/destination/three.txt")
        var secondAttempts = 0
        val batch = FileTransferBatch(listOf(
            FileTransferItem(first, "one.txt", 1) { _, _ -> attempts.add(first) },
            FileTransferItem(second, "two.txt", 1) { _, _ ->
                attempts.add(second)
                check(++secondAttempts > 1) { "Disconnected" }
                true
            },
            FileTransferItem(third, "three.txt", 1) { _, _ -> attempts.add(third) }
        ))

        val firstRun = batch.run({ error("Unexpected conflict") }, { _, _, _ -> }, {})
        assertEquals(listOf(second), firstRun.map { it.first.route })
        assertEquals(listOf(second), batch.remaining.map { it.route })

        assertTrue(batch.run({ error("Unexpected conflict") }, { _, _, _ -> }, {}).isEmpty())
        assertEquals(listOf(first, second, third, second), attempts)
        assertTrue(batch.remaining.isEmpty())
    }

    @Test
    fun `apply to remaining conflicts skips both transfers with one prompt`() = runBlocking {
        val batch = FileTransferBatch(listOf("one", "two").map { name ->
            val route = TransferRoute("source/$name", "target/$name")
            FileTransferItem(route, name, 1) { resolve, _ ->
                resolve(route.destination) != TransferConflictAction.SKIP
            }
        })
        var prompts = 0
        var skipped = 0
        val failures = batch.run(
            ask = {
                assertTrue(it.isBatch)
                prompts++
                TransferConflictDecision(TransferConflictAction.SKIP, applyToRemaining = true)
            },
            progress = { _, _, _ -> },
            onSkipped = { skipped++ }
        )

        assertTrue(failures.isEmpty())
        assertEquals(1, prompts)
        assertEquals(2, skipped)
        assertTrue(batch.remaining.isEmpty())
    }
}
