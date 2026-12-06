package com.mruraza.llm_adapter.contract

/** What a provider can do, so the runtime can adapt (e.g. skip streaming UI, trim prompts). */
data class LlmCapabilities(
    val supportsStreaming: Boolean = true,
    val supportsSystemPrompt: Boolean = true,
    val supportsToolCalls: Boolean = false,
    val supportsVision: Boolean = false,
    val maxContextTokens: Int = 4096,
    val maxOutputTokens: Int? = null,
    val isLocal: Boolean = false,
    val requiresNetwork: Boolean = true
)
