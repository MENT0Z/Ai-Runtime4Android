package com.mruraza.llm_adapter.di

import com.mruraza.llm_adapter.api.ApiLlmProvider
import com.mruraza.llm_adapter.api.OpenRouterConfig
import com.mruraza.llm_adapter.contract.LlmProvider
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoMap
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

/**
 * REQUIRES the app module to provide an [OpenRouterConfig] (it owns the API key).
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class LlmAdapterModule {

    // Register every concrete provider here
    @Binds
    @IntoMap
    @LlmProviderKey(LlmProviderType.API)
    abstract fun bindApiProvider(impl: ApiLlmProvider): LlmProvider

    // TODO(local): @Binds @IntoMap @LlmProviderKey(LlmProviderType.LOCAL) abstract fun bindLocal(impl: LocalLlmProvider): LlmProvider

    /** What the runtime injects: a provider that delegates to whichever one is currently selected. */
    @Binds
    abstract fun bindLlmProvider(impl: SelectingLlmProvider): LlmProvider

    companion object {
        @Provides
        @Singleton
        @LlmHttpClient
        fun provideHttpClient(config: OpenRouterConfig): OkHttpClient =
            OkHttpClient.Builder()
                .connectTimeout(config.connectTimeoutMs, TimeUnit.MILLISECONDS)
                .readTimeout(config.readTimeoutMs, TimeUnit.MILLISECONDS)
                .writeTimeout(config.connectTimeoutMs, TimeUnit.MILLISECONDS)
                .retryOnConnectionFailure(true)
                .build()
    }
}