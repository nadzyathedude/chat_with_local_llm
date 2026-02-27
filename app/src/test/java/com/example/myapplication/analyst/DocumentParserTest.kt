package com.example.myapplication.analyst

import android.content.Context
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class DocumentParserTest {

    private lateinit var parser: DocumentParser

    @Before
    fun setup() {
        // Mock context — only needed for file I/O methods, not pure parsing
        val context: Context = mockk(relaxed = true)
        parser = DocumentParser(context)
    }

    @Test
    fun `parseCsvLine handles simple comma-separated values`() {
        val result = parser.parseCsvLine("name,age,city")
        assertEquals(listOf("name", "age", "city"), result)
    }

    @Test
    fun `parseCsvLine handles quoted fields with commas`() {
        val result = parser.parseCsvLine("\"Smith, John\",30,\"New York\"")
        assertEquals(listOf("Smith, John", "30", "New York"), result)
    }

    @Test
    fun `parseCsvLine handles escaped quotes`() {
        val result = parser.parseCsvLine("\"He said \"\"hello\"\"\",value")
        assertEquals(listOf("He said \"hello\"", "value"), result)
    }

    @Test
    fun `parseCsvLine handles empty fields`() {
        val result = parser.parseCsvLine("a,,c")
        assertEquals(3, result.size)
        assertEquals("", result[1])
    }

    @Test
    fun `parseCsvLine handles semicolon delimiter`() {
        val result = parser.parseCsvLine("name;age;city", ';')
        assertEquals(listOf("name", "age", "city"), result)
    }

    @Test
    fun `parseCsvLine handles tab delimiter`() {
        val result = parser.parseCsvLine("name\tage\tcity", '\t')
        assertEquals(listOf("name", "age", "city"), result)
    }

    @Test
    fun `parseCsvContent parses headers and rows`() {
        val csv = "name,age,city\nAlice,30,NYC\nBob,25,LA"
        val result = parser.parseCsvContent(csv)
        assertEquals(listOf("name", "age", "city"), result.headers)
        assertEquals(2, result.rows.size)
        assertEquals("Alice", result.rows[0][0])
        assertEquals("25", result.rows[1][1])
    }

    @Test
    fun `parseCsvContent handles empty input`() {
        val result = parser.parseCsvContent("")
        assertTrue(result.headers.isEmpty())
        assertTrue(result.rows.isEmpty())
    }

    @Test
    fun `chunkText returns single chunk for small text`() {
        val chunks = DocumentParser.chunkText("Hello world", 100)
        assertEquals(1, chunks.size)
        assertEquals("Hello world", chunks[0])
    }

    @Test
    fun `chunkText splits text into multiple chunks`() {
        val lines = (1..100).map { "Line number $it with some content" }
        val text = lines.joinToString("\n")
        val chunks = DocumentParser.chunkText(text, 500)
        assertTrue(chunks.size > 1)
        // All content should be preserved
        val reassembled = chunks.joinToString("\n")
        assertEquals(text, reassembled)
    }

    @Test
    fun `chunkText respects line boundaries`() {
        val text = "Line 1\nLine 2\nLine 3\nLine 4"
        val chunks = DocumentParser.chunkText(text, 15)
        for (chunk in chunks) {
            assertTrue(chunk.isNotEmpty())
        }
    }

    @Test
    fun `FileType fromFileName detects txt`() {
        assertEquals(FileType.TXT, FileType.fromFileName("data.txt"))
    }

    @Test
    fun `FileType fromFileName detects json`() {
        assertEquals(FileType.JSON, FileType.fromFileName("data.json"))
    }

    @Test
    fun `FileType fromFileName detects csv`() {
        assertEquals(FileType.CSV, FileType.fromFileName("report.csv"))
    }

    @Test
    fun `FileType fromFileName returns UNKNOWN for unsupported`() {
        assertEquals(FileType.UNKNOWN, FileType.fromFileName("image.png"))
    }

    @Test
    fun `FileType fromFileName is case insensitive`() {
        assertEquals(FileType.JSON, FileType.fromFileName("Data.JSON"))
        assertEquals(FileType.CSV, FileType.fromFileName("Report.Csv"))
    }
}
