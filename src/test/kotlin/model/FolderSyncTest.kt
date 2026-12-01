package model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FolderSyncTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `two way planner detects missing uploads, downloads, newer winner, and unchanged files`() {
        val local = listOf(
            SyncFileEntry("only_local.txt", 10L, 1000L),
            SyncFileEntry("same.txt", 20L, 1000L),
            SyncFileEntry("newer_local.txt", 30L, 2000L),
            SyncFileEntry("newer_remote.txt", 40L, 1000L)
        )
        val remote = listOf(
            SyncFileEntry("only_remote.txt", 15L, 1000L),
            SyncFileEntry("same.txt", 20L, 1001L), // within 2s tolerance
            SyncFileEntry("newer_local.txt", 25L, 1500L),
            SyncFileEntry("newer_remote.txt", 45L, 2500L)
        )

        val diff = FolderSyncPlanner.computePlan(local, remote, FolderSyncMode.TWO_WAY)
            .associateBy { it.relativePath }

        assertEquals(FolderSyncAction.UPLOAD, diff.getValue("only_local.txt").action)
        assertEquals(FolderSyncAction.DOWNLOAD, diff.getValue("only_remote.txt").action)
        assertEquals(FolderSyncAction.SAME, diff.getValue("same.txt").action)
        assertEquals(FolderSyncAction.UPLOAD, diff.getValue("newer_local.txt").action)
        assertEquals(FolderSyncAction.DOWNLOAD, diff.getValue("newer_remote.txt").action)
    }

    @Test
    fun `one way upload and download modes suppress opposite direction`() {
        val local = listOf(
            SyncFileEntry("local.txt", 10L, 1000L),
            SyncFileEntry("diff.txt", 10L, 1000L)
        )
        val remote = listOf(
            SyncFileEntry("remote.txt", 10L, 1000L),
            SyncFileEntry("diff.txt", 12L, 2000L)
        )

        val uploadOnly = FolderSyncPlanner.computePlan(local, remote, FolderSyncMode.UPLOAD_ONLY)
        assertTrue(uploadOnly.none { it.action == FolderSyncAction.DOWNLOAD })
        assertEquals(FolderSyncAction.UPLOAD, uploadOnly.single { it.relativePath == "diff.txt" }.action)

        val downloadOnly = FolderSyncPlanner.computePlan(local, remote, FolderSyncMode.DOWNLOAD_ONLY)
        assertTrue(downloadOnly.none { it.action == FolderSyncAction.UPLOAD })
        assertEquals(FolderSyncAction.DOWNLOAD, downloadOnly.single { it.relativePath == "diff.txt" }.action)
    }

    @Test
    fun `scanLocalFiles respects includeHidden flag and relative paths`() {
        val root = tempFolder.newFolder("sync-local")
        File(root, ".hidden").writeText("h")
        File(root, "top.txt").writeText("abc")
        File(root, "sub/inner.txt").apply {
            parentFile.mkdirs()
            writeText("12345")
        }

        val visibleOnly = FolderSyncPlanner.scanLocalFiles(root, includeHidden = false)
        assertEquals(listOf("sub/inner.txt", "top.txt"), visibleOnly.map { it.relativePath })

        val all = FolderSyncPlanner.scanLocalFiles(root, includeHidden = true)
        assertEquals(listOf(".hidden", "sub/inner.txt", "top.txt"), all.map { it.relativePath })
    }
}
