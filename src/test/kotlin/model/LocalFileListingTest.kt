package model

import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals

class LocalFileListingTest {
    @Test
    fun `listLocalDirectoryItems filters hidden files, matches query, and sorts`() {
        val dir = createTempDirectory("afm-local-list").toFile()
        try {
            File(dir, ".hidden.txt").writeText("secret")
            File(dir, "alpha.txt").writeText("a")
            File(dir, "beta.txt").writeText("bbbb")
            File(dir, "zeta").mkdirs()

            val withoutHidden = listLocalDirectoryItems(dir, showHiddenFiles = false, sortType = SortType.TYPE_ASC)
            assertEquals(listOf("zeta", "alpha.txt", "beta.txt"), withoutHidden.map { it.name })

            val withHidden = listLocalDirectoryItems(dir, showHiddenFiles = true, sortType = SortType.NAME_ASC)
            assertEquals(listOf(".hidden.txt", "alpha.txt", "beta.txt", "zeta"), withHidden.map { it.name })

            val filtered = listLocalDirectoryItems(dir, showHiddenFiles = true, sortType = SortType.NAME_ASC, query = "beta")
            assertEquals(listOf("beta.txt"), filtered.map { it.name })
        } finally {
            dir.deleteRecursively()
        }
    }
}
