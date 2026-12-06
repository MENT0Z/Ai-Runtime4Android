package com.mruraza.llm_adapter.api

import javax.inject.Inject
import javax.inject.Singleton
import com.mruraza.llm_adapter.contract.LlmCapabilities
import com.mruraza.llm_adapter.contract.LlmChunk
import com.mruraza.llm_adapter.contract.LlmException
import com.mruraza.llm_adapter.contract.LlmProvider
import com.mruraza.llm_adapter.contract.LlmRequest
import com.mruraza.llm_adapter.contract.LlmResponse
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * OpenRouter-backed provider with:
 *  - model fallback list (free models are often rate-limited or temporarily gone)
 *  - retry with backoff for transient errors
 *  - streaming (SSE)
 */
@Singleton
class ApiLlmProvider @Inject constructor(
    private val config: OpenRouterConfig,
    private val client: LlmApiClient,
    private val requestMapper: ApiRequestMapper,
    private val responseMapper: ApiResponseMapper
) : LlmProvider {

    override val id: String = "openrouter"

    override val capabilities = LlmCapabilities(
        supportsStreaming = true,
        supportsSystemPrompt = !config.inlineSystemPrompt,
        supportsToolCalls = false,
        maxContextTokens = config.maxContextTokens,
        isLocal = false,
        requiresNetwork = true
    )

    override suspend fun isAvailable(): Boolean = config.apiKeyProvider().isNotBlank()

    // ---------------------------------------------------------------- generate

    override suspend fun generate(request: LlmRequest): LlmResponse {
        validate(request)
        val started = System.currentTimeMillis()
        var lastError: LlmException? = null

        for (model in candidateModels(request)) {
            try {
                val body = requestMapper.toJson(request, model, stream = false)
                val raw = withRetry { client.postJson(CHAT_PATH, body) }
                val parsed = responseMapper.parseResponse(raw)
                return parsed.copy(
                    model = parsed.model ?: model,
                    providerId = id,
                    latencyMs = System.currentTimeMillis() - started
                )
            } catch (e: LlmException) {
                lastError = e
                if (!e.shouldTryNextModel()) throw e
            }
        }
        throw lastError ?: LlmException.Unknown("No model available")
    }

    // ---------------------------------------------------------------- stream

    override fun stream(request: LlmRequest): Flow<LlmChunk> = flow {
        validate(request)
        var lastError: LlmException? = null

        for (model in candidateModels(request)) {
            var emittedAny = false
            var finished = false
            try {
                val body = requestMapper.toJson(request, model, stream = true)
                client.postJsonStream(CHAT_PATH, body).collect { line ->
                    if (finished) return@collect
                    when (val event = responseMapper.parseStreamLine(line)) {
                        is SseEvent.Chunk -> {
                            emittedAny = true
                            emit(event.chunk.copy(model = event.chunk.model ?: model))
                        }
                        SseEvent.Done -> finished = true
                        SseEvent.Ignore -> Unit
                    }
                }
                if (!emittedAny) throw LlmException.EmptyResponse()
                return@flow
            } catch (e: LlmException) {
                // Once the user has seen text we can't silently switch models.
                if (emittedAny || !e.shouldTryNextModel()) throw e
                lastError = e
            }
        }
        throw lastError ?: LlmException.Unknown("No model available")
    }

    // ---------------------------------------------------------------- helpers

    private fun validate(request: LlmRequest) {
        if (request.messages.isEmpty() || request.messages.all { it.content.isBlank() }) {
            throw LlmException.InvalidRequest("Request has no message content")
        }
    }

    private fun candidateModels(request: LlmRequest): List<String> {
        val models = request.model?.let { listOf(it) } ?: config.models
        if (models.isEmpty()) throw LlmException.NotConfigured("No model configured")
        return models
    }

    private suspend fun <T> withRetry(block: suspend () -> T): T {
        var attempt = 0
        while (true) {
            try {
                return block()
            } catch (e: LlmException) {
                val longRateLimit = e is LlmException.RateLimit && (e.retryAfterMs ?: 0L) > MAX_INLINE_WAIT_MS
                if (!e.isRetryable || attempt >= config.maxRetries || longRateLimit) throw e
                val wait = (e as? LlmException.RateLimit)?.retryAfterMs
                    ?: (config.retryBackoffMs * (1L shl attempt)).coerceAtMost(MAX_BACKOFF_MS)
                attempt++
                delay(wait)
            }
        }
    }

    /** Errors where a different model has a realistic chance of working. */
    private fun LlmException.shouldTryNextModel(): Boolean = when (this) {
        is LlmException.ModelNotAvailable,
        is LlmException.RateLimit,
        is LlmException.ServerError,
        is LlmException.EmptyResponse,
        is LlmException.Timeout -> true
        else -> false
    }

    private companion object {
        const val CHAT_PATH = "chat/completions"
        const val MAX_INLINE_WAIT_MS = 5_000L
        const val MAX_BACKOFF_MS = 15_000L
    }
}