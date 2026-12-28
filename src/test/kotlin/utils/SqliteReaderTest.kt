package utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

class SqliteReaderTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `parses column names from CREATE TABLE SQL including quoted and constraint clauses`() {
        val sql = """
            CREATE TABLE "users" (
                "id" INTEGER PRIMARY KEY,
                `display_name` TEXT NOT NULL,
                score REAL DEFAULT 0.0,
                meta BLOB,
                CONSTRAINT uq_name UNIQUE (`display_name`)
            )
        """.trimIndent()
        assertEquals(listOf("id", "display_name", "score", "meta"), SqliteReader.parseColumnsFromCreateSql(sql))
    }

    @Test
    fun `reads tables and typed B-tree rows from valid SQLite3 database file`() {
        val dbFile = tempFolder.newFile("sample.db")
        writeMinimalTwoPageSqliteDb(dbFile)

        val tables = SqliteReader.listTables(dbFile)
        assertEquals(1, tables.size)
        val table = tables.single()
        assertEquals("notes", table.name)
        assertEquals(listOf("id", "title", "count", "rating"), table.columns)

        val page = SqliteReader.readTablePage(dbFile, table, offset = 0, limit = 50)
        assertEquals(listOf("rowid", "id", "title", "count", "rating"), page.columns)
        assertEquals(2, page.totalRows)
        assertEquals(listOf("1", "1", "你好 SQLite", "42", "3.5"), page.rows[0])
        assertEquals(listOf("2", "2", "Second", "0", "NULL"), page.rows[1])

        val filtered = SqliteReader.readTablePage(dbFile, table, filterQuery = "你好")
        assertEquals(1, filtered.totalRows)

        val csvOut = File(tempFolder.root, "notes.csv")
        SqliteReader.exportTableCsv(dbFile, table, csvOut)
        val csvLines = csvOut.readLines(StandardCharsets.UTF_8)
        assertEquals("rowid,id,title,count,rating", csvLines[0])
        assertEquals("1,1,你好 SQLite,42,3.5", csvLines[1])
    }

    @Test
    fun `reads WITHOUT ROWID table on 0x0A index leaf page`() {
        val dbFile = tempFolder.newFile("without_rowid.db")
        val pageSize = 4096
        val image = ByteArray(pageSize * 2)
        "SQLite format 3\u0000".toByteArray(StandardCharsets.US_ASCII).copyInto(image, 0)
        putUShort(image, 16, pageSize)
        image[18] = 1; image[19] = 1
        putInt(image, 28, 2)
        putInt(image, 56, 1)

        val schemaPayload = encodeRecord(
            listOf("table", "kv", "kv", 2L, "CREATE TABLE kv(k TEXT PRIMARY KEY, v TEXT) WITHOUT ROWID")
        )
        writeLeafPage(image, 0, 100, pageSize, listOf(1L to schemaPayload))

        // Page 2: 0x0A index leaf (no rowid column, cell is payloadSize varint + payload)
        val hdr = pageSize
        image[hdr] = 0x0A
        putUShort(image, hdr + 3, 1)
        val cellPayload = encodeRecord(listOf("alpha,1", "beta"))
        val sizeVarint = encodeVarint(cellPayload.size.toLong())
        val cellStart = pageSize - (sizeVarint.size + cellPayload.size)
        sizeVarint.copyInto(image, pageSize + cellStart)
        cellPayload.copyInto(image, pageSize + cellStart + sizeVarint.size)
        putUShort(image, hdr + 5, cellStart)
        putUShort(image, hdr + 8, cellStart)
        dbFile.writeBytes(image)

        val tables = SqliteReader.listTables(dbFile)
        val kv = tables.single { it.name == "kv" }
        val page = SqliteReader.readTablePage(dbFile, kv)
        assertEquals(listOf("k", "v"), page.columns)
        assertEquals(listOf(listOf("alpha,1", "beta")), page.rows)

        val csv = File(tempFolder.root, "kv.csv")
        SqliteReader.exportTableCsv(dbFile, kv, csv)
        assertEquals(listOf("k,v", "\"alpha,1\",beta"), csv.readLines(StandardCharsets.UTF_8))
    }

    @Test
    fun `handles cyclic interior B-tree pointers and truncated pages without hanging or crashing`() {
        val dbFile = tempFolder.newFile("cyclic_truncated.db")
        val pageSize = 4096
        val image = ByteArray(pageSize * 2)
        "SQLite format 3\u0000".toByteArray(StandardCharsets.US_ASCII).copyInto(image, 0)
        putUShort(image, 16, pageSize)
        image[18] = 1; image[19] = 1
        putInt(image, 28, 3) // claims 3 pages, but file only has 2 pages (truncated page 3)
        putInt(image, 56, 1)

        val schemaPayload = encodeRecord(
            listOf("table", "broken", "broken", 2L, "CREATE TABLE broken(id INTEGER)")
        )
        writeLeafPage(image, 0, 100, pageSize, listOf(1L to schemaPayload))

        // Page 2: 0x05 interior table B-tree page pointing leftChild=2 (self-cycle!) and rightMost=99 (truncated/out-of-bounds!)
        val hdr = pageSize
        image[hdr] = 0x05
        putUShort(image, hdr + 3, 1) // 1 cell
        putInt(image, hdr + 8, 99)   // out-of-bounds rightmost child
        val cellStart = pageSize - 8
        putInt(image, pageSize + cellStart, 2) // self-cycle back to page 2!
        image[pageSize + cellStart + 4] = 1    // key varint
        putUShort(image, hdr + 5, cellStart)
        putUShort(image, hdr + 12, cellStart)
        dbFile.writeBytes(image)

        val tables = SqliteReader.listTables(dbFile)
        assertEquals(1, tables.size)
        val page = SqliteReader.readTablePage(dbFile, tables.single())
        assertEquals(0, page.totalRows)
        assertTrue(page.rows.isEmpty())
    }

    private fun writeMinimalTwoPageSqliteDb(target: File) {
        val pageSize = 4096
        val image = ByteArray(pageSize * 2)

        // File header on page 1 (bytes 0..99)
        "SQLite format 3\u0000".toByteArray(StandardCharsets.US_ASCII).copyInto(image, 0)
        putUShort(image, 16, pageSize)
        image[18] = 1
        image[19] = 1
        putInt(image, 28, 2) // database size in pages
        putInt(image, 56, 1) // UTF-8 encoding

        // Page 1 B-tree leaf header at offset 100 -> single cell in sqlite_schema for table `notes` at rootpage=2
        val schemaPayload = encodeRecord(
            listOf("table", "notes", "notes", 2L, "CREATE TABLE notes(id INTEGER, title TEXT, count INTEGER, rating REAL)")
        )
        writeLeafPage(
            page = image,
            pageOffset = 0,
            btreeHeaderOffset = 100,
            pageSize = pageSize,
            cells = listOf(1L to schemaPayload)
        )

        // Page 2 B-tree leaf header at offset pageSize -> 2 rows in `notes`
        val row1 = encodeRecord(listOf(1L, "你好 SQLite", 42L, 3.5))
        val row2 = encodeRecord(listOf(2L, "Second", 0L, null))
        writeLeafPage(
            page = image,
            pageOffset = pageSize,
            btreeHeaderOffset = 0,
            pageSize = pageSize,
            cells = listOf(1L to row1, 2L to row2)
        )

        target.writeBytes(image)
        assertTrue(SqliteReader.isSqliteFile(target.name))
    }

    private fun writeLeafPage(
        page: ByteArray,
        pageOffset: Int,
        btreeHeaderOffset: Int,
        pageSize: Int,
        cells: List<Pair<Long, ByteArray>>
    ) {
        val hdr = pageOffset + btreeHeaderOffset
        page[hdr] = 0x0D // table leaf page
        putUShort(page, hdr + 3, cells.size)

        var contentCursor = pageSize
        val pointerArrayStart = hdr + 8
        cells.forEachIndexed { index, (rowId, payload) ->
            val encodedPayloadSize = encodeVarint(payload.size.toLong())
            val encodedRowId = encodeVarint(rowId)
            val totalCellLen = encodedPayloadSize.size + encodedRowId.size + payload.size
            contentCursor -= totalCellLen
            var writeAt = pageOffset + contentCursor
            encodedPayloadSize.copyInto(page, writeAt); writeAt += encodedPayloadSize.size
            encodedRowId.copyInto(page, writeAt); writeAt += encodedRowId.size
            payload.copyInto(page, writeAt)
            putUShort(page, pointerArrayStart + index * 2, contentCursor)
        }
        putUShort(page, hdr + 5, contentCursor)
    }

    private fun encodeRecord(values: List<Any?>): ByteArray {
        val headerBody = ByteArrayOutputStream()
        val dataBody = ByteArrayOutputStream()
        for (value in values) {
            when (value) {
                null -> headerBody.write(encodeVarint(0L))
                is Long -> when (value) {
                    0L -> headerBody.write(encodeVarint(8L))
                    1L -> headerBody.write(encodeVarint(9L))
                    else -> {
                        headerBody.write(encodeVarint(1L))
                        dataBody.write(value.toInt() and 0xFF)
                    }
                }
                is Double -> {
                    headerBody.write(encodeVarint(7L))
                    dataBody.write(ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN).putDouble(value).array())
                }
                is String -> {
                    val bytes = value.toByteArray(StandardCharsets.UTF_8)
                    headerBody.write(encodeVarint(bytes.size.toLong() * 2L + 13L))
                    dataBody.write(bytes)
                }
            }
        }
        val rawHeader = headerBody.toByteArray()
        val headerLenByteCount = encodeVarint((rawHeader.size + 1).toLong())
        val totalHeaderSize = headerLenByteCount.size + rawHeader.size
        val out = ByteArrayOutputStream()
        out.write(encodeVarint(totalHeaderSize.toLong()))
        out.write(rawHeader)
        out.write(dataBody.toByteArray())
        return out.toByteArray()
    }

    private fun encodeVarint(v: Long): ByteArray {
        var value = v
        val parts = ArrayList<Int>(9)
        do {
            parts.add((value and 0x7F).toInt())
            value = value ushr 7
        } while (value != 0L)
        parts.reverse()
        for (i in 0 until parts.lastIndex) {
            parts[i] = parts[i] or 0x80
        }
        return ByteArray(parts.size) { parts[it].toByte() }
    }

    private fun putUShort(buf: ByteArray, pos: Int, value: Int) {
        buf[pos] = ((value ushr 8) and 0xFF).toByte()
        buf[pos + 1] = (value and 0xFF).toByte()
    }

    private fun putInt(buf: ByteArray, pos: Int, value: Int) {
        ByteBuffer.wrap(buf, pos, 4).order(ByteOrder.BIG_ENDIAN).putInt(value)
    }
}
