package utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LocalTrashUtilsTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `prefers trash mover when trash move succeeds and removes target`() {
        val file = tempFolder.newFile("note.txt").apply { writeText("hello") }
        val outcome = LocalTrashUtils.deleteSafely(file) { target ->
            target.delete()
        }
        assertEquals(LocalDeleteOutcome.MOVED_TO_TRASH, outcome)
        assertFalse(file.exists())
    }

    @Test
    fun `falls back to recursive delete when trash mover is unavailable or returns false`() {
        val dir = tempFolder.newFolder("old-dir")
        File(dir, "nested.txt").writeText("data")
        val outcome = LocalTrashUtils.deleteSafely(dir) { false }
        assertEquals(LocalDeleteOutcome.PERMANENTLY_DELETED, outcome)
        assertFalse(dir.exists())
    }
}
