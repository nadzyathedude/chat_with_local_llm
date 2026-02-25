package com.example.myapplication.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.myapplication.model.AppSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "app_settings")

interface SettingsRepository {
    fun getSettings(): Flow<AppSettings>
    suspend fun updateSettings(settings: AppSettings)
}

class SettingsRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context
) : SettingsRepository {

    companion object {
        private val KEY_MODEL_FILE_PATH = stringPreferencesKey("model_file_path")
        private val KEY_MODEL_FILE_NAME = stringPreferencesKey("model_file_name")
        private val KEY_TEMPERATURE = floatPreferencesKey("temperature")
        private val KEY_MAX_TOKENS = intPreferencesKey("max_tokens")
        private val KEY_SYSTEM_PROMPT = stringPreferencesKey("system_prompt")
        private val KEY_CONTEXT_SIZE = intPreferencesKey("context_size")
        private val KEY_THREAD_COUNT = intPreferencesKey("thread_count")
    }

    override fun getSettings(): Flow<AppSettings> {
        return context.dataStore.data.map { prefs ->
            AppSettings(
                modelFilePath = prefs[KEY_MODEL_FILE_PATH] ?: AppSettings().modelFilePath,
                modelFileName = prefs[KEY_MODEL_FILE_NAME] ?: AppSettings().modelFileName,
                temperature = prefs[KEY_TEMPERATURE] ?: AppSettings().temperature,
                maxTokens = prefs[KEY_MAX_TOKENS] ?: AppSettings().maxTokens,
                systemPrompt = prefs[KEY_SYSTEM_PROMPT] ?: AppSettings().systemPrompt,
                contextSize = prefs[KEY_CONTEXT_SIZE] ?: AppSettings().contextSize,
                threadCount = prefs[KEY_THREAD_COUNT] ?: AppSettings().threadCount
            )
        }
    }

    override suspend fun updateSettings(settings: AppSettings) {
        context.dataStore.edit { prefs ->
            prefs[KEY_MODEL_FILE_PATH] = settings.modelFilePath
            prefs[KEY_MODEL_FILE_NAME] = settings.modelFileName
            prefs[KEY_TEMPERATURE] = settings.temperature
            prefs[KEY_MAX_TOKENS] = settings.maxTokens
            prefs[KEY_SYSTEM_PROMPT] = settings.systemPrompt
            prefs[KEY_CONTEXT_SIZE] = settings.contextSize
            prefs[KEY_THREAD_COUNT] = settings.threadCount
        }
    }
}
