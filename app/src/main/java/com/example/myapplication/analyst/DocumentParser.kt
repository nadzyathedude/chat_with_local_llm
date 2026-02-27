package com.example.myapplication.analyst

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.BufferedReader
import java.io.InputStreamReader
import javax.inject.Inject
import javax.inject.Singleton

data class ParsedDocument(
    val metadata: FileMetadata,
    val content: String,
    val chunks: List<String>
)

class DocumentParseException(message: String, cause: Throwable? = null) : Exception(message, cause)

@Singleton
class DocumentParser @Inject constructor(
    @ApplicationContext private val context: Context
) {
    companion object {
        private const val MAX_FILE_SIZE = 50L * 1024 * 1024 // 50 MB hard limit
        private const val PREVIEW_LINES = 20
        private const val CHUNK_TARGET_CHARS = 3000 // ~750 tokens per chunk

        fun chunkText(text: String, targetSize: Int = CHUNK_TARGET_CHARS): List<String> {
            if (text.length <= targetSize) {
                return listOf(text)
            }

            val chunks = mutableListOf<String>()
            val lines = text.lines()
            val current = StringBuilder()

            for (line in lines) {
                if (current.length + line.length + 1 > targetSize && current.isNotEmpty()) {
                    chunks.add(current.toString())
                    current.clear()
                }
                if (current.isNotEmpty()) current.appendLine()
                current.append(line)
            }
            if (current.isNotEmpty()) {
                chunks.add(current.toString())
            }

            return chunks
        }
    }

    suspend fun parse(uri: Uri, fileName: String): ParsedDocument = withContext(Dispatchers.IO) {
        val fileType = FileType.fromFileName(fileName)
        if (fileType == FileType.UNKNOWN) {
            throw DocumentParseException("Unsupported file format: ${fileName.substringAfterLast('.')}")
        }

        val fileSize = getFileSize(uri)
        if (fileSize > MAX_FILE_SIZE) {
            throw DocumentParseException("File too large (${fileSize / 1024 / 1024}MB). Maximum is ${MAX_FILE_SIZE / 1024 / 1024}MB.")
        }
        if (fileSize == 0L) {
            throw DocumentParseException("File is empty.")
        }

        when (fileType) {
            FileType.TXT -> parseTxt(uri, fileName, fileSize)
            FileType.JSON -> parseJson(uri, fileName, fileSize)
            FileType.CSV -> parseCsv(uri, fileName, fileSize)
            FileType.UNKNOWN -> throw DocumentParseException("Unsupported format")
        }
    }

    private fun getFileSize(uri: Uri): Long {
        return context.contentResolver.openAssetFileDescriptor(uri, "r")?.use {
            it.length.let { len -> if (len == -1L) 0L else len }
        } ?: 0L
    }

    private fun parseTxt(uri: Uri, fileName: String, fileSize: Long): ParsedDocument {
        val lines = mutableListOf<String>()
        openReader(uri).use { reader ->
            var line: String?
            while (reader.readLine().also { line = it } != null) {
                lines.add(line!!)
            }
        }

        val content = lines.joinToString("\n")
        val preview = lines.take(PREVIEW_LINES).joinToString("\n")

        return ParsedDocument(
            metadata = FileMetadata(
                fileName = fileName,
                fileSize = fileSize,
                fileType = FileType.TXT,
                rowCount = lines.size,
                preview = preview
            ),
            content = content,
            chunks = chunkText(content)
        )
    }

    private fun parseJson(uri: Uri, fileName: String, fileSize: Long): ParsedDocument {
        val rawText = openReader(uri).use { it.readText() }

        val formatted = try {
            val token = JSONTokener(rawText).nextValue()
            when (token) {
                is JSONObject -> formatJsonObject(token)
                is JSONArray -> formatJsonArray(token)
                else -> rawText
            }
        } catch (e: Exception) {
            throw DocumentParseException("Invalid JSON: ${e.message}", e)
        }

        val preview = formatted.take(PREVIEW_LINES * 80)

        return ParsedDocument(
            metadata = FileMetadata(
                fileName = fileName,
                fileSize = fileSize,
                fileType = FileType.JSON,
                preview = preview
            ),
            content = formatted,
            chunks = chunkText(formatted)
        )
    }

    private fun formatJsonObject(obj: JSONObject, indent: Int = 0): String {
        val sb = StringBuilder()
        val pad = "  ".repeat(indent)
        sb.appendLine("$pad{")
        val keys = obj.keys().asSequence().toList()
        for ((i, key) in keys.withIndex()) {
            val value = obj.get(key)
            val comma = if (i < keys.size - 1) "," else ""
            when (value) {
                is JSONObject -> {
                    sb.appendLine("$pad  \"$key\":")
                    sb.append(formatJsonObject(value, indent + 1))
                    sb.appendLine(comma)
                }
                is JSONArray -> {
                    sb.appendLine("$pad  \"$key\":")
                    sb.append(formatJsonArray(value, indent + 1))
                    sb.appendLine(comma)
                }
                is String -> sb.appendLine("$pad  \"$key\": \"$value\"$comma")
                else -> sb.appendLine("$pad  \"$key\": $value$comma")
            }
        }
        sb.append("$pad}")
        return sb.toString()
    }

    private fun formatJsonArray(arr: JSONArray, indent: Int = 0): String {
        val sb = StringBuilder()
        val pad = "  ".repeat(indent)
        if (arr.length() == 0) {
            sb.append("$pad[]")
            return sb.toString()
        }

        if (arr.length() > 0 && arr.optJSONObject(0) != null) {
            sb.appendLine("${pad}Array with ${arr.length()} items:")
            val limit = minOf(arr.length(), 50)
            for (i in 0 until limit) {
                val item = arr.getJSONObject(i)
                sb.appendLine("$pad  Item $i:")
                for (key in item.keys()) {
                    val value = item.get(key)
                    if (value is JSONObject || value is JSONArray) {
                        sb.appendLine("$pad    $key: ${value.toString().take(200)}")
                    } else {
                        sb.appendLine("$pad    $key: $value")
                    }
                }
            }
            if (arr.length() > limit) {
                sb.appendLine("$pad  ... and ${arr.length() - limit} more items")
            }
        } else {
            sb.appendLine("$pad[")
            val limit = minOf(arr.length(), 100)
            for (i in 0 until limit) {
                val comma = if (i < limit - 1) "," else ""
                sb.appendLine("$pad  ${arr.get(i)}$comma")
            }
            if (arr.length() > limit) {
                sb.appendLine("$pad  ... (${arr.length() - limit} more)")
            }
            sb.append("$pad]")
        }
        return sb.toString()
    }

    fun parseCsvContent(text: String): CsvData {
        val lines = text.lines().filter { it.isNotBlank() }
        if (lines.isEmpty()) return CsvData(emptyList(), emptyList())

        val delimiter = detectDelimiter(lines.first())
        val headers = parseCsvLine(lines.first(), delimiter)
        val rows = lines.drop(1).map { parseCsvLine(it, delimiter) }

        return CsvData(headers, rows)
    }

    private fun parseCsv(uri: Uri, fileName: String, fileSize: Long): ParsedDocument {
        val lines = mutableListOf<String>()
        openReader(uri).use { reader ->
            var line: String?
            while (reader.readLine().also { line = it } != null) {
                if (line!!.isNotBlank()) {
                    lines.add(line!!)
                }
            }
        }

        if (lines.isEmpty()) {
            throw DocumentParseException("CSV file is empty.")
        }

        val delimiter = detectDelimiter(lines.first())
        val headers = parseCsvLine(lines.first(), delimiter)
        val dataLines = lines.drop(1)

        val sb = StringBuilder()
        sb.appendLine("CSV File: $fileName")
        sb.appendLine("Columns (${headers.size}): ${headers.joinToString(", ")}")
        sb.appendLine("Rows: ${dataLines.size}")
        sb.appendLine()

        sb.appendLine(headers.joinToString(" | "))
        sb.appendLine("-".repeat(headers.joinToString(" | ").length))

        for (line in dataLines) {
            val values = parseCsvLine(line, delimiter)
            sb.appendLine(values.joinToString(" | "))
        }

        val content = sb.toString()
        val preview = lines.take(PREVIEW_LINES).joinToString("\n")

        return ParsedDocument(
            metadata = FileMetadata(
                fileName = fileName,
                fileSize = fileSize,
                fileType = FileType.CSV,
                rowCount = dataLines.size,
                columnCount = headers.size,
                columnNames = headers,
                preview = preview
            ),
            content = content,
            chunks = chunkText(content)
        )
    }

    private fun detectDelimiter(firstLine: String): Char {
        val commaCount = firstLine.count { it == ',' }
        val tabCount = firstLine.count { it == '\t' }
        val semiCount = firstLine.count { it == ';' }
        return when {
            tabCount > commaCount && tabCount >= semiCount -> '\t'
            semiCount > commaCount -> ';'
            else -> ','
        }
    }

    internal fun parseCsvLine(line: String, delimiter: Char = ','): List<String> {
        val fields = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0

        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' && !inQuotes -> inQuotes = true
                c == '"' && inQuotes -> {
                    if (i + 1 < line.length && line[i + 1] == '"') {
                        current.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                }
                c == delimiter && !inQuotes -> {
                    fields.add(current.toString().trim())
                    current.clear()
                }
                else -> current.append(c)
            }
            i++
        }
        fields.add(current.toString().trim())
        return fields
    }

    private fun openReader(uri: Uri): BufferedReader {
        val stream = context.contentResolver.openInputStream(uri)
            ?: throw DocumentParseException("Cannot open file")
        return BufferedReader(InputStreamReader(stream, Charsets.UTF_8))
    }
}

data class CsvData(
    val headers: List<String>,
    val rows: List<List<String>>
)
