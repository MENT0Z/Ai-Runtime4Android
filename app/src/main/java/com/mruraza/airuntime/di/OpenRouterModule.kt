package com.mruraza.airuntime.di

import com.mruraza.airuntime.BuildConfig
import com.mruraza.llm_adapter.api.OpenRouterConfig
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object OpenRouterModule {

    @Provides
    @Singleton
    fun openRouterConfig(): OpenRouterConfig {
        return OpenRouterConfig(
            apiKeyProvider = {
                BuildConfig.OPENROUTER_API_KEY
            },
            appReferer = "https://mruraza.example",
            appTitle = "Android Agent Runtime"
        )
    }
}