package com.mruraza.llm_adapter.contract

data class LlmUsage(
    val promptTokens: Int = 0,
    val completionTokens: Int = 0,
    val totalTokens: Int = promptTokens + completionTokens
)

data class LlmResponse(
    val text: String,
    /** The model that actually answered (may differ from the requested one after fallback). */
    val model: String? = null,
    val finishReason: String? = null,
    val usage: LlmUsage? = null,
    val providerId: String? = null,
    val latencyMs: Long? = null
)