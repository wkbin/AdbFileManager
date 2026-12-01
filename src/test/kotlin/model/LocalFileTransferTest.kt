package model

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LocalFileTransferTest {
    @Test
    fun `copies dropped unicode file into current local directory`() = runBlocking {
        val root = Files.createTempDirectory("afm-drop-").toFile()
        try {
            val sourceDir = root.resolve("source").apply { mkdirs() }
            val destinationDir = root.resolve("destination").apply { mkdirs() }
            val source = sourceDir.resolve("远程 文件.txt").apply { writeText("内容") }

            copyDroppedFile(source, destinationDir.resolve(source.name)) { error("Unexpected conflict") }

            assertEquals("内容", destinationDir.resolve(source.name).readText())
            assertTrue(source.exists())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `copies dropped directory recursively`() = runBlocking {
        val root = Files.createTempDirectory("afm-drop-dir-").toFile()
        try {
            val source = root.resolve("source/目录").apply { mkdirs() }
            source.resolve("子文件.txt").writeText("nested")
            val destination = root.resolve("destination").apply { mkdirs() }

            copyDroppedFile(source, destination.resolve(source.name)) { error("Unexpected conflict") }

            assertEquals("nested", destination.resolve("目录/子文件.txt").readText())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `skip and keep both preserve the destination and numbered siblings`() = runBlocking {
        val root = Files.createTempDirectory("afm-conflict-").toFile()
        try {
            val source = root.resolve("source.txt").apply { writeText("copied") }
            val target = root.resolve("照片.txt").apply { writeText("original") }
            val sibling = root.resolve("照片 (2).txt").apply { writeText("second") }

            assertNull(copyDroppedFile(source, target) { TransferConflictAction.SKIP })
            val copied = copyDroppedFile(source, target) { TransferConflictAction.KEEP_BOTH }

            assertEquals("照片 (3).txt", copied?.name)
            assertEquals("copied", copied?.readText())
            assertEquals("original", target.readText())
            assertEquals("second", sibling.readText())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `cancelled replacement preserves original and removes staging directory`() = runBlocking {
        val root = Files.createTempDirectory("afm-cancel-").toFile()
        try {
            val target = root.resolve("file.bin").apply { writeText("original") }

            assertFailsWith<CancellationException> {
                stageLocalTransfer(target, false, { TransferConflictAction.REPLACE }) {
                    it.writeText("partial")
                    throw CancellationException()
                }
            }

            assertEquals("original", target.readText())
            assertEquals(listOf(target.name), root.list()?.toList())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `replacing a directory publishes the source tree as a whole`() = runBlocking {
        val root = Files.createTempDirectory("afm-folder-replace-").toFile()
        try {
            val source = root.resolve("source").apply { mkdir() }
            source.resolve("new.txt").writeText("new")
            source.resolve("empty").mkdir()
            val target = root.resolve("target").apply { mkdir() }
            target.resolve("old.txt").writeText("old")

            assertEquals(target, copyDroppedFile(source, target) { TransferConflictAction.REPLACE })

            assertTrue(target.resolve("empty").isDirectory)
            assertEquals("new", target.resolve("new.txt").readText())
            assertFalse(target.resolve("old.txt").exists())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `a destination created during staging is treated as a conflict`() = runBlocking {
        val root = Files.createTempDirectory("afm-late-conflict-").toFile()
        try {
            val target = root.resolve("name.txt")
            val copied = stageLocalTransfer(target, false, { TransferConflictAction.KEEP_BOTH }) {
                target.writeText("other writer")
                it.writeText("staged")
            }

            assertEquals("other writer", target.readText())
            assertEquals("name (2).txt", copied?.name)
            assertEquals("staged", copied?.readText())
        } finally {
            root.deleteRecursively()
        }
    }
}
