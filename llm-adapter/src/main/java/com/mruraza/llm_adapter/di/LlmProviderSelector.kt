package com.mruraza.llm_adapter.di

import com.mruraza.llm_adapter.contract.LlmCapabilities
import com.mruraza.llm_adapter.contract.LlmChunk
import com.mruraza.llm_adapter.contract.LlmProvider
import com.mruraza.llm_adapter.contract.LlmRequest
import com.mruraza.llm_adapter.contract.LlmResponse
import dagger.MapKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import javax.inject.Inject
import javax.inject.Qualifier
import javax.inject.Singleton

enum class LlmProviderType { API, LOCAL }

@MapKey
annotation class LlmProviderKey(val value: LlmProviderType)

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class LlmHttpClient

/**
 * Knows every registered provider and which one is preferred.
 * When LocalLlmProvider exists, just add a `@Binds @IntoMap @LlmProviderKey(LOCAL)` for it.
 */
@Singleton
class LlmProviderSelector @Inject constructor(
    private val providers: @JvmSuppressWildcards Map<LlmProviderType, LlmProvider>
) {
    @Volatile
    var preferred: LlmProviderType = LlmProviderType.API

    fun registered(): Set<LlmProviderType> = providers.keys

    /** Preferred provider, or any registered one if the preferred isn't bound. */
    fun resolve(): LlmProvider =
        providers[preferred] ?: providers.values.firstOrNull()
        ?: error("No LlmProvider registered")

    /** Preferred provider if available, otherwise the first available one, otherwise preferred. */
    suspend fun resolveAvailable(): LlmProvider {
        val first = resolve()
        if (first.isAvailable()) return first
        return providers.values.firstOrNull { it !== first && it.isAvailable() } ?: first
    }
}

/**
 * The `LlmProvider` the rest of the app injects. It re-selects on every call,
 * so changing [LlmProviderSelector.preferred] at runtime takes effect immediately.
 */
@Singleton
class SelectingLlmProvider @Inject constructor(
    private val selector: LlmProviderSelector
) : LlmProvider {

    override val id: String = "selecting"

    override val capabilities: LlmCapabilities
        get() = selector.resolve().capabilities

    override suspend fun isAvailable(): Boolean = selector.resolveAvailable().isAvailable()

    override suspend fun generate(request: LlmRequest): LlmResponse =
        selector.resolveAvailable().generate(request)

    override fun stream(request: LlmRequest): Flow<LlmChunk> = flow {
        emitAll(selector.resolveAvailable().stream(request))
    }
}