package com.example.myapplication.di

import com.example.myapplication.data.repository.ChatRepository
import com.example.myapplication.data.repository.ChatRepositoryImpl
import com.example.myapplication.data.repository.DocumentRepository
import com.example.myapplication.data.repository.DocumentRepositoryImpl
import com.example.myapplication.data.repository.LlmInferenceRepository
import com.example.myapplication.data.repository.LlmInferenceRepositoryImpl
import com.example.myapplication.data.repository.SettingsRepository
import com.example.myapplication.data.repository.SettingsRepositoryImpl
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindChatRepository(impl: ChatRepositoryImpl): ChatRepository

    @Binds
    @Singleton
    abstract fun bindLlmInferenceRepository(impl: LlmInferenceRepositoryImpl): LlmInferenceRepository

    @Binds
    @Singleton
    abstract fun bindSettingsRepository(impl: SettingsRepositoryImpl): SettingsRepository

    @Binds
    @Singleton
    abstract fun bindDocumentRepository(impl: DocumentRepositoryImpl): DocumentRepository
}
