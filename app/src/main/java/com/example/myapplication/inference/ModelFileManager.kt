package com.example.myapplication.inference

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ModelFileManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val modelsDir: File
        get() = File(context.filesDir, "models").also { it.mkdirs() }

    suspend fun copyModelFromUri(uri: Uri, fileName: String): String = withContext(Dispatchers.IO) {
        val destFile = File(modelsDir, fileName)

        if (destFile.exists()) {
            return@withContext destFile.absolutePath
        }

        context.contentResolver.openInputStream(uri)?.use { input ->
            destFile.outputStream().use { output ->
                input.copyTo(output, bufferSize = 8 * 1024 * 1024)
            }
        } ?: throw RuntimeException("Cannot open file: $uri")

        destFile.absolutePath
    }

    fun getModelPath(fileName: String): String? {
        val file = File(modelsDir, fileName)
        return if (file.exists()) file.absolutePath else null
    }

    fun deleteModel(fileName: String): Boolean {
        return File(modelsDir, fileName).delete()
    }

    fun getAvailableModels(): List<String> {
        return modelsDir.listFiles()
            ?.filter { it.extension == "gguf" }
            ?.map { it.name }
            ?: emptyList()
    }
}
