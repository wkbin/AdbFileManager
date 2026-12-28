package utils

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

/**
 * Pure-Kotlin read-only SQLite3 file format reader.
 * Supports reading schema tables and paginated B-tree table rows (including overflow pages)
 * without requiring native SQLite JNI libraries.
 */
object SqliteReader {
    private const val HEADER_MAGIC = "SQLite format 3\u0000"
    private val SQLITE_EXTENSIONS = setOf("db", "sqlite", "sqlite3")

    data class TableSchema(
        val name: String,
        val rootPage: Int,
        val sql: String,
        val columns: List<String>
    )

    data class TablePageData(
        val columns: List<String>,
        val rows: List<List<String>>,
        val totalRows: Int
    )

    fun isSqliteFile(fileName: String): Boolean =
        fileName.substringAfterLast('.', "").lowercase() in SQLITE_EXTENSIONS

    fun listTables(dbFile: File): List<TableSchema> {
        require(dbFile.isFile) { "Database file not found: ${dbFile.absolutePath}" }
        return RandomAccessFile(dbFile, "r").use { raf ->
            val ctx = parseHeader(raf)
            val schemaRows = readTableBTreeRows(raf, ctx, rootPage = 1)
            schemaRows.mapNotNull { record ->
                val type = record.values.getOrNull(0)?.toString() ?: return@mapNotNull null
                val name = record.values.getOrNull(1)?.toString() ?: return@mapNotNull null
                val rootPage = (record.values.getOrNull(3) as? Number)?.toInt() ?: return@mapNotNull null
                val sql = record.values.getOrNull(4)?.toString().orEmpty()
                if (type != "table" || name.startsWith("sqlite_") || rootPage <= 0) {
                    null
                } else {
                    TableSchema(
                        name = name,
                        rootPage = rootPage,
                        sql = sql,
                        columns = parseColumnsFromCreateSql(sql)
                    )
                }
            }
        }
    }

    fun readTablePage(
        dbFile: File,
        table: TableSchema,
        offset: Int = 0,
        limit: Int = 100,
        filterQuery: String = ""
    ): TablePageData {
        require(offset >= 0 && limit > 0)
        return RandomAccessFile(dbFile, "r").use { raf ->
            val ctx = parseHeader(raf)
            val allRows = readTableBTreeRows(raf, ctx, table.rootPage)
            val includeRowId = !table.sql.contains("WITHOUT ROWID", ignoreCase = true) &&
                allRows.any { it.rowId != null }
            val maxCols = maxOf(
                table.columns.size,
                allRows.maxOfOrNull { it.values.size } ?: 0
            )
            val colHeaders = (0 until maxCols).map { idx ->
                table.columns.getOrElse(idx) { "col_${idx + 1}" }
            }
            val headers = if (includeRowId) listOf("rowid") + colHeaders else colHeaders
            val query = filterQuery.trim()
            fun formatRow(row: RowRecord): List<String> {
                val padded = (0 until maxCols).map { idx -> formatCellValue(row.values.getOrNull(idx)) }
                return if (includeRowId) listOf((row.rowId ?: "").toString()) + padded else padded
            }
            if (query.isEmpty()) {
                val start = offset.coerceAtMost(allRows.size)
                val end = (start.toLong() + limit.toLong()).coerceAtMost(allRows.size.toLong()).toInt()
                TablePageData(
                    columns = headers,
                    rows = allRows.subList(start, end).map(::formatRow),
                    totalRows = allRows.size
                )
            } else {
                val formattedMatching = allRows.mapNotNull { row ->
                    val fullRow = formatRow(row)
                    if (fullRow.any { it.contains(query, ignoreCase = true) }) fullRow else null
                }
                TablePageData(
                    columns = headers,
                    rows = formattedMatching.drop(offset).take(limit),
                    totalRows = formattedMatching.size
                )
            }
        }
    }

    fun exportTableCsv(
        dbFile: File,
        table: TableSchema,
        outputFile: File,
        filterQuery: String = ""
    ): File {
        val data = readTablePage(dbFile, table, offset = 0, limit = Int.MAX_VALUE, filterQuery = filterQuery)
        outputFile.parentFile?.mkdirs()
        outputFile.bufferedWriter(StandardCharsets.UTF_8).use { writer ->
            writer.appendLine(data.columns.joinToString(",") { escapeCsvCell(it) })
            for (row in data.rows) {
                writer.appendLine(row.joinToString(",") { escapeCsvCell(it) })
            }
        }
        return outputFile
    }

    private fun escapeCsvCell(value: String): String {
        val needsQuotes = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        return if (needsQuotes) "\"${value.replace("\"", "\"\"")}\"" else value
    }

    internal fun parseColumnsFromCreateSql(sql: String): List<String> {
        val openIdx = sql.indexOf('(')
        val closeIdx = sql.lastIndexOf(')')
        if (openIdx < 0 || closeIdx <= openIdx) return emptyList()
        val body = sql.substring(openIdx + 1, closeIdx)
        val defs = splitTopLevelComma(body)
        val result = mutableListOf<String>()
        for (raw in defs) {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) continue
            val upper = trimmed.uppercase()
            if (upper.startsWith("PRIMARY KEY") ||
                upper.startsWith("UNIQUE") ||
                upper.startsWith("CHECK") ||
                upper.startsWith("FOREIGN KEY") ||
                upper.startsWith("CONSTRAINT")
            ) {
                continue
            }
            val colName = extractLeadingIdentifier(trimmed)
            if (colName.isNotEmpty()) result += colName
        }
        return result
    }

    private fun splitTopLevelComma(body: String): List<String> {
        val parts = mutableListOf<String>()
        val current = StringBuilder()
        var depth = 0
        var inSingle = false
        var inDouble = false
        var inBacktick = false
        for (ch in body) {
            when (ch) {
                '\'' -> if (!inDouble && !inBacktick) inSingle = !inSingle
                '"' -> if (!inSingle && !inBacktick) inDouble = !inDouble
                '`' -> if (!inSingle && !inDouble) inBacktick = !inBacktick
                '(' -> if (!inSingle && !inDouble && !inBacktick) depth++
                ')' -> if (!inSingle && !inDouble && !inBacktick && depth > 0) depth--
                ',' -> if (depth == 0 && !inSingle && !inDouble && !inBacktick) {
                    parts += current.toString()
                    current.setLength(0)
                    continue
                }
            }
            current.append(ch)
        }
        if (current.isNotEmpty()) parts += current.toString()
        return parts
    }

    private fun extractLeadingIdentifier(definition: String): String {
        val first = definition.firstOrNull() ?: return ""
        return when (first) {
            '"', '`', '\'' -> {
                val end = definition.indexOf(first, startIndex = 1)
                if (end > 1) definition.substring(1, end) else ""
            }
            '[' -> {
                val end = definition.indexOf(']', startIndex = 1)
                if (end > 1) definition.substring(1, end) else ""
            }
            else -> definition.takeWhile { !it.isWhitespace() && it != ',' && it != '(' }
        }
    }

    private data class DbContext(
        val pageSize: Int,
        val usablePageSize: Int,
        val charset: Charset
    )

    private data class RowRecord(
        val rowId: Long?,
        val values: List<Any?>
    )

    private fun parseHeader(raf: RandomAccessFile): DbContext {
        require(raf.length() >= 100L) { "File is too small to be a SQLite3 database" }
        val header = ByteArray(100)
        raf.seek(0L)
        raf.readFully(header)
        val magic = String(header, 0, 16, StandardCharsets.US_ASCII)
        require(magic == HEADER_MAGIC) { "Invalid SQLite3 header" }

        val rawPageSize = ((header[16].toInt() and 0xFF) shl 8) or (header[17].toInt() and 0xFF)
        val pageSize = if (rawPageSize == 1) 65536 else rawPageSize
        require(pageSize in 512..65536) { "Unsupported SQLite page size: $pageSize" }
        val reserved = header[20].toInt() and 0xFF
        val usableSize = pageSize - reserved
        val encodingCode = ByteBuffer.wrap(header, 56, 4).order(ByteOrder.BIG_ENDIAN).int
        val charset = when (encodingCode) {
            2 -> StandardCharsets.UTF_16LE
            3 -> StandardCharsets.UTF_16BE
            else -> StandardCharsets.UTF_8
        }
        return DbContext(pageSize = pageSize, usablePageSize = usableSize, charset = charset)
    }

    private const val MAX_CELL_PAYLOAD_BYTES = 32 * 1024 * 1024

    private fun readPageOrNull(raf: RandomAccessFile, ctx: DbContext, pageNumber: Int): ByteArray? {
        if (pageNumber <= 0) return null
        val offset = (pageNumber.toLong() - 1L) * ctx.pageSize
        if (offset < 0L || offset + ctx.pageSize > raf.length()) return null
        val page = ByteArray(ctx.pageSize)
        raf.seek(offset)
        raf.readFully(page)
        return page
    }

    private fun readTableBTreeRows(raf: RandomAccessFile, ctx: DbContext, rootPage: Int): List<RowRecord> {
        val rows = mutableListOf<RowRecord>()
        val visitedPages = HashSet<Int>()
        fun visitPage(pageNumber: Int) {
            if (pageNumber <= 0 || !visitedPages.add(pageNumber)) return
            val page = readPageOrNull(raf, ctx, pageNumber) ?: return
            val headerOffset = if (pageNumber == 1) 100 else 0
            if (headerOffset + 8 > page.size) return
            val pageType = page[headerOffset].toInt() and 0xFF
            val cellCount = readUShort(page, headerOffset + 3)

            when (pageType) {
                0x05 -> {
                    if (headerOffset + 12 > page.size) return
                    val pointerArrayOffset = headerOffset + 12
                    val rightMostChild = readInt(page, headerOffset + 8)
                    for (i in 0 until cellCount) {
                        val ptrPos = pointerArrayOffset + i * 2
                        if (ptrPos + 2 > page.size) break
                        val cellOffset = readUShort(page, ptrPos)
                        if (cellOffset + 4 > page.size) continue
                        val leftChild = readInt(page, cellOffset)
                        visitPage(leftChild)
                    }
                    visitPage(rightMostChild)
                }
                0x0D -> {
                    val pointerArrayOffset = headerOffset + 8
                    for (i in 0 until cellCount) {
                        val ptrPos = pointerArrayOffset + i * 2
                        if (ptrPos + 2 > page.size) break
                        val cellOffset = readUShort(page, ptrPos)
                        if (cellOffset >= page.size) continue
                        var pos = cellOffset
                        val (payloadSize, pLen) = readVarint(page, pos)
                        pos += pLen
                        val (rowId, rLen) = readVarint(page, pos)
                        pos += rLen
                        val safeSize = payloadSize.coerceIn(0L, MAX_CELL_PAYLOAD_BYTES.toLong()).toInt()
                        val payload = readPayloadWithOverflow(raf, ctx, page, pos, safeSize, isTableBTree = true)
                        rows += RowRecord(rowId = rowId, values = decodeRecord(payload, ctx.charset))
                    }
                }
                0x02 -> {
                    if (headerOffset + 12 > page.size) return
                    val pointerArrayOffset = headerOffset + 12
                    val rightMostChild = readInt(page, headerOffset + 8)
                    for (i in 0 until cellCount) {
                        val ptrPos = pointerArrayOffset + i * 2
                        if (ptrPos + 2 > page.size) break
                        val cellOffset = readUShort(page, ptrPos)
                        if (cellOffset + 4 >= page.size) continue
                        val leftChild = readInt(page, cellOffset)
                        visitPage(leftChild)
                        val (payloadSize, pLen) = readVarint(page, cellOffset + 4)
                        val safeSize = payloadSize.coerceIn(0L, MAX_CELL_PAYLOAD_BYTES.toLong()).toInt()
                        val payload = readPayloadWithOverflow(raf, ctx, page, cellOffset + 4 + pLen, safeSize, isTableBTree = false)
                        rows += RowRecord(rowId = null, values = decodeRecord(payload, ctx.charset))
                    }
                    visitPage(rightMostChild)
                }
                0x0A -> {
                    val pointerArrayOffset = headerOffset + 8
                    for (i in 0 until cellCount) {
                        val ptrPos = pointerArrayOffset + i * 2
                        if (ptrPos + 2 > page.size) break
                        val cellOffset = readUShort(page, ptrPos)
                        if (cellOffset >= page.size) continue
                        val (payloadSize, pLen) = readVarint(page, cellOffset)
                        val safeSize = payloadSize.coerceIn(0L, MAX_CELL_PAYLOAD_BYTES.toLong()).toInt()
                        val payload = readPayloadWithOverflow(raf, ctx, page, cellOffset + pLen, safeSize, isTableBTree = false)
                        rows += RowRecord(rowId = null, values = decodeRecord(payload, ctx.charset))
                    }
                }
            }
        }
        visitPage(rootPage)
        return rows
    }

    private fun readPayloadWithOverflow(
        raf: RandomAccessFile,
        ctx: DbContext,
        page: ByteArray,
        payloadOffset: Int,
        payloadSize: Int,
        isTableBTree: Boolean
    ): ByteArray {
        if (payloadSize <= 0 || payloadOffset >= page.size) return ByteArray(0)
        val u = ctx.usablePageSize
        if (u <= 35) return ByteArray(0)
        val x = if (isTableBTree) u - 35 else ((u - 12) * 64 / 255) - 23
        if (payloadSize <= x) {
            val end = minOf(payloadOffset + payloadSize, page.size)
            return page.copyOfRange(payloadOffset, end)
        }
        val m = ((u - 12) * 32 / 255) - 23
        val k = m + ((payloadSize - m) % (u - 4))
        val localSize = (if (k <= x) k else m).coerceIn(0, (page.size - payloadOffset - 4).coerceAtLeast(0))
        val result = ByteArray(payloadSize)
        page.copyInto(result, destinationOffset = 0, startIndex = payloadOffset, endIndex = payloadOffset + localSize)
        var written = localSize
        var overflowPage = if (payloadOffset + localSize + 4 <= page.size) readInt(page, payloadOffset + localSize) else 0
        val visitedOverflow = HashSet<Int>()
        while (overflowPage > 0 && written < payloadSize && visitedOverflow.add(overflowPage)) {
            val ovPage = readPageOrNull(raf, ctx, overflowPage) ?: break
            val nextPage = readInt(ovPage, 0)
            val chunk = minOf(u - 4, payloadSize - written, ovPage.size - 4)
            if (chunk <= 0) break
            ovPage.copyInto(result, destinationOffset = written, startIndex = 4, endIndex = 4 + chunk)
            written += chunk
            overflowPage = nextPage
        }
        return result
    }

    private fun decodeRecord(payload: ByteArray, charset: Charset): List<Any?> {
        if (payload.isEmpty()) return emptyList()
        val (headerSizeLong, firstLen) = readVarint(payload, 0)
        val headerSize = headerSizeLong.toInt().coerceAtMost(payload.size)
        var headerPos = firstLen
        val serialTypes = mutableListOf<Long>()
        while (headerPos < headerSize) {
            val (st, len) = readVarint(payload, headerPos)
            serialTypes += st
            headerPos += len
        }
        var dataPos = headerSize
        val values = ArrayList<Any?>(serialTypes.size)
        for (st in serialTypes) {
            val (value, byteLen) = readSerialValue(payload, dataPos, st, charset)
            values += value
            dataPos += byteLen
        }
        return values
    }

    private fun readSerialValue(
        payload: ByteArray,
        pos: Int,
        serialType: Long,
        charset: Charset
    ): Pair<Any?, Int> {
        return when {
            serialType == 0L -> null to 0
            serialType == 1L -> readSignedLong(payload, pos, 1) to 1
            serialType == 2L -> readSignedLong(payload, pos, 2) to 2
            serialType == 3L -> readSignedLong(payload, pos, 3) to 3
            serialType == 4L -> readSignedLong(payload, pos, 4) to 4
            serialType == 5L -> readSignedLong(payload, pos, 6) to 6
            serialType == 6L -> readSignedLong(payload, pos, 8) to 8
            serialType == 7L -> {
                val bits = readSignedLong(payload, pos, 8)
                Double.fromBits(bits) to 8
            }
            serialType == 8L -> 0L to 0
            serialType == 9L -> 1L to 0
            serialType >= 12L && serialType % 2L == 0L -> {
                val size = ((serialType - 12L) / 2L).toInt().coerceAtMost(payload.size - pos)
                val blob = payload.copyOfRange(pos, pos + size)
                blob to size
            }
            serialType >= 13L && serialType % 2L == 1L -> {
                val size = ((serialType - 13L) / 2L).toInt().coerceAtMost(payload.size - pos)
                val text = String(payload, pos, size, charset)
                text to size
            }
            else -> null to 0
        }
    }

    private fun readSignedLong(bytes: ByteArray, pos: Int, len: Int): Long {
        if (pos + len > bytes.size) return 0L
        var value = if ((bytes[pos].toInt() and 0x80) != 0) -1L else 0L
        for (i in 0 until len) {
            value = (value shl 8) or (bytes[pos + i].toLong() and 0xFFL)
        }
        return value
    }

    private fun readVarint(bytes: ByteArray, start: Int): Pair<Long, Int> {
        var value = 0L
        for (i in 0 until 8) {
            if (start + i >= bytes.size) return value to i
            val b = bytes[start + i].toInt() and 0xFF
            value = (value shl 7) or (b and 0x7F).toLong()
            if ((b and 0x80) == 0) return value to (i + 1)
        }
        if (start + 8 >= bytes.size) return value to 8
        val ninth = bytes[start + 8].toInt() and 0xFF
        value = (value shl 8) or ninth.toLong()
        return value to 9
    }

    private fun readUShort(bytes: ByteArray, pos: Int): Int =
        ((bytes[pos].toInt() and 0xFF) shl 8) or (bytes[pos + 1].toInt() and 0xFF)

    private fun readInt(bytes: ByteArray, pos: Int): Int =
        ByteBuffer.wrap(bytes, pos, 4).order(ByteOrder.BIG_ENDIAN).int

    private fun formatCellValue(value: Any?): String = when (value) {
        null -> "NULL"
        is ByteArray -> "<BLOB ${value.size}B>"
        else -> value.toString()
    }
}
