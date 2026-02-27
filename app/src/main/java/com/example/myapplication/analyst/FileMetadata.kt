package com.example.myapplication.analyst

data class FileMetadata(
    val fileName: String,
    val fileSize: Long,
    val fileType: FileType,
    val rowCount: Int = 0,
    val columnCount: Int = 0,
    val columnNames: List<String> = emptyList(),
    val preview: String = ""
)

enum class FileType(val extension: String, val displayName: String) {
    TXT("txt", "Text"),
    JSON("json", "JSON"),
    CSV("csv", "CSV"),
    UNKNOWN("", "Unknown");

    companion object {
        fun fromFileName(name: String): FileType {
            val ext = name.substringAfterLast('.', "").lowercase()
            return entries.find { it.extension == ext } ?: UNKNOWN
        }
    }
}
