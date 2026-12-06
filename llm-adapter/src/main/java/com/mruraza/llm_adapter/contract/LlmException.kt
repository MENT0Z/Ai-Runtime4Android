package com.mruraza.llm_adapter.contract

/** All provider failures are mapped to this hierarchy so callers never see OkHttp/JSON types. */
sealed class LlmException(
    message: String,
    cause: Throwable? = null,
    /** True if repeating the same request later may succeed. */
    val isRetryable: Boolean = false
) : Exception(message, cause) {

    class NotConfigured(message: String = "LLM provider is not configured (missing API key?)") :
        LlmException(message)

    class Network(cause: Throwable?) :
        LlmException("Network error: ${cause?.message ?: "unknown"}", cause, isRetryable = true)

    class Timeout(cause: Throwable? = null) :
        LlmException("Request timed out", cause, isRetryable = true)

    class Authentication(message: String) : LlmException(message)

    class RateLimit(val retryAfterMs: Long? = null, message: String = "Rate limit reached") :
        LlmException(message, isRetryable = true)

    class InvalidRequest(message: String) : LlmException(message)

    class ModelNotAvailable(val model: String?, message: String) : LlmException(message)

    class ServerError(val httpCode: Int, message: String) :
        LlmException("Server error $httpCode: $message", isRetryable = true)

    class EmptyResponse(message: String = "Model returned an empty response") : LlmException(message)

    class ParseError(message: String, cause: Throwable? = null) : LlmException(message, cause)

    class Unknown(message: String, cause: Throwable? = null) : LlmException(message, cause)
}